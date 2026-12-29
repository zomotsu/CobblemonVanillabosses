package com.zomotsu.bossesmod.test;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import kotlin.Unit;

/**
 * Runs the shared {@link BossGameTests} on NeoForge. Each test has its own batch, so that only one boss is in the
 * world at a time.
 */
@GameTestHolder("cobblemon_vanilla_bosses_test")
@PrefixGameTestTemplate(false)
public final class NeoForgeBossGameTests {
    private static final String EMPTY = "empty";

    static {
        BossGameTests.setPrepareConnection(connection -> {
            NetworkRegistry.configureMockConnection(connection);
            return Unit.INSTANCE;
        });
    }

    @GameTest(template = EMPTY, batch = "wither", timeoutTicks = 100)
    public static void witherBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "warden", timeoutTicks = 100)
    public static void wardenBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "ender_dragon", timeoutTicks = 100)
    public static void enderDragonBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "elder_guardian", timeoutTicks = 100)
    public static void elderGuardianBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "logout_recall", timeoutTicks = 200)
    public static void logoutRecallsPokemon(GameTestHelper helper) {
        BossGameTests.INSTANCE.logoutRecallsPokemon(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "logout")
    public static void logoutEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.logoutEndsBattle(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "death")
    public static void deathEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.deathEndsBattle(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "removal")
    public static void bossRemovalEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossRemovalEndsBattle(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "stale_freeze")
    public static void staleFreezeIsReleased(GameTestHelper helper) {
        BossGameTests.INSTANCE.staleFreezeIsReleased(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "raiddens_installed")
    public static void raidDensInstalled(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidDensInstalled(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_crystal_biomes")
    public static void raidCrystalsInBiomes(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidCrystalsInBiomes(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_bosses", timeoutTicks = 200)
    public static void raidBossesRegistered(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidBossesRegistered(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_level", timeoutTicks = 200)
    public static void raidLevelFollowsConfig(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidLevelFollowsConfig(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_reward")
    public static void bossIsNeverRewarded(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.bossIsNeverRewarded(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_crystal")
    public static void featurePlacesRaidCrystal(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.featurePlacesRaidCrystal(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_end_portal", timeoutTicks = 600)
    public static void dragonRaidOpensEndPortal(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.dragonRaidOpensEndPortal(helper);
    }

    @GameTest(template = EMPTY, batch = "level_cap")
    public static void bossAboveLevelCap(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossAboveLevelCap(helper);
    }

    @GameTest(template = EMPTY, batch = "level_cap")
    public static void settingsAreReadable(GameTestHelper helper) {
        BossGameTests.INSTANCE.settingsAreReadable(helper);
    }

    @GameTest(template = EMPTY, batch = "victory_wither", timeoutTicks = 4000)
    public static void witherVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WITHER, false);
    }

    @GameTest(template = EMPTY, batch = "victory_wither_leave", timeoutTicks = 4000)
    public static void witherVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WITHER, true);
    }

    @GameTest(template = EMPTY, batch = "victory_warden", timeoutTicks = 4000)
    public static void wardenVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WARDEN, false);
    }

    @GameTest(template = EMPTY, batch = "victory_warden_leave", timeoutTicks = 4000)
    public static void wardenVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WARDEN, true);
    }

    @GameTest(template = EMPTY, batch = "victory_ender_dragon", timeoutTicks = 4000)
    public static void enderDragonVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsDragon(helper, false);
    }

    @GameTest(template = EMPTY, batch = "victory_ender_dragon_leave", timeoutTicks = 4000)
    public static void enderDragonVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsDragon(helper, true);
    }

    @GameTest(template = EMPTY, batch = "victory_elder_guardian", timeoutTicks = 4000)
    public static void elderGuardianVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.ELDER_GUARDIAN, false);
    }

    @GameTest(template = EMPTY, batch = "victory_elder_guardian_leave", timeoutTicks = 4000)
    public static void elderGuardianVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.ELDER_GUARDIAN, true);
    }

    @GameTest(template = EMPTY, batch = "defeat", timeoutTicks = 4000)
    public static void defeatFreesBoss(GameTestHelper helper) {
        BossGameTests.INSTANCE.defeatFreesBoss(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "old_battle_config")
    public static void oldBattleConfigIsUpgraded(GameTestHelper helper) {
        BossGameTests.INSTANCE.oldBattleConfigIsUpgraded(helper);
    }

    @GameTest(template = EMPTY, batch = "strength_wither")
    public static void witherStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "strength_warden")
    public static void wardenStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "strength_ender_dragon")
    public static void enderDragonStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "strength_elder_guardian")
    public static void elderGuardianStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "raid_health", timeoutTicks = 200)
    public static void raidHealthIsBalanced(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidHealthIsBalanced(helper);
    }

    @GameTest(template = EMPTY, batch = "hit_wither")
    public static void witherHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "hit_warden")
    public static void wardenHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "hit_ender_dragon")
    public static void enderDragonHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "hit_elder_guardian")
    public static void elderGuardianHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "wither_lands")
    public static void witherLandsForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WITHER, new Vec3(0, 5.5, 0));
    }

    @GameTest(template = EMPTY, batch = "wither_comes_down")
    public static void witherComesDownFromAfar(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WITHER, new Vec3(0, 9, 10));
    }

    @GameTest(template = EMPTY, batch = "warden_steps_back")
    public static void wardenStepsBackForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WARDEN, new Vec3(0, 0, -1.2));
    }

    @GameTest(template = EMPTY, batch = "guardian_beam")
    public static void guardianBeamStopsForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.guardianBeamStopsForBattle(helper);
    }

    @GameTest(template = EMPTY, batch = "scene_wither", timeoutTicks = 300)
    public static void witherScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "scene_guardian", timeoutTicks = 300)
    public static void elderGuardianScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "attacks_wither", timeoutTicks = 300)
    public static void witherAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "attacks_warden", timeoutTicks = 300)
    public static void wardenAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "attacks_guardian", timeoutTicks = 300)
    public static void elderGuardianAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY, batch = "attacks_dragon", timeoutTicks = 300)
    public static void enderDragonAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "scene_warden", timeoutTicks = 300)
    public static void wardenScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "scene_ender_dragon", timeoutTicks = 300)
    public static void enderDragonScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "scene_leaving", timeoutTicks = 200)
    public static void leavingRemovesIsland(GameTestHelper helper) {
        BossGameTests.INSTANCE.leavingRemovesIsland(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_setting", timeoutTicks = 200)
    public static void hardRaidFollowsSetting(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidFollowsSetting(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_loot", timeoutTicks = 100)
    public static void hardRaidLoot(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidLoot(helper);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_warden", timeoutTicks = 100000)
    public static void hardWardenRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.WARDEN, 4);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_wither", timeoutTicks = 100000)
    public static void hardWitherRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.WITHER, 2);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_dragon", timeoutTicks = 100000)
    public static void hardDragonRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.DRAGON, 2);
    }

    @GameTest(template = EMPTY, batch = "raid_hard_guardian", timeoutTicks = 100000)
    public static void hardGuardianRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.GUARDIAN, 2);
    }
}
