package com.zomotsu.bossesmod.test

import com.cobblemon.mod.common.api.pokeball.PokeBalls
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity
import com.cobblemon.mod.common.util.party
import com.mojang.authlib.GameProfile
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.config.BossBattleConfig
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

    /** The boss in the world: level and health of the config, and every move of it known to Cobblemon. */
    fun bossHasConfiguredStrength(helper: GameTestHelper, type: EntityType<out Mob>) {
        helper.runAtTickTime(1) {
            val boss = spawnBoss(helper, type, BlockPos(1, 1, 1))
            val player = startBattle(helper, boss)
            val entry = BossBattleConfig.getEntry(boss)!!
            val pokemon = BossBattleManager.getActiveBattle(boss)!!.bossActor.battlePokemon.effectedPokemon
            val level = maxOf(entry.minLevel, 50 + entry.levelOffsetFromParty)
            helper.assertTrue(pokemon.level == level, "${name(boss)}: level ${pokemon.level}, expected $level")
            helper.assertTrue(pokemon.moveSet.getMoves().map { it.name } == entry.moves, "${name(boss)}: moves ${pokemon.moveSet.getMoves().map { it.name }}")
            helper.assertTrue(pokemon.maxHealth > 300, "${name(boss)}: only ${pokemon.maxHealth} health at level $level")
            cleanUp(boss, player)
            helper.succeed()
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
            val active = BossBattleManager.getActiveBattle(boss)!!
            BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = false, reason = "test")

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
    fun testPlayer(helper: GameTestHelper): ServerPlayer {
        val server = helper.level.server
        val cookie = CommonListenerCookie.createInitial(GameProfile(UUID.randomUUID(), "boss-tester"), false)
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
