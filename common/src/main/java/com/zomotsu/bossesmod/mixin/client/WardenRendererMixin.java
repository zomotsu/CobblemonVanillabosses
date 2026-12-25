package com.zomotsu.bossesmod.mixin.client;

import com.zomotsu.bossesmod.client.WardenCracks;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.WardenRenderer;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Трещины света на теле умирающего Вардена. */
@Mixin(WardenRenderer.class)
public abstract class WardenRendererMixin extends MobRenderer<Warden, WardenModel<Warden>> {

    private WardenRendererMixin(EntityRendererProvider.Context context, WardenModel<Warden> model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bossesmod$addCracks(EntityRendererProvider.Context context, CallbackInfo ci) {
        addLayer(new WardenCracks(this));
    }
}
