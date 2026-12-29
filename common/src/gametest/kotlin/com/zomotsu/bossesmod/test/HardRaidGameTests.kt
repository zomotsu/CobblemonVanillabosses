package com.zomotsu.bossesmod.test

import com.cobblemon.mod.common.api.battles.model.PokemonBattle
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.battles.BattleRegistry
import com.cobblemon.mod.common.battles.MoveActionResponse
import com.cobblemon.mod.common.battles.SwitchActionResponse
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.cobblemon.mod.common.util.canInteractWith
import com.cobblemon.mod.common.util.party
import com.necro.raid.dens.common.data.raid.RaidBoss
import com.necro.raid.dens.common.network.packets.RaidChallengePacket
import com.necro.raid.dens.common.network.packets.RequestResponsePacket
import com.necro.raid.dens.common.raids.RaidState
import com.necro.raid.dens.common.raids.helpers.RaidHelper
import com.necro.raid.dens.common.registry.CustomRaidRegistries
import com.necro.raid.dens.common.util.RaidUtils
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossKind
import com.zomotsu.bossesmod.battle.RaidFinale
import com.zomotsu.bossesmod.compat.raiddens.HardRaid
import com.zomotsu.bossesmod.compat.raiddens.HardRaids
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.util.BossUtils
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.minecraft.Util
import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestAssertException
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.gametest.framework.GameTestInfo
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.level.progress.ChunkProgressListener
import net.minecraft.world.entity.Mob
import net.minecraft.world.item.Items
import net.minecraft.world.level.LightLayer
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.level.dimension.LevelStem
import net.minecraft.world.level.storage.DerivedLevelData
import net.minecraft.world.level.storage.LevelStorageSource
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import java.util.UUID

/** The hard raids, with Raid Dens installed: the crystal swap, the loot, then one whole raid of each boss with several players. */
object HardRaidGameTests {

    private fun skip(helper: GameTestHelper): Boolean {
        if (Platform.get().isModLoaded("cobblemonraiddens")) return false
        helper.succeed()
        return true
    }

    /** The crystal, read through reflection: its class extends GeckoLib types, which the tests are not compiled with. */
    private class Crystal(val entity: BlockEntity) {
        val raidBoss get() = get("getRaidBoss") as RaidBoss?
        val raidBossLocation get() = get("getRaidBossLocation") as ResourceLocation?
        val uuid get() = get("getUuid") as UUID
        val blockPos: BlockPos get() = entity.blockPos

        private fun get(name: String): Any? = entity.javaClass.getMethod(name).invoke(entity)

        fun setRaid(raid: ResourceLocation, time: Long) {
            entity.javaClass.getMethod("setRaidBoss", ResourceLocation::class.java, Long::class.javaPrimitiveType).invoke(entity, raid, time)
        }

        /** A click with a key: the first player starts the raid, the others ask its host to let them in. */
        fun click(player: ServerPlayer): Boolean {
            val block = entity.blockState.block
            val click = block.javaClass.declaredMethods.first { it.name == "startOrJoinRaid" }
            click.isAccessible = true
            return click.invoke(block, player, entity.blockState, entity, null) == true
        }
    }

