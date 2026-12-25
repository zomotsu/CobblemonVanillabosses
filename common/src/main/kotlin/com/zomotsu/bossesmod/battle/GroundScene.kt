package com.zomotsu.bossesmod.battle

import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import java.util.UUID

/**
 * Сцены боя на земле. За Визером встаёт огромный алтарь призыва, вокруг — башни чернокамня с огнём душ. От Вардена
 * расползается скалк, за ним поднимается рама портала древнего города, над боем смыкаются рёбра. Вокруг Древнего
 * стража вырастает подводный храм. Это только вид: блоки мира не меняются, после боя всё уходит в землю.
 */
object GroundScene {

    private const val GROW_TICKS = 14
    private const val RADIUS = 11
    private const val DRIFT_TICKS = 40
    private const val WAVE_SPEED = 0.55
    private const val WAVE_EVERY = 70

    /** Переходы цвета, от светлого к тёмному. */
    private val SOUL_WAVE = listOf(Blocks.BLUE_ICE, Blocks.WARPED_WART_BLOCK, Blocks.CYAN_TERRACOTTA)
    private val VOID_WAVE = listOf(Blocks.PEARLESCENT_FROGLIGHT, Blocks.AMETHYST_BLOCK, Blocks.PURPUR_BLOCK)
    private val WAVE = listOf(Blocks.OXIDIZED_COPPER, Blocks.WARPED_WART_BLOCK, Blocks.DARK_PRISMARINE)
    private val PORTAL = listOf(
        Blocks.DIAMOND_BLOCK, Blocks.OXIDIZED_COPPER, Blocks.CYAN_CONCRETE, Blocks.WARPED_WART_BLOCK, Blocks.DARK_PRISMARINE, Blocks.SCULK
    )
    /** Трещина от белого каления до тёмной. */
    private val CRACK = listOf(Blocks.DIAMOND_BLOCK, Blocks.OXIDIZED_COPPER, Blocks.CYAN_CONCRETE, Blocks.WARPED_WART_BLOCK, Blocks.DARK_PRISMARINE)
    private val SOUL_CRACK = listOf(Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.WARPED_WART_BLOCK, Blocks.WARPED_WART_BLOCK, Blocks.CYAN_TERRACOTTA)
    private val VOID_CRACK = listOf(Blocks.PEARLESCENT_FROGLIGHT, Blocks.PEARLESCENT_FROGLIGHT, Blocks.AMETHYST_BLOCK, Blocks.AMETHYST_BLOCK, Blocks.CRYING_OBSIDIAN)
    private const val FALL_TICKS = 9
    private val DEAD = mapOf(
        Blocks.TUBE_CORAL_BLOCK to Blocks.DEAD_TUBE_CORAL_BLOCK, Blocks.BRAIN_CORAL_BLOCK to Blocks.DEAD_BRAIN_CORAL_BLOCK,
        Blocks.BUBBLE_CORAL_BLOCK to Blocks.DEAD_BUBBLE_CORAL_BLOCK, Blocks.FIRE_CORAL_BLOCK to Blocks.DEAD_FIRE_CORAL_BLOCK,
        Blocks.HORN_CORAL_BLOCK to Blocks.DEAD_HORN_CORAL_BLOCK
    )
    private val SEA = listOf(Blocks.SEA_LANTERN, Blocks.DIAMOND_BLOCK, Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE, Blocks.DARK_PRISMARINE)

    /** Часть декорации: появляется через [delay] тиков и вырастает из земли. [drift] — потом парит и медленно крутится. */
    private class Part(
        val delay: Int, var state: BlockState, val foot: Vec3, var offset: Vec3, val scale: Vec3, var yaw: Float,
        var glow: Boolean = false, val drift: Boolean = false, val live: ((Int) -> Block?)? = null
    ) {
        var entity: Entity? = null
        /** Плита пола выпрыгивает столбиком высотой [rise] на тике [hop]. */
        var hop = -1
        var rise = 0.0
        /** Трещина в плите: на каком тике раскалилась. */
        var cracked = -1000
        var painted: Block? = null
        /** Уже ушла в землю. Повторный приказ уйти проиграл бы это движение заново. */
        var sunk = false
        fun folded(): Vec3 = Vec3(scale.x, 0.001, scale.z)
        fun buried(): Vec3 = Vec3(offset.x, 0.0, offset.z)
    }

    /** Светящиеся волны, которые расходятся по полу от точки [from]. */
    private class Pulses(val from: Vec3) {
        val starts = ArrayList<Int>()
        /** Когда босса или цель ударили: портал вспыхивает. */
        var struck = -1000

        /** Номер цвета в волне для этого места, от светлого гребня к тёмному хвосту; -1 — волны здесь нет. */
        fun at(away: Double, ticks: Int): Int {
            for (start in starts) {
                val behind = (ticks - start) * WAVE_SPEED - away
                if (behind >= 0 && behind < WAVE.size) return behind.toInt()
            }
            return -1
        }
    }

    private class Scene(
        val level: ServerLevel, val player: ServerPlayer, val center: Vec3, val parts: List<Part>, val particle: ParticleOptions,
        val pulses: Pulses, val lair: Lair? = null
    ) {
        var ticks = 0
        var endingFor = -1
    }

    /** Арена живёт вместе с боем: пол, столбы и рёбра (от основания к концу), языки пламени и то, что ещё падает. */
    private class Lair(val boss: LivingEntity, val forward: Vec3) {
        val wave = when (boss) { is WitherBoss -> SOUL_WAVE; is EnderDragon -> VOID_WAVE; else -> WAVE }
        val crack = when (boss) { is WitherBoss -> SOUL_CRACK; is EnderDragon -> VOID_CRACK; else -> CRACK }
        /** Чем остаётся треснувшая плита. */
        val scars = when (boss) {
            is WitherBoss -> listOf(Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.COAL_BLOCK)
            is EnderDragon -> listOf(Blocks.CRYING_OBSIDIAN, Blocks.OBSIDIAN)
            else -> listOf(Blocks.CRACKED_DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_BRICKS)
        }
        /** Под водой обломки тонут медленно. */
        val fall = if (boss is ElderGuardian) 26 else FALL_TICKS
        val flames = ArrayList<Part>()
        val corals = ArrayList<Part>()
        val lamps = ArrayList<Part>()
        val floor = ArrayList<Part>()
        val ribs = ArrayList<List<Part>>()
        val falling = ArrayList<Pair<Int, Part>>()
        var stage = 0
        var stageAt = 0
        /** Клетки света в раме портала. */
        val gate = ArrayList<Part>()
        /** Босс умирает: своё сердце арена больше не слушает. */
        var hushed = false
        /** Когда какой части уйти, если арена рушится. */
        val leaving = ArrayList<Pair<Int, Part>>()
        var gone = -1
        val doused = HashSet<Part>()
    }

