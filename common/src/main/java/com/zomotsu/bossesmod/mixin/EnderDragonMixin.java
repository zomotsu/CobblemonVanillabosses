package com.zomotsu.bossesmod.mixin;

import com.zomotsu.bossesmod.battle.BossBattleManager;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Блокирует лечение Эндер Дракона от кристаллов Края во время пошагового боя Cobblemon.
 */
@Mixin(EnderDragon.class)
public abstract class EnderDragonMixin {

    @Inject(
        method = "checkCrystals",
        at = @At("HEAD"),
        cancellable = true
    )
    private void bossesmod$preventCrystalHealDuringBattle(CallbackInfo ci) {
        EnderDragon self = (EnderDragon) (Object) this;
        if (BossBattleManager.INSTANCE.isBattleActive(self)) {
            self.nearestCrystal = null;
            ci.cancel();
        }
    }
}
