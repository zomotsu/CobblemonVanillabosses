package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.Species;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Доступ к internal-сеттерам primaryType / secondaryType в классе Species Cobblemon.
 */
@Mixin(value = Species.class, remap = false)
public interface SpeciesAccessor {

    @Accessor("primaryType")
    void bossesmod$setPrimaryType(ElementalType primaryType);

    @Accessor("secondaryType")
    void bossesmod$setSecondaryType(ElementalType secondaryType);
}