    private val scenes = LinkedHashMap<UUID, Scene>()

    /** Сколько тиков между ударами сердца: чем меньше здоровья у босса, тем чаще. Клиент считает так же. */
    fun heartbeat(boss: LivingEntity): Int = when (stage(boss)) { 0 -> WAVE_EVERY; 1 -> 54; 2 -> 40; else -> 28 }

    /** Бьёт ли в этот удар сердца молния; сервер и клиент считают одинаково. */
    fun storm(boss: LivingEntity): Boolean {
        val beat = boss.level().gameTime / heartbeat(boss)
        return Math.floorMod(beat * 73428767L xor beat * 912931L, 5L) < 2
    }

    private fun stage(boss: LivingEntity): Int {
        val left = boss.health / boss.maxHealth
        return if (left > 0.75f) 0 else if (left > 0.5f) 1 else if (left > 0.25f) 2 else 3
    }

    fun begin(player: ServerPlayer, boss: LivingEntity) {
        if (!BossesConfig.BATTLE_SCENES.get() || scenes.containsKey(boss.uuid)) return
        val level = player.serverLevel()
        val center = player.position().lerp(boss.position(), 0.5)
        val line = boss.position().subtract(player.position()).multiply(1.0, 0.0, 1.0)
        val forward = if (line.length() < 0.5) Vec3.directionFromRotation(0f, player.yRot) else line.normalize()
        var pulses = Pulses(boss.position())
        val scene = when (boss) {
            is WitherBoss -> Lair(boss, forward).let { lair ->
                Scene(level, player, center, witherParts(level, boss, center, forward, player, pulses, lair), ParticleTypes.SOUL_FIRE_FLAME, pulses, lair)
            }
            is ElderGuardian -> Lair(boss, forward).let { lair ->
                Scene(level, player, center, guardianParts(level, boss, center, forward, pulses, lair), ParticleTypes.BUBBLE, pulses, lair)
            }
            // Остров и шпили ставит DragonScene; здесь только живой пол
            is EnderDragon -> Lair(boss, forward).let { lair ->
                val middle = player.position().add(forward.scale(3.5))
                Scene(level, player, middle, dragonParts(level, middle, player, Pulses(player.position().add(forward.scale(12.0))).also { pulses = it }, lair), ParticleTypes.PORTAL, pulses, lair)
            }
            is Warden -> Lair(boss, forward).let { lair ->
                Scene(level, player, center, wardenParts(level, boss, center, forward, player, pulses, lair), ParticleTypes.SCULK_SOUL, pulses, lair)
            }
            else -> return
        }
        if (scene.parts.isEmpty()) return
        scenes[boss.uuid] = scene
        val sound = when (boss) {
            is Warden -> SoundEvents.SCULK_CATALYST_BLOOM
            is ElderGuardian -> SoundEvents.CONDUIT_ACTIVATE
            is EnderDragon -> SoundEvents.AMETHYST_BLOCK_RESONATE
            else -> SoundEvents.SOUL_ESCAPE.value()
        }
        level.playSound(null, BlockPos.containing(center), sound, SoundSource.HOSTILE, 2f, 0.7f)
    }


    private fun paint(scene: Scene, part: Part) {
        val live = part.live ?: return
        val lair = scene.lair
        val entity = part.entity ?: return
        val lit = crack(lair, scene.ticks - part.cracked) ?: live(scene.ticks)
        if (lit === part.painted) return
        part.painted = lit
        SceneParts.paint(entity, lit?.defaultBlockState() ?: part.state, lit != null || part.glow)
    }

    fun tick() {
        val iterator = scenes.entries.iterator()
        while (iterator.hasNext()) {
            val (bossId, scene) = iterator.next()
            scene.ticks++
            if (scene.endingFor < 0 && !BossBattleManager.isBattleActive(bossId) && scene.ticks > (scene.lair?.gone ?: -1)) {
                scene.endingFor = 0
                scene.parts.forEach { part ->
                    if (!part.sunk) part.entity?.let { SceneParts.morph(it, part.buried(), part.folded(), part.yaw, GROW_TICKS) }
                }
            }
            if (scene.endingFor >= 0) {
                if (++scene.endingFor > GROW_TICKS + 3) {
                    scene.parts.forEach { part -> part.entity?.let(SceneParts::discard) }
                    iterator.remove()
                }
                continue
            }
            val lair = scene.lair
            if (lair == null) {
                if (scene.ticks % WAVE_EVERY == 0) scene.pulses.starts.add(scene.ticks)
            } else {
                live(scene, lair)
            }
            scene.pulses.starts.removeIf { (scene.ticks - it) * WAVE_SPEED > RADIUS * 2.5 }
            if (scene.ticks % 2 == 0) for (part in scene.parts) if (scene.ticks > part.delay + 2) paint(scene, part)
            for (part in scene.parts) {
                if (part.hop >= 0 && !part.sunk) hop(scene, part)
                if (scene.ticks == part.delay) {
                    part.entity = SceneParts.spawn(scene.level, part.foot, part.state, part.buried(), part.folded(), part.yaw, glow = part.glow)
                } else if (scene.ticks == part.delay + 2) {
                    part.entity?.let { SceneParts.morph(it, part.offset, part.scale, part.yaw, GROW_TICKS) }
                } else if (part.drift && scene.ticks > part.delay + GROW_TICKS && (scene.ticks - part.delay) % DRIFT_TICKS == 0 && !part.sunk) {
                    val turn = (scene.ticks - part.delay) / DRIFT_TICKS
                    val bob = if (turn % 2 == 0) 0.45 else -0.45
                    part.entity?.let { SceneParts.morph(it, part.offset.add(0.0, bob, 0.0), part.scale, part.yaw + turn * 50f, DRIFT_TICKS) }
                }
            }
            if (scene.ticks % 5 == 0) {
                repeat(8) {
                    val random = scene.level.random
                    val at = scene.center.add(random.nextGaussian() * 7, 0.4 + random.nextDouble(), random.nextGaussian() * 7)
                    // Частица у самых глаз закрыла бы полэкрана
                    if (at.distanceToSqr(scene.player.position()) > 16) {
                        scene.level.sendParticles(scene.particle, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.01)
                    }
                }
            }
        }
    }

