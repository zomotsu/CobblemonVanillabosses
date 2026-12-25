package com.zomotsu.bossesmod.mixin.client;

import com.zomotsu.bossesmod.client.BossAnimations;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** В финале Дракон рассыпается на звёзды, и ванильный серый дым взрыва на его месте не нужен. */
@Mixin(EnderDragon.class)
public abstract class DragonRemainsMixin {

    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void bossesmod$noSmoke(CallbackInfo ci) {
        EnderDragon self = (EnderDragon) (Object) this;
        if (self.level().isClientSide && self.isDeadOrDying() && BossAnimations.isPerishing(self)) {
            ci.cancel();
        }
    }
}
