package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import java.util.UUID

/**
 * Сцена боя с Эндер Драконом: под игроком вырастает островок Края и поднимает его на высоту дракона, бой идёт там,
 * после боя островок опускает игрока на прежнее место.
 *
 * В движении островок составлен из BlockDisplay, которые едут на одной невидимой сущности вместе с игроком. На время
 * боя он из настоящих блоков, чтобы на нём стояли и игрок, и покемоны. Блоки и место возврата записаны в [Saved]:
 * после падения сервера посреди боя островок убирается, когда игрок зайдёт снова.
 */
object DragonScene {

    private const val RISE_TICKS = 60
    private const val DESCEND_TICKS = 50
    private const val WAIT_TICKS = 60
    private const val MIN_LIFT = 10
    private const val MAX_LIFT = 60
    /** Дракон чуть выше игрока: покемон не закрывает его, а луч виден целиком. */
    const val DRAGON_ABOVE = 2.5
    /** Небо Края само затемняет всё вдали, поэтому цвета светлые. Цвета луны от середины к краю, на каком расстоянии от середины они сменяются, и кратеры: место и радиус. */
    private val MOON = listOf(
        Blocks.SNOW_BLOCK, Blocks.PEARLESCENT_FROGLIGHT, Blocks.CHERRY_PLANKS, Blocks.PINK_CONCRETE, Blocks.MAGENTA_CONCRETE, Blocks.PURPLE_CONCRETE
    )
    /** Чем становится цвет луны, когда она гаснет. */
    private val DARK = mapOf(
        Blocks.SNOW_BLOCK to Blocks.MAGENTA_CONCRETE, Blocks.PEARLESCENT_FROGLIGHT to Blocks.MAGENTA_CONCRETE, Blocks.CHERRY_PLANKS to Blocks.PURPLE_CONCRETE,
        Blocks.PINK_CONCRETE to Blocks.PURPLE_CONCRETE, Blocks.MAGENTA_CONCRETE to Blocks.PURPLE_TERRACOTTA, Blocks.PURPLE_CONCRETE to Blocks.OBSIDIAN
    )
    private val MOON_STEPS = doubleArrayOf(0.22, 0.42, 0.58, 0.74, 0.9)
    private val CRATERS = listOf(Triple(-5, 3, 1.6), Triple(4, 5, 2.1), Triple(6, -2, 1.2), Triple(-3, -5, 1.9), Triple(-7, -1, 1.1), Triple(2, -7, 1.2))

    private const val DRAGON_DISTANCE = 20.0
    /** Луна: насколько она позади дракона, высота её середины над островком, сторона клетки и сколько рядов от середины до края. */
    const val MOON_BEHIND = 12.0
    const val MOON_UP = 5.0
    const val CELL = 1.4
    const val MOON_ROWS = 9
    /** Когда после раскола осколки луны осыпаются и сколько падают. */
    private const val CRUMBLE = 30
    private const val CRUMBLE_TICKS = 34
    /** После финала островок опускается медленнее, под звёздами. */
    private const val GENTLE_TICKS = 100

    /** Перед какой клеткой ряда [row] луна раскалывается, минус половина: неровный шов рядом с серединой. */
    fun seam(row: Int): Double = Math.floorMod(row * 5 + row / 2, 4) - 1.5

    private class Piece(val entity: Entity, val offset: Vec3, val scale: Vec3, val yaw: Float, val block: Block)
    private const val FALL_TICKS = 34

    private enum class Phase { RISING, BATTLE, WAITING, DESCENDING }

    private class Scene(
        val player: ServerPlayer,
        val level: ServerLevel,
        val dragon: EnderDragon,
        val lead: UUID?,
        /** Где игрок стоял и куда вернётся. */
        val ground: Vec3,
        /** Где он стоит во время боя. */
        val top: Vec3,
        val blocks: List<BlockPos>,
        /** Невидимый свет над островком: в Крае темно. */
        val lights: List<BlockPos>,
        val forward: Vec3,
        val dragonFrom: Vec3,
        val dragonTo: Vec3,
        val dragonYawFrom: Float,
        val dragonYawTo: Float
    ) {
        var phase = Phase.RISING
        var ticks = 0
        var root: Entity? = null
        val stones = ArrayList<Entity>()
        /** Шпили на краях островка: куски снизу вверх. */
        val spires = ArrayList<ArrayList<Piece>>()
        val falling = ArrayList<Pair<Int, Entity>>()
        var clock = 0
        var placed = false
        /** Куски луны слева (-1) и справа (1) от шва. */
        val moon = ArrayList<Pair<Piece, Int>>()
        /** Когда луна раскололась; -1 — цела. */
        var shattered = -1
    }

