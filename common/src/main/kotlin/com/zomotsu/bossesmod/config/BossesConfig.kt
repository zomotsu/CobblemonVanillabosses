package com.zomotsu.bossesmod.config

import net.neoforged.neoforge.common.ModConfigSpec

/**
 * Базовый TOML-конфиг мода (config/cobblemon_vanilla_bosses-common.toml).
 * Настройки типов, атак, способностей, уровней и HP-множителя боссов вынесены в
 * config/cobblemon_vanilla_bosses_battles.json (см. BossBattleConfig).
 */
object BossesConfig {

    private val BUILDER = ModConfigSpec.Builder()

    val WITHER_WORLD_BATTLE_ENABLED: ModConfigSpec.BooleanValue
    val WARDEN_WORLD_BATTLE_ENABLED: ModConfigSpec.BooleanValue
    val ENDER_DRAGON_WORLD_BATTLE_ENABLED: ModConfigSpec.BooleanValue
    val ELDER_GUARDIAN_WORLD_BATTLE_ENABLED: ModConfigSpec.BooleanValue

    val WITHER_RAID_ENABLED: ModConfigSpec.BooleanValue
    val WARDEN_RAID_ENABLED: ModConfigSpec.BooleanValue
    val ENDER_DRAGON_RAID_ENABLED: ModConfigSpec.BooleanValue
    val ELDER_GUARDIAN_RAID_ENABLED: ModConfigSpec.BooleanValue
    val ENDER_DRAGON_RAID_ACTIVATES_END_PORTAL: ModConfigSpec.BooleanValue
    val WITHER_HARD_RAID_ENABLED: ModConfigSpec.BooleanValue
    val WARDEN_HARD_RAID_ENABLED: ModConfigSpec.BooleanValue
    val ENDER_DRAGON_HARD_RAID_ENABLED: ModConfigSpec.BooleanValue
    val ELDER_GUARDIAN_HARD_RAID_ENABLED: ModConfigSpec.BooleanValue

    val DIFFICULTY: ModConfigSpec.EnumValue<BossDifficulty>
    val BOSS_ATTACK_STARTS_BATTLE: ModConfigSpec.BooleanValue
    val AUTO_START_ON_AGGRO: ModConfigSpec.BooleanValue
    val BATTLE_SCENES: ModConfigSpec.BooleanValue
    val BATTLE_ANIMATIONS: ModConfigSpec.BooleanValue
    val AGGRO_RADIUS: ModConfigSpec.DoubleValue

    val HEAL_BOSS_ON_FLEE: ModConfigSpec.BooleanValue
    val FLEE_COOLDOWN_SECONDS: ModConfigSpec.IntValue
    val ALLOW_BOSSES_ABOVE_LEVEL_CAP: ModConfigSpec.BooleanValue
    val MAX_BOSS_LEVEL: ModConfigSpec.IntValue

    val RAIDDENS_ALLOW_IN_GENERAL_POOL: ModConfigSpec.BooleanValue
    val WITHER_PLAINS_SPAWN_CHANCE: ModConfigSpec.DoubleValue
    val WARDEN_DEEP_DARK_SPAWN_CHANCE: ModConfigSpec.DoubleValue
    val ENDER_DRAGON_END_SPAWN_CHANCE: ModConfigSpec.DoubleValue
    val ELDER_GUARDIAN_OCEAN_SPAWN_CHANCE: ModConfigSpec.DoubleValue

    val SPEC: ModConfigSpec

