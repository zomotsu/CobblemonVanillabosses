package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.zomotsu.bossesmod.config.BossBattleConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * При каждой сериализации видов для Showdown (при старте, /reload или /reloadshowdown)
 * применяет типы и HP-множитель боссов из JSON-конфига до отправки в JS-движок Showdown.
 */
@Mixin(value = PokemonSpecies.class, remap = false)
public abstract class PokemonSpeciesMixin {

    @Inject(
        method = "allShowdownSpecies$common",
        at = @At("HEAD"),
        remap = false
    )
    private void bossesmod$applyConfigBeforeShowdownSync(CallbackInfoReturnable<Map<String, String>> cir) {
        BossBattleConfig.INSTANCE.onShowdownSpeciesSync();
    }
}
