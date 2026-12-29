package com.zomotsu.bossesmod.client

import net.minecraft.client.model.EntityModel
import net.minecraft.client.model.HierarchicalModel
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import com.mojang.blaze3d.vertex.PoseStack
import com.zomotsu.bossesmod.battle.BossKind
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Где сейчас части тела босса. Берётся из кости модели, когда её рисуют, поэтому эффект качается вместе с телом.
 * Хранится смещение от ног босса: шейдеры рисуют мир ещё и для теней, со своей матрицей.
 */
object BossBones {

    /** Точка на теле и куда она смотрит. */
    class Spot(val at: Vec3, val way: Vec3)

    /** Точки относительно ног босса: у Вардена грудь и кулаки, у Иссушителя рёбра и пасти (средняя, правая, левая), у стража глаз и концы шипов, у Дракона пасть и глаза. */
    private class Seen(val spots: List<Spot>, val tick: Int)

    private val seen = HashMap<Int, Seen>()
    private val base = Matrix4f()

    fun reset() = seen.clear()

    /** До поворотов модели: начало координат у ног босса. */
    @JvmStatic
    fun begin(poseStack: PoseStack) {
        base.set(poseStack.last().pose())
    }

    /** Кладёт движение атаки поверх позы модели. Зовётся и для второй оболочки Иссушителя, его брони. */
    @JvmStatic
    fun pose(entity: Entity, model: EntityModel<*>, partialTick: Float) {
        val root = (model as? HierarchicalModel<*>)?.root() ?: return
        val current = BossAnimations.current(entity, partialTick)
        if (entity is Warden && wardenBody(root) != null) {
            current?.let { (pose, t) -> WardenPoses.apply(root, pose, t) }
        } else if (entity is WitherBoss && WitherPoses.fits(root)) {
            WitherPoses.apply(root, current?.first, current?.second ?: 0.0)
        } else if (entity is ElderGuardian && GuardianPoses.fits(root)) {
            GuardianPoses.apply(root, current?.first, current?.second ?: 0.0)
        }
    }

    // Чужая модель может быть устроена иначе, тогда работает запасной расчёт
    private fun wardenBody(root: ModelPart): ModelPart? =
        if (root.hasChild("bone") && root.getChild("bone").hasChild("body")) root.getChild("bone").getChild("body") else null

    /** Модель уже приняла позу этого кадра. */
    @JvmStatic
    fun capture(entity: LivingEntity, model: EntityModel<*>, poseStack: PoseStack, partialTick: Float) {
        pose(entity, model, partialTick)
        val root = (model as? HierarchicalModel<*>)?.root() ?: return
        fun spot(path: List<ModelPart>, x: Float, y: Float, z: Float, way: Vector3f = Vector3f(0f, 0f, -1f)) = spot(poseStack, path, x, y, z, way)
        val body = if (entity is Warden) wardenBody(root) else null
        val spots = when {
            body != null -> {
                val path = listOf(root, root.getChild("bone"), body)
                // Между рёбрами, чуть впереди груди
                listOf(spot(path, 0f, -4f, -5f)) + listOf("right_arm", "left_arm").filter(body::hasChild).map { spot(path + body.getChild(it), 0f, 26f, 0f) }
            }
            entity is WitherBoss && WitherPoses.fits(root) -> listOf(
                spot(listOf(root, root.getChild("ribcage")), 1.5f, 5f, -2f), spot(listOf(root, root.getChild("center_head")), 0f, 1f, -5f),
                spot(listOf(root, root.getChild("right_head")), -1f, 0f, -5f), spot(listOf(root, root.getChild("left_head")), -1f, 0f, -5f)
            )
            entity is ElderGuardian && GuardianPoses.fits(root) -> {
                val head = root.getChild("head")
                val eye = head.getChild("eye")
                listOf(spot(listOf(root, head), eye.x, 16f, -9.5f)) + (0 until 12).map { i ->
                    val spike = head.getChild("spike$i")
                    val way = GuardianPoses.way(i)
                    spot(listOf(root, head), spike.x + way.x * 4.5f, spike.y + way.y * 4.5f, spike.z + way.z * 4.5f, way)
                }
            }
            else -> return
        }
        remember(entity, spots)
    }

