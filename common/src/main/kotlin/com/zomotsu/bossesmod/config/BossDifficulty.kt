package com.zomotsu.bossesmod.config

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.neoforged.neoforge.common.TranslatableEnum

/**
 * How strong the bosses in the world are, on top of the numbers of cobblemon_vanilla_bosses_battles.json. NORMAL is
 * those numbers as they are. The values come from simulated battles in Cobblemon's Showdown: on EASY a party of
 * level 10 to 30 wins about two battles of three or more, on HARD a trained party of level 100 does.
 *
 * The health is that of a form of the species ([form]), so raids, which use the plain species, keep theirs.
 */
enum class BossDifficulty(
    val form: String?,
    val healthFactor: Float,
    private val levelShift: Int,
    private val dragonLevelShift: Int,
    /** The lowest level of a boss, if below the one in the file. */
    private val lowestLevel: Int
) : TranslatableEnum {
    EASY("Easy", 0.8f, -10, -12, 5),
    NORMAL(null, 1.0f, 0, 0, Int.MAX_VALUE),
    HARD("Hard", 1.75f, 8, 8, Int.MAX_VALUE);

    fun levelShift(boss: LivingEntity): Int = if (boss is EnderDragon) dragonLevelShift else levelShift

    fun minLevel(configured: Int): Int = minOf(configured, lowestLevel)

    override fun getTranslatedName(): Component =
        Component.translatable("${CobblemonVanillaBosses.MODID}.configuration.difficulty.${name.lowercase()}")
}
