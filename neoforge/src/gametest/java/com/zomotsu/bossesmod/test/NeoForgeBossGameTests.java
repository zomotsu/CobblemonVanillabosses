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
}
