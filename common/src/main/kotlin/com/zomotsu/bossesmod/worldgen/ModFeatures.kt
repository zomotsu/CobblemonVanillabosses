package com.zomotsu.bossesmod.worldgen

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.minecraft.resources.ResourceLocation

/** Фичи мода. Регистрирует их загрузчик: NeoForge через DeferredRegister, Fabric напрямую в реестр. */
object ModFeatures {
    val BOSS_RAID_CRYSTAL_ID: ResourceLocation =
        ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "boss_raid_crystal")

    /** Кристаллы рейдов по биомам: id размещённой фичи, биом или тег биомов (#...), шаг генерации. */
    val RAID_CRYSTAL_PLACEMENTS: List<Triple<String, String, String>> = listOf(
        Triple("elder_guardian_raid_crystal", "#minecraft:is_deep_ocean", "vegetal_decoration"),
        Triple("ender_dragon_raid_crystal", "minecraft:the_end", "vegetal_decoration"),
        Triple("warden_raid_crystal", "minecraft:deep_dark", "underground_decoration"),
        Triple("wither_raid_crystal", "minecraft:plains", "vegetal_decoration"),
    )
}
