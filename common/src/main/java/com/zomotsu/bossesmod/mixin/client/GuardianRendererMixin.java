package com.zomotsu.bossesmod.mixin.client;

import com.zomotsu.bossesmod.client.GuardianAsh;
import net.minecraft.client.model.GuardianModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.GuardianRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.monster.Guardian;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Тусклый панцирь и трещины света на теле умирающего Древнего стража. */
@Mixin(GuardianRenderer.class)
public abstract class GuardianRendererMixin extends MobRenderer<Guardian, GuardianModel> {

    private GuardianRendererMixin(EntityRendererProvider.Context context, GuardianModel model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;FLnet/minecraft/client/model/geom/ModelLayerLocation;)V", at = @At("TAIL"))
    private void bossesmod$addCracks(EntityRendererProvider.Context context, float shadow, ModelLayerLocation layer, CallbackInfo ci) {
        addLayer(new GuardianAsh(this));
    }
}
