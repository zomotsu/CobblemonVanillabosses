package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidSyncContext;
import com.zomotsu.bossesmod.compat.raiddens.RaidDensCompat;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Переопределяет уровень рейдового босса Cobblemon Raid Dens для 4 видов cobblemon_vanilla_bosses:*
 * значением raidLevel из config/cobblemon_vanilla_bosses_battles.json (с поддержкой превышения капа).
 * Загружается только если мод cobblemonraiddens присутствует (через BossesMixinPlugin).
 */
@Pseudo
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossMixin {

    @Inject(
        method = "getBossEntity",
        at = @At("RETURN"),
        remap = false
    )
    private void bossesmod$applyRaidLevelOverride(
        ServerLevel level,
        RaidSyncContext context,
        CallbackInfoReturnable<PokemonEntity> cir
    ) {
        RaidDensCompat.INSTANCE.applyRaidLevelOverride(cir.getReturnValue());
    }
}