    // ---- Арена отвечает на бой

    /** Раскалённая трещина остывает и остаётся треснувшим камнем. */
    private fun crack(lair: Lair?, age: Int): Block? = if (lair == null || age < 0) null else lair.crack.getOrNull((age + 5) / 9)

    private fun hop(scene: Scene, part: Part) {
        val entity = part.entity ?: return
        if (scene.ticks == part.hop) {
            SceneParts.morph(entity, part.offset, Vec3(part.scale.x, part.rise, part.scale.z), part.yaw, 3)
        } else if (scene.ticks == part.hop + 4) {
            SceneParts.morph(entity, part.offset, part.scale, part.yaw, 7)
            part.hop = -1
        }
    }

    /** Удар пришёлся в точку [at]: пол расходится волной, под целью остаются трещины, от рёбер откалываются куски. */
    fun strike(boss: LivingEntity, at: Vec3, heavy: Boolean) {
        val scene = scenes[boss.uuid] ?: return
        val lair = scene.lair ?: return
        if (scene.endingFor >= 0) return
        val now = scene.ticks
        scene.pulses.struck = now
        val from = if (heavy) at else boss.position()
        val turn = scene.level.random.nextDouble() * 6
        for (part in lair.floor) {
            val away = part.foot.subtract(from).horizontalDistance()
            if (away > 8 || now < part.delay + GROW_TICKS + 3) continue
            if (away > 1.2) {
                part.hop = now + 1 + (away * 0.9).toInt()
                part.rise = (0.75 - away * 0.075) * (0.5 + noise(part.foot.x.toInt(), part.foot.z.toInt()))
            }
            if (!heavy || away > 5.5) continue
            // Трещины идут от цели лучами
            val way = Math.atan2(part.foot.x - from.x, part.foot.z - from.z) + turn
            val ray = Math.abs(Math.sin(way * 2.5 + 0.5 * Math.sin(away * 1.7)))
            if (away < 1.3 || ray < 0.13 + 0.35 / away) {
                part.cracked = now + (away * 0.8).toInt()
                part.state = lair.scars[part.foot.x.toInt() + part.foot.z.toInt() and 1].defaultBlockState()
            }
        }
        for (flame in lair.flames) if (flame !in lair.doused && now > flame.delay + GROW_TICKS + 3 && flame.scale.y > 0.5) {
            flame.hop = now + 1 + (flame.foot.add(flame.offset).subtract(from).horizontalDistance() * 0.3).toInt()
            flame.rise = flame.scale.y * 1.6
        }
        if (heavy) repeat(2) { breakRib(scene, lair) }
        if (boss is EnderDragon) DragonScene.strike(boss)
    }

    /** Босса ранили: портал вздрагивает, от ног Вардена бежит лишняя волна. */
    fun flinch(boss: LivingEntity) {
        val scene = scenes[boss.uuid] ?: return
        if (scene.lair == null || scene.endingFor >= 0) return
        scene.pulses.struck = scene.ticks
        scene.pulses.starts.add(scene.ticks)
    }

    private fun breakRib(scene: Scene, lair: Lair) {
        val random = scene.level.random
        // Обломок не должен упасть игроку на голову
        val ready = lair.ribs.filter { rib ->
            val part = rib.lastOrNull { it.offset.y > 0.01 } ?: return@filter false
            rib.count { it.offset.y > 0.01 } > rib.size - 4 && scene.ticks > part.delay + GROW_TICKS + 3 &&
                landing(lair, part).distanceToSqr(scene.player.position()) > 16
        }
        if (ready.isEmpty()) return
        val part = ready[random.nextInt(ready.size)].last { it.offset.y > 0.01 }
        val entity = part.entity ?: return
        // Огонь на верхушке гаснет, а не падает
        if (part.state.`is`(Blocks.SOUL_FIRE)) {
            part.offset = Vec3(part.offset.x, 0.0, part.offset.z)
            lair.flames.remove(part)
            SceneParts.discard(entity)
            part.entity = null
            return
        }
        val spot = landing(lair, part).subtract(part.foot)
        part.offset = Vec3(spot.x + random.nextGaussian() * 0.4, 0.0, spot.z + random.nextGaussian() * 0.4)
        part.yaw += 40 + random.nextFloat() * 80
        SceneParts.morph(entity, part.offset, part.scale, part.yaw, lair.fall)
        lair.falling.add(scene.ticks + lair.fall to part)
        val top = part.foot.add(0.0, 5.0, 0.0)
        scene.level.playSound(null, top.x, top.y, top.z, part.state.soundType.breakSound, SoundSource.HOSTILE, 2f, 0.5f)
    }

    /** Концы рёбер висят над боем, поэтому обломок падает ближе к основанию; от столба — рядом с ним. */
    private fun landing(lair: Lair, part: Part): Vec3 {
        if (lair.boss is Warden) return part.foot.add(part.offset.x * 0.5, 0.0, part.offset.z * 0.5)
        val angle = part.delay * 2.4
        return part.foot.add(Math.sin(angle) * 2.0, 0.0, Math.cos(angle) * 2.0)
    }

    private fun live(scene: Scene, lair: Lair) {
        val now = scene.ticks
        val level = scene.level
        val boss = lair.boss
        leave(scene, lair)
        if (!lair.hushed && now > 40 && Math.floorMod(level.gameTime, heartbeat(boss).toLong()) == 0L) {
            scene.pulses.starts.add(now)
            when (boss) {
                is Warden -> if (lair.stage > 0) level.playSound(null, boss.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 0.6f + 0.25f * lair.stage, 0.9f)
                // Далёкий гром вслед за молнией на небе
                is WitherBoss -> if (storm(boss)) level.playSound(null, boss.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 0.25f + 0.1f * lair.stage, 0.6f)
                else -> Unit
            }
        }
        lair.falling.removeIf { (tick, part) ->
            if (now < tick) return@removeIf false
            val at = part.foot.add(part.offset)
            level.sendParticles(BlockParticleOption(ParticleTypes.BLOCK, part.state), at.x, at.y + 0.3, at.z, 24, 0.5, 0.3, 0.5, 0.1)
            level.sendParticles(if (boss is ElderGuardian) ParticleTypes.BUBBLE else ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.2, at.z, 3, 0.4, 0.1, 0.4, 0.01)
            level.playSound(null, at.x, at.y, at.z, part.state.soundType.fallSound, SoundSource.HOSTILE, 2f, 0.6f)
            true
        }
        // Раненый босс за один раз меняет арену на одну ступень
        if (!lair.hushed && now > 60 && now > lair.stageAt + 40 && lair.stage < stage(boss)) spread(scene, lair)
    }