    private val scenes = LinkedHashMap<UUID, Scene>()

    /** Дракона двигает сцена, его собственный ИИ в это время не работает (EnderDragonMixin). */
    @JvmStatic
    fun controls(dragon: LivingEntity): Boolean =
        scenes.values.any { it.dragon === dragon && (it.phase == Phase.RISING || it.phase == Phase.BATTLE) }

    /** Сцена идёт, но боя ещё или уже нет: новый бой начать нельзя, урона нет. */
    fun isMoving(entity: LivingEntity): Boolean =
        scenes.values.any { (it.player === entity || it.phase == Phase.RISING && it.dragon === entity) && it.phase != Phase.BATTLE }

    /** Начинает подъём; бой начнётся наверху. false — места для сцены нет, бой начинается как обычно. */
    fun begin(player: ServerPlayer, dragon: EnderDragon, lead: UUID?): Boolean {
        if (!BossesConfig.BATTLE_SCENES.get() || player.isPassenger || scenes.containsKey(player.uuid)) return false
        val level = player.serverLevel()
        val ground = player.position()
        val lift = (dragon.y - ground.y).coerceIn(MIN_LIFT.toDouble(), MAX_LIFT.toDouble())
        val top = Vec3(ground.x, Mth.floor(ground.y + lift).toDouble(), ground.z)
        if (top.y + 10 >= level.maxBuildHeight) return false

        val column = AABB(ground.x - 0.4, ground.y + 0.1, ground.z - 0.4, ground.x + 0.4, top.y + 3, ground.z + 0.4)
        val shaft = AABB(ground.x - 4, ground.y + 5, ground.z - 4, ground.x + 4, top.y + 4, ground.z + 4)
        if (level.getBlockCollisions(player, column).any() || level.getBlockCollisions(player, shaft).any()) return false

        val toDragon = dragon.position().subtract(ground)
        val yaw = if (toDragon.horizontalDistance() < 1) player.yRot
            else Math.toDegrees(Math.atan2(-toDragon.x, toDragon.z)).toFloat()
        for (turn in intArrayOf(0, 30, -30, 60, -60, 90, -90, 135, -135, 180)) {
            val forward = Vec3.directionFromRotation(0f, yaw + turn)
            val dragonTo = top.add(forward.scale(DRAGON_DISTANCE)).add(0.0, DRAGON_ABOVE, 0.0)
            val room = AABB.ofSize(dragonTo.add(0.0, 4.0, 0.0), 12.0, 7.0, 12.0)
            if (!level.isLoaded(BlockPos.containing(dragonTo)) || level.getBlockCollisions(dragon, room).any()) continue
            val blocks = island(BlockPos.containing(top).below(), forward)
            if (blocks.any { !level.getBlockState(it).isAir || !level.getBlockState(it.above(3)).isAir }) continue

            val solid = blocks.toHashSet()
            val lights = blocks.filter { it.y == Mth.floor(top.y) - 1 && Math.floorMod(it.x, 4) == 0 && Math.floorMod(it.z, 4) == 0 }
                .map { it.above(4) }.filter { it !in solid && level.getBlockState(it).isAir }

            // Голова дракона смотрит в сторону, обратную обычному углу сущности
            val dragonYaw = Math.toDegrees(Math.atan2(-forward.x, forward.z)).toFloat()
            val scene = Scene(
                player, level, dragon, lead, ground, top, blocks, lights, forward, dragon.position(), dragonTo, dragon.yRot, dragonYaw
            )
            scenes[player.uuid] = scene
            Saved.of(level.server).put(player.uuid, Saved.Entry(level.dimension(), ground, blocks + lights))
            dragon.phaseManager.setPhase(EnderDragonPhase.HOLDING_PATTERN)
            dragon.deltaMovement = Vec3.ZERO
            mount(scene, ground)
            level.playSound(null, player.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2f, 0.9f)
            return true
        }
        return false
    }

