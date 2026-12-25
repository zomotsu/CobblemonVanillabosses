package com.zomotsu.bossesmod.mixin.client;

import com.zomotsu.bossesmod.client.WitherAsh;
import net.minecraft.client.model.WitherBossModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.WitherBossRenderer;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Пепел и трещины света на теле умирающего Иссушителя. */
@Mixin(WitherBossRenderer.class)
public abstract class WitherRendererMixin extends MobRenderer<WitherBoss, WitherBossModel<WitherBoss>> {

    private WitherRendererMixin(EntityRendererProvider.Context context, WitherBossModel<WitherBoss> model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bossesmod$addCracks(EntityRendererProvider.Context context, CallbackInfo ci) {
        addLayer(new WitherAsh(this));
    }
}
