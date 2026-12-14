package com.zomotsu.bossesmod.mixin.client;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.client.keybind.keybinds.PartySendBinding;
import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.zomotsu.bossesmod.network.ClientWorldBattleFlags;
import com.zomotsu.bossesmod.util.BossUtils;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PartySendBinding.class)
public abstract class PartySendBindingMixin {

    @Inject(
        method = "processEntityTarget",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void bossesmod$challengeBossTarget(
        LocalPlayer player,
        Pokemon pokemon,
        LivingEntity entity,
        CallbackInfo ci
    ) {
        LivingEntity boss = BossUtils.INSTANCE.resolveBossEntity(entity);
        // Флаг берётся с сервера (ClientWorldBattleFlags); если там бой с этим боссом выключен,
        // не перехватываем клавишу и оставляем стандартное поведение Cobblemon.
        if (boss != null && ClientWorldBattleFlags.INSTANCE.isWorldBattleEnabled(boss)) {
            CobblemonNetwork.sendToServer(
                new BattleChallengePacket(
                    boss.getId(),
                    pokemon.getUuid(),
                    BattleFormat.Companion.getGEN_9_SINGLES()
                )
            );
            ci.cancel();
        }
    }
}