    /** Точка [x], [y], [z] (в пикселях модели) на части, до которой ведёт [path]. */
    private fun spot(poseStack: PoseStack, path: List<ModelPart>, x: Float, y: Float, z: Float, way: Vector3f = Vector3f(0f, 0f, -1f)): Spot {
        poseStack.pushPose()
        path.forEach { it.translateAndRotate(poseStack) }
        val matrix = Matrix4f(base).invert().mul(poseStack.last().pose())
        poseStack.popPose()
        return Spot(Vec3(matrix.transformPosition(Vector3f(x / 16, y / 16, z / 16))), Vec3(matrix.transformDirection(Vector3f(way)).normalize()))
    }

    /** Дракон рисует голову сам, без общей позы модели: между челюстями и оба глаза. */
    @JvmStatic
    fun captureDragon(entity: LivingEntity, head: ModelPart, poseStack: PoseStack) =
        remember(entity, listOf(spot(poseStack, listOf(head), 0f, 6f, -21f), spot(poseStack, listOf(head), 5f, -3f, -11f), spot(poseStack, listOf(head), -5f, -3f, -11f)))

    private fun remember(entity: LivingEntity, spots: List<Spot>) {
        if (spots.any { !it.at.length().isFinite() || !it.way.length().isFinite() }) return
        seen[entity.id] = Seen(spots, entity.tickCount)
    }

    /** Свежие точки босса, если он в кадре. */
    private fun fresh(boss: LivingEntity, count: Int): List<Spot>? =
        seen[boss.id]?.takeIf { it.spots.size == count && boss.tickCount - it.tick in 0..5 }?.spots?.map { Spot(boss.position().add(it.at), it.way) }

    /** Оба кулака Вардена. */
    fun fists(boss: LivingEntity): List<Vec3> {
        fresh(boss, 3)?.let { spots -> return spots.drop(1).map { it.at } }
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return listOf(-0.8, 0.8).map { boss.position().add(way.scale(1.1)).add(-way.z * it, 0.0, way.x * it) }
    }

    /** Пасти Иссушителя: средняя, правая, левая. */
    fun heads(boss: LivingEntity): List<Spot> {
        fresh(boss, 4)?.let { return it.drop(1) }
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return listOf(0.0, 1.1, -1.1).map { Spot(boss.position().add(way.scale(0.6)).add(-way.z * it, if (it == 0.0) 2.9 else 2.5, way.x * it), way) }
    }

    /** Глаза Дракона. */
    fun eyes(boss: LivingEntity): List<Vec3> {
        fresh(boss, 3)?.let { spots -> return spots.drop(1).map { it.at } }
        val mouth = chest(boss)
        val side = Vec3(-mouth.way.z, 0.0, mouth.way.x)
        return listOf(-0.3, 0.3).map { mouth.at.add(side.scale(it)).add(0.0, 0.5, 0.0) }
    }

    /** Концы двенадцати шипов стража и куда они торчат. */
    fun spikes(boss: LivingEntity): List<Spot> {
        fresh(boss, 13)?.let { return it.drop(1) }
        val turn = Math.toRadians(180.0 - boss.yBodyRot).toFloat()
        return (0 until 12).map { i ->
            val way = GuardianPoses.way(i).let { Vec3(-it.x.toDouble(), -it.y.toDouble(), it.z.toDouble()).yRot(turn) }
            Spot(boss.position().add(0.0, boss.bbHeight / 2.0, 0.0).add(way.scale(1.9)), way)
        }
    }

    /** Грудь Вардена, рёбра Иссушителя, глаз стража или пасть Дракона. */
    fun chest(boss: LivingEntity): Spot {
        seen[boss.id]?.takeIf { boss.tickCount - it.tick in 0..5 }?.spots?.first()?.let { return Spot(boss.position().add(it.at), it.way) }
        // Босс не в кадре: считаем по повороту тела
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        // Дракон летит в сторону, обратную своему углу
        if (boss is EnderDragon) return Spot(boss.position().add(way.scale(-7.5)).add(0.0, 1.2, 0.0), way.scale(-1.0))
        if (BossKind.of(boss) == BossKind.DRAGON) return Spot(boss.position().add(way.scale(7.5)).add(0.0, 1.2 + RaidDummies.HOVER, 0.0), way)
        return Spot(boss.position().add(way.scale(0.35)).add(0.0, boss.bbHeight * 0.55, 0.0), way)
    }
}
