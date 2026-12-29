package com.zomotsu.bossesmod.mixin;

import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.zomotsu.bossesmod.compat.raiddens.HardRaids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Кристалл босса ведёт в сложный рейд, пока тот включён в настройках. В самом кристалле записан обычный рейд,
 * поэтому действует это и на старые кристаллы, а выключенная настройка возвращает всё как было.
 */
@Pseudo
@Mixin(value = RaidCrystalBlockEntity.class, remap = false)
public abstract class RaidCrystalMixin {

    @Shadow
    private ResourceLocation raidBoss;

    @Inject(method = "getRaidBoss", at = @At("RETURN"), cancellable = true, remap = false)
    private void bossesmod$hardRaid(CallbackInfoReturnable<RaidBoss> cir) {
        RaidBoss hard = HardRaids.INSTANCE.instead(((BlockEntity) (Object) this).getLevel(), this.raidBoss);
        if (hard != null) {
            cir.setReturnValue(hard);
        }
    }
}
