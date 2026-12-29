package com.zomotsu.bossesmod.test

import com.cobblemon.mod.common.api.pokeball.PokeBalls
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity
import com.cobblemon.mod.common.util.party
import com.mojang.authlib.GameProfile
import com.zomotsu.bossesmod.event.BossEventListener
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.config.BossDifficulty
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.util.BossUtils
import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.phys.Vec3
import java.util.UUID

/**
 * Game test scenarios shared by NeoForge and Fabric: each loader runs them through its own test holder, so the same
 * checks prove that both loaders' hooks (events on NeoForge; Fabric API callbacks and mixins on Fabric) keep a boss
 * in a turn-based battle from losing or regaining health outside the battle.
 */
object BossGameTests {

    /**
     * Prepares the test player's connection before it joins. NeoForge sets this to mark the connection as a
     * fully negotiated NeoForge client, because it refuses to send mod payloads (Cobblemon's) to any other.
     */
    /** System messages each test player got, by player. */
    private val messages = java.util.concurrent.ConcurrentHashMap<UUID, List<String>>()

    /** Translation keys of those messages, by player. */
    private val messageKeys = java.util.concurrent.ConcurrentHashMap<UUID, List<String>>()

    /** The connection of each test player, to disconnect it. */
    private val connections = java.util.concurrent.ConcurrentHashMap<UUID, Connection>()

    @JvmStatic
    var prepareConnection: (Connection) -> Unit = {}

    /** Every option has a short name (the config screen cuts longer ones) and a description in both languages. */
    fun settingsAreReadable(helper: GameTestHelper) {
        for (lang in listOf("en_us", "ru_ru")) {
            val file = "/assets/cobblemon_vanilla_bosses/lang/$lang.json"
            val texts = checkNotNull(BossesConfig::class.java.getResourceAsStream(file)) { "no $file" }
                .reader().use { com.google.gson.JsonParser.parseReader(it).asJsonObject }
            readable(helper, texts, BossesConfig.SPEC.spec, lang)
            // The line under a name has room for about 40 letters.
            for ((key, text) in texts.entrySet()) {
                if (".configuration." in key && ".hint" in key) {
                    helper.assertTrue(text.asString.length <= 40, "$lang: too long: $text")
                }
            }
        }
        helper.succeed()
    }

    private fun readable(
        helper: GameTestHelper,
        texts: com.google.gson.JsonObject,
        spec: com.electronwill.nightconfig.core.UnmodifiableConfig,
        lang: String
    ) {
        for ((name, value) in spec.valueMap()) {
            val key = "cobblemon_vanilla_bosses.configuration.$name"
            helper.assertTrue(texts.has(key) && texts.has("$key.tooltip"), "$lang: no text for $name")
            helper.assertTrue(texts.get(key).asString.length <= 25, "$lang: too long: ${texts.get(key)}")
            if (value is com.electronwill.nightconfig.core.UnmodifiableConfig) readable(helper, texts, value, lang)
        }
    }

    /**
     * The whole life of a battle with one boss: the player starts it by right-clicking the boss (a real interact
     * packet), then, while it lasts, the boss takes no damage, cannot be killed by /kill-style damage, does not heal,
     * a Poke Ball thrown at it comes back to the player, and (Elder Guardian) the player gets no Mining Fatigue.
     * Once the battle is over, damage goes through again.
     */
    fun battleProtectsBoss(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        lateinit var ball: EmptyPokeBallEntity
        var ballItem: net.minecraft.world.item.Item? = null

        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            player = testPlayer(helper)
        }

        // The boss ticks with its AI first, as in a real world (the dragon places its body parts on its first tick).
        helper.runAtTickTime(3) {
            placeNextTo(player, boss, 1.0)

            player.connection.handleInteract(
                ServerboundInteractPacket.createInteractionPacket(boss, false, InteractionHand.MAIN_HAND)
            )
            helper.assertTrue(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle did not start on interact")
            helper.assertTrue(boss.isNoAi, "${name(boss)}: not frozen in battle")

            val health = boss.health
            val source = helper.level.damageSources().playerAttack(player)
            if (boss is EnderDragon) {
                // EnderDragon.hurt(part, ...) returns true even when the damage itself is cancelled: check the health.
                val dragon = boss as EnderDragon
                boss.hurt(source, 10f)
                dragon.subEntities[0].hurt(source, 10f)
            } else {
                helper.assertFalse(boss.hurt(source, 10f), "${name(boss)}: hurt() returned true in battle")
                // LivingEntity.kill() is damage too (the dragon overrides it and removes itself).
                boss.kill()
                helper.assertTrue(boss.isAlive, "${name(boss)}: kill() went through in battle")
            }
            helper.assertTrue(boss.health == health, "${name(boss)}: health ${boss.health}, was $health")

            boss.health = boss.maxHealth - 20f
            boss.heal(10f)
            helper.assertTrue(boss.health == boss.maxHealth - 20f, "${name(boss)}: healed in battle to ${boss.health}")
            boss.health = health

            if (boss is ElderGuardian) {
                helper.assertFalse(
                    player.addEffect(MobEffectInstance(MobEffects.DIG_SLOWDOWN, 200, 2)),
                    "Mining Fatigue applied during the Elder Guardian battle"
                )
                helper.assertTrue(
                    player.addEffect(MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200)),
                    "other effects are blocked too"
                )
            }

            // A Poke Ball dropped onto the boss from just above (nothing else in the way).
            ball = EmptyPokeBallEntity(PokeBalls.POKE_BALL, helper.level, player)
            ballItem = ball.item.item
            val target = if (boss is EnderDragon) (boss as EnderDragon).subEntities[2].boundingBox else boss.boundingBox
            val center = target.center
            val start = Vec3(center.x, target.maxY + 0.4, center.z)
            ball.moveTo(start.x, start.y, start.z)
            ball.deltaMovement = Vec3(0.0, -0.8, 0.0)
            helper.assertTrue(helper.level.addFreshEntity(ball), "could not throw the ball")
        }