    /** Островок вытянут к дракону: впереди игрока стоит его покемон. */
    private fun island(center: BlockPos, forward: Vec3): List<BlockPos> {
        val blocks = ArrayList<BlockPos>()
        for (dx in -12..12) for (dz in -12..12) {
            val along = dx * forward.x + dz * forward.z
            val side = dx * forward.z - dz * forward.x
            val rough = Math.floorMod(dx * 7919 + dz * 104729 + dx * dz * 31, 11) / 11.0 * 0.22
            val away = Math.sqrt(Mth.square((along - 3.5) / 7.6) + Mth.square(side / 5.6)) + rough
            val underPlayer = dx in -1..1 && dz in -1..1
            for (depth in 0..3) if (away < 1.05 - depth * 0.27 || depth == 0 && underPlayer) blocks.add(center.offset(dx, -depth, dz))
        }
        return blocks
    }

    fun tick(server: MinecraftServer) {
        for (scene in scenes.values.toList()) {
            val player = scene.player
            if (!player.isAlive || player.hasDisconnected() || player.level() !== scene.level) {
                end(scene)
                continue
            }
            scene.ticks++
            scene.clock++
            scene.falling.removeIf { (tick, entity) -> (scene.clock >= tick).also { if (it) SceneParts.discard(entity) } }
            if (scene.shattered >= 0 && scene.clock == scene.shattered + CRUMBLE) crumble(scene)
            when (scene.phase) {
                Phase.RISING -> rise(scene)
                Phase.BATTLE -> {
                    if (scene.ticks == 3) dropStones(scene)
                    if (BossBattleManager.getActiveBattleByPlayer(player) == null && !BossFinale.isRunning(scene.dragon.uuid)) {
                        next(scene, Phase.WAITING)
                    } else {
                        keepOnIsland(scene)
                    }
                }
                Phase.WAITING -> {
                    keepOnIsland(scene)
                    if (scene.ticks >= WAIT_TICKS) {
                        // Покемоны не должны упасть вместе с камнем
                        for (pokemon in player.party()) if (pokemon.entity?.position()?.let { it.distanceTo(scene.top) < 16 } == true) pokemon.recall()
                        removeBlocks(scene)
                        val root = scene.root
                        // Разбитое не чинится: к прежним декорациям возвращаются только камни
                        if (scene.shattered >= 0 && root != null) lay(scene, root) else mount(scene, scene.top)
                        next(scene, Phase.DESCENDING)
                    }
                }
                Phase.DESCENDING -> {
                    val descend = if (scene.shattered >= 0) GENTLE_TICKS else DESCEND_TICKS
                    if (scene.ticks == 2 || scene.ticks == 5) player.displayClientMessage(Component.empty(), true)
                    ride(scene, scene.top.lerp(scene.ground, ease(scene.ticks, descend)))
                    if (scene.ticks >= descend) {
                        end(scene, returnToGround = true)
                    }
                }
            }
        }
    }

    private fun rise(scene: Scene) {
        val dragon = scene.dragon
        if (!dragon.isAlive || dragon.isRemoved) {
            end(scene, returnToGround = true)
            return
        }
        val part = ease(scene.ticks, RISE_TICKS)
        ride(scene, scene.ground.lerp(scene.top, part))
        val pos = scene.dragonFrom.lerp(scene.dragonTo, part)
        dragon.moveTo(pos.x, pos.y, pos.z, Mth.rotLerp(part.toFloat(), scene.dragonYawFrom, scene.dragonYawTo), 0f)
        // Позже посадки: иначе клиент перекроет надпись подсказкой, как слезть
        if (scene.ticks == 2 || scene.ticks == 5) {
            scene.player.displayClientMessage(Component.translatable("cobblemon_vanilla_bosses.battle.dragon_lifts"), true)
        }
        if (scene.ticks < RISE_TICKS) return

        val player = scene.player
        for (block in scene.blocks) scene.level.setBlock(block, Blocks.END_STONE.defaultBlockState(), Block.UPDATE_CLIENTS)
        for (light in scene.lights) scene.level.setBlock(light, Blocks.LIGHT.defaultBlockState(), Block.UPDATE_CLIENTS)
        scene.placed = true
        player.stopRiding()
        player.teleportTo(scene.top.x, scene.top.y, scene.top.z)
        player.resetFallDistance()
        next(scene, Phase.BATTLE)
        // Если бой не начался, на следующем тике сцена увидит это и опустит игрока
        if (BossBattleManager.startBattle(player, dragon, scene.lead, silent = true, scene = false)) GroundScene.begin(player, dragon)
    }

