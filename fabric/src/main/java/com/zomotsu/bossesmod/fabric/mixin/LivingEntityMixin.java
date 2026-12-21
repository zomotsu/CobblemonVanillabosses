package com.zomotsu.bossesmod.fabric.mixin;

import com.zomotsu.bossesmod.event.BossEventListener;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The two NeoForge living events that Fabric API has no counterpart for, at the same places NeoForge fires them:
 * LivingHealEvent at the start of {@code heal}, MobEffectEvent.Applicable in {@code canBeAffected}
 * (which {@code addEffect} and {@code forceAddEffect} ask).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "heal", at = @At("HEAD"), cancellable = true)
    private void bossesmod$cancelBossHeal(float amount, CallbackInfo ci) {
        if (BossEventListener.INSTANCE.shouldCancelHeal((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void bossesmod$blockEffect(MobEffectInstance effect, CallbackInfoReturnable<Boolean> cir) {
        if (BossEventListener.INSTANCE.shouldBlockEffect((LivingEntity) (Object) this, effect.getEffect())) {
            cir.setReturnValue(false);
        }
    }
}
