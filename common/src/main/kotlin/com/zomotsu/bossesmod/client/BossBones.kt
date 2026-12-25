package com.zomotsu.bossesmod.client

import net.minecraft.client.model.EntityModel
import net.minecraft.client.model.WardenModel
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import com.mojang.blaze3d.vertex.PoseStack
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Где сейчас части тела босса. Берётся из кости модели, когда её рисуют, поэтому эффект качается вместе с телом.
 * Хранится смещение от ног босса: шейдеры рисуют мир ещё и для теней, со своей матрицей.
 */
object BossBones {

    /** Точка на теле и куда она смотрит. */
    class Spot(val at: Vec3, val way: Vec3)

    private class Seen(val offset: Vec3, val way: Vec3, val fists: List<Vec3>, val tick: Int)

    private val chests = HashMap<Int, Seen>()
    private val base = Matrix4f()

    fun reset() = chests.clear()

    /** До поворотов модели: начало координат у ног босса. */
    @JvmStatic
    fun begin(poseStack: PoseStack) {
        base.set(poseStack.last().pose())
    }

    /** Модель уже приняла позу этого кадра. */
    @JvmStatic
    fun capture(entity: LivingEntity, model: EntityModel<*>, poseStack: PoseStack, partialTick: Float) {
        if (entity !is Warden || model !is WardenModel<*>) return
        val root = model.root()
        // Чужая модель может быть устроена иначе, тогда работает запасной расчёт
        if (!root.hasChild("bone") || !root.getChild("bone").hasChild("body")) return
        BossAnimations.current(entity, partialTick)?.let { (pose, t) -> WardenPoses.apply(root, pose, t) }
        poseStack.pushPose()
        root.translateAndRotate(poseStack)
        root.getChild("bone").translateAndRotate(poseStack)
        val body = root.getChild("bone").getChild("body")
        body.translateAndRotate(poseStack)
        val home = Matrix4f(base).invert()
        val matrix = Matrix4f(home).mul(poseStack.last().pose())
        val fists = listOf("right_arm", "left_arm").filter(body::hasChild).map { name ->
            poseStack.pushPose()
            body.getChild(name).translateAndRotate(poseStack)
            val fist = Matrix4f(home).mul(poseStack.last().pose()).transformPosition(Vector3f(0f, 26f / 16, 0f))
            poseStack.popPose()
            Vec3(fist)
        }
        poseStack.popPose()
        // Между рёбрами, чуть впереди груди
        val chest = matrix.transformPosition(Vector3f(0f, -4f / 16, -5f / 16))
        val way = matrix.transformDirection(Vector3f(0f, 0f, -1f)).normalize()
        if (!chest.isFinite || !way.isFinite) return
        chests[entity.id] = Seen(Vec3(chest), Vec3(way), fists, entity.tickCount)
    }

    /** Оба кулака. */
    fun fists(boss: LivingEntity): List<Vec3> {
        val seen = chests[boss.id]
        if (seen != null && seen.fists.size == 2 && boss.tickCount - seen.tick in 0..5) return seen.fists.map(boss.position()::add)
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return listOf(-0.8, 0.8).map { boss.position().add(way.scale(1.1)).add(-way.z * it, 0.0, way.x * it) }
    }

    fun chest(boss: LivingEntity): Spot {
        val seen = chests[boss.id]
        if (seen != null && boss.tickCount - seen.tick in 0..5) return Spot(boss.position().add(seen.offset), seen.way)
        // Босс не в кадре: считаем по повороту тела
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return Spot(boss.position().add(way.scale(0.35)).add(0.0, boss.bbHeight * 0.55, 0.0), way)
    }
}
