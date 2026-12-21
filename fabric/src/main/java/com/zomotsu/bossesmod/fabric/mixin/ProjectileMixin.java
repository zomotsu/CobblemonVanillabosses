package com.zomotsu.bossesmod.fabric.mixin;

import com.zomotsu.bossesmod.event.BossEventListener;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NeoForge's ProjectileImpactEvent on Fabric: NeoForge fires it right before a projectile's tick calls
 * {@code hitTargetOrDeflectSelf}, and cancelling it skips that call.
 */
@Mixin(Projectile.class)
public abstract class ProjectileMixin {

    @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
    private void bossesmod$onImpact(HitResult hitResult, CallbackInfoReturnable<ProjectileDeflection> cir) {
        if (hitResult.getType() == HitResult.Type.MISS) return;
        if (BossEventListener.INSTANCE.onProjectileImpact((Projectile) (Object) this, hitResult)) {
            cir.setReturnValue(ProjectileDeflection.NONE);
        }
    }
}