        helper.runAtTickTime(25) {
            helper.assertTrue(ball.isRemoved, "${name(boss)}: the Poke Ball was not stopped: at ${ball.position()}, boss box ${boss.boundingBox}")
            helper.assertTrue(
                messages[player.uuid].orEmpty().any { it == Component.translatable("cobblemon_vanilla_bosses.battle.cannot_catch").string },
                "${name(boss)}: no \"cannot be caught\" message, got ${messages[player.uuid]}; ball removed as ${ball.removalReason} at ${ball.position()}, boss box ${boss.boundingBox}, items: " +
                    helper.level.getEntitiesOfClass(ItemEntity::class.java, boss.boundingBox.inflate(30.0)).map { "${it.item} at ${it.position()}" }
            )
            helper.assertTrue(boss.isAlive, "${name(boss)}: died from the Poke Ball")
            val returned = helper.level.getEntitiesOfClass(ItemEntity::class.java, player.boundingBox.inflate(2.0, 12.0, 2.0))
                .any { it.item.item == ballItem }
            helper.assertTrue(returned, "${name(boss)}: the Poke Ball was not returned to the player at ${player.position()}; items: " +
                    helper.level.getEntitiesOfClass(ItemEntity::class.java, boss.boundingBox.inflate(30.0)).map { "${it.item} at ${it.position()}" })

            val active = BossBattleManager.getActiveBattle(boss)
            helper.assertTrue(active != null, "${name(boss)}: battle ended on its own")
            BossBattleManager.forceEndBattleOnDisconnectOrUnload(active!!, healBoss = false, reason = "test")
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle still active")
            helper.assertFalse(boss.isNoAi, "${name(boss)}: still frozen after the battle")
            helper.assertFalse(Platform.get().hasFrozenMarker(boss), "${name(boss)}: frozen marker left")

            val health = boss.health
            val source = helper.level.damageSources().playerAttack(player)
            helper.assertTrue(boss.hurt(source, 10f), "${name(boss)}: no damage after the battle")
            helper.assertTrue(boss.health < health, "${name(boss)}: health unchanged after the battle")
            if (boss is ElderGuardian) {
                helper.assertTrue(
                    player.addEffect(MobEffectInstance(MobEffects.DIG_SLOWDOWN, 200, 2)),
                    "Mining Fatigue still blocked after the battle"
                )
            }

            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /**
     * A battle config written by 1.7.2 or older gets the new balance, but keeps what the player changed: here the
     * Warden's health (so its levels stay too), the Dragon's moves and the Elder Guardian's raid level.
     */
    fun oldBattleConfigIsUpgraded(helper: GameTestHelper) {
        val file = BossBattleConfig.CONFIG_FILE
        BossBattleConfig.ensureLoaded()
        val original = file.readText()
        fun old(moves: String, hp: Double, min: Int, offset: Int, max: Int, raid: Int) =
            """{"primaryType":"dark","secondaryType":"","ability":"levitate","moves":[$moves],"hpMultiplier":$hp,
                "minLevel":$min,"levelOffsetFromParty":$offset,"fixedLevel":0,"maxLevel":$max,"raidLevel":$raid}"""
        try {
            file.writeText(
                """{"wither":${old("\"darkpulse\",\"shadowball\",\"sludgebomb\",\"nastyplot\"", 1.2, 65, 12, 112, 105)},
                "warden":${old("\"boomburst\",\"earthquake\",\"crunch\",\"bulkup\"", 3.0, 75, 18, 118, 105)},
                "enderDragon":${old("\"outrage\"", 1.0, 80, 20, 120, 90)},
                "elderGuardian":${old("\"surf\",\"psychic\",\"icebeam\"", 1.0, 55, 8, 108, 70)}}"""
            )
            file.setLastModified(System.currentTimeMillis() + 5_000)
            fun check(id: net.minecraft.resources.ResourceLocation, moves: List<String>, hp: Float, levels: List<Int>) {
                val e = BossBattleConfig.getEntry(id)!!
                helper.assertTrue(
                    e.moves == moves && e.hpMultiplier == hp &&
                        listOf(e.minLevel, e.levelOffsetFromParty, e.maxLevel, e.raidLevel) == levels, "$id became $e"
                )
            }
            repeat(2) { // the second time from the file the upgrade wrote
                check(BossUtils.WITHER_SPECIES_ID, listOf("darkpulse", "shadowball", "sludgebomb", "aurasphere"), 2.0f, listOf(60, 4, 104, 105))
                check(BossUtils.WARDEN_SPECIES_ID, listOf("boomburst", "earthquake", "crunch", "bulkup"), 3.0f, listOf(75, 18, 118, 105))
                check(BossUtils.DRAGON_SPECIES_ID, listOf("outrage"), 2.2f, listOf(70, 6, 106, 110))
                check(BossUtils.ELDER_GUARDIAN_SPECIES_ID, listOf("surf", "psychic", "icebeam", "powergem"), 2.2f, listOf(50, 5, 105, 70))
                helper.assertTrue(file.readText().contains("\"configVersion\": 2"), "the upgraded file has no version")
                file.setLastModified(System.currentTimeMillis() + 10_000)
            }
        } finally {
            file.writeText(original)
            file.setLastModified(System.currentTimeMillis() + 15_000)
            BossBattleConfig.ensureLoaded()
        }
        helper.succeed()
    }

    /**
     * The boss in the world on every difficulty: level and health of the config, every move of it known to Cobblemon,
     * and the same health in Showdown, which counts it on its own from the form of the species.
     */
    fun bossHasConfiguredStrength(helper: GameTestHelper, type: EntityType<out Mob>) {
        val health = mutableMapOf<BossDifficulty, Int>()
        BossDifficulty.entries.forEachIndexed { i, difficulty ->
            lateinit var boss: Mob
            lateinit var player: ServerPlayer
            helper.runAtTickTime(1L + i * 30) {
                BossesConfig.DIFFICULTY.set(difficulty)
                boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
                player = startBattle(helper, boss)
                val entry = BossBattleConfig.getEntry(boss)!!
                val pokemon = BossBattleManager.getActiveBattle(boss)!!.bossActor.battlePokemon.effectedPokemon
                val level = when (difficulty) {
                    BossDifficulty.EASY -> 50 + entry.levelOffsetFromParty - if (boss is EnderDragon) 12 else 10
                    BossDifficulty.NORMAL -> maxOf(entry.minLevel, 50 + entry.levelOffsetFromParty)
                    BossDifficulty.HARD -> maxOf(entry.minLevel, 50 + entry.levelOffsetFromParty + 8)
                }
                helper.assertTrue(pokemon.level == level, "${name(boss)}, $difficulty: level ${pokemon.level}, expected $level")
                helper.assertTrue(pokemon.moveSet.getMoves().map { it.name } == entry.moves, "${name(boss)}, $difficulty: moves ${pokemon.moveSet.getMoves().map { it.name }}")
                helper.assertTrue(pokemon.ability.name == entry.ability, "${name(boss)}, $difficulty: ability ${pokemon.ability.name}")
                health[difficulty] = pokemon.form.baseStats[com.cobblemon.mod.common.api.pokemon.stats.Stats.HP]!!
            }
            helper.runAtTickTime(25L + i * 30) {
                val active = BossBattleManager.getActiveBattle(boss)!!
                val pokemon = active.bossActor.battlePokemon.effectedPokemon
                helper.assertTrue(active.battle.battleLog.any { "${pokemon.uuid}" in it && "/${pokemon.maxHealth}" in it },
                    "${name(boss)}, $difficulty: Showdown does not have ${pokemon.maxHealth} health: ${active.battle.battleLog}")
                cleanUp(boss, player)
                if (difficulty == BossDifficulty.HARD) {
                    BossesConfig.DIFFICULTY.set(BossDifficulty.NORMAL)
                    val normal = health.getValue(BossDifficulty.NORMAL)
                    helper.assertTrue(kotlin.math.abs(health.getValue(BossDifficulty.EASY) - normal * 0.8f) <= 1f
                        && kotlin.math.abs(health.getValue(BossDifficulty.HARD) - normal * 1.75f) <= 1f, "${name(boss)}: base health $health")
                    helper.succeed()
                }
            }
        }
    }

    /** The player logging out mid-battle ends it and unfreezes the boss. */
    /**
     * PokemonMixin and PokemonPropertiesMixin: a boss may go past the Cobblemon level cap (100), other species may not.
     */
    fun bossAboveLevelCap(helper: GameTestHelper) {
        val boss = PokemonProperties.parse("${BossUtils.WITHER_SPECIES_ID} level=150").create()
        helper.assertTrue(boss.level == 150, "a boss parsed at level 150 is level ${boss.level}")
        boss.level = 160
        helper.assertTrue(boss.level == 160, "a boss set to level 160 is level ${boss.level}")
        val pikachu = PokemonProperties.parse("pikachu level=150").create()
        helper.assertTrue(pikachu.level == 100, "pikachu parsed at level 150 is level ${pikachu.level}")
        helper.succeed()
    }

    /**
     * The boss hits the player (its own attack, or a Wither skull): no damage, and a battle starts. No damage during
     * the pause after it either, unless the player hits the boss. Without Pokemon, or with the option off, it hurts.
     */
    fun bossHitStartsBattle(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        fun hit(): Boolean {
            player.invulnerableTime = 0
            val sources = helper.level.damageSources()
            val source = if (boss is net.minecraft.world.entity.boss.wither.WitherBoss) {
                sources.witherSkull(net.minecraft.world.entity.projectile.WitherSkull(helper.level, boss, Vec3(1.0, 0.0, 0.0)), boss)
            } else {
                sources.mobAttack(boss)
            }
            val before = player.health
            player.hurt(source, 3f)
            return player.health < before
        }
        fun mobHit(): Boolean {
            player.invulnerableTime = 0
            val blaze = EntityType.BLAZE.create(helper.level)!!
            val before = player.health
            player.hurt(helper.level.damageSources().fireball(net.minecraft.world.entity.projectile.SmallFireball(helper.level, blaze, Vec3(1.0, 0.0, 0.0)), blaze), 1f)
            return player.health < before
        }

        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            boss.isSilent = true
            player = testPlayer(helper)
            placeNextTo(player, boss, 1.0)
            // A player who has just joined cannot be hurt for three seconds (spawnInvulnerableTime = 60). The field is
            // found by its value: a production Fabric server has other names.
            ServerPlayer::class.java.declaredFields
                .filter { it.type == Int::class.javaPrimitiveType && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
                .onEach { it.isAccessible = true }
                .filter { it.getInt(player) == 60 }
                .forEach { it.setInt(player, 0) }
            // The test server puts players into creative mode.
            player.abilities.invulnerable = false

            BossesConfig.BOSS_ATTACK_STARTS_BATTLE.set(false)
            helper.assertTrue(hit(), "${name(boss)}: no damage with the option off")
            BossesConfig.BOSS_ATTACK_STARTS_BATTLE.set(true)
            helper.assertFalse(hit(), "${name(boss)}: the player was hurt")
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle started in the middle of the hit")
        }
        helper.runAtTickTime(3) {
            helper.assertTrue(BossBattleManager.isBattleActive(boss), "${name(boss)}: its hit did not start a battle")
            helper.assertFalse(hit(), "${name(boss)}: the player was hurt in battle")
            helper.assertFalse(mobHit(), "${name(boss)}: a blaze hurt the player in battle")
            val active = BossBattleManager.getActiveBattle(boss)!!
            BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = false, reason = "test")
            helper.assertTrue(mobHit(), "${name(boss)}: a blaze does no damage after the battle")

            // No Pokemon able to battle: the boss does nothing, until the player hits it.
            player.party().forEach { it.currentHealth = 0 }
            boss.lastHurtByMob = null
            helper.assertFalse(hit(), "${name(boss)}: hurt a player whose Pokemon have fainted")
            boss.lastHurtByMob = player
            helper.assertTrue(hit(), "${name(boss)}: no damage to a player who attacks it")
            boss.lastHurtByMob = null
            player.party().toList().forEach { player.party().remove(it) }
            helper.assertTrue(hit(), "${name(boss)}: no damage to a player without Pokemon")
        }
        helper.runAtTickTime(5) {
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle without Pokemon")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /**
     * A Wither hovers over the player to attack, a Warden stands right against them. For the battle both stand on the
     * ground a few blocks away, so that the boss and the Pokemon can be seen.
     */
    fun bossStepsBackForBattle(helper: GameTestHelper, type: EntityType<out Mob>, offset: Vec3) {
        helper.runAtTickTime(1) {
            for (x in -12..12) for (z in -12..12) {
                helper.setBlock(BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE)
                // The game walls a test in with barriers, which would leave the boss no room.
                for (y in 1..6) helper.setBlock(BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR)
            }
            val boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            val player = testPlayer(helper)
            val floor = helper.absoluteVec(Vec3(1.5, 1.0, 1.5))
            player.teleportTo(helper.level, floor.x, floor.y, floor.z, 0f, 0f)
            boss.moveTo(floor.x + offset.x, floor.y + offset.y, floor.z + offset.z, 0f, 0f)

            helper.assertTrue(BossBattleManager.startBattle(player, boss), "the battle did not start")
            helper.assertTrue(boss.y == floor.y, "${name(boss)} is ${boss.y - floor.y} blocks above the player")
            val away = boss.position().subtract(player.position()).horizontalDistance()
            helper.assertTrue(away in 4.5..7.5, "${name(boss)} is $away blocks away")
            cleanUp(boss, player)
            for (x in -12..12) for (z in -12..12) {
                helper.setBlock(BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.AIR)
            }
            helper.succeed()
        }
    }

    /** The beam of an Elder Guardian goes out when the battle starts, instead of burning until its end. */
    fun guardianBeamStopsForBattle(helper: GameTestHelper) {
        lateinit var boss: ElderGuardian
        lateinit var player: ServerPlayer
        helper.runAtTickTime(1) {
            // The barriers around a test would hide the player from the guardian.
            for (x in -8..12) for (z in -8..12) for (y in 1..6) {
                helper.setBlock(BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR)
            }
            boss = spawnBoss(helper, EntityType.ELDER_GUARDIAN, BlockPos(1, 1, 1)) as ElderGuardian
            boss.isSilent = true
            player = testPlayer(helper)
            player.abilities.invulnerable = false
            placeNextTo(player, boss, 5.0)
        }
        var done = false
        for (tick in 2L..90L) helper.runAtTickTime(tick) {
            if (done) return@runAtTickTime
            if (!boss.hasActiveAttackTarget()) {
                boss.target = player
                helper.assertTrue(tick < 90L, "the guardian does not aim at the player")
                return@runAtTickTime
            }
            done = true
            helper.assertTrue(BossBattleManager.startBattle(player, boss), "the battle did not start")
            helper.assertFalse(boss.hasActiveAttackTarget(), "the beam is still on in battle")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /** Every kind of attack reaches its target, and nothing of it is left in the world. */
    fun attacksAreShown(helper: GameTestHelper, type: EntityType<out Mob>) {
        val moves = listOf(
            "shadowball", "icebeam", "flamethrower", "darkpulse", "earthquake", "surf", "psychic", "powergem", "crunch", "bulkup", "boomburst"
        )
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        val landed = HashMap<String, () -> Boolean>()
        fun parts() = helper.level.getEntitiesOfClass(
            net.minecraft.world.entity.Display.BlockDisplay::class.java, boss.boundingBox.inflate(40.0)
        ) { com.zomotsu.bossesmod.battle.SceneParts.isPart(it) }.size
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            boss.isNoAi = true
            player = testPlayer(helper)
            placeNextTo(player, boss, 6.0)
            for (name in moves) {
                val move = com.cobblemon.mod.common.api.moves.Moves.getByName(name) ?: error("no move $name")
                landed[name] = com.zomotsu.bossesmod.battle.BossAttacks.show(player, boss, player, move)
            }
            helper.assertTrue(landed.values.none { it() }, "an attack landed at once")
        }
        // The earthquake throws pieces of the ground into the air; the crack of the Warden is drawn by the client
        helper.runAtTickTime(24) { if (type != EntityType.WARDEN) helper.assertTrue(parts() > 10, "${name(boss)}: only ${parts()} blocks in the air") }
        helper.runAtTickTime(75) {
            helper.assertTrue(landed.values.all { it() }, "${name(boss)}: did not land: ${landed.filterValues { !it() }.keys}")
        }
        fun decoys() = helper.level.getEntitiesOfClass(net.minecraft.world.entity.Interaction::class.java, boss.boundingBox.inflate(40.0))
        lateinit var missed: () -> Boolean
        helper.runAtTickTime(80) {
            helper.assertTrue(decoys().isEmpty(), "${name(boss)}: an attack that hits has a decoy")
            missed = com.zomotsu.bossesmod.battle.BossAttacks.show(player, boss, player, com.cobblemon.mod.common.api.moves.Moves.getByName("icebeam")!!, true)
            val decoy = decoys().singleOrNull() ?: error("no decoy")
            helper.assertTrue(!decoy.boundingBox.inflate(1.5).intersects(player.boundingBox), "${name(boss)}: a miss goes into the target")
        }
        helper.runAtTickTime(255) {
            helper.assertTrue(missed(), "${name(boss)}: the miss holds the battle")
            helper.assertTrue(decoys().isEmpty(), "${name(boss)}: the decoy is left")
            helper.assertTrue(parts() == 0, "${name(boss)}: ${parts()} blocks are left")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /**
     * The scene of a battle: decorations appear and are gone after it. The dragon's island lifts the player, holds them
     * up during the battle and brings them back to where they stood.
     */
    fun sceneComesAndGoes(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        lateinit var ground: Vec3
        var grown = 0
        val dragon = type == EntityType.ENDER_DRAGON
        fun parts() = helper.level.getEntitiesOfClass(
            net.minecraft.world.entity.Display.BlockDisplay::class.java, net.minecraft.world.phys.AABB.ofSize(ground, 110.0, 130.0, 110.0)
        ) { com.zomotsu.bossesmod.battle.SceneParts.isPart(it) }.size
        fun islandBlocks() = BlockPos.betweenClosedStream(BlockPos.containing(ground).offset(-16, 1, -16), BlockPos.containing(ground).offset(16, 48, 16))
            .filter { pos -> helper.level.getBlockState(pos).let { it.`is`(net.minecraft.world.level.block.Blocks.END_STONE) || it.`is`(net.minecraft.world.level.block.Blocks.LIGHT) } }.count()
        helper.runAtTickTime(1) {
            for (x in -14..14) for (z in -14..14) {
                helper.setBlock(BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE)
                for (y in 1..10) helper.setBlock(BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR)
            }
            boss = spawnBoss(helper, type, BlockPos(1, 1, 8))
            BossesConfig.BATTLE_SCENES.set(true)
            player = testPlayer(helper)
            ground = helper.absoluteVec(Vec3(1.5, 1.0, 1.5))
            player.teleportTo(helper.level, ground.x, ground.y, ground.z, 0f, 0f)
            if (type == EntityType.WARDEN || type == EntityType.WITHER) boss.health = boss.maxHealth * 0.2f
            helper.assertTrue(BossBattleManager.startBattle(player, boss), "the battle did not start")
            helper.assertTrue(BossBattleManager.isBattleActive(boss) != dragon, "the dragon battle must wait for the island")
            helper.assertFalse(BossBattleManager.canStartBattle(player, boss, silent = true), "a second battle could start")
        }
        helper.runAtTickTime(50) { helper.assertTrue(parts() > 40, "${name(boss)}: only ${parts()} decorations") }
        // The arena of a wounded boss spreads, and a hit breaks it; all of it has to be gone in the end
        if (type == EntityType.WARDEN || type == EntityType.WITHER) {
            helper.runAtTickTime(59) { grown = parts() }
            helper.runAtTickTime(72) { com.zomotsu.bossesmod.battle.GroundScene.strike(boss, player.position(), true) }
            helper.runAtTickTime(79) { helper.assertTrue(parts() > grown + 10, "the lair did not spread: $grown, then ${parts()}") }
        }
        if (type == EntityType.ELDER_GUARDIAN) helper.runAtTickTime(72) { com.zomotsu.bossesmod.battle.GroundScene.strike(boss, player.position(), true) }
        if (dragon) helper.runAtTickTime(78) { com.zomotsu.bossesmod.battle.GroundScene.strike(boss, player.position(), true) }
        helper.runAtTickTime(80) {
            helper.assertTrue(BossBattleManager.isBattleActive(boss), "${name(boss)}: no battle")
            if (dragon) {
                helper.assertTrue(player.y - ground.y >= 10, "the player is ${player.y - ground.y} blocks up")
                helper.assertTrue(Math.abs(boss.y - player.y) < 3, "the dragon is not level with the player")
                helper.assertTrue(islandBlocks() > 40, "only ${islandBlocks()} blocks in the island")
                player.teleportTo(player.x, player.y - 5, player.z)
            }
        }
        helper.runAtTickTime(83) {
            if (dragon) helper.assertTrue(player.y - ground.y >= 10, "the player fell off the island")
            BossBattleManager.forceEndBattleOnDisconnectOrUnload(BossBattleManager.getActiveBattle(boss)!!, healBoss = false, reason = "test")
        }
        helper.runAtTickTime(210) {
            helper.assertTrue(parts() == 0, "${name(boss)}: ${parts()} decorations left")
            helper.assertTrue(islandBlocks() == 0L, "${islandBlocks()} blocks of the island left")
            helper.assertTrue(player.position().distanceTo(ground) < 1, "the player is not back: ${player.position()} for $ground")
            helper.assertFalse(player.isPassenger, "the player still rides the island")
            BossesConfig.BATTLE_SCENES.set(false)
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /** A player who leaves in the middle of the dragon scene is saved on the ground, and nothing stays in the air. */
    fun leavingRemovesIsland(helper: GameTestHelper) {
        lateinit var player: ServerPlayer
        lateinit var boss: Mob
        lateinit var ground: Vec3
        helper.runAtTickTime(1) {
            for (x in -14..14) for (z in -14..14) for (y in 1..10) {
                helper.setBlock(BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR)
            }
            boss = spawnBoss(helper, EntityType.ENDER_DRAGON, BlockPos(1, 1, 8))
            BossesConfig.BATTLE_SCENES.set(true)
            player = testPlayer(helper)
            ground = helper.absoluteVec(Vec3(1.5, 1.0, 1.5))
            player.teleportTo(helper.level, ground.x, ground.y, ground.z, 0f, 0f)
            helper.assertTrue(BossBattleManager.startBattle(player, boss), "the scene did not start")
        }
        helper.runAtTickTime(80) {
            helper.assertTrue(player.y - ground.y >= 10, "the player is not up")
            disconnect(player)
            BossesConfig.BATTLE_SCENES.set(false)
            helper.assertTrue(player.position().distanceTo(ground) < 0.1, "left at ${player.position()}")
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "the battle goes on")
            val left = BlockPos.betweenClosedStream(BlockPos.containing(ground).offset(-9, 1, -9), BlockPos.containing(ground).offset(9, 40, 9))
                .filter { helper.level.getBlockState(it).`is`(net.minecraft.world.level.block.Blocks.END_STONE) }.count()
            helper.assertTrue(left == 0L, "$left blocks of the island left")
            boss.discard()
            helper.succeed()
        }
    }

    fun logoutEndsBattle(helper: GameTestHelper, type: EntityType<out Mob>) {
        helper.runAtTickTime(1) {
            val boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            val player = startBattle(helper, boss)
            disconnect(player)
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle survived the logout")
            helper.assertFalse(boss.isNoAi, "${name(boss)}: still frozen after the logout")
            boss.discard()
            helper.succeed()
        }
    }

    /**
     * A Pokemon sent out into the battle is gone before the server takes its player out of the world. Left to Cobblemon,
     * it is removed while the server walks through the entities around the player, and that crashes the server now and then.
     */
    fun logoutRecallsPokemon(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            player = startBattle(helper, boss)
        }
        helper.runAtTickTime(160) {
            val pokemon = player.party().first().entity ?: error("${name(boss)}: no Pokemon was sent out")
            BossEventListener.onPlayerLoggedOut(player)
            helper.assertTrue(pokemon.isRemoved, "${name(boss)}: the Pokemon is still out after the logout")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /** The player wins (decided by the battle engine): the boss dies in the world, and nobody is told of a defeat. */
    fun victoryKillsBoss(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            player = startBattle(helper, boss)
        }
        afterBattle(helper, { boss }, ">forcewin p1") {
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle still active")
            helper.assertTrue(boss.isDeadOrDying, "${name(boss)}: alive after the player won, health ${boss.health}")
            val keys = messageKeys.getOrDefault(player.uuid, emptyList())
            helper.assertTrue(keys.none { it.endsWith("boss_won") || it.endsWith("boss_fled") }, "messages: $keys")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /**
     * The Dragon has no item to drop: after its finale it leaves the usual 500 experience, all at the winner's feet, and is gone.
     * With [leave] the winner logs out in the middle and still gets it.
     */
    fun finaleKillsDragon(helper: GameTestHelper, leave: Boolean) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        var won = -1L
        var before = 0
        fun experience(): Int = player.totalExperience - before + helper.level.getEntitiesOfClass(
            net.minecraft.world.entity.ExperienceOrb::class.java, player.boundingBox.inflate(12.0)
        ) { true }.sumOf { orb ->
            val tag = orb.saveWithoutId(net.minecraft.nbt.CompoundTag())
            tag.getShort("Value") * tag.getInt("Count").coerceAtLeast(1)
        }
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, EntityType.ENDER_DRAGON, BlockPos(1, 1, 1))
            player = startBattle(helper, boss)
        }
        afterBattle(helper, { boss }, ">forcewin p1") {
            won = helper.tick
            before = player.totalExperience
            helper.assertTrue(boss.isAlive && BossBattleManager.isBattleActive(boss), "no finale, or the dragon is not protected in it")
            (boss as net.minecraft.world.entity.boss.enderdragon.EnderDragon).let { it.hurt(it.head, it.damageSources().playerAttack(player), 1000f) }
            helper.assertTrue(boss.isAlive && boss.health > 1, "hurt in its finale")
            helper.assertTrue(experience() == 0, "experience before death")
        }
        helper.onEachTick {
            if (won < 0) return@onEachTick
            val passed = helper.tick - won
            if (leave && passed == 30L) {
                BossEventListener.onPlayerLoggedOut(player)
                helper.assertTrue(boss.isRemoved, "alive after the winner left")
            }
            if (!leave && passed == 60L) helper.assertTrue(boss.isAlive, "died before the end of its finale")
            // Counted at once: orbs roll away and are picked up
            if (passed == if (leave) 30L else 95L) {
                helper.assertTrue(boss.isRemoved && boss.isDeadOrDying, "still here, health ${boss.health}")
                helper.assertFalse(BossBattleManager.isBattleActive(boss), "the finale goes on")
                helper.assertTrue(experience() == 500, "${experience()} experience instead of 500")
                helper.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb::class.java, player.boundingBox.inflate(12.0)) { true }.forEach { it.discard() }
                cleanUp(boss, player)
                helper.succeed()
            }
        }
    }

    /**
     * A defeated Warden, Wither or Elder Guardian dies only after its finale: until then nothing can hurt it and no new battle starts, and in the end
     * it leaves its loot, once, and the blocks around stay whole. With [leave] the player logs out in the middle, which must not cost them the victory.
     */
    fun finaleKillsBoss(helper: GameTestHelper, type: EntityType<out Mob>, leave: Boolean) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        var won = -1L
        val item = if (type == EntityType.WITHER) net.minecraft.world.item.Items.NETHER_STAR 
            else if (type == EntityType.ELDER_GUARDIAN) net.minecraft.world.item.Items.WET_SPONGE else net.minecraft.world.item.Items.SCULK_CATALYST
        lateinit var wall: BlockPos
        fun loot() = helper.level.getEntitiesOfClass(
            net.minecraft.world.entity.item.ItemEntity::class.java, boss.boundingBox.inflate(6.0)
        ) { it.item.`is`(item) }.sumOf { it.item.count }
        fun safeFromMobs() = BossEventListener.shouldMobLeavePlayerAlone(player, helper.level.damageSources().mobAttack(EntityType.ZOMBIE.create(helper.level)!!))
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            player = startBattle(helper, boss)
        }
        afterBattle(helper, { boss }, ">forcewin p1") {
            won = helper.tick
            wall = boss.blockPosition().offset(2, 0, 0)
            helper.level.setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState())
            helper.assertTrue(boss.isAlive && boss.isNoAi, "${name(boss)}: no finale, alive ${boss.isAlive}")
            helper.assertTrue(BossBattleManager.isBattleActive(boss), "${name(boss)}: not protected in its finale")
            boss.hurt(boss.damageSources().playerAttack(player), 1000f)
            helper.assertTrue(boss.isAlive, "${name(boss)}: killed in its finale")
            helper.assertFalse(BossBattleManager.canStartBattle(player, boss, silent = true), "${name(boss)}: a second battle could start")
            helper.assertTrue(loot() == 0, "${name(boss)}: loot before death")
            helper.assertTrue(safeFromMobs(), "${name(boss)}: a mob can hurt the player in the finale")
        }
        helper.onEachTick {
            if (won < 0) return@onEachTick
            val passed = helper.tick - won
            if (leave && passed == 30L) {
                BossEventListener.onPlayerLoggedOut(player)
                helper.assertTrue(boss.isDeadOrDying, "${name(boss)}: alive after the winner left")
            }
            if (!leave && passed == 60L) helper.assertTrue(boss.isAlive, "${name(boss)}: died before the end of its finale")
            if (passed == 130L) {
                helper.assertTrue(boss.isDeadOrDying, "${name(boss)}: still alive, health ${boss.health}")
                helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: the finale goes on")
                helper.assertFalse(safeFromMobs(), "${name(boss)}: mobs cannot hurt the player after the finale")
                helper.assertTrue(loot() == 1, "${name(boss)}: ${loot()} of $item instead of one")
                val whole = helper.level.getBlockState(wall).`is`(net.minecraft.world.level.block.Blocks.OAK_PLANKS)
                helper.level.removeBlock(wall, false)
                helper.assertTrue(whole, "${name(boss)}: the finale broke a block")
                cleanUp(boss, player)
                helper.succeed()
            }
        }
    }

    /** The boss wins: it is free again with full health, the player is told so, and must wait before the next battle. */
    fun defeatFreesBoss(helper: GameTestHelper, type: EntityType<out Mob>) {
        lateinit var boss: Mob
        lateinit var player: ServerPlayer
        helper.runAtTickTime(1) {
            boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            player = startBattle(helper, boss)
        }
        afterBattle(helper, { boss }, ">forcewin p2") {
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle still active")
            helper.assertTrue(boss.isAlive && !boss.isNoAi, "${name(boss)}: dead or still frozen after winning")
            helper.assertTrue(boss.health == boss.maxHealth, "${name(boss)}: health ${boss.health}")
            helper.assertFalse(BossBattleManager.canStartBattle(player, boss), "no cooldown after a defeat")
            val keys = messageKeys.getOrDefault(player.uuid, emptyList())
            helper.assertTrue(keys.any { it.endsWith("battle.boss_won") }, "messages: $keys")
            helper.assertTrue(keys.none { it.endsWith("battle.boss_fled") }, "messages: $keys")
            helper.assertTrue(keys.any { it.endsWith("battle.cooldown") }, "messages: $keys")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /**
     * Sends [action] to the battle engine one second into the battle and runs [check] once the battle has ended.
     * The engine and Cobblemon work in real time, but the test server runs its ticks as fast as it can: so this
     * waits by the clock and slows the ticks down meanwhile.
     */
    private fun afterBattle(helper: GameTestHelper, boss: () -> Mob, action: String, check: () -> Unit) {
        var started = 0L
        var sent = false
        var done = false
        helper.onEachTick {
            if (done || helper.tick < 2) return@onEachTick
            if (started == 0L) started = System.currentTimeMillis()
            val elapsed = System.currentTimeMillis() - started
            val active = BossBattleManager.getActiveBattle(boss())
            if (!sent && elapsed > 1000) {
                (active ?: error("no battle with ${name(boss())}")).battle.writeShowdownAction(action)
                sent = true
            }
            if (sent && (active == null || elapsed > 20000)) {
                done = true
                check()
            } else {
                Thread.sleep(10)
            }
        }
    }

    /** The player dying mid-battle ends it. */
    fun deathEndsBattle(helper: GameTestHelper, type: EntityType<out Mob>) {
        helper.runAtTickTime(1) {
            val boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            val player = startBattle(helper, boss)
            player.hurt(helper.level.damageSources().genericKill(), Float.MAX_VALUE)
            helper.assertTrue(player.isDeadOrDying, "the player did not die")
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle survived the death")
            cleanUp(boss, player)
            helper.succeed()
        }
    }

    /** The boss leaving the level (unloaded, removed) mid-battle ends it. */
    fun bossRemovalEndsBattle(helper: GameTestHelper, type: EntityType<out Mob>) {
        helper.runAtTickTime(1) {
            val boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            val player = startBattle(helper, boss)
            boss.discard()
            helper.assertFalse(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle survived the removal")
            disconnect(player)
            helper.succeed()
        }
    }

    /** A boss saved mid-battle (frozen, with the marker) is unfrozen when it comes back into the level. */
    fun staleFreezeIsReleased(helper: GameTestHelper, type: EntityType<out Mob>) {
        helper.runAtTickTime(1) {
            val boss = type.create(helper.level)!!
            boss.isNoAi = true
            Platform.get().setFrozenMarker(boss, true)
            val pos = helper.absolutePos(BlockPos(1, 1, 1))
            boss.moveTo(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
            helper.assertTrue(helper.level.addFreshEntity(boss), "could not spawn ${name(boss)}")
            helper.assertFalse(boss.isNoAi, "${name(boss)}: stale freeze kept")
            helper.assertFalse(Platform.get().hasFrozenMarker(boss), "${name(boss)}: marker kept")
            boss.discard()
            helper.succeed()
        }
    }

    private fun startBattle(helper: GameTestHelper, boss: Mob): ServerPlayer {
        val player = testPlayer(helper)
        placeNextTo(player, boss, 1.0)
        player.connection.handleInteract(
            ServerboundInteractPacket.createInteractionPacket(boss, false, InteractionHand.MAIN_HAND)
        )
        helper.assertTrue(BossBattleManager.isBattleActive(boss), "${name(boss)}: battle did not start")
        return player
    }

    private fun spawnBoss(helper: GameTestHelper, type: EntityType<out Mob>, relative: BlockPos): Mob {
        // Scenes have tests of their own; with the island a dragon battle would start three seconds later.
        BossesConfig.BATTLE_SCENES.set(false)
        val boss = type.create(helper.level) ?: error("cannot create $type")
        val pos = helper.absolutePos(relative)
        // A test loads only its own chunks, but the dragon is 16 blocks wide: a Pokemon sent out next to it could land in a
        // chunk that does not tick, and Cobblemon would wait for its send-out animation forever.
        val center = net.minecraft.world.level.ChunkPos(pos)
        for (x in -2..2) for (z in -2..2) helper.level.setChunkForced(center.x + x, center.z + z, true)
        boss.moveTo(pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5)
        helper.assertTrue(helper.level.addFreshEntity(boss), "could not spawn ${name(boss)}")
        return boss
    }

    /** Puts the player on the side of the boss, [gap] blocks from its box, in reach for an interaction. */
    private fun placeNextTo(player: ServerPlayer, boss: Mob, gap: Double) {
        val box = boss.boundingBox
        player.teleportTo(box.maxX + gap + player.bbWidth / 2, box.minY, box.center.z)
    }

    /** A server player in the player list, with one Pokemon, whose packets go nowhere because there is no client. */
    fun testPlayer(helper: GameTestHelper, name: String = "boss-tester"): ServerPlayer {
        val server = helper.level.server
        val cookie = CommonListenerCookie.createInitial(GameProfile(UUID.randomUUID(), name), false)
        val player = object : ServerPlayer(server, helper.level, cookie.gameProfile(), cookie.clientInformation()) {
            override fun isSpectator(): Boolean = false
            override fun isCreative(): Boolean = false
            override fun sendSystemMessage(component: Component) {
                messages[uuid] = messages.getOrDefault(uuid, emptyList()) + component.string
                (component.contents as? TranslatableContents)?.let {
                    messageKeys[uuid] = messageKeys.getOrDefault(uuid, emptyList()) + it.key
                }
                super.sendSystemMessage(component)
            }
        }
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        prepareConnection(connection)
        connections[player.uuid] = connection
        server.playerList.placeNewPlayer(connection, player, cookie)
        player.party().add(PokemonProperties.parse("pikachu level=50").create())
        return player
    }

    private fun cleanUp(boss: Mob, player: ServerPlayer) {
        boss.discard()
        disconnect(player)
    }

    /**
     * Disconnects the player as the server does when a connection is lost: the connection closes, then the server
     * handles the disconnection (Fabric fires its DISCONNECT event there; NeoForge its logout event in the
     * PlayerList.remove that follows).
     */
    fun disconnect(player: ServerPlayer) {
        val connection = connections.remove(player.uuid) ?: return
        connection.disconnect(Component.literal("test over"))
        connection.handleDisconnection()
    }

    private fun name(boss: Mob): String = boss.type.description.string
}