    private fun crystal(helper: GameTestHelper, at: BlockPos, raid: HardRaid): Crystal {
        val pos = helper.absolutePos(at)
        val block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("cobblemonraiddens", "raid_crystal_block"))
        helper.level.setBlockAndUpdate(pos, block.defaultBlockState())
        return Crystal(helper.level.getBlockEntity(pos)!!).also { it.setRaid(raid.normalId, helper.level.gameTime) }
    }

    /** A crystal that stands in the world already changes its raid with the setting, and back; what it saves stays the same. */
    fun hardRaidFollowsSetting(helper: GameTestHelper) {
        if (skip(helper)) return
        val registry = CustomRaidRegistries.RAID_REGISTRY
        val requests = HardRaid.entries.associateWith { listOf(registry.requestRaidBoss(it.normalId), registry.requestRaidBoss(it.hardId)) }
        helper.succeedWhen {
            helper.assertTrue(requests.values.flatten().all { it.isDone }, "the raids are still loading")
            for ((raid, both) in requests) {
                helper.assertTrue(both.all { it.join().isPresent }, "Raid Dens has no ${raid.hardId}")
                val crystal = crystal(helper, BlockPos(1, 1, 1), raid)
                try {
                    // The other settings do not matter
                    HardRaid.entries.filter { it != raid }.forEach { it.setting.set(true) }
                    for (enabled in listOf(false, true, false)) {
                        raid.setting.set(enabled)
                        val expected = if (enabled) raid.hardId else raid.normalId
                        helper.assertTrue(crystal.raidBoss?.id == expected, "$raid, setting $enabled: the crystal leads to ${crystal.raidBoss?.id}")
                        helper.assertTrue(crystal.raidBossLocation == raid.normalId, "the crystal now stores ${crystal.raidBossLocation}")
                    }
                    helper.assertTrue(!BossUtils.isBossRaidEnabled(raid.hardId), "$raid: a switched off hard raid may appear in regular raids")
                } finally {
                    HardRaid.entries.forEach { it.setting.set(false) }
                    helper.level.setBlockAndUpdate(crystal.blockPos, Blocks.AIR.defaultBlockState())
                }
            }
        }
    }

    /** What the loot of a hard raid must hold every time, and what drops now and then: in how many of 200 raids. */
    fun hardRaidLoot(helper: GameTestHelper) {
        val always = mapOf(
            HardRaid.WARDEN to mapOf(Items.ECHO_SHARD to 6..10, Items.SCULK_CATALYST to 2..4),
            HardRaid.WITHER to mapOf(Items.NETHER_STAR to 2..2, Items.WITHER_SKELETON_SKULL to 2..4),
            HardRaid.DRAGON to mapOf(Items.DRAGON_BREATH to 6..10, Items.DRAGON_HEAD to 1..1, Items.DRAGON_EGG to 1..1),
            HardRaid.GUARDIAN to mapOf(Items.HEART_OF_THE_SEA to 1..2, Items.WET_SPONGE to 3..6)
        )
        val sometimes = mapOf(
            HardRaid.WARDEN to mapOf(Items.ENCHANTED_BOOK to 30..115, Items.DISC_FRAGMENT_5 to 40..125),
            HardRaid.WITHER to mapOf(Items.ENCHANTED_BOOK to 30..115, Items.NETHERITE_SCRAP to 40..125),
            HardRaid.DRAGON to mapOf(Items.SHULKER_SHELL to 60..140, Items.ELYTRA to 8..60),
            HardRaid.GUARDIAN to mapOf(Items.NAUTILUS_SHELL to 60..140, Items.TRIDENT to 12..75)
        )
        val books = mapOf(HardRaid.WARDEN to Enchantments.SWIFT_SNEAK, HardRaid.WITHER to Enchantments.SOUL_SPEED)
        val params = LootParams.Builder(helper.level).withParameter(LootContextParams.ORIGIN, helper.absoluteVec(net.minecraft.world.phys.Vec3.ZERO))
            .create(LootContextParamSets.CHEST)
        for (raid in HardRaid.entries) {
            val key = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "raid/${raid.boss}_hard_loot"))
            val table = helper.level.server.reloadableRegistries().getLootTable(key)
            val rolls = List(200) { table.getRandomItems(params) }
            for (loot in rolls) for ((item, range) in always.getValue(raid)) {
                val count = loot.filter { it.`is`(item) }.sumOf { it.count }
                helper.assertTrue(count in range, "$raid: $count $item")
            }
            for ((item, range) in sometimes.getValue(raid)) {
                val count = rolls.count { loot -> loot.any { it.`is`(item) } }
                helper.assertTrue(count in range, "$raid: $item in $count raids of 200")
            }
            val stored = rolls.flatten().filter { it.`is`(Items.ENCHANTED_BOOK) }.map { EnchantmentHelper.getEnchantmentsForCrafting(it) }
            helper.assertTrue(stored.all { it.size() == 1 && it.keySet().first().`is`(books.getValue(raid)) }, "$raid: a wrong book")
        }
        helper.succeed()
    }

    /**
     * The game test server makes only the vanilla dimensions, so the raid dimension of Raid Dens is added by hand. The
     * private fields are found by type: their names differ between the loaders.
     */
    private fun addRaidDimension(server: MinecraftServer) {
        val id = ResourceLocation.fromNamespaceAndPath("cobblemonraiddens", "raid_dimension")
        val key = ResourceKey.create(Registries.DIMENSION, id)
        if (server.getLevel(key) != null) return
        fun field(match: (Any?) -> Boolean): Any = generateSequence<Class<*>>(server.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
            .map { it.isAccessible = true; it.get(server) }.first(match)!!
        @Suppress("UNCHECKED_CAST")
        val levels = field { it is Map<*, *> && it.containsKey(Level.OVERWORLD) } as MutableMap<ResourceKey<Level>, ServerLevel>
        val storage = field { it is LevelStorageSource.LevelStorageAccess } as LevelStorageSource.LevelStorageAccess
        val stem = server.resourceManager.openAsReader(ResourceLocation.fromNamespaceAndPath(id.namespace, "dimension/raid_dimension.json")).use {
            LevelStem.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseReader(it)).getOrThrow()
        }
        val quiet = object : ChunkProgressListener {
            override fun updateSpawnPos(center: ChunkPos) = Unit
            override fun onStatusChange(pos: ChunkPos, status: ChunkStatus?) = Unit
            override fun start() = Unit
            override fun stop() = Unit
        }
        val data = DerivedLevelData(server.worldData, server.worldData.overworldData())
        levels[key] = ServerLevel(server, Util.backgroundExecutor(), storage, data, key, stem, quiet, false, 0L, emptyList(), false, null)
        // NeoForge keeps a list of the levels to tick
        server.javaClass.methods.firstOrNull { it.name == "markWorldsDirty" }?.invoke(server)
    }

    /** What one threat teaches: the answer the player gives, and what must come of it. [strike] is the second turn of a threat of two. */
    private enum class Lesson(val answer: String, val strike: Boolean = false, val key: String? = null) {
        /** The blow is stopped by Protect. */
        PROTECT("protect"), PROTECT_DIVE("protect", true),
        SWITCH("switch"),
        /** A physical attack breaks the Wither's focus. */
        BREAK("drillpeck", key = "cobblemon.battle.cant.focuspunch"),
        /** The dragon is out of reach and does not attack. */
        SKY("drillpeck", key = "cobblemon.battle.prepare.fly"),
        /** The spikes hurt whoever attacks, and nobody else. */
        STUNG("drillpeck", key = "cobblemon.battle.damage.spikes"), PATIENT("irondefense"),
        /** No answer: it hurts. */
        HURT("irondefense"), HURT_DIVE("irondefense", true)
    }

    /** Pokemon that live through the boss's usual moves, the lessons in order, the message the second phase brings, a block of the arena. */
    private class Script(val pokemon: String, val lessons: List<Lesson>, val curse: String?, val landmark: Block)

    private val SCRIPTS = mapOf(
        HardRaid.WARDEN to Script("skarmory", listOf(Lesson.PROTECT, Lesson.SWITCH, Lesson.HURT), null, Blocks.REINFORCED_DEEPSLATE),
        HardRaid.WITHER to Script("skuntank ability=keeneye", listOf(Lesson.PROTECT, Lesson.BREAK, Lesson.HURT), "cobblemon.battle.damage.curse", Blocks.CHISELED_NETHER_BRICKS),
        HardRaid.DRAGON to Script("heatran", listOf(Lesson.SKY, Lesson.PROTECT_DIVE, Lesson.HURT_DIVE), null, Blocks.PURPUR_PILLAR),
        HardRaid.GUARDIAN to Script("empoleon", listOf(Lesson.STUNG, Lesson.PATIENT), "cobblemon.battle.weather.raindance.run", Blocks.DARK_PRISMARINE)
    )

    /** One player of the raid: the battle is their own, the health of the boss is not. */
    private class Member(val player: ServerPlayer) {
        lateinit var battle: PokemonBattle
        var turn = 0
        var ready = 0
        var health = 0f
        var lesson: Lesson? = null
        var learned = 0
        var seen = 0
        var darkTurns = 0
        val name: String get() = player.gameProfile.name
        /** What this player has read in the chat of the battle. */
        val keys: List<String> get() = battle.chatLog.mapNotNull { (it.contents as? TranslatableContents)?.key }
    }

    private class Run {
        lateinit var crystal: Crystal
        val members = ArrayList<Member>()
        var step = "start"
        var alone = 0f
        var ended = 0
        var lights = emptyList<BlockPos>()
        var lamps = emptyList<BlockPos>()
        var arena = 0
    }

    private fun say(text: String) = CobblemonVanillaBosses.LOGGER.info("[HardRaidTest] {}", text)

    /** Like succeedWhen, but only waiting is repeated: a real failure ends the test at once, before it hides in thousands of ticks. */
    private fun succeed(helper: GameTestHelper, check: () -> Unit) = helper.succeedWhen {
        try {
            check()
        } catch (e: Exception) {
            if (e !is GameTestAssertException || WAITING.none { e.message.orEmpty().startsWith(it) }) {
                CobblemonVanillaBosses.LOGGER.error("[HardRaidTest] failed", e)
                val info = GameTestHelper::class.java.declaredFields.first { it.type == GameTestInfo::class.java }.also { it.isAccessible = true }.get(helper) as GameTestInfo
                info.fail(e)
            }
            throw e as? GameTestAssertException ?: GameTestAssertException(e.toString())
        }
    }

    private val WAITING = listOf("waiting", "watching", "arena:", "entrance:", "battle:", "victory:")

    /**
     * One whole raid of [raid] by [count] players: they come in through the crystal, each has a battle and learns the threat
     * on their own, the phases and the health of the boss are shared, and in the end all of them win and see the finale.
     */
    fun hardRaidPlays(helper: GameTestHelper, raid: HardRaid, count: Int) {
        if (skip(helper)) return
        val run = Run()
        val script = SCRIPTS.getValue(raid)
        raid.setting.set(true)
        val request = CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(raid.hardId)
        succeed(helper) {
            helper.assertTrue(request.isDone, "waiting for the raid to load")
            if (run.step == "start") {
                addRaidDimension(helper.level.server)
                // The test server loads no chunks around a player; the Pokemon beside them would not tick
                helper.level.server.playerList.setViewDistance(8)
                helper.level.server.playerList.setSimulationDistance(8)
                run.crystal = crystal(helper, BlockPos(1, 1, 1), raid)
                repeat(count) { i ->
                    val player = BossGameTests.testPlayer(helper, "raider-$i")
                    val party = player.party()
                    party.toList().forEach { party.remove(it) }
                    repeat(3) { party.add(PokemonProperties.parse("${script.pokemon} level=100 moves=protect,recover,irondefense,drillpeck").create()) }
                    run.members.add(Member(player))
                }
                helper.assertTrue(run.crystal.click(run.members[0].player), "the raid does not start")
                run.step = "arena"
            }
            val host = run.members[0].player
            val session = RaidHelper.ACTIVE_RAIDS[run.crystal.uuid]
            val level = host.serverLevel()
            when (run.step) {
                "arena" -> {
                    run.arena++
                    helper.assertTrue(session?.active != null && RaidUtils.isRaidDimension(level), "waiting for the arena")
                    run.alone = session!!.active!!.maxHealth
                    for (guest in run.members.drop(1)) {
                        helper.assertTrue(run.crystal.click(guest.player), "${guest.name} cannot ask to join")
                        RequestResponsePacket(true, guest.name).handle(host)
                    }
                    helper.assertTrue(session.activePlayers().size == count, "${session.activePlayers().size} players of $count joined")
                    if (count == 4) {
                        val late = BossGameTests.testPlayer(helper, "raider-late")
                        helper.assertTrue(!run.crystal.click(late), "a fifth player asked to join a raid for four")
                        BossGameTests.disconnect(late)
                    }
                    say("$raid: $count players, the arena took ${run.arena} ticks")
                    run.step = "entrance"
                }
                "entrance" -> {
                    val instance = session!!.active!!
                    val boss = instance.bossEntity
                    if (boss.tickCount < 90) helper.fail("waiting for the boss to come out")
                    val sides = listOf(-4, 4).map { host.blockPosition().offset(it, 0, 0) }
                    if (!sides.all(level::isPositionEntityTicking)) helper.fail("waiting for the chunks: $sides")
                    arena(helper, raid, script, run, level, boss)
                    helper.assertTrue(session.boss().id == raid.hardId, "the raid is ${session.boss().id}")
                    helper.assertTrue(if (count > 1) instance.maxHealth > run.alone * 1.05f else instance.maxHealth == run.alone, "health ${run.alone} alone, ${instance.maxHealth} for $count")
                    // They all arrive on one spot and would block each other's view of the boss
                    val spot = host.position()
                    run.members.forEachIndexed { i, member ->
                        member.player.moveTo(spot.x + (i + 1) / 2 * (if (i % 2 == 0) 1.5 else -1.5), spot.y, spot.z)
                        member.player.lookAt(EntityAnchorArgument.Anchor.EYES, boss.boundingBox.center)
                    }
                    for (member in run.members) {
                        helper.assertTrue(member.player.serverLevel() === level, "${member.name} is in ${member.player.level().dimension().location()}")
                        helper.assertTrue(level.noCollision(member.player), "${member.name} stands in a wall")
                        helper.assertTrue(member.player.position().distanceTo(boss.position()) in 8.0..20.0, "the boss is ${member.player.position().distanceTo(boss.position())} blocks away")
                        RaidChallengePacket(boss.id, member.player.party().first().uuid).handle(member.player)
                        val battle = BattleRegistry.getBattleByParticipatingPlayer(member.player)
                        helper.assertTrue(battle != null, "no battle for ${member.name}: sees ${member.player.canInteractWith(boss, 50f)}, boss free ${boss.canBattle(member.player)}, busy ${boss.isBusy}, " +
                            "near ${level.getEntities(member.player, member.player.boundingBox.inflate(24.0)).map { "${it.name.string} ${it.position()}" }}")
                        member.battle = battle!!
                        helper.assertTrue(battle.getActor(member.player)!!.pokemonList.size == 3, "${battle.getActor(member.player)!!.pokemonList.size} Pokemon in the raid")
                    }
                    helper.assertTrue(run.members.map { it.battle.battleId }.toSet().size == count, "the players share a battle")
                    helper.assertTrue(instance.battles.size == count, "${instance.battles.size} battles in the raid")
                    say("$raid: battle, health ${instance.maxHealth}, level ${boss.pokemon.level}")
                    run.step = "battle"
                }
                "battle" -> {
                    val fight = HardRaids.fight(run.crystal.uuid)
                    helper.assertTrue(fight != null && session?.active != null, "the raid is gone, turns ${run.members.map { it.battle.turn }}")
                    lead(helper, raid, script, run, fight!!, level)
                    if (run.step == "battle") run.members.forEach { fight(helper, script, it, fight) }
                }
                "victory" -> {
                    run.ended++
                    val players = run.members.map { it.player }
                    fun doubles() = level.getEntitiesOfClass(Mob::class.java, host.boundingBox.inflate(60.0)).filter(RaidFinale::isDouble)
                    if (run.ended == 10) {
                        val double = doubles().singleOrNull()
                        helper.assertTrue(double != null && BossKind.of(double).toString() == raid.name, "${doubles()} in the finale")
                        helper.assertTrue(BossUtils.resolveBossEntity(double) == null, "the double can be challenged")
                    }
                    if (run.ended == 80) helper.assertTrue(RaidFinale.isRunning(), "the finale was cut short")
                    if (run.ended < BossFinale.GUARDIAN_END + 10) helper.fail("watching the finale")
                    helper.assertTrue(!RaidFinale.isRunning(), "the finale never ends")
                    helper.assertTrue(doubles().isEmpty(), "the double stayed")
                    helper.assertTrue(RaidHelper.getRaidState(run.crystal.uuid) == RaidState.SUCCESS || session == null, "the raid is not won")
                    for (player in players) {
                        helper.assertTrue(RaidHelper.REWARD_QUEUE.containsKey(player.uuid), "no reward for ${player.gameProfile.name}")
                        helper.assertTrue(BattleRegistry.getBattleByParticipatingPlayer(player) == null, "${player.gameProfile.name} is still in a battle")
                    }
                    say("$raid: won by $count")
                    raid.setting.set(false)
                    players.forEach { RaidUtils.leaveRaid(it); BossGameTests.disconnect(it) }
                    helper.level.setBlockAndUpdate(run.crystal.blockPos, Blocks.AIR.defaultBlockState())
                    return@succeed
                }
            }
            helper.fail("${run.step}: " + run.members.joinToString { m ->
                if (run.step != "battle") m.name else m.battle.getActor(m.player)!!.let { "${m.name} turn ${m.battle.turn} learned ${m.learned} choose ${it.mustChoose} request ${it.request != null} dispatches ${m.battle.dispatches.size} ended ${m.battle.ended} health ${it.pokemonList.map { p -> p.health }}" }
            })
        }
    }

    private fun lit(run: Run, level: ServerLevel) = run.lights.count { level.getBlockState(it).getOptionalValue(BlockStateProperties.LIT).orElse(false) }

    private fun arena(helper: GameTestHelper, raid: HardRaid, script: Script, run: Run, level: ServerLevel, boss: PokemonEntity) {
        helper.assertTrue(!boss.isInvisible, "the boss stayed invisible")
        // A boss above Cobblemon's level cap cannot be written: an autosave during the raid crashed the server
        helper.assertTrue(boss.pokemon.level <= 100 || !boss.shouldBeSaved(), "a level ${boss.pokemon.level} boss would be saved")
        level.save(null, true, false)
        val around = BlockPos.betweenClosedStream(boss.blockPosition().offset(-32, -4, -26), boss.blockPosition().offset(32, 26, 48)).map { it.immutable() }.toList()
        helper.assertTrue(around.count { level.getBlockState(it).`is`(script.landmark) } > 20, "this is not the arena of $raid")
        run.lights = around.filter { level.getBlockState(it).let { s -> s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT) } }
        run.lamps = around.filter { level.getBlockState(it).`is`(raid.lamp) }
        helper.assertTrue(run.lights.size + run.lamps.size > 12, "${run.lights.size} lights and ${run.lamps.size} lamps in the arena")
        // Raid Dens switches the light of blocks off in its regions
        val glow = (run.lights + run.lamps).maxOf { level.getBrightness(LightLayer.BLOCK, it) }
        helper.assertTrue(glow >= 9, "the lights of the arena give no light: $glow")
        helper.assertTrue(level.noCollision(boss), "the boss stands in a wall")
        // Nobody may walk out of the arena and fall
        val seen = HashSet<BlockPos>()
        val queue = ArrayDeque(listOf(run.members[0].player.blockPosition()))
        while (queue.isNotEmpty()) {
            val pos = queue.removeFirst()
            if (!seen.add(pos)) continue
            helper.assertTrue(pos.distManhattan(boss.blockPosition()) < 110, "the arena is open at $pos")
            for (way in Direction.entries) pos.relative(way).let { if (it !in seen && level.getBlockState(it).getCollisionShape(level, it).isEmpty) queue.add(it) }
        }
        say("$raid: ${run.lights.size} lights, ${run.lamps.size} lamps, glow $glow, ${seen.size} free blocks")
    }

    /** Moves the raid on when every player is done with the phase. */
    private fun lead(helper: GameTestHelper, raid: HardRaid, script: Script, run: Run, fight: HardRaids.Fight, level: ServerLevel) {
        val instance = fight.instance
        val host = run.members[0]
        val part = instance.currentHealth / instance.maxHealth
        fun told(key: String) = run.members.forEach { helper.assertTrue("cobblemon_vanilla_bosses.hard_raid.${raid.boss}.$key" in it.keys, "${it.name} was not told about \"$key\"") }
        when (fight.phase) {
            HardRaids.Phase.HUNT -> if (run.members.all { it.learned == script.lessons.size } && part > 0.6f) {
                say("$raid: all lessons learned, turns ${run.members.map { it.battle.turn }}")
                instance.syncHealth(host.player, host.battle, instance.maxHealth * (part - 0.55f))
            }
            HardRaids.Phase.DARK -> if (run.members.all { it.darkTurns >= 2 } && part > 0.25f) {
                told("threat")
                told("dark")
                val lamps = run.lamps.count { level.getBlockState(it).`is`(raid.lamp) }
                helper.assertTrue(lit(run, level) == 0 && lamps == 0, "${lit(run, level)} lights and $lamps lamps still burn in the dark phase")
                script.curse?.let { key -> run.members.forEach { helper.assertTrue(key in it.keys, "${it.name}: the second phase brought no $key") } }
                instance.syncHealth(host.player, host.battle, instance.maxHealth * (part - 0.2f))
            }
            // The server of the tests runs far faster than real time, so the timer of the last phase is over before the next turn
            HardRaids.Phase.RAGE -> {
                told("rage")
                helper.assertTrue(run.lights.any { level.getBlockState(it).`is`(Blocks.CAMPFIRE) }, "no red fires in the rage phase")
                say("$raid: rage, turns ${run.members.map { it.battle.turn }}, ${lit(run, level)} fires")
                // The last blow comes from a guest
                run.members.last().let { instance.syncHealth(it.player, it.battle, instance.maxHealth) }
                run.step = "victory"
            }
        }
    }

    private fun fight(helper: GameTestHelper, script: Script, member: Member, fight: HardRaids.Fight) {
        val battle = member.battle
        helper.assertTrue(!battle.ended, "the battle of ${member.name} ended on turn ${battle.turn}")
        val actor = battle.getActor(member.player)!!
        if (!actor.mustChoose || actor.request == null || battle.turn == 0 || battle.dispatches.isNotEmpty()) return
        if (actor.request!!.forceSwitch.any { it }) {
            val next = actor.pokemonList.firstOrNull { it.health > 0 && it !== actor.activePokemon.first().battlePokemon }
            helper.assertTrue(next != null, "all Pokemon of ${member.name} fainted on turn ${battle.turn}")
            say("${member.name}: fainted on turn ${battle.turn}, ${member.lesson}")
            check(helper, member, 0f)
            actor.setActionResponses(listOf(SwitchActionResponse(next!!.uuid)))
            return
        }
        val active = actor.activePokemon.first().battlePokemon ?: return
        if (battle.turn == member.turn) return
        // The turn was announced this tick; the raid notices it at the end of the tick
        if (member.ready != battle.turn) {
            check(helper, member, active.health.toFloat())
            member.ready = battle.turn
            return
        }
        member.turn = battle.turn
        if (fight.phase == HardRaids.Phase.DARK) member.darkTurns++
        val charging = fight.isCharging(battle)
        val striking = fight.isStriking(battle)
        if (battle.turn <= HardRaids.FIRST_THREAT) helper.assertTrue(charging == (battle.turn == HardRaids.FIRST_THREAT), "turn ${battle.turn}: threat $charging")
        val lesson = script.lessons.getOrNull(member.learned)?.takeIf { charging && it.strike == striking && fight.phase == HardRaids.Phase.HUNT }
        say("${member.name}: turn ${battle.turn} ${fight.phase} ${fight.instance.currentHealth / fight.instance.maxHealth} mine ${active.health} charging $charging striking $striking $lesson")
        member.health = active.health.toFloat()
        member.lesson = lesson
        member.seen = lesson?.key?.let { key -> member.keys.count { it == key } } ?: member.keys.count { it == Lesson.STUNG.key }
        // Recover has few uses, and a long raid may spend them all
        val canRecover = actor.request!!.active!!.first().moves.any { it.id == "recover" && it.canBeUsed() }
        val answer = lesson?.answer ?: if (active.health < active.maxHealth * 0.7f && canRecover) "recover" else "irondefense"
        if (answer == "switch") {
            val next = actor.pokemonList.first { it !== active && it.health > 0 }
            member.health = next.health.toFloat()
            actor.setActionResponses(listOf(SwitchActionResponse(next.uuid)))
        } else actor.setActionResponses(listOf(MoveActionResponse(answer, if (answer == "drillpeck") battle.side2.activePokemon.first().getPNX() else null)))
    }

    /** What came of the last answer. */
    private fun check(helper: GameTestHelper, member: Member, health: Float) {
        val lesson = member.lesson ?: return
        member.lesson = null
        member.learned++
        val change = "${member.name}, $lesson: health ${member.health} -> $health"
        say(change)
        val said = member.keys.count { it == (lesson.key ?: Lesson.STUNG.key) } - member.seen
        when (lesson) {
            Lesson.PROTECT, Lesson.PROTECT_DIVE, Lesson.SWITCH, Lesson.BREAK, Lesson.SKY -> helper.assertTrue(health >= member.health, change)
            Lesson.HURT, Lesson.HURT_DIVE, Lesson.STUNG -> helper.assertTrue(health < member.health, change)
            Lesson.PATIENT -> helper.assertTrue(said == 0, "the spikes hurt ${member.name}, who did not attack")
        }
        if (lesson.key != null) helper.assertTrue(said == 1, "$change: ${lesson.key} was said $said times")
    }
}
