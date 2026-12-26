package com.zomotsu.bossesmod.test

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.google.gson.JsonParser
import com.necro.raid.dens.common.data.raid.RaidBoss
import com.necro.raid.dens.common.data.raid.RaidSyncContext
import com.necro.raid.dens.common.events.RaidEndEvent
import com.necro.raid.dens.common.events.RaidEvents
import com.necro.raid.dens.common.events.RewardPokemonEvent
import com.necro.raid.dens.common.registry.CustomRaidRegistries
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.mixin.EndDragonFightAccessor
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.Level
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.biome.Biomes
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.GenerationStep
import java.util.Optional
import java.util.concurrent.CompletableFuture

/**
 * Game tests of the Cobblemon Raid Dens integration, shared by the loaders. They need Raid Dens installed: without
 * it they pass at once, except [raidDensInstalled] when the run asks for Raid Dens (-Dbossesmod.test.raiddens=true),
 * so a run that should have Raid Dens cannot pass by skipping everything.
 */
object RaidDensGameTests {

    private val RAID_IDS = listOf("raid_wither", "raid_warden", "raid_ender_dragon", "raid_elder_guardian")
        .map { ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, it) }
    private val RAID_WITHER = RAID_IDS[0]
    private val RAID_ENDER_DRAGON = RAID_IDS[2]

    private fun raidDensLoaded(): Boolean = Platform.get().isModLoaded("cobblemonraiddens")

    /** Passes the test and returns true when Raid Dens is not installed. */
    private fun skipWithoutRaidDens(helper: GameTestHelper): Boolean {
        if (raidDensLoaded()) return false
        helper.succeed()
        return true
    }

    fun raidDensInstalled(helper: GameTestHelper) {
        if (System.getProperty("bossesmod.test.raiddens") == "true") {
            helper.assertTrue(raidDensLoaded(), "this run should have Cobblemon Raid Dens")
        }
        helper.succeed()
    }

    /** The raid crystals are added to their biomes (NeoForge: biome modifiers; Fabric: BiomeModifications). */
    fun raidCrystalsInBiomes(helper: GameTestHelper) {
        val biomes = helper.level.registryAccess().registryOrThrow(Registries.BIOME)
        fun assertFeature(biome: ResourceKey<Biome>, step: GenerationStep.Decoration, feature: String) {
            val features = biomes.getHolderOrThrow(biome).value().generationSettings.features()
            val inStep = features.getOrNull(step.ordinal)?.map { it.unwrapKey().orElse(null)?.location()?.path }
            helper.assertTrue(inStep != null && feature in inStep, "$feature is not in ${biome.location()} ($step)")
        }
        assertFeature(Biomes.PLAINS, GenerationStep.Decoration.VEGETAL_DECORATION, "wither_raid_crystal")
        assertFeature(Biomes.DEEP_DARK, GenerationStep.Decoration.UNDERGROUND_DECORATION, "warden_raid_crystal")
        assertFeature(Biomes.DEEP_OCEAN, GenerationStep.Decoration.VEGETAL_DECORATION, "elder_guardian_raid_crystal")
        assertFeature(Biomes.THE_END, GenerationStep.Decoration.VEGETAL_DECORATION, "ender_dragon_raid_crystal")
        assertFalse(helper, biomes.getHolderOrThrow(Biomes.DESERT).value().generationSettings.features()
            .flatten().any { it.unwrapKey().orElse(null)?.location()?.namespace == CobblemonVanillaBosses.MODID },
            "a raid crystal was added to the desert")
        helper.succeed()
    }

    /** Raid Dens knows the four boss raids of the mod (data/cobblemon_vanilla_bosses/raid/boss). */
    fun raidBossesRegistered(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        val requests = RAID_IDS.associateWith { CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(it) }
        helper.succeedWhen {
            for ((id, request) in requests) {
                helper.assertTrue(request.isDone, "$id is still loading")
                val boss = request.join().orElse(null)
                helper.assertTrue(boss != null, "Raid Dens has no raid $id")
                helper.assertTrue(boss!!.id == id, "$id loaded as ${boss.id}")
            }
        }
    }

    /**
     * hpMultiplier scales the raid bosses too, so health_multi in the raid JSON must match it: total health of a raid
     * for one player stays about what it was in 1.7.2 (the Dragon, now the strongest, has more).
     */
    fun raidHealthIsBalanced(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        val expected = mapOf("raid_elder_guardian" to 2800..3150, "raid_wither" to 2950..3350, "raid_warden" to 9900..10900, "raid_ender_dragon" to 4050..4550)
        val requests = RAID_IDS.associateWith { CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(it) }
        helper.succeedWhen {
            // Whatever the difficulty: it is only for battles in the world.
            try {
                for (difficulty in com.zomotsu.bossesmod.config.BossDifficulty.entries) {
                    BossesConfig.DIFFICULTY.set(difficulty)
                    for ((id, request) in requests) {
                        helper.assertTrue(request.isDone, "$id is still loading")
                        val raid = request.join().orElseThrow()
                        val entity = raid.getBossEntity(helper.level, RaidSyncContext(emptySet(), emptyList()))!!
                        val health = entity.pokemon.maxHealth * raid.healthMulti
                        val level = entity.pokemon.level
                        entity.discard()
                        helper.assertTrue(health in expected.getValue(id.path), "$id: level $level, health $health, expected ${expected[id.path]}")
                    }
                }
            } finally {
                BossesConfig.DIFFICULTY.set(com.zomotsu.bossesmod.config.BossDifficulty.NORMAL)
            }
        }
    }

    /**
     * RaidBossMixin: the boss Raid Dens creates gets the raid level of the mod's battle config. The test edits the
     * config file (the mod reloads it on the fly) to a level unlike the raid JSON's, then restores it.
     */
    fun raidLevelFollowsConfig(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        val request = CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(RAID_WITHER)
        helper.succeedWhen {
            helper.assertTrue(request.isDone, "raid_wither is still loading")
            val raid = request.join().orElseThrow()
            val file = BossBattleConfig.CONFIG_FILE
            val original = file.readText()
            try {
                val json = JsonParser.parseString(original).asJsonObject
                json.getAsJsonObject("wither").addProperty("raidLevel", 90)
                file.writeText(json.toString())
                file.setLastModified(System.currentTimeMillis() + 5_000)

                val entity = raid.getBossEntity(helper.level, RaidSyncContext(emptySet(), emptyList()))
                helper.assertTrue(entity != null, "Raid Dens created no boss entity")
                val pokemon = entity!!.pokemon
                helper.assertTrue(pokemon.species.resourceIdentifier == BossUtils.WITHER_SPECIES_ID,
                    "raid boss is ${pokemon.species.resourceIdentifier}")
                helper.assertTrue(pokemon.level == 90, "raid boss level ${pokemon.level}, config says 90")
                entity.discard()
            } finally {
                file.writeText(original)
                file.setLastModified(System.currentTimeMillis() + 10_000)
                BossBattleConfig.ensureLoaded()
            }
        }
    }

    /** No raid hands out one of the bosses as a reward Pokemon; other rewards are left alone. */
    fun bossIsNeverRewarded(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        helper.runAtTickTime(1) {
            val player = BossGameTests.testPlayer(helper)
            val boss = PokemonSpecies.getByIdentifier(BossUtils.WITHER_SPECIES_ID)!!.create(50)
            val bossReward = RewardPokemonEvent(player, boss)
            RaidEvents.REWARD_POKEMON.postWithResult(bossReward)
            helper.assertTrue(bossReward.isCanceled, "the Wither was given as a raid reward")

            val pikachu = PokemonSpecies.getByName("pikachu")!!.create(50)
            val normalReward = RewardPokemonEvent(player, pikachu)
            RaidEvents.REWARD_POKEMON.postWithResult(normalReward)
            assertFalse(helper, normalReward.isCanceled, "a normal raid reward was cancelled")
            BossGameTests.disconnect(player)
            helper.succeed()
        }
    }

    /** The world generation feature puts down an active Raid Dens crystal bound to the boss raid. */
    fun featurePlacesRaidCrystal(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        helper.runAtTickTime(1) {
            val level = helper.level
            val key = ResourceKey.create(
                Registries.CONFIGURED_FEATURE,
                ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "wither_raid_crystal")
            )
            val feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(key)
            val origin = helper.absolutePos(BlockPos(1, 1, 1))
            helper.assertTrue(
                feature.value().place(level, level.chunkSource.generator, level.random, origin),
                "the feature placed nothing"
            )
            val crystal = BlockPos.betweenClosedStream(
                BlockPos(origin.x, level.minBuildHeight, origin.z), BlockPos(origin.x, level.maxBuildHeight - 1, origin.z)
            )
                .map { it.immutable() }
                .filter { level.getBlockEntity(it)?.javaClass?.simpleName == "RaidCrystalBlockEntity" }
                .findFirst().orElse(null)
            helper.assertTrue(crystal != null, "no raid crystal in the column of $origin; blocks: " +
                (level.minBuildHeight until level.maxBuildHeight).map { BlockPos(origin.x, it, origin.z) }
                    .filter { !level.getBlockState(it).isAir }.map { "${it.y}=${level.getBlockState(it).block} ${level.getBlockEntity(it)?.javaClass?.name}" })
            // Read through reflection, as RaidDensCrystalPlacer writes it: the block entity class extends GeckoLib types.
            val entity = level.getBlockEntity(crystal!!)!!
            val raid = entity.javaClass.getMethod("getRaidBossLocation").invoke(entity)
            helper.assertTrue(raid == RAID_WITHER, "crystal raid is $raid")
            level.setBlockAndUpdate(crystal, Blocks.AIR.defaultBlockState())
            helper.succeed()
        }
    }

    /** Winning the Ender Dragon raid opens the End exit portal (EndDragonFightAccessor). */
    fun dragonRaidOpensEndPortal(helper: GameTestHelper) {
        if (skipWithoutRaidDens(helper)) return
        val server = helper.level.server
        val end = server.getLevel(Level.END)
        helper.assertTrue(end != null, "no End")
        val fight = end!!.dragonFight
        helper.assertTrue(fight != null, "the End has no dragon fight")
        val request: CompletableFuture<Optional<RaidBoss>> =
            CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(RAID_ENDER_DRAGON)
        var sent = false
        helper.succeedWhen {
            helper.assertTrue(request.isDone, "raid_ender_dragon is still loading")
            if (!sent) {
                sent = true
                val player = BossGameTests.testPlayer(helper)
                RaidEvents.RAID_END.emit(RaidEndEvent(listOf(player), request.join().orElseThrow(), true))
                BossGameTests.disconnect(player)
            }
            helper.assertTrue(fight!!.hasPreviouslyKilledDragon(), "the dragon fight is not marked as won")
            val portal = (fight as EndDragonFightAccessor).`bossesmod$getPortalLocation`()
            helper.assertTrue(portal != null, "no exit portal location")
            val lit = BlockPos.betweenClosedStream(portal!!.offset(-4, -4, -4), portal.offset(4, 4, 4))
                .anyMatch { end.getBlockState(it).`is`(Blocks.END_PORTAL) }
            helper.assertTrue(lit, "the exit portal at $portal is not lit")
        }
    }

    private fun assertFalse(helper: GameTestHelper, condition: Boolean, message: String) =
        helper.assertTrue(!condition, message)
}
