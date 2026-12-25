package com.zomotsu.bossesmod.battle

import com.zomotsu.bossesmod.mixin.BlockDisplayInvoker
import com.zomotsu.bossesmod.mixin.DisplayInvoker
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.FloatTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.Brightness
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.AbstractSkullBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID

/**
 * Декорации сцен боя: сущности BlockDisplay. Они не сталкиваются ни с кем и не меняют мир. Если сервер упал посреди
 * боя, сохранённые декорации узнаются по метке и убираются, когда загрузятся.
 */
object SceneParts {

    private const val TAG = "cobblemon_vanilla_bosses_scene"

    private val live = HashSet<UUID>()
    private val stale = ArrayList<Entity>()

    /**
     * Блок размером [scale] с нижним центром в точке [pos] + [offset], повёрнутый на [yaw] градусов.
     * Без [state] получается невидимая сущность. [glideTicks] — за сколько тиков клиент сглаживает её движение.
     * [glow] — светится в темноте.
     */
    fun spawn(
        level: ServerLevel,
        pos: Vec3,
        state: BlockState?,
        offset: Vec3 = Vec3.ZERO,
        scale: Vec3 = Vec3(1.0, 1.0, 1.0),
        yaw: Float = 0f,
        glideTicks: Int = 0,
        glow: Boolean = false
    ): Entity? = create(level, pos, state, glideTicks, glow) { transformation(offset, scale, yaw, centered = it) }

    /** Воксель атаки: блок размером [scale] с серединой в точке [pos], повёрнутый как угодно. */
    fun spawnCube(level: ServerLevel, pos: Vec3, state: BlockState, scale: Vec3, rotation: Quaternionf, glideTicks: Int = 1): Entity? =
        create(level, pos, state, glideTicks, true) { cube(scale, rotation) }

    private fun create(
        level: ServerLevel, pos: Vec3, state: BlockState?, glideTicks: Int, glow: Boolean, transform: (Boolean) -> CompoundTag
    ): Entity? {
        val type = if (state?.block is AbstractSkullBlock) EntityType.ITEM_DISPLAY else EntityType.BLOCK_DISPLAY
        val entity = type.create(level) ?: return null
        val tag = CompoundTag()
        tag.putInt("teleport_duration", glideTicks)
        if (state != null && state.block is AbstractSkullBlock) {
            // BlockDisplay не рисует черепа, а ItemDisplay рисует
            tag.put("item", ItemStack(state.block).save(level.registryAccess()))
            tag.put("transformation", transform(true))
        } else if (state != null) {
            tag.put("block_state", NbtUtils.writeBlockState(state))
            tag.put("transformation", transform(false))
        }
        if (glow) tag.put("brightness", CompoundTag().apply { putInt("block", 15); putInt("sky", 15) })
        entity.load(tag)
        entity.moveTo(pos.x, pos.y, pos.z, 0f, 0f)
        entity.addTag(TAG)
        live.add(entity.uuid)
        level.addFreshEntity(entity)
        return entity
    }

    /** Невидимая цель размером с покемона. */
    fun decoy(level: ServerLevel, pos: Vec3, width: Float, height: Float): Entity? {
        val entity = EntityType.INTERACTION.create(level) ?: return null
        entity.load(CompoundTag().apply { putFloat("width", width); putFloat("height", height) })
        entity.moveTo(pos.x, pos.y, pos.z, 0f, 0f)
        entity.refreshDimensions()
        entity.addTag(TAG)
        live.add(entity.uuid)
        level.addFreshEntity(entity)
        return entity
    }

    /** Плавно меняет размер и место блока за [ticks] тиков. */
    fun morph(entity: Entity, offset: Vec3, scale: Vec3, yaw: Float, ticks: Int) =
        morph(entity, transformation(offset, scale, yaw, entity is Display.ItemDisplay), ticks)

    fun morphCube(entity: Entity, scale: Vec3, rotation: Quaternionf, ticks: Int) = morph(entity, cube(scale, rotation), ticks)

    /** То же, но блок ещё и поворачивается как угодно; [middle] — его середина. */
    fun swing(entity: Entity, middle: Vec3, scale: Vec3, rotation: Quaternionf, ticks: Int) = morph(entity, cube(scale, rotation, middle), ticks)

    private fun morph(entity: Entity, transformation: CompoundTag, ticks: Int) {
        // У BlockDisplay нет открытых сеттеров, поэтому через NBT
        val tag = entity.saveWithoutId(CompoundTag())
        tag.put("transformation", transformation)
        tag.putInt("interpolation_duration", ticks)
        tag.putInt("start_interpolation", 0)
        entity.load(tag)
    }

    /** Меняет блок на ходу: так цвет переливается и бежит волной. */
    fun paint(entity: Entity, state: BlockState, glow: Boolean) {
        (entity as? BlockDisplayInvoker)?.`bossesmod$setBlockState`(state)
        (entity as? DisplayInvoker)?.`bossesmod$setBrightness`(if (glow) Brightness.FULL_BRIGHT else null)
    }

    fun discard(entity: Entity) {
        live.remove(entity.uuid)
        entity.discard()
    }

    private fun transformation(offset: Vec3, scale: Vec3, yaw: Float, centered: Boolean = false): CompoundTag {
        val half = Math.toRadians(yaw.toDouble()) / 2
        // Поворот идёт вокруг угла блока; сдвигаем так, чтобы на месте остался центр
        // Предмет и так рисуется вокруг своей середины
        val center = if (centered) Vec3(0.0, -scale.y / 2, 0.0) else Vec3(scale.x / 2, 0.0, scale.z / 2).yRot((half * 2).toFloat())
        return CompoundTag().apply {
            put("translation", floats(offset.x - center.x, offset.y - center.y, offset.z - center.z))
            put("scale", floats(scale.x, scale.y, scale.z))
            put("left_rotation", floats(0.0, Math.sin(half), 0.0, Math.cos(half)))
            put("right_rotation", floats(0.0, 0.0, 0.0, 1.0))
        }
    }

    private fun cube(scale: Vec3, rotation: Quaternionf, middle: Vec3 = Vec3.ZERO): CompoundTag {
        val center = rotation.transform(Vector3f((scale.x / 2).toFloat(), (scale.y / 2).toFloat(), (scale.z / 2).toFloat()))
        return CompoundTag().apply {
            put("translation", floats(middle.x - center.x, middle.y - center.y, middle.z - center.z))
            put("scale", floats(scale.x, scale.y, scale.z))
            put("left_rotation", floats(rotation.x.toDouble(), rotation.y.toDouble(), rotation.z.toDouble(), rotation.w.toDouble()))
            put("right_rotation", floats(0.0, 0.0, 0.0, 1.0))
        }
    }

    private fun floats(vararg values: Double) = ListTag().apply { values.forEach { add(FloatTag.valueOf(it.toFloat())) } }

    fun isPart(entity: Entity): Boolean = TAG in entity.tags

    fun onEntityJoinLevel(entity: Entity) {
        if (isPart(entity) && entity.uuid !in live) stale.add(entity)
    }

    fun tick() {
        stale.forEach { it.discard() }
        stale.clear()
    }
}
