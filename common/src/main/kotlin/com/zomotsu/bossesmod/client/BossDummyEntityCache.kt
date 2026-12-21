package com.zomotsu.bossesmod.client

import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level
import java.util.function.Function

/**
 * Кэш фиктивных сущностей боссов для рендера, привязанный только к ТЕКУЩЕМУ уровню.
 *
 * Раньше использовался WeakHashMap<Level, ...>, но фиктивная сущность держит сильную ссылку
 * на свой Level, поэтому ключ никогда не освобождался и каждый старый ClientLevel утекал.
 * Здесь при смене уровня кэш очищается, а при выходе с сервера сбрасывается полностью.
 * Используется только из потока рендера.
 */
class BossDummyEntityCache {

    private var level: Level? = null
    private val entities = HashMap<ResourceLocation, LivingEntity>()

    fun getOrCreate(
        currentLevel: Level,
        speciesId: ResourceLocation,
        factory: Function<ResourceLocation, LivingEntity?>
    ): LivingEntity? {
        if (level !== currentLevel) {
            entities.clear()
            level = currentLevel
        }
        val cached = entities[speciesId]
        if (cached != null && cached.level() === currentLevel) return cached

        val created = factory.apply(speciesId) ?: return null
        entities[speciesId] = created
        return created
    }

    fun clear() {
        entities.clear()
        level = null
    }
}

object ClientBossCaches {
    /** Портреты в боевом HUD (BattlePortraitMixin). */
    @JvmField
    val PORTRAIT = BossDummyEntityCache()

    /** Модели боссов в рейдах Raid Dens (RaidBossPokemonRendererMixin). */
    @JvmField
    val RAID_RENDER = BossDummyEntityCache()

    fun clearAll() {
        PORTRAIT.clear()
        RAID_RENDER.clear()
    }
}
