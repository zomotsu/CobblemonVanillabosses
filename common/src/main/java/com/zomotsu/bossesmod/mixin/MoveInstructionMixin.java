package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.zomotsu.bossesmod.battle.BossAttacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Атаки боссов рисует мод сам, поэтому вместо эффекта атаки Cobblemon берёт общий, короткий и невидимый. */
@Mixin(value = MoveInstruction.class, remap = false)
public abstract class MoveInstructionMixin {

    @Inject(method = "getActionEffect", at = @At("HEAD"), cancellable = true, require = 0)
    private void bossesmod$ownEffect(CallbackInfoReturnable<ActionEffectTimeline> cir) {
        if (BossAttacks.drawsOwnEffect(((MoveInstruction) (Object) this).getUserPokemon())) {
            cir.setReturnValue(null);
        }
    }
}
