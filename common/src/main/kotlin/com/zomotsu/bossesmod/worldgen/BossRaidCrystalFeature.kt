package com.zomotsu.bossesmod.worldgen

import com.zomotsu.bossesmod.compat.raiddens.RaidDensCrystalPlacer
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.WorldGenRegion
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.WorldGenLevel
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext
import com.zomotsu.bossesmod.Platform

class BossRaidCrystalFeature : Feature<BossRaidCrystalConfig>(BossRaidCrystalConfig.CODEC) {

    companion object {
        // Предвычисленные чанки-кандидаты в кольце 25..75 блоков от (0, 0) на главном острове Энда.
        // Из них по сиду мира выбирается ровно 1 чанк, чтобы на острове всегда был максимум 1 кристалл.
        private val END_ISLAND_CHUNK_CANDIDATES: List<ChunkPos> = buildList {
            for (cx in -4..4) {
                for (cz in -4..4) {
                    val centerX = cx * 16 + 8
                    val centerZ = cz * 16 + 8
                    val distSq = centerX * centerX + centerZ * centerZ
                    if (distSq in (25 * 25)..(75 * 75)) {
                        add(ChunkPos(cx, cz))
                    }
                }
            }
        }
    }

    override fun place(context: FeaturePlaceContext<BossRaidCrystalConfig>): Boolean {
        if (!Platform.get().isModLoaded("cobblemonraiddens")) {
            return false
        }

        val level = context.level()
        if (level.isClientSide) return false

        val config = context.config()
        if (!BossUtils.isBossRaidEnabled(config.bossId)) {
            return false
        }

        val random = context.random()
        val origin = context.origin()
        val isWorldGen = level is WorldGenRegion

        // При ручном вызове /place feature (ServerLevel, не WorldGenRegion) пропускаем сетку и шанс,
        // чтобы фичу можно было свободно тестировать в любой точке.
        if (isWorldGen) {
            val chunkX = origin.x shr 4
            val chunkZ = origin.z shr 4
            val seed = level.seed

            val allowedInChunk = when (config.mode) {
                "end_island" -> isSelectedEndIslandChunk(seed, chunkX, chunkZ)
                "plains" -> isSelectedCellChunk(seed, chunkX, chunkZ, 16, config.mode.hashCode())
                "deep_dark" -> isSelectedCellChunk(seed, chunkX, chunkZ, 12, config.mode.hashCode())
                "ocean" -> isSelectedCellChunk(seed, chunkX, chunkZ, 12, config.mode.hashCode())
                else -> false
            }
            if (!allowedInChunk) {
                return false
            }

            val chance = when (config.mode) {
                "plains" -> BossesConfig.WITHER_PLAINS_SPAWN_CHANCE.get()
                "deep_dark" -> BossesConfig.WARDEN_DEEP_DARK_SPAWN_CHANCE.get()
                "end_island" -> BossesConfig.ENDER_DRAGON_END_SPAWN_CHANCE.get()
                "ocean" -> BossesConfig.ELDER_GUARDIAN_OCEAN_SPAWN_CHANCE.get()
                else -> 0.0
            }
            if (chance <= 0.0 || random.nextDouble() >= chance) {
                return false
            }
        }

        val targetPos = when (config.mode) {
            "plains" -> findSurfaceSpot(level, origin)
            "deep_dark" -> findUndergroundFloor(level, origin)
            "end_island" -> findEndIslandSpot(level, origin, isWorldGen)
            "ocean" -> findOceanFloorSpot(level, origin)
            else -> null
        } ?: return false

        return RaidDensCrystalPlacer.placeCrystal(level, targetPos, config.bossId)
    }

    private fun isSelectedEndIslandChunk(seed: Long, chunkX: Int, chunkZ: Int): Boolean {
        val mixed = mix64(seed xor 0x454E445F44524147L)
        val idx = ((mixed ushr 1) % END_ISLAND_CHUNK_CANDIDATES.size.toLong()).toInt()
        val chosen = END_ISLAND_CHUNK_CANDIDATES[idx]
        return chunkX == chosen.x && chunkZ == chosen.z
    }

