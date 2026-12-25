package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.net.serverhandling.ChallengeHandler;
import com.zomotsu.bossesmod.battle.BossBattleManager;
import com.zomotsu.bossesmod.util.BossUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChallengeHandler.class)
public abstract class ChallengeHandlerMixin {

    @Inject(
        method = "handle(Lcom/cobblemon/mod/common/net/messages/server/BattleChallengePacket;Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerPlayer;)V",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void bossesmod$handleBossChallenge(
        BattleChallengePacket packet,
        MinecraftServer server,
        ServerPlayer player,
        CallbackInfo ci
    ) {
        Entity rawTarget = player.level().getEntity(packet.getTargetedEntityId());
        LivingEntity boss = BossUtils.INSTANCE.resolveBossEntity(rawTarget);
        if (boss != null) {
            BossBattleManager.INSTANCE.startBattle(player, boss, packet.getSelectedPokemonId(), false, true);
            ci.cancel();
        }
    }
}
