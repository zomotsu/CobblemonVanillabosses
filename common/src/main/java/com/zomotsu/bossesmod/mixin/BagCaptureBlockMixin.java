package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.zomotsu.bossesmod.util.BossUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Дополнительная защита на сервере: блокирует попадание покебола в сущность босса
 * (включая бросок покебола через меню Bag в бою).
 *
 * Гарантирует отсутствие NPE из-за отсутствия PokemonEntity у BossBattleActor,
 * возвращает покебол игроку и выводит сообщение "Этого босса нельзя поймать!".
 */
@Mixin(value = EmptyPokeBallEntity.class, remap = false)
public abstract class BagCaptureBlockMixin {

    @Inject(
        method = "onHitEntity",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void bossesmod$blockBossCapture(EntityHitResult hitResult, CallbackInfo ci) {
        Entity target = hitResult.getEntity();
        LivingEntity boss = BossUtils.INSTANCE.resolveBossEntity(target);
        if (boss == null) return;

        ci.cancel();

        EmptyPokeBallEntity self = (EmptyPokeBallEntity) (Object) this;
        if (!self.level().isClientSide()) {
            Entity owner = self.getOwner();
            if (owner instanceof ServerPlayer player) {
                if (!player.isCreative()) {
                    self.spawnAtLocation(self.getItem());
                }
                player.sendSystemMessage(
                    Component.translatable("cobblemon_vanilla_bosses.battle.cannot_catch")
                );
            }
            self.discard();
        }
    }
}