    // ---- Арена умирает вместе с боссом

    /** Начался финал: дальше удары сердца отсчитывает [BossFinale]. */
    fun hush(boss: LivingEntity) {
        scenes[boss.uuid]?.lair?.hushed = true
    }

    /** Гаснет треть огней: языки пламени оседают. */
    fun douse(boss: LivingEntity, third: Int) {
        val scene = scenes[boss.uuid] ?: return
        val lair = scene.lair ?: return
        if (scene.endingFor >= 0) return
        val out = lair.flames.filterIndexed { i, _ -> i % 3 == third % 3 }
        for ((i, flame) in out.withIndex()) {
            flame.hop = -1
            lair.leaving.add(scene.ticks + 1 + i to flame)
        }
        lair.doused.addAll(out)
        // Индексы остальных не должны сдвинуться: список чистит [collapse]
    }

    /** Глаз стража моргнул: вместе с ним тухнет четверть фонарей, на последний раз — всё кольцо. */
    fun dim(boss: LivingEntity, step: Int) {
        val scene = scenes[boss.uuid] ?: return
        val lair = scene.lair ?: return
        if (scene.endingFor >= 0) return
        for ((i, lamp) in lair.lamps.withIndex()) if (i % 4 == step % 4) turn(lamp, Blocks.DARK_PRISMARINE)
        if (step >= 3) for (part in scene.parts) if (part.state.`is`(Blocks.SEA_LANTERN)) turn(part, Blocks.DARK_PRISMARINE)
    }

    /** Босс рассыпался: свет в портале схлопывается к середине, по скалку бежит последняя волна и стирает его, рёбра падают. */
    fun collapse(boss: LivingEntity) {
        val scene = scenes[boss.uuid] ?: return
        val lair = scene.lair ?: return
        if (scene.endingFor >= 0) return
        val now = scene.ticks
        scene.pulses.starts.add(now)
        val from = scene.pulses.from
        val known = HashSet<Part>(lair.doused)
        for (flame in lair.flames) if (known.add(flame)) lair.leaving.add(now + 1 to flame)
        for (part in lair.floor) {
            known.add(part)
            lair.leaving.add(now + 5 + (part.foot.subtract(from).horizontalDistance() / WAVE_SPEED).toInt() to part)
        }
        for ((i, rib) in lair.ribs.withIndex()) for ((h, part) in rib.withIndex()) {
            if (part in lair.flames) continue
            known.add(part)
            lair.leaving.add(now + 8 + i * 3 + (rib.size - h) to part)
        }
        val middle = lair.gate.fold(Vec3.ZERO) { sum, part -> sum.add(part.offset) }.scale(1.0 / lair.gate.size.coerceAtLeast(1))
        for (part in lair.gate) {
            known.add(part)
            lair.leaving.add(now + 1 + ((7.2 - part.offset.distanceTo(middle)) * 1.6).toInt().coerceAtLeast(0) to part)
        }
        for (part in scene.parts) if (part !in known) lair.leaving.add(now + 22 + (part.offset.y * 0.8).toInt() to part)
        lair.gone = lair.leaving.maxOf { it.first } + GROW_TICKS
    }

    private fun leave(scene: Scene, lair: Lair) {
        if (lair.leaving.isEmpty()) return
        val middle = lair.gate.fold(Vec3.ZERO) { sum, part -> sum.add(part.offset) }.scale(1.0 / lair.gate.size.coerceAtLeast(1))
        val gate = lair.gate.toHashSet()
        lair.leaving.removeIf { (tick, part) ->
            if (scene.ticks < tick) return@removeIf false
            val entity = part.entity ?: return@removeIf true
            if (part in gate) {
                part.sunk = true
                SceneParts.morph(entity, middle, Vec3(0.02, 0.02, 0.02), part.yaw, 7)
            } else if (part.offset.y > 0.01 && part !in lair.flames && lair.ribs.any { part in it }) {
                val random = scene.level.random
                val spot = landing(lair, part).subtract(part.foot)
                part.offset = Vec3(spot.x + random.nextGaussian() * 0.6, 0.0, spot.z + random.nextGaussian() * 0.6)
                part.yaw += 40 + random.nextFloat() * 120
                SceneParts.morph(entity, part.offset, part.scale, part.yaw, lair.fall)
                if (random.nextInt(4) == 0) lair.falling.add(scene.ticks + lair.fall to part)
            } else {
                // Огонь оседает на месте, даже если горел на башне
                part.sunk = true
                SceneParts.morph(entity, if (part in lair.flames) part.offset else part.buried(), Vec3(0.01, 0.001, 0.01), part.yaw, 9)
            }
            true
        }
    }

    private fun spread(scene: Scene, lair: Lair) {
        lair.stage++
        lair.stageAt = scene.ticks
        scene.pulses.struck = scene.ticks
        val sound = when (lair.boss) {
            is WitherBoss -> { burn(scene, lair); SoundEvents.WITHER_AMBIENT }
            is EnderDragon -> { darken(scene, lair); SoundEvents.ENDER_DRAGON_GROWL }
            is ElderGuardian -> { fade(scene, lair); SoundEvents.CONDUIT_DEACTIVATE }
            else -> { overgrow(scene, lair); SoundEvents.WARDEN_ANGRY }
        }
        scene.level.playSound(null, lair.boss.blockPosition(), sound, SoundSource.HOSTILE, 2f, 0.7f)
    }