    /** Удар дракона сотрясает остров: верхушка одного из шпилей срывается в пустоту. */
    fun strike(dragon: LivingEntity) {
        val scene = scenes.values.firstOrNull { it.dragon === dragon && it.phase == Phase.BATTLE } ?: return
        val random = scene.level.random
        val spire = scene.spires.filter { it.size > 2 }.let { if (it.isEmpty()) return else it[random.nextInt(it.size)] }
        // Кристалл и его сердцевина летят вместе с верхним камнем
        repeat(if (spire.size > 4) 3 else 1) {
            val piece = spire.removeAt(spire.size - 1)
            val out = Vec3(piece.offset.x, 0.0, piece.offset.z).normalize().scale(4.0 + random.nextDouble() * 2)
            SceneParts.morph(piece.entity, piece.offset.add(out).subtract(0.0, 34.0, 0.0), piece.scale, piece.yaw + 160, FALL_TICKS)
            scene.falling.add(scene.clock + FALL_TICKS to piece.entity)
        }
        scene.level.playSound(null, scene.player.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.HOSTILE, 2f, 0.5f)
    }

    /** Куда островок опустит игрока. */
    fun ground(player: ServerPlayer): Vec3? = scenes[player.uuid]?.ground

    /** Дракон рассыпался: луна за ним гаснет и раскалывается, половины заваливаются в стороны. */
    fun shatter(dragon: LivingEntity) {
        val scene = scenes.values.firstOrNull { it.dragon === dragon } ?: return
        if (scene.moon.isEmpty()) return
        scene.shattered = scene.clock
        // Шпили срываются по одному, вслед за луной
        repeat(2) { strike(dragon) }
        val forward = scene.forward
        val side = Vec3(forward.z, 0.0, -forward.x)
        val foot = forward.scale(DRAGON_DISTANCE + MOON_BEHIND).add(0.0, MOON_UP - MOON_ROWS * CELL, 0.0)
        for ((piece, half) in scene.moon) {
            // Крен вокруг оси, что смотрит на дракона: левая половина падает влево, правая вправо
            val roll = Quaternionf().rotationAxis(Math.toRadians(-13.0 * half).toFloat(), forward.x.toFloat(), 0f, forward.z.toFloat())
            val middle = piece.offset.add(0.0, piece.scale.y / 2, 0.0).subtract(foot)
            val turned = Vec3(roll.transform(middle.toVector3f()))
            SceneParts.paint(piece.entity, DARK.getValue(piece.block).defaultBlockState(), true)
            SceneParts.swing(
                piece.entity, foot.add(turned).add(side.scale(2.6 * half)).subtract(0.0, 1.5, 0.0), piece.scale,
                roll.mul(Quaternionf().rotationY(Math.toRadians(piece.yaw.toDouble()).toFloat())), CRUMBLE - 1
            )
        }
    }

    /** Половины луны осыпаются в пустоту. */
    private fun crumble(scene: Scene) {
        val random = scene.level.random
        for ((piece, half) in scene.moon) {
            val side = Vec3(scene.forward.z, 0.0, -scene.forward.x).scale(half * (5.0 + random.nextDouble() * 5))
            val turn = Quaternionf().rotationXYZ(random.nextFloat() * 3, random.nextFloat() * 3, random.nextFloat() * 3)
            SceneParts.swing(piece.entity, piece.offset.add(side).subtract(0.0, 34.0 + random.nextDouble() * 22, 0.0), piece.scale.scale(0.35), turn, CRUMBLE_TICKS)
            scene.falling.add(scene.clock + CRUMBLE_TICKS to piece.entity)
        }
        scene.moon.clear()
    }

