package com.zomotsu.bossesmod.compat.raiddens

import com.necro.raid.dens.common.blocks.ModBlocks
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock
import com.necro.raid.dens.common.data.raid.RaidCycleMode
import com.necro.raid.dens.common.data.raid.RaidTier
import com.necro.raid.dens.common.data.raid.RaidType
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.WorldGenLevel
import java.lang.reflect.Method

/**
 * Изолированный helper для установки RaidCrystalBlock с привязанным ванильным боссом.
 * Загружается JVM только при наличии мода cobblemonraiddens.
 */
object RaidDensCrystalPlacer {

    @Volatile
    private var cachedSetRaidBoss: Method? = null

    fun placeCrystal(level: WorldGenLevel, pos: BlockPos, bossId: ResourceLocation): Boolean {
        val (tier, type) = resolveTierAndType(bossId)

        val state = ModBlocks.RAID_CRYSTAL_BLOCK.value().defaultBlockState()
            .setValue(RaidCrystalBlock.ACTIVE, true)
            .setValue(RaidCrystalBlock.IS_NATURAL, true)
            .setValue(RaidCrystalBlock.CAN_RESET, false)
            .setValue(RaidCrystalBlock.CYCLE_MODE, RaidCycleMode.NONE)
            .setValue(RaidCrystalBlock.RAID_TIER, tier)
            .setValue(RaidCrystalBlock.RAID_TYPE, type)

        if (!level.setBlock(pos, state, 2)) {
            return false
        }

        val blockEntity = level.getBlockEntity(pos) ?: return true
        try {
            val method = cachedSetRaidBoss ?: blockEntity.javaClass
                .getMethod("setRaidBoss", ResourceLocation::class.java, Long::class.javaPrimitiveType)
                .also { cachedSetRaidBoss = it }
            method.invoke(blockEntity, bossId, 0L)
        } catch (_: Throwable) {
            // Игнорируем, если тип BlockEntity не совпал
        }
        return true
    }

    private fun resolveTierAndType(bossId: ResourceLocation): Pair<RaidTier, RaidType> {
        return when (bossId.path) {
            "raid_wither" -> RaidTier.TIER_SIX to RaidType.DARK
            "raid_elder_guardian" -> RaidTier.TIER_SIX to RaidType.WATER
            "raid_warden" -> RaidTier.TIER_SEVEN to RaidType.DARK
            "raid_ender_dragon" -> RaidTier.TIER_SEVEN to RaidType.DRAGON
            else -> RaidTier.TIER_SIX to RaidType.DARK
        }
    }
}