    /** Новое кольцо плит за краем пола; [blocks] — из чего они. Возвращает их места. */
    private fun ring(scene: Scene, lair: Lair, blocks: List<Block>): List<Vec3> {
        val stage = lair.stage
        val from = RADIUS - 1.0 + (stage - 1) * 2.4
        val middle = BlockPos.containing(scene.center)
        val reach = Math.ceil(from + 2.4).toInt()
        val feet = ArrayList<Vec3>()
        val taken = lair.floor.mapTo(HashSet()) { it.foot }
        for (dx in -reach..reach) for (dz in -reach..reach) {
            val away = Math.sqrt((dx * dx + dz * dz).toDouble())
            val x = middle.x + dx
            val z = middle.z + dz
            // Жилами, а не сплошным ковром
            if (away < from || away > from + 2.4 || noise(x * 7 + 3, z * 11 + 5) > 0.62 - stage * 0.07) continue
            val foot = surface(scene.level, x, z, scene.player.blockY, 1) ?: continue
            if (!taken.add(foot)) continue
            val block = blocks[(noise(z, x) * blocks.size).toInt()]
            val far = foot.subtract(scene.pulses.from).horizontalDistance()
            val part = Part(scene.ticks + 2 + ((away - from) * 6).toInt() + (noise(z, x) * 8).toInt(), block.defaultBlockState(), foot, Vec3.ZERO, Vec3(1.0, 0.03, 1.0), 0f, live = { ticks ->
                lair.wave.getOrNull(scene.pulses.at(far, ticks))
            })
            (scene.parts as MutableList<Part>).add(part)
            lair.floor.add(part)
            feet.add(foot)
        }
        return feet
    }

    /** Меняет вид декорации на ходу. */
    private fun turn(part: Part, block: Block, glow: Boolean = false) {
        part.state = block.defaultBlockState()
        part.glow = glow
        part.painted = null
        part.entity?.let { SceneParts.paint(it, part.state, glow) }
    }

    /** Земля вокруг Иссушителя выгорает: пепел расползается, на нём занимается огонь душ. */
    private fun burn(scene: Scene, lair: Lair) {
        ring(scene, lair, listOf(Blocks.COAL_BLOCK, Blocks.SOUL_SOIL, Blocks.BLACK_CONCRETE_POWDER))
        val stage = lair.stage
        for (part in lair.floor) if (part.state.`is`(Blocks.SOUL_SAND) || part.state.`is`(Blocks.SOUL_SOIL) || part.state.`is`(Blocks.COARSE_DIRT)) {
            if (noise(part.foot.x.toInt() * 5 + stage, part.foot.z.toInt() * 3) < 0.33) turn(part, if (stage % 2 == 0) Blocks.COAL_BLOCK else Blocks.BLACK_CONCRETE_POWDER)
        }
        val count = 4 + stage * 2
        for (i in 0 until count) {
            val angle = 2 * Math.PI * i / count + stage * 0.7
            val away = 6.0 + i * 3 % 4 + stage
            val foot = foot(scene.level, scene.center.add(Math.sin(angle) * away, 0.0, Math.cos(angle) * away), scene.player.blockY, 2) ?: continue
            if (foot.distanceToSqr(scene.player.position()) < 12 || foot.distanceToSqr(lair.boss.position()) < 9) continue
            val size = 0.9 + i % 3 * 0.35
            val flame = Part(scene.ticks + 4 + i * 3, Blocks.SOUL_FIRE.defaultBlockState(), foot, Vec3.ZERO, Vec3(size, size * 1.2, size), i * 40f, glow = true)
            (scene.parts as MutableList<Part>).add(flame)
            lair.flames.add(flame)
        }
    }

    /** Остров чернеет от края к середине: камень Края становится обсидианом. */
    private fun darken(scene: Scene, lair: Lair) {
        val edge = 9.5 - lair.stage * 2.2
        for (part in lair.floor) {
            if (!part.state.`is`(Blocks.END_STONE)) continue
            val x = part.foot.x.toInt()
            val z = part.foot.z.toInt()
            val away = part.foot.subtract(scene.center).horizontalDistance() + noise(x, z) * 2.5
            if (away > edge) turn(part, if (noise(z * 3, x * 7) < 0.25) Blocks.CRYING_OBSIDIAN else Blocks.OBSIDIAN)
        }
    }

    /** Храм гаснет: фонари тухнут один за другим, кораллы бледнеют. */
    private fun fade(scene: Scene, lair: Lair) {
        for ((i, lamp) in lair.lamps.withIndex()) if (i % 4 == lair.stage) turn(lamp, Blocks.DARK_PRISMARINE)
        for ((i, coral) in lair.corals.withIndex()) if (i % 3 == lair.stage - 1) turn(coral, DEAD[coral.state.block] ?: continue)
        scene.pulses.starts.add(scene.ticks)
    }

    /** Скалк расползается дальше, лезет вверх по рёбрам, из пола встают новые наросты. */
    private fun overgrow(scene: Scene, lair: Lair) {
        val stage = lair.stage
        val now = scene.ticks
        val level = scene.level
        val parts = scene.parts as MutableList<Part>
        val y = scene.player.blockY
        ring(scene, lair, listOf(Blocks.SCULK))
        for (rib in lair.ribs) for ((h, part) in rib.withIndex()) if (h < stage * 3 && noise(h * 5 + stage, rib.hashCode()) < 0.8) {
            part.state = Blocks.SCULK.defaultBlockState()
            part.entity?.let { SceneParts.paint(it, part.state, false) }
        }
        val growths = listOf(Blocks.SCULK_SHRIEKER, Blocks.SCULK_CATALYST, Blocks.SCULK_SENSOR)
        for (i in 0 until 4) {
            val angle = 2 * Math.PI * i / 4 + stage * 0.9
            val foot = foot(level, scene.center.add(Math.sin(angle) * (5.5 + i % 2 * 3), 0.0, Math.cos(angle) * (5.5 + i % 2 * 3)), y, 2) ?: continue
            if (foot.distanceToSqr(scene.player.position()) < 9 || foot.distanceToSqr(lair.boss.position()) < 9) continue
            val size = 1.2 + stage * 0.25
            parts.add(Part(now + 4 + i * 4, growths[(i + stage) % 3].defaultBlockState(), foot, Vec3.ZERO, Vec3(size, size, size), i * 40f + stage * 25, glow = true))
        }
        level.playSound(null, lair.boss.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2.5f, 0.6f)
    }

