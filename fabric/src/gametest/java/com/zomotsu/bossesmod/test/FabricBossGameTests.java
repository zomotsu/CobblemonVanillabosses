package com.zomotsu.bossesmod.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;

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
}
