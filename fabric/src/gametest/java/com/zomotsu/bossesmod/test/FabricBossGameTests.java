package com.zomotsu.bossesmod.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * Runs the shared {@link BossGameTests} on a production Fabric server with Cobblemon. The same scenarios as on
 * NeoForge, so they check the Fabric replacements of the NeoForge events: Fabric API callbacks for damage, death,
 * interaction, login/logout and entity load/unload, mixins for heal, effects and projectile impacts.
 * Each test has its own batch, so that only one boss is in the world at a time.
 */
public final class FabricBossGameTests implements FabricGameTest {

    @GameTest(template = EMPTY_STRUCTURE, batch = "wither", timeoutTicks = 100)
    public void witherBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "warden", timeoutTicks = 100)
    public void wardenBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "ender_dragon", timeoutTicks = 100)
    public void enderDragonBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "elder_guardian", timeoutTicks = 100)
    public void elderGuardianBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.battleProtectsBoss(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "logout_recall", timeoutTicks = 200)
    public void logoutRecallsPokemon(GameTestHelper helper) {
        BossGameTests.INSTANCE.logoutRecallsPokemon(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "logout")
    public void logoutEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.logoutEndsBattle(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "death")
    public void deathEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.deathEndsBattle(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "removal")
    public void bossRemovalEndsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossRemovalEndsBattle(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "stale_freeze")
    public void staleFreezeIsReleased(GameTestHelper helper) {
        BossGameTests.INSTANCE.staleFreezeIsReleased(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raiddens_installed")
    public void raidDensInstalled(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidDensInstalled(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_crystal_biomes")
    public void raidCrystalsInBiomes(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidCrystalsInBiomes(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_bosses", timeoutTicks = 200)
    public void raidBossesRegistered(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidBossesRegistered(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_level", timeoutTicks = 200)
    public void raidLevelFollowsConfig(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidLevelFollowsConfig(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_reward")
    public void bossIsNeverRewarded(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.bossIsNeverRewarded(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_crystal")
    public void featurePlacesRaidCrystal(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.featurePlacesRaidCrystal(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_end_portal", timeoutTicks = 600)
    public void dragonRaidOpensEndPortal(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.dragonRaidOpensEndPortal(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "level_cap")
    public void bossAboveLevelCap(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossAboveLevelCap(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "level_cap")
    public void settingsAreReadable(GameTestHelper helper) {
        BossGameTests.INSTANCE.settingsAreReadable(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_wither", timeoutTicks = 4000)
    public void witherVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WITHER, false);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_wither_leave", timeoutTicks = 4000)
    public void witherVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WITHER, true);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_warden", timeoutTicks = 4000)
    public void wardenVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WARDEN, false);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_warden_leave", timeoutTicks = 4000)
    public void wardenVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.WARDEN, true);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_ender_dragon", timeoutTicks = 4000)
    public void enderDragonVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsDragon(helper, false);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_ender_dragon_leave", timeoutTicks = 4000)
    public void enderDragonVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsDragon(helper, true);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_elder_guardian", timeoutTicks = 4000)
    public void elderGuardianVictory(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.ELDER_GUARDIAN, false);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "victory_elder_guardian_leave", timeoutTicks = 4000)
    public void elderGuardianVictoryThenLogout(GameTestHelper helper) {
        BossGameTests.INSTANCE.finaleKillsBoss(helper, EntityType.ELDER_GUARDIAN, true);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "defeat", timeoutTicks = 4000)
    public void defeatFreesBoss(GameTestHelper helper) {
        BossGameTests.INSTANCE.defeatFreesBoss(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "old_battle_config")
    public void oldBattleConfigIsUpgraded(GameTestHelper helper) {
        BossGameTests.INSTANCE.oldBattleConfigIsUpgraded(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "strength_wither")
    public void witherStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "strength_warden")
    public void wardenStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "strength_ender_dragon")
    public void enderDragonStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "strength_elder_guardian")
    public void elderGuardianStrength(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHasConfiguredStrength(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_health", timeoutTicks = 200)
    public void raidHealthIsBalanced(GameTestHelper helper) {
        RaidDensGameTests.INSTANCE.raidHealthIsBalanced(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "hit_wither")
    public void witherHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "hit_warden")
    public void wardenHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "hit_ender_dragon")
    public void enderDragonHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "hit_elder_guardian")
    public void elderGuardianHitStartsBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossHitStartsBattle(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "wither_lands")
    public void witherLandsForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WITHER, new Vec3(0, 5.5, 0));
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "wither_comes_down")
    public void witherComesDownFromAfar(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WITHER, new Vec3(0, 9, 10));
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "warden_steps_back")
    public void wardenStepsBackForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.bossStepsBackForBattle(helper, EntityType.WARDEN, new Vec3(0, 0, -1.2));
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "guardian_beam")
    public void guardianBeamStopsForBattle(GameTestHelper helper) {
        BossGameTests.INSTANCE.guardianBeamStopsForBattle(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "scene_wither", timeoutTicks = 300)
    public void witherScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "scene_guardian", timeoutTicks = 300)
    public void elderGuardianScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "attacks_wither", timeoutTicks = 300)
    public void witherAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.WITHER);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "attacks_warden", timeoutTicks = 300)
    public void wardenAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "attacks_guardian", timeoutTicks = 300)
    public void elderGuardianAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.ELDER_GUARDIAN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "attacks_dragon", timeoutTicks = 300)
    public void enderDragonAttacks(GameTestHelper helper) {
        BossGameTests.INSTANCE.attacksAreShown(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "scene_warden", timeoutTicks = 300)
    public void wardenScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.WARDEN);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "scene_ender_dragon", timeoutTicks = 300)
    public void enderDragonScene(GameTestHelper helper) {
        BossGameTests.INSTANCE.sceneComesAndGoes(helper, EntityType.ENDER_DRAGON);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "scene_leaving", timeoutTicks = 200)
    public void leavingRemovesIsland(GameTestHelper helper) {
        BossGameTests.INSTANCE.leavingRemovesIsland(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_setting", timeoutTicks = 200)
    public void hardRaidFollowsSetting(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidFollowsSetting(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_loot", timeoutTicks = 100)
    public void hardRaidLoot(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidLoot(helper);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_warden", timeoutTicks = 100000)
    public void hardWardenRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.WARDEN, 4);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_wither", timeoutTicks = 100000)
    public void hardWitherRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.WITHER, 2);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_dragon", timeoutTicks = 100000)
    public void hardDragonRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.DRAGON, 2);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "raid_hard_guardian", timeoutTicks = 100000)
    public void hardGuardianRaid(GameTestHelper helper) {
        HardRaidGameTests.INSTANCE.hardRaidPlays(helper, com.zomotsu.bossesmod.compat.raiddens.HardRaid.GUARDIAN, 2);
    }
}