    /** Игрок вышел: убираем всё сразу, сервер может остановиться следом. */
    fun onPlayerLoggedOut(player: ServerPlayer) {
        scenes.values.removeIf { scene ->
            if (scene.player !== player) return@removeIf false
            scene.parts.forEach { part -> part.entity?.let(SceneParts::discard) }
            true
        }
    }

    private fun noise(x: Int, z: Int): Double = Math.floorMod(x * 73428767 xor z * 912931, 1000) / 1000.0

    /** Точка на поверхности земли в столбце рядом с высотой [y]; null — здесь стена, яма или вода. */
    private fun surface(level: ServerLevel, x: Int, z: Int, y: Int, room: Int, depth: Int = 4, inWater: Boolean = false): Vec3? {
        for (dy in 3 downTo -depth) {
            val pos = BlockPos(x, y + dy, z)
            val below = pos.below()
            if (!level.isLoaded(pos) || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) continue
            val free = (0 until room).all { level.getBlockState(pos.above(it)).getCollisionShape(level, pos.above(it)).isEmpty }
            return if (free && (inWater || level.getFluidState(pos).isEmpty)) Vec3(x + 0.5, pos.y.toDouble(), z + 0.5) else null
        }
        return null
    }

    /** Тонкий слой блоков поверх земли, рваный по краям. */
    private fun carpet(
        level: ServerLevel, from: Vec3, center: Vec3, y: Int, pulses: Pulses?, colours: List<Block> = WAVE, blocks: (Double) -> Block?
    ): List<Part> {
        val middle = BlockPos.containing(center)
        val parts = ArrayList<Part>()
        for (dx in -RADIUS..RADIUS) for (dz in -RADIUS..RADIUS) {
            val x = middle.x + dx
            val z = middle.z + dz
            val noise = noise(x, z)
            if (Math.sqrt((dx * dx + dz * dz).toDouble()) + noise * 2.5 > RADIUS) continue
            // Цвет меняется от середины к краю, граница между цветами рваная
            val block = blocks(Math.sqrt((dx * dx + dz * dz).toDouble()) / RADIUS + (noise(z, x) - 0.5) * 0.3) ?: continue
            val foot = surface(level, x, z, y, 1) ?: continue
            val delay = 2 + (foot.subtract(from).horizontalDistance() * 2.2).toInt()
            // Вспыхивают не все плиты: волна рваная, как руны
            val wave = pulses?.takeIf { noise(x * 3 + 1, z * 5 + 2) < 0.3 }
            val away = foot.subtract(from).horizontalDistance()
            parts.add(Part(delay, block.defaultBlockState(), foot, Vec3.ZERO, Vec3(1.0, 0.03, 1.0), 0f, live = { ticks ->
                if (wave != null) colours.getOrNull(wave.at(away, ticks)) else null
            }))
        }
        return parts
    }

    /** Место для столба рядом с боем; на неровной земле соседние места тоже подходят. */
    private fun foot(level: ServerLevel, at: Vec3, y: Int, room: Int, depth: Int = 4, inWater: Boolean = false): Vec3? =
        surface(level, Math.floor(at.x).toInt(), Math.floor(at.z).toInt(), y, room, depth, inWater)

    /** Обломки, которые парят вокруг боя. */
    private fun floating(center: Vec3, count: Int, from: Double, delay: Int, blocks: List<Block>, glow: Boolean): List<Part> =
        (0 until count).map { i ->
            val angle = 2 * Math.PI * i / count + 0.2
            val away = from + (i * 5 % 7) * 0.8
            val size = 0.5 + (i * 3 % 5) * 0.28
            Part(
                delay + i, blocks[i % blocks.size].defaultBlockState(), center,
                Vec3(Math.sin(angle) * away, 4.0 + (i * 7 % 9) * 0.75, Math.cos(angle) * away),
                Vec3(size, size, size), i * 47f, glow, drift = true
            )
        }

