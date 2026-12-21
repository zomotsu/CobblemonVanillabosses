package com.zomotsu.bossesmod.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.zomotsu.bossesmod.config.BossesConfig;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

/**
 * Разрешает PokemonProperties.parse(...) принимать уровни выше Cobblemon.config.maxPokemonLevel
 * для 4 видов боссов cobblemon_vanilla_bosses:* (как при создании на сервере, так и при
 * десериализации пакетов BattleInitializePacket на клиенте).
 */
@Mixin(value = PokemonProperties.Companion.class, remap = false)
public abstract class PokemonPropertiesMixin {

    @Unique
    private static final ThreadLocal<Boolean> BOSSESMOD_IS_BOSS_PARSE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(
        method = "parse(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Lcom/cobblemon/mod/common/api/pokemon/PokemonProperties;",
        at = @At("HEAD"),
        remap = false
    )
    private void bossesmod$trackBossParseStart(
        String string,
        String delimiter,
        String assigner,
        CallbackInfoReturnable<PokemonProperties> cir
    ) {
        if (string != null) {
            String lower = string.toLowerCase(Locale.ROOT);
            boolean isBoss = lower.contains("cobblemon_vanilla_bosses:")
                || lower.contains("vanilla_wither")
                || lower.contains("vanilla_warden")
                || lower.contains("vanilla_ender_dragon")
                || lower.contains("vanilla_elder_guardian");
            BOSSESMOD_IS_BOSS_PARSE.set(isBoss);
        } else {
            BOSSESMOD_IS_BOSS_PARSE.set(Boolean.FALSE);
        }
    }

    // ModifyExpressionValue rather than Redirect: Loom writes a Redirect's single @At as an array in the Fabric jar,
    // which the MixinExtras of Fabric Loader 0.17-0.18 cannot read (Cobblemon then fails to start).
    @ModifyExpressionValue(
        method = "parse(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Lcom/cobblemon/mod/common/api/pokemon/PokemonProperties;",
        at = @At(
            value = "INVOKE",
            target = "Lcom/cobblemon/mod/common/config/CobblemonConfig;getMaxPokemonLevel()I",
            remap = false
        ),
        remap = false
    )
    private int bossesmod$overrideMaxLevelInPropertiesParse(int maxLevel) {
        if (Boolean.TRUE.equals(BOSSESMOD_IS_BOSS_PARSE.get())
            && BossesConfig.INSTANCE.getSPEC().isLoaded()
            && BossesConfig.INSTANCE.getALLOW_BOSSES_ABOVE_LEVEL_CAP().get()) {
            return Math.max(maxLevel, BossesConfig.INSTANCE.getMAX_BOSS_LEVEL().get());
        }
        return maxLevel;
    }

    @Inject(
        method = "parse(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Lcom/cobblemon/mod/common/api/pokemon/PokemonProperties;",
        at = @At("RETURN"),
        remap = false
    )
    private void bossesmod$trackBossParseEnd(
        String string,
        String delimiter,
        String assigner,
        CallbackInfoReturnable<PokemonProperties> cir
    ) {
        BOSSESMOD_IS_BOSS_PARSE.remove();
    }
}
