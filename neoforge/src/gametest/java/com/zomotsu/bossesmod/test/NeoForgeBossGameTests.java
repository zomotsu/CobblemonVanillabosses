package com.zomotsu.bossesmod.test;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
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
        BossGameTests.INSTANCE.victoryKillsBoss(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY, batch = "victory_warden", timeoutTicks = 4000)
    public static void wardenVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.victoryKillsBoss(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY, batch = "victory_ender_dragon", timeoutTicks = 4000)
    public static void enderDragonVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.victoryKillsBoss(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY, batch = "victory_elder_guardian", timeoutTicks = 4000)
    public static void elderGuardianVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.victoryKillsBoss(helper, EntityType.ELDER_GUARDIAN);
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
}
