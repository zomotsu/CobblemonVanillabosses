package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.zomotsu.bossesmod.battle.BossAttacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Атаки босса сложного рейда: бойца создаёт Raid Dens, поэтому своего класса, как у боссов мира, у него нет. */
@Mixin(value = BattleActor.class, remap = false)
public abstract class RaidActorMixin {

    @Inject(method = "onUseMove", at = @At("HEAD"))
    private void bossesmod$showRaidMove(BattlePokemon user, BattlePokemon target, CallbackInfo ci) {
        BossAttacks.INSTANCE.onRaidMove(user, target);
    }
}