    private fun witherParts(
        level: ServerLevel, boss: WitherBoss, center: Vec3, forward: Vec3, player: ServerPlayer, pulses: Pulses, lair: Lair
    ): List<Part> {
        val y = player.blockY
        val parts = ArrayList(carpet(level, center, center, y, pulses, SOUL_WAVE) { away ->
            when {
                away < 0.2 -> Blocks.POLISHED_BLACKSTONE_BRICKS
                away < 0.42 -> Blocks.BLACKSTONE
                away < 0.66 -> Blocks.SOUL_SOIL
                away < 0.9 -> Blocks.SOUL_SAND
                away < 0.98 -> Blocks.COARSE_DIRT
                else -> null
            }
        })
        lair.floor.addAll(parts)
        val side = Vec3(forward.z, 0.0, -forward.x)
        val yaw = Math.toDegrees(Math.atan2(forward.x, forward.z)).toFloat()
        val stones = listOf(Blocks.BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE)

        // Алтарь призыва за Визером: буква Т из песка душ с тремя черепами, как её ставит игрок, но втрое больше
        val altar = foot(level, boss.position().add(forward.scale(9.0)), y, 1)
        if (altar != null) {
            val size = 3.6
            val cube = Vec3(size, size, size)
            fun block(right: Int, up: Int, block: Block, delay: Int, glow: Boolean = false) = parts.add(Part(
                delay, block.defaultBlockState(), altar, side.scale(right * size).add(0.0, up * size, 0.0), cube, yaw, glow
            ))
            block(0, 0, Blocks.SOUL_SAND, 6)
            for (right in -1..1) block(right, 1, Blocks.SOUL_SAND, 10 + Math.abs(right) * 4)
            for (right in -1..1) parts.add(Part(
                20 + Math.abs(right) * 4, Blocks.WITHER_SKELETON_SKULL.defaultBlockState(), altar,
                side.scale(right * size).add(0.0, 2 * size, 0.0), Vec3(6.7, 6.7, 6.7), yaw, glow = true
            ))
            // Стена огня душ между алтарём и Визером: на её фоне чёрный силуэт хорошо виден. Невысокая, чтобы не слепила
            for (right in -3..3) {
                val tall = 5.0 - Math.abs(right) * 0.8 + right.and(1) * 0.7
                val flame = Part(
                    22 + Math.abs(right) * 3, Blocks.SOUL_FIRE.defaultBlockState(), altar,
                    side.scale(right * 2.0).subtract(forward.scale(3.0 - Math.abs(right) * 0.35)), Vec3(2.2, tall, 2.2), yaw, glow = true
                )
                parts.add(flame)
                lair.flames.add(flame)
            }
        }

        // Башни кругом: дальние выше, сужаются кверху
        val towers = 12
        for (i in 0 until towers) {
            val angle = 2 * Math.PI * (i + 0.5) / towers
            val far = i % 2 == 0
            val at = center.add(Math.sin(angle) * (if (far) 14.0 else 10.0), 0.0, Math.cos(angle) * (if (far) 14.0 else 10.0))
            // Не закрываем алтарь
            if (altar != null && at.distanceToSqr(altar) < 36) continue
            val foot = foot(level, at, y, 3) ?: continue
            val height = if (far) 5 + i * 7 % 3 else 2 + i * 5 % 2
            val base = if (far) 2.6 else 1.6
            val turn = (i * 53 % 40 - 20).toFloat()
            val delay = 8 + i
            var top = 0.0
            val tower = ArrayList<Part>()
            for (h in 0 until height) {
                val width = base * (1 - h * 0.11)
                val tall = width * 0.95
                tower.add(Part(delay + h * 3, stones[(i + h * 3) % 4].defaultBlockState(), foot, Vec3(0.0, top, 0.0), Vec3(width, tall, width), turn + h * 8))
                top += tall
            }
            val rubble = Vec3(base * 0.8, 0.0, 0.3).yRot(i.toFloat())
            parts.add(Part(delay + 4, Blocks.BLACKSTONE.defaultBlockState(), foot, rubble, Vec3(base * 0.6, base * 0.5, base * 0.6), turn + 30))
            val peak = Vec3(0.0, top, 0.0)
            val last = delay + height * 3 + 4
            if (far) {
                tower.add(Part(last, Blocks.SOUL_FIRE.defaultBlockState(), foot, peak, Vec3(1.5, 1.7, 1.5), turn, glow = true).also(lair.flames::add))
            } else {
                tower.add(Part(last, Blocks.WITHER_SKELETON_SKULL.defaultBlockState(), foot, peak, Vec3(2.0, 2.0, 2.0),
                    Math.toDegrees(angle).toFloat(), glow = true))
            }
            parts.addAll(tower)
            lair.ribs.add(tower)
        }
        parts.addAll(floating(center, 16, 9.0, 20, listOf(Blocks.BLACKSTONE, Blocks.GILDED_BLACKSTONE, Blocks.SOUL_SOIL, Blocks.CRYING_OBSIDIAN), false))
        return parts
    }

    private fun wardenParts(
        level: ServerLevel, boss: Warden, center: Vec3, forward: Vec3, player: ServerPlayer, pulses: Pulses, lair: Lair
    ): List<Part> {
        val y = player.blockY
        val parts = ArrayList(carpet(level, boss.position(), center, y, pulses) { away ->
            when {
                away < 0.72 -> Blocks.SCULK
                away < 0.88 -> Blocks.BLACK_CONCRETE_POWDER
                away < 1.0 -> Blocks.DEEPSLATE
                else -> null
            }
        })
        lair.floor.addAll(parts)
        val side = Vec3(forward.z, 0.0, -forward.x)
        val yaw = Math.toDegrees(Math.atan2(forward.x, forward.z)).toFloat()

        // Рама портала из древнего города позади Вардена
        val frame = foot(level, boss.position().add(forward.scale(6.0)), y, 1)
        if (frame != null) {
            val size = 1.5
            val cube = Vec3(size, size, size)
            for (right in -5..5) for (up in 0..6) {
                val edge = Math.abs(right) == 5 || up == 0 || up == 6
                val offset = side.scale(right * size).add(0.0, up * size, 0.0)
                val delay = 6 + up * 3 + Math.abs(right)
                if (edge) {
                    parts.add(Part(delay, Blocks.REINFORCED_DEEPSLATE.defaultBlockState(), frame, offset, cube, yaw))
                }
            }
            // Внутри рамы свет медленно закручивается и гаснет к краям: на нём виден тёмный Варден
            val cell = size / 2
            for (column in 0 until 18) for (row in 0 until 10) {
                val right = (column - 8.5) * cell
                val up = size + row * cell
                val away = Math.hypot(right / 6.75, (up + cell / 2 - 4.6) / 3.9)
                val angle = Math.atan2(up + cell / 2 - 4.6, right)
                val rough = (noise(column, row) - 0.5) * 0.5
                fun colour(ticks: Int): Block {
                    val swirl = 0.75 * Math.sin(angle * 2 + away * 5 - ticks * 0.09)
                    // От удара портал вспыхивает от середины
                    val shock = 2.6 * Math.exp(-(ticks - pulses.struck).coerceAtLeast(0) / 9.0)
                    return PORTAL[(away * 5.0 + swirl + rough - shock).toInt().coerceIn(0, PORTAL.size - 1)]
                }
                lair.gate.add(Part(
                    14 + row * 2 + Math.abs(column - 8) / 2, colour(0).defaultBlockState(), frame,
                    side.scale(right).add(0.0, up, 0.0).add(forward.scale(0.3)), Vec3(cell, cell, 0.2), yaw, glow = true, live = ::colour
                ))
            }
            parts.addAll(lair.gate)
            for (hand in intArrayOf(-1, 1)) {
                parts.add(Part(30, Blocks.SOUL_LANTERN.defaultBlockState(), frame, side.scale(hand * 5 * size).add(0.0, 7 * size, 0.0), Vec3(2.2, 2.2, 2.2), yaw, glow = true))
            }
        }

        // Рёбра двумя рядами вдоль боя, почти смыкаются над головой
        val segments = 13
        for (row in 0..3) for (hand in intArrayOf(-1, 1)) {
            val at = center.add(forward.scale(row * 4.2 - 7.5)).add(side.scale(hand * 9.0))
            val foot = foot(level, at, y, 3) ?: continue
            val rib = ArrayList<Part>()
            for (h in 0 until segments) {
                // Дуга в четверть круга; куски перекрываются, чтобы ребро не распадалось
                val angle = h * 0.5 * Math.PI / segments
                val width = 1.5 - h * 0.07
                val inward = side.scale(-hand * 7.6 * (1 - Math.cos(angle)))
                rib.add(Part(
                    12 + (3 - row) * 5 + h * 2, Blocks.BONE_BLOCK.defaultBlockState(), foot,
                    Vec3(inward.x, 8.0 * Math.sin(angle), inward.z), Vec3(width, width, width), yaw
                ))
            }
            parts.addAll(rib)
            lair.ribs.add(rib)
        }
        val growths = listOf(Blocks.SCULK_CATALYST, Blocks.SCULK_SHRIEKER, Blocks.SCULK_SENSOR)
        for (i in 0 until 9) {
            val angle = 2 * Math.PI * i / 9 + 0.3
            val away = 5.0 + (i * 4 % 5)
            val foot = foot(level, center.add(Math.sin(angle) * away, 0.0, Math.cos(angle) * away), y, 2) ?: continue
            if (foot.distanceToSqr(player.position()) < 6 || foot.distanceToSqr(boss.position()) < 6) continue
            val size = 1.0 + (i % 3) * 0.35
            parts.add(Part(26 + i * 3, growths[i % 3].defaultBlockState(), foot, Vec3.ZERO, Vec3(size, size, size), i * 35f, glow = true))
        }
        parts.addAll(floating(center, 12, 8.0, 30, listOf(Blocks.SCULK, Blocks.DEEPSLATE_TILES, Blocks.SCULK_CATALYST), false))
        return parts
    }

