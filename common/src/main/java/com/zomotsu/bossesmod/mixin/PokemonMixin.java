package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.config.CobblemonConfig;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.entity.pokemon.effects.IllusionEffect;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.zomotsu.bossesmod.config.BossesConfig;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Mixin(Pokemon.class)
public abstract class PokemonMixin {

    @Inject(
        method = "sendOutWithAnimation",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void bossesmod$cancelBossSendOut(
        LivingEntity source,
        ServerLevel level,
        Vec3 position,
        UUID battleId,
        boolean doCry,
        IllusionEffect illusion,
        Function1<? super PokemonEntity, Unit> mutation,
        CallbackInfoReturnable<CompletableFuture<PokemonEntity>> cir
    ) {
        Pokemon pokemon = (Pokemon) (Object) this;
        if ("cobblemon_vanilla_bosses".equals(pokemon.getSpecies().getResourceIdentifier().getNamespace())) {
            cir.setReturnValue(CompletableFuture.completedFuture(null));
        }
    }

    @Redirect(
        method = "setLevel",
        at = @At(
            value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/config/CobblemonConfig;getMaxPokemonLevel()I",
            remap = false
        ),
        remap = false
    )
    private int bossesmod$overrideMaxLevelForBosses(CobblemonConfig config) {
        Pokemon pokemon = (Pokemon) (Object) this;
        if (BossesConfig.INSTANCE.getSPEC().isLoaded()
            && BossesConfig.INSTANCE.getALLOW_BOSSES_ABOVE_LEVEL_CAP().get()
            && "cobblemon_vanilla_bosses".equals(pokemon.getSpecies().getResourceIdentifier().getNamespace())) {
            return Math.max(config.getMaxPokemonLevel(), BossesConfig.INSTANCE.getMAX_BOSS_LEVEL().get());
        }
        return config.getMaxPokemonLevel();
    }
}
