package com.zomotsu.bossesmod.mixin;

import com.zomotsu.bossesmod.battle.RaidFinale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Двойник, который играет гибель Иссушителя в рейде, не показывает свою полосу здоровья: у рейда она своя. */
@Mixin(WitherBoss.class)
public abstract class WitherBossMixin {

    @Inject(method = "startSeenByPlayer", at = @At("HEAD"), cancellable = true)
    private void bossesmod$noBarForDouble(ServerPlayer player, CallbackInfo ci) {
        if (RaidFinale.isDouble((WitherBoss) (Object) this)) {
            ci.cancel();
        }
    }
}