    init {
        BUILDER.push("bosses")

        WITHER_WORLD_BATTLE_ENABLED = BUILDER
            .comment("Whether the Wither can be challenged to a Cobblemon battle in the world.")
            .translation("cobblemon_vanilla_bosses.configuration.witherWorldBattleEnabled")
            .define("witherWorldBattleEnabled", true)

        WARDEN_WORLD_BATTLE_ENABLED = BUILDER
            .comment("Whether the Warden can be challenged to a Cobblemon battle in the world.")
            .translation("cobblemon_vanilla_bosses.configuration.wardenWorldBattleEnabled")
            .define("wardenWorldBattleEnabled", true)

        ENDER_DRAGON_WORLD_BATTLE_ENABLED = BUILDER
            .comment("Whether the Ender Dragon can be challenged to a Cobblemon battle in the world.")
            .translation("cobblemon_vanilla_bosses.configuration.enderDragonWorldBattleEnabled")
            .define("enderDragonWorldBattleEnabled", true)

        ELDER_GUARDIAN_WORLD_BATTLE_ENABLED = BUILDER
            .comment("Whether the Elder Guardian can be challenged to a Cobblemon battle in the world.")
            .translation("cobblemon_vanilla_bosses.configuration.elderGuardianWorldBattleEnabled")
            .define("elderGuardianWorldBattleEnabled", true)

        BUILDER.pop()

        BUILDER.push("battle")

        DIFFICULTY = BUILDER
            .comment("How strong the bosses in the world are: health and level. Raids are not affected.")
            .translation("cobblemon_vanilla_bosses.configuration.difficulty")
            .defineEnum("difficulty", BossDifficulty.NORMAL)

        BOSS_ATTACK_STARTS_BATTLE = BUILDER
            .comment("A boss that hits a player who has Pokemon starts a Cobblemon battle instead of hurting the player.")
            .translation("cobblemon_vanilla_bosses.configuration.bossAttackStartsBattle")
            .define("bossAttackStartsBattle", true)

        AUTO_START_ON_AGGRO = BUILDER
            .comment("Automatically start a Cobblemon battle when a player enters the boss's aggro range.")
            .translation("cobblemon_vanilla_bosses.configuration.autoStartOnAggro")
            .define("autoStartOnAggro", false)

        AGGRO_RADIUS = BUILDER
            .comment("Radius for auto-aggro battle trigger.")
            .translation("cobblemon_vanilla_bosses.configuration.aggroRadius")
            .defineInRange("aggroRadius", 16.0, 4.0, 64.0)

        BATTLE_SCENES = BUILDER
            .comment("Scenery around a battle with a boss in the world: an End island, a bubble, blackstone ruins, sculk.")
            .translation("cobblemon_vanilla_bosses.configuration.battleScenes")
            .define("battleScenes", true)

        BATTLE_ANIMATIONS = BUILDER
            .comment("Bosses move in battle like Pokemon, and their moves can be seen in the world. Does not change damage.")
            .translation("cobblemon_vanilla_bosses.configuration.battleAnimations")
            .define("battleAnimations", true)

        HEAL_BOSS_ON_FLEE = BUILDER
            .comment("Whether the boss heals back to full HP if the player flees or loses the battle.")
            .translation("cobblemon_vanilla_bosses.configuration.healBossOnFlee")
            .define("healBossOnFlee", true)

        FLEE_COOLDOWN_SECONDS = BUILDER
            .comment("Cooldown (in seconds) before a player can re-engage the boss after fleeing or losing.")
            .translation("cobblemon_vanilla_bosses.configuration.fleeCooldownSeconds")
            .defineInRange("fleeCooldownSeconds", 10, 0, 300)

        ALLOW_BOSSES_ABOVE_LEVEL_CAP = BUILDER
            .comment("Allow the 4 cobblemon_vanilla_bosses species to exceed Cobblemon.config.maxPokemonLevel (and 100).")
            .translation("cobblemon_vanilla_bosses.configuration.allowBossesAboveLevelCap")
            .define("allowBossesAboveLevelCap", true)

        MAX_BOSS_LEVEL = BUILDER
            .comment("Global upper level safety cap for bosses when allowBossesAboveLevelCap is enabled (Showdown max is 9999).")
            .translation("cobblemon_vanilla_bosses.configuration.maxBossLevel")
            .defineInRange("maxBossLevel", 1000, 1, 9999)

        BUILDER.pop()

        BUILDER.push("raidDens")

        WITHER_RAID_ENABLED = BUILDER
            .comment("Whether Wither raids can spawn crystals and appear in Cobblemon Raid Dens.")
            .translation("cobblemon_vanilla_bosses.configuration.witherRaidEnabled")
            .define("witherRaidEnabled", true)

        WARDEN_RAID_ENABLED = BUILDER
            .comment("Whether Warden raids can spawn crystals and appear in Cobblemon Raid Dens.")
            .translation("cobblemon_vanilla_bosses.configuration.wardenRaidEnabled")
            .define("wardenRaidEnabled", true)

        ENDER_DRAGON_RAID_ENABLED = BUILDER
            .comment("Whether Ender Dragon raids can spawn crystals and appear in Cobblemon Raid Dens.")
            .translation("cobblemon_vanilla_bosses.configuration.enderDragonRaidEnabled")
            .define("enderDragonRaidEnabled", true)

        ELDER_GUARDIAN_RAID_ENABLED = BUILDER
            .comment("Whether Elder Guardian raids can spawn crystals and appear in Cobblemon Raid Dens.")
            .translation("cobblemon_vanilla_bosses.configuration.elderGuardianRaidEnabled")
            .define("elderGuardianRaidEnabled", true)

        ENDER_DRAGON_RAID_ACTIVATES_END_PORTAL = BUILDER
            .comment("Whether defeating the Ender Dragon in a Raid Den also activates the End exit portal if it has not been opened yet.")
            .translation("cobblemon_vanilla_bosses.configuration.enderDragonRaidActivatesEndPortal")
            .define("enderDragonRaidActivatesEndPortal", true)

        WITHER_HARD_RAID_ENABLED = BUILDER
            .comment("All Wither raid crystals, also those already in the world, lead to a harder raid: its own arena, three phases and a charged blow to interrupt.")
            .translation("cobblemon_vanilla_bosses.configuration.witherHardRaidEnabled")
            .define("witherHardRaidEnabled", false)

        WARDEN_HARD_RAID_ENABLED = BUILDER
            .comment("All Warden raid crystals, also those already in the world, lead to a harder raid: its own arena, three phases and a sonic blast to dodge.")
            .translation("cobblemon_vanilla_bosses.configuration.wardenHardRaidEnabled")
            .define("wardenHardRaidEnabled", false)

        ENDER_DRAGON_HARD_RAID_ENABLED = BUILDER
            .comment("All Ender Dragon raid crystals, also those already in the world, lead to a harder raid: its own arena, three phases and a dive to protect from.")
            .translation("cobblemon_vanilla_bosses.configuration.enderDragonHardRaidEnabled")
            .define("enderDragonHardRaidEnabled", false)

        ELDER_GUARDIAN_HARD_RAID_ENABLED = BUILDER
            .comment("All Elder Guardian raid crystals, also those already in the world, lead to a harder raid: its own arena, three phases and spikes that hurt attackers.")
            .translation("cobblemon_vanilla_bosses.configuration.elderGuardianHardRaidEnabled")
            .define("elderGuardianHardRaidEnabled", false)

        RAIDDENS_ALLOW_IN_GENERAL_POOL = BUILDER
            .comment("Allow the 4 vanilla bosses to appear rarely in the general Tier 6 / Tier 7 Raid Dens pool.")
            .translation("cobblemon_vanilla_bosses.configuration.allowInGeneralPool")
            .define("allowInGeneralPool", false)

        WITHER_PLAINS_SPAWN_CHANCE = BUILDER
            .comment("Per-cell chance (0.0 - 1.0, 16x16 chunks per cell) for a Wither Raid Crystal to spawn in Plains biomes.")
            .translation("cobblemon_vanilla_bosses.configuration.witherPlainsSpawnChance")
            .defineInRange("witherPlainsSpawnChance", 0.08, 0.0, 1.0)

        WARDEN_DEEP_DARK_SPAWN_CHANCE = BUILDER
            .comment("Per-cell chance (0.0 - 1.0, 12x12 chunks per cell) for a Warden Raid Crystal to spawn underground in Deep Dark biomes.")
            .translation("cobblemon_vanilla_bosses.configuration.wardenDeepDarkSpawnChance")
            .defineInRange("wardenDeepDarkSpawnChance", 0.12, 0.0, 1.0)

        ENDER_DRAGON_END_SPAWN_CHANCE = BUILDER
            .comment("Chance (0.0 - 1.0) for the single Ender Dragon Raid Crystal to spawn on the main End island.")
            .translation("cobblemon_vanilla_bosses.configuration.enderDragonEndIslandSpawnChance")
            .defineInRange("enderDragonEndIslandSpawnChance", 1.0, 0.0, 1.0)

        ELDER_GUARDIAN_OCEAN_SPAWN_CHANCE = BUILDER
            .comment("Per-cell chance (0.0 - 1.0, 12x12 chunks per cell) for an Elder Guardian Raid Crystal to spawn in Deep Ocean / Monument biomes.")
            .translation("cobblemon_vanilla_bosses.configuration.elderGuardianOceanSpawnChance")
            .defineInRange("elderGuardianOceanSpawnChance", 0.05, 0.0, 1.0)

        BUILDER.pop()

        SPEC = BUILDER.build()
    }
}