    /** Пол острова: плиты поверх камня Края, по ним бегут волны и трещины. */
    private fun dragonParts(level: ServerLevel, center: Vec3, player: ServerPlayer, pulses: Pulses, lair: Lair): List<Part> {
        val parts = ArrayList(carpet(level, center, center, player.blockY, pulses, VOID_WAVE) { Blocks.END_STONE })
        lair.floor.addAll(parts)
        return parts
    }

    /** Подводный храм: кольцо колонн с морскими фонарями, кораллы и большое светящееся кольцо позади стража. */
    private fun guardianParts(level: ServerLevel, boss: ElderGuardian, center: Vec3, forward: Vec3, pulses: Pulses, lair: Lair): List<Part> {
        val parts = ArrayList<Part>()
        val y = Math.floor(minOf(center.y, boss.y)).toInt()
        val side = Vec3(forward.z, 0.0, -forward.x)
        val yaw = Math.toDegrees(Math.atan2(forward.x, forward.z)).toFloat()
        val stones = listOf(Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE, Blocks.DARK_PRISMARINE)

        // Кольцо стоит в воде само, пол ему не нужен
        val heart = boss.boundingBox.center.add(forward.scale(4.0))
        val ring = 28
        for (i in 0 until ring) {
            val angle = 2 * Math.PI * i / ring
            val lamp = i % 7 == 0
            val size = if (lamp) 1.5 else 1.05
            parts.add(Part(
                4 + i, (if (lamp) Blocks.SEA_LANTERN else stones[i % 3]).defaultBlockState(), heart,
                side.scale(Math.sin(angle) * 4.6).add(0.0, Math.cos(angle) * 4.6 - size / 2, 0.0), Vec3(size, size, size), yaw, glow = true,
                // Два огня бегут по кольцу, за каждым тянется гаснущий след
                live = { ticks ->
                    // От удара кольцо вспыхивает целиком, у раненого стража огни мечутся быстрее
                    val shock = ticks - pulses.struck
                    if (lamp || lair.hushed) null else if (shock in 0..14) SEA.getOrNull(shock / 3) else SEA.getOrNull(Math.floorMod(ticks / (3 - lair.stage.coerceAtMost(2)) - i, ring / 2))
                }
            ))
        }

        val columns = 12
        for (i in 0 until columns) {
            val angle = 2 * Math.PI * (i + 0.5) / columns
            val foot = foot(level, center.add(Math.sin(angle) * 11.0, 0.0, Math.cos(angle) * 11.0), y, 2, 16, true) ?: continue
            val height = 4 + i * 5 % 4
            val turn = Math.toDegrees(angle).toFloat()
            parts.add(Part(8 + i, Blocks.DARK_PRISMARINE.defaultBlockState(), foot, Vec3.ZERO, Vec3(2.0, 0.6, 2.0), turn))
            val column = ArrayList<Part>()
            for (h in 0 until height) {
                // Снизу тёмные, к фонарю светлее
                val stone = when { h * 3 < height -> Blocks.DARK_PRISMARINE; h * 3 < height * 2 -> Blocks.PRISMARINE; else -> Blocks.PRISMARINE_BRICKS }
                column.add(Part(10 + i + h * 3, stone.defaultBlockState(), foot, Vec3(0.0, 0.6 + h * 1.3, 0.0), Vec3(1.3, 1.3, 1.3), turn))
            }
            val top = 0.6 + height * 1.3
            column.add(Part(14 + i + height * 3, Blocks.SEA_LANTERN.defaultBlockState(), foot, Vec3(0.0, top, 0.0), Vec3(1.5, 1.5, 1.5), turn, glow = true).also(lair.lamps::add))
            column.add(Part(16 + i + height * 3, Blocks.DARK_PRISMARINE.defaultBlockState(), foot, Vec3(0.0, top + 1.5, 0.0), Vec3(2.0, 0.5, 2.0), turn))
            parts.addAll(column)
            lair.ribs.add(column)
        }

        val corals = listOf(Blocks.TUBE_CORAL_BLOCK, Blocks.BRAIN_CORAL_BLOCK, Blocks.BUBBLE_CORAL_BLOCK, Blocks.FIRE_CORAL_BLOCK, Blocks.HORN_CORAL_BLOCK)
        for (i in 0 until 14) {
            val angle = 2 * Math.PI * i / 14 + 0.4
            val away = 6.5 + (i * 3 % 5) * 0.7
            val foot = foot(level, center.add(Math.sin(angle) * away, 0.0, Math.cos(angle) * away), y, 1, 16, true) ?: continue
            for (h in 0..i % 3) {
                val size = 1.1 - h * 0.25
                parts.add(Part(20 + i + h * 4, corals[i % 5].defaultBlockState(), foot, Vec3(h * 0.25, h * 0.85, h * 0.15).yRot(i.toFloat()), Vec3(size, size, size), i * 31f + h * 25, glow = true).also(lair.corals::add))
            }
        }
        return parts
    }
}
