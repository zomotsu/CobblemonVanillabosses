package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;

/**
 * Доступ к internal-методу allShowdownSpecies$common в PokemonSpecies
 * для точечной переотправки изменённых видов боссов в Showdown.
 */
@Mixin(value = PokemonSpecies.class, remap = false)
public interface PokemonSpeciesAccessor {

    @Invoker("allShowdownSpecies$common")
    Map<String, String> bossesmod$invokeAllShowdownSpecies();
}
