package com.zomotsu.bossesmod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EndDragonFight.class)
public interface EndDragonFightAccessor {

    @Accessor("dragonEvent")
    ServerBossEvent bossesmod$getDragonEvent();

    @Accessor("dragonKilled")
    boolean bossesmod$isDragonKilled();

    @Accessor("dragonKilled")
    void bossesmod$setDragonKilledFlag(boolean dragonKilled);

    @Accessor("previouslyKilled")
    void bossesmod$setPreviouslyKilled(boolean previouslyKilled);

    @Accessor("needsStateScanning")
    void bossesmod$setNeedsStateScanning(boolean needsStateScanning);

    @Accessor("origin")
    BlockPos bossesmod$getOrigin();

    @Accessor("portalLocation")
    BlockPos bossesmod$getPortalLocation();

    @Invoker("findExitPortal")
    BlockPattern.BlockPatternMatch bossesmod$invokeFindExitPortal();

    @Invoker("spawnExitPortal")
    void bossesmod$invokeSpawnExitPortal(boolean active);

    @Invoker("spawnNewGateway")
    void bossesmod$invokeSpawnNewGateway();
}
