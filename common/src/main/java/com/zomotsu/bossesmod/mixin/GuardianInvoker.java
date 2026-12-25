package com.zomotsu.bossesmod.mixin;

import net.minecraft.world.entity.monster.Guardian;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Луч Древнего стража в анимации атаки: 0 гасит его. */
@Mixin(Guardian.class)
public interface GuardianInvoker {

    @Invoker("setActiveAttackTarget")
    void bossesmod$setBeamTarget(int entityId);
}