    private fun next(scene: Scene, phase: Phase) {
        scene.phase = phase
        scene.ticks = 0
    }

    private fun ease(ticks: Int, of: Int): Double {
        val t = (ticks.toDouble() / of).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    /** Игрок упал или ушёл с островка: возвращаем, иначе он разобьётся. */
    private fun keepOnIsland(scene: Scene) {
        val away = scene.player.position().subtract(scene.top)
        if (away.y < -2.0 || away.horizontalDistance() > 14) {
            scene.player.teleportTo(scene.top.x, scene.top.y, scene.top.z)
            scene.player.resetFallDistance()
        }
    }

    /** Собирает островок из BlockDisplay под ногами игрока в точке [feet] и сажает игрока на него. */
    private fun mount(scene: Scene, feet: Vec3) {
        dropRoot(scene)
        val at = feet.add(0.0, ROOT_HEIGHT, 0.0)
        val root = SceneParts.spawn(scene.level, at, null, glideTicks = 3) ?: return
        scene.root = root
        lay(scene, root)
        decorate(scene, root, at)
        ride(scene, feet)
    }

    /** Камни островка на невидимой сущности [root]. */
    private fun lay(scene: Scene, root: Entity) {
        val solid = scene.blocks.toHashSet()
        for (block in scene.blocks) {
            if (Direction.entries.all { block.relative(it) in solid }) continue
            val offset = Vec3.atBottomCenterOf(block).subtract(scene.top).subtract(0.0, ROOT_HEIGHT, 0.0)
            val part = SceneParts.spawn(scene.level, root.position(), Blocks.END_STONE.defaultBlockState(), offset, glideTicks = 3) ?: continue
            part.startRiding(root, true)
            scene.stones.add(part)
        }
    }

    /** Обсидиановые шпили с кристаллами по краям островка и обломки, летящие рядом. Они едут вместе с ним. */
    private fun decorate(scene: Scene, root: Entity, at: Vec3) {
        fun part(block: Block, offset: Vec3, scale: Vec3, yaw: Float, glow: Boolean, spire: ArrayList<Piece>? = null, half: Int = 0) {
            val place = offset.subtract(0.0, ROOT_HEIGHT, 0.0)
            val entity = SceneParts.spawn(scene.level, at, block.defaultBlockState(), place, scale, yaw, glideTicks = 3, glow = glow) ?: return
            entity.startRiding(root, true)
            val piece = Piece(entity, place, scale, yaw, block)
            spire?.add(piece)
            if (half != 0) scene.moon.add(piece to half)
        }
        val forward = scene.forward
        val side = Vec3(forward.z, 0.0, -forward.x)
        fun at(along: Double, right: Double, up: Double) = forward.scale(along).add(side.scale(right)).add(0.0, up, 0.0)

        // Вперёд, между игроком и драконом, шпили не ставим
        val spires = listOf(8.5 to 4.6, 4.5 to 6.2, 0.0 to 5.6, -3.2 to 3.0)
        for ((i, spire) in spires.withIndex()) for (hand in intArrayOf(-1, 1)) {
            val (along, right) = spire
            val height = 3 + (i * 2 + (hand + 1) / 2) % 3
            var top = -1.5
            val pieces = ArrayList<Piece>()
            scene.spires.add(pieces)
            for (h in 0 until height) {
                val width = 1.5 - h * 0.2
                // Снизу чёрные, к кристаллу светлее
                val block = when (height - h) { 1 -> Blocks.AMETHYST_BLOCK; 2 -> Blocks.CRYING_OBSIDIAN; else -> Blocks.OBSIDIAN }
                part(block, at(along, right * hand, top), Vec3(width, 1.5, width), i * 25f + h * 12, false, pieces)
                top += 1.5
            }
            part(Blocks.MAGENTA_STAINED_GLASS, at(along, right * hand, top + 0.5), Vec3(1.1, 1.1, 1.1), 45f, true, pieces)
            part(Blocks.PEARLESCENT_FROGLIGHT, at(along, right * hand, top + 0.8), Vec3(0.5, 0.5, 0.5), 20f, true, pieces)
        }
        for (i in 0 until 6) {
            // Не ставим прямо перед драконом и за спиной игрока
            if (i % 3 == 0) continue
            val angle = i * 1.05
            part(Blocks.END_ROD, at(3.0 + Math.cos(angle) * 6.2, Math.sin(angle) * 4.4, 0.0), Vec3(1.0, 1.3, 1.0), 0f, true)
        }
        // Пурпурная луна позади дракона: на чёрном небе Края его самого не видно
        val moonYaw = Math.toDegrees(Math.atan2(forward.x, forward.z)).toFloat()
        // Свет гаснет от середины к краю; соседние клетки одного цвета в ряду сливаются в один блок
        val moon = MOON_ROWS
        val cell = CELL
        fun colour(column: Int, row: Int): Block? {
            val away = Math.hypot(column.toDouble(), row.toDouble()) / (moon + 0.4)
            if (away > 1) return null
            val rough = (Math.floorMod(column * 7919 xor row * 104729, 97) / 97.0 - 0.5) * 0.16
            val crater = CRATERS.any { (x, y, size) -> Math.hypot((column - x).toDouble(), (row - y).toDouble()) < size }
            val step = MOON_STEPS.count { away + rough > it } + if (crater) 1 else 0
            return MOON[step.coerceAtMost(MOON.size - 1)]
        }
        for (row in -moon..moon) {
            var from = -moon
            while (from <= moon) {
                val block = colour(from, row)
                var to = from
                // Через шов клетки не сливаются: по нему луна расколется
                val seam = Math.floor(seam(row)).toInt()
                while (to < moon && to != seam && colour(to + 1, row) === block) to++
                if (block != null) part(
                    block, at(DRAGON_DISTANCE + MOON_BEHIND, (from + to) / 2.0 * cell, MOON_UP + row * cell), Vec3((to - from + 1) * cell, cell, 0.6), moonYaw, true,
                    half = if (to <= seam) -1 else 1
                )
                from = to + 1
            }
        }
        // Обломки Края вокруг
        val rocks = listOf(Blocks.END_STONE, Blocks.PURPUR_BLOCK, Blocks.END_STONE, Blocks.OBSIDIAN)
        for (i in 0 until 14) {
            val angle = 2 * Math.PI * i / 14 + 0.3
            // Перед драконом просвет
            if (Math.cos(angle) > 0.86) continue
            val away = 12.0 + i * 5 % 7
            val size = 1.0 + (i * 3 % 4) * 0.55
            val middle = at(3.0 + Math.cos(angle) * away, Math.sin(angle) * away, -3.0 + i * 7 % 9)
            part(rocks[i % 4], middle, Vec3(size * 1.5, size, size * 1.5), i * 40f, false)
            part(rocks[i % 4], middle.subtract(0.0, size * 0.7, 0.0), Vec3(size * 0.9, size * 0.8, size * 0.9), i * 40f + 30, false)
            if (i % 3 == 0) part(Blocks.CHORUS_FLOWER, middle.add(0.0, size, 0.0), Vec3(1.0, 1.0, 1.0), i * 20f, true)
        }
    }

    /** На время боя камень островка настоящий, а шпили и обломки остаются декорацией. */
    private fun dropStones(scene: Scene) {
        scene.stones.forEach(SceneParts::discard)
        scene.stones.clear()
    }

    /** Игрок сидит на сущности на столько ниже её точки (Player.DEFAULT_VEHICLE_ATTACHMENT). */
    private const val ROOT_HEIGHT = 0.6

    private fun ride(scene: Scene, feet: Vec3) {
        val root = scene.root ?: return
        root.setPos(feet.x, feet.y + ROOT_HEIGHT, feet.z)
        val player = scene.player
        if (player.vehicle !== root) player.startRiding(root, true)
        player.resetFallDistance()
        if (scene.ticks % 4 == 0) {
            scene.level.sendParticles(
                BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.END_STONE.defaultBlockState()),
                feet.x, feet.y - 3, feet.z, 6, 2.0, 0.4, 2.0, 0.0
            )
        }
    }

