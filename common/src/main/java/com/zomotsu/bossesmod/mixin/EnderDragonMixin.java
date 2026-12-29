package com.zomotsu.bossesmod.mixin;

import com.zomotsu.bossesmod.battle.BossBattleManager;
import com.zomotsu.bossesmod.battle.DragonScene;
import com.zomotsu.bossesmod.battle.RaidFinale;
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

    /** В сцене боя дракона двигает сервер мода. На клиенте шаг остаётся: он машет крыльями и плавно движется. */
    @Inject(method = "aiStep", at = @At("HEAD"), cancellable = true)
    private void bossesmod$heldByScene(CallbackInfo ci) {
        EnderDragon self = (EnderDragon) (Object) this;
        if (!self.level().isClientSide && (DragonScene.controls(self) || RaidFinale.isDouble(self))) {
            ci.cancel();
        }
    }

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