    private fun isSelectedCellChunk(seed: Long, chunkX: Int, chunkZ: Int, cellSize: Int, salt: Int): Boolean {
        val cellX = Math.floorDiv(chunkX, cellSize)
        val cellZ = Math.floorDiv(chunkZ, cellSize)
        val hash = mix64(
            seed xor
                (cellX.toLong() * -7046029254386353131L) xor
                (cellZ.toLong() * -4658895280553007687L) xor
                salt.toLong()
        )
        val chosenLocalX = ((hash ushr 1) % cellSize.toLong()).toInt()
        val chosenLocalZ = ((mix64(hash) ushr 1) % cellSize.toLong()).toInt()
        return Math.floorMod(chunkX, cellSize) == chosenLocalX &&
            Math.floorMod(chunkZ, cellSize) == chosenLocalZ
    }

    private fun mix64(zInput: Long): Long {
        var z = zInput + -7046029254386353131L
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }

    private fun findSurfaceSpot(level: WorldGenLevel, origin: BlockPos): BlockPos? {
        val y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.x, origin.z)
        val pos = BlockPos(origin.x, y, origin.z)
        if (level.isOutsideBuildHeight(pos) || !level.isEmptyBlock(pos)) return null
        if (!hasClearanceAbove(level, pos, 2)) return null
        val below = pos.below()
        val belowState = level.getBlockState(below)
        if (!belowState.isFaceSturdy(level, below, Direction.UP)) return null
        return pos
    }

    private fun findEndIslandSpot(level: WorldGenLevel, origin: BlockPos, isWorldGen: Boolean): BlockPos? {
        // Сначала пробуем саму точку origin, а в единственном чанке worldgen при неудаче (например, обсидиановый столб)
        // перебираем несколько смещений внутри того же чанка с поиском твёрдого end_stone.
        tryEndIslandColumn(level, origin.x, origin.z, requireEndStone = false)?.let { return it }
        if (!isWorldGen) return null

        val chunkStartX = (origin.x shr 4) shl 4
        val chunkStartZ = (origin.z shr 4) shl 4
        for (dx in 2..14 step 3) {
            for (dz in 2..14 step 3) {
                tryEndIslandColumn(level, chunkStartX + dx, chunkStartZ + dz, requireEndStone = true)
                    ?.let { return it }
            }
        }
        return null
    }

    private fun tryEndIslandColumn(
        level: WorldGenLevel,
        x: Int,
        z: Int,
        requireEndStone: Boolean
    ): BlockPos? {
        val distSq = x.toLong() * x + z.toLong() * z
        if (distSq > 120L * 120L) return null

        val y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z)
        if (y <= 40) return null
        val pos = BlockPos(x, y, z)
        if (!level.isEmptyBlock(pos) || !hasClearanceAbove(level, pos, 2)) return null
        val below = pos.below()
        val belowState = level.getBlockState(below)
        if (requireEndStone && !belowState.`is`(Blocks.END_STONE)) return null
        if (!belowState.isFaceSturdy(level, below, Direction.UP)) return null
        return pos
    }

    private fun findUndergroundFloor(level: WorldGenLevel, origin: BlockPos): BlockPos? {
        val mutable = BlockPos.MutableBlockPos(origin.x, 16, origin.z)
        for (y in 16 downTo -55) {
            mutable.setY(y)
            if (!level.isEmptyBlock(mutable)) continue
            val below = mutable.below()
            val belowState = level.getBlockState(below)
            if (!belowState.isFaceSturdy(level, below, Direction.UP)) continue
            if (hasClearanceAbove(level, mutable, 3)) {
                return mutable.immutable()
            }
        }
        return null
    }

    private fun findOceanFloorSpot(level: WorldGenLevel, origin: BlockPos): BlockPos? {
        val y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, origin.x, origin.z)
        val pos = BlockPos(origin.x, y, origin.z)
        if (level.isOutsideBuildHeight(pos)) return null
        val currentState = level.getBlockState(pos)
        if (!currentState.isAir && !currentState.`is`(Blocks.WATER)) return null
        val below = pos.below()
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return null
        return pos
    }

    private fun hasClearanceAbove(level: WorldGenLevel, pos: BlockPos, blocks: Int): Boolean {
        val check = BlockPos.MutableBlockPos(pos.x, pos.y, pos.z)
        for (i in 1..blocks) {
            check.setY(pos.y + i)
            if (level.isOutsideBuildHeight(check) || !level.isEmptyBlock(check)) {
                return false
            }
        }
        return true
    }
}