    private fun dropRoot(scene: Scene) {
        val root = scene.root ?: return
        scene.root = null
        scene.stones.clear()
        scene.spires.clear()
        scene.moon.clear()
        scene.falling.clear()
        root.passengers.toList().forEach { if (it is ServerPlayer) it.stopRiding() else SceneParts.discard(it) }
        SceneParts.discard(root)
    }

    private fun removeBlocks(scene: Scene) {
        if (!scene.placed) return
        scene.placed = false
        removeBlocks(scene.level, scene.blocks + scene.lights)
    }

    private fun removeBlocks(level: ServerLevel, blocks: List<BlockPos>) {
        for (pos in blocks) {
            val state = level.getBlockState(pos)
            if (state.`is`(Blocks.END_STONE) || state.`is`(Blocks.LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS)
        }
    }

    private fun end(scene: Scene, returnToGround: Boolean = false) {
        scenes.remove(scene.player.uuid)
        removeBlocks(scene)
        dropRoot(scene)
        if (returnToGround) {
            scene.player.teleportTo(scene.ground.x, scene.ground.y, scene.ground.z)
            scene.player.resetFallDistance()
        }
        // Погибший посреди сцены возродится сам, возвращать его некуда
        Saved.of(scene.level.server).remove(scene.player.uuid)
    }

    /** Игрок выходит: он сохранится на земле, а не в воздухе. */
    fun onPlayerLoggedOut(player: ServerPlayer) {
        val scene = scenes[player.uuid] ?: return
        val here = player.isAlive && player.level() === scene.level
        end(scene)
        if (here) player.moveTo(scene.ground.x, scene.ground.y, scene.ground.z)
    }

    /** Сервер упал посреди сцены: убираем островок и ставим игрока на землю. */
    fun onPlayerLoggedIn(player: ServerPlayer) {
        if (scenes.containsKey(player.uuid)) return
        val saved = Saved.of(player.server)
        val entry = saved.remove(player.uuid) ?: return
        val level = player.server.getLevel(entry.dimension) ?: return
        removeBlocks(level, entry.blocks)
        if (player.level() === level) {
            player.stopRiding()
            player.teleportTo(entry.ground.x, entry.ground.y, entry.ground.z)
            player.resetFallDistance()
        }
        CobblemonVanillaBosses.LOGGER.info("[BossBattle] Removed the island left by an interrupted dragon battle")
    }

    /** Незаконченные сцены: какие блоки убрать и куда вернуть игрока. */
    class Saved : SavedData() {
        class Entry(val dimension: ResourceKey<Level>, val ground: Vec3, val blocks: List<BlockPos>)

        private val entries = HashMap<UUID, Entry>()

        fun put(player: UUID, entry: Entry) {
            entries[player] = entry
            setDirty()
        }

        fun remove(player: UUID): Entry? = entries.remove(player)?.also { setDirty() }

        override fun save(tag: CompoundTag, registries: HolderLookup.Provider): CompoundTag {
            val list = ListTag()
            for ((player, entry) in entries) {
                list.add(CompoundTag().apply {
                    putUUID("player", player)
                    putString("dimension", entry.dimension.location().toString())
                    putDouble("x", entry.ground.x)
                    putDouble("y", entry.ground.y)
                    putDouble("z", entry.ground.z)
                    putLongArray("blocks", entry.blocks.map { it.asLong() })
                })
            }
            tag.put("scenes", list)
            return tag
        }

        companion object {
            private fun load(tag: CompoundTag): Saved {
                val saved = Saved()
                for (item in tag.getList("scenes", 10)) {
                    item as CompoundTag
                    saved.entries[item.getUUID("player")] = Entry(
                        ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(item.getString("dimension"))),
                        Vec3(item.getDouble("x"), item.getDouble("y"), item.getDouble("z")),
                        item.getLongArray("blocks").map { BlockPos.of(it) }
                    )
                }
                return saved
            }

            fun of(server: MinecraftServer): Saved = server.overworld().dataStorage.computeIfAbsent(
                Factory({ Saved() }, { tag, _ -> load(tag) }, net.minecraft.util.datafix.DataFixTypes.LEVEL),
                "cobblemon_vanilla_bosses_scenes"
            )
        }
    }
}
