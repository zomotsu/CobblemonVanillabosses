package com.zomotsu.bossesmod.client

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.zomotsu.bossesmod.battle.BossKind
import com.zomotsu.bossesmod.battle.BossPose
import net.minecraft.world.entity.AnimationState
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.warden.Warden

/**
 * Модель босса рейда рисует кукла, а сущность в мире — покемон. Боссу, которому сервер прислал движение, кукла служит
 * телом: получает его номер и место, поэтому движения и эффекты боссов мира работают и на ней. Обычные рейды движений
 * не присылают, и там кукла стоит как раньше.
 */
object RaidDummies {

    /** Рёв, который ещё идёт: движение ROAR короче ванильной анимации. */
    private const val ROAR_TICKS = 84

    /** Номер босса -> когда он заревел; -1000 — не ревёт. */
    private val moving = HashMap<Int, Int>()

    fun reset() = moving.clear()

    fun onPose(boss: PokemonEntity, pose: BossPose) {
        if (pose == BossPose.HURT && boss.id in moving) return
        moving[boss.id] = if (pose == BossPose.ROAR) boss.tickCount else -1000
    }

    /** Насколько поднята модель Дракона: на своём месте он задевал бы крыльями пол. */
    const val HOVER = 1.6

    @JvmStatic
    fun isActor(entity: Entity): Boolean = entity.id in moving

    /**
     * Дракон хранит свой поворот в позвоночнике, а заполняет его только ИИ. У куклы и у двойника ИИ нет, и они смотрели бы
     * всегда на север. false — у этого Дракона ИИ был, и позвоночник настоящий.
     */
    fun straighten(dragon: EnderDragon): Boolean {
        if (dragon.posPointer >= 0) return false
        for (place in dragon.positions) {
            place[0] = dragon.yRot.toDouble()
            place[1] = dragon.y
        }
        return true
    }

    /** Готовит куклу [dummy] к кадру. true — она двигается, и её размер уже задан. */
    @JvmStatic
    fun prepare(dummy: LivingEntity, source: PokemonEntity, partialTick: Float): Boolean {
        val kind = BossKind.of(dummy) ?: return false
        val roared = moving[source.id]
        val moves = roared != null
        dummy.getAttribute(Attributes.SCALE)?.baseValue = if (moves) kind.scale else 1.0
        (dummy as? Mob)?.isNoAi = moves
        val warden = dummy as? Warden
        if (!moves) {
            dummy.hurtTime = 0
            warden?.let { for (state in listOf(it.emergeAnimationState, it.roarAnimationState, it.sonicBoomAnimationState)) state.stop() }
            // Кукла одна на обычные и сложные рейды: обычный рейд поворачивает её сам
            (dummy as? EnderDragon)?.positions?.forEach { it.fill(0.0) }
            return false
        }
        // Модель Дракона выходит далеко за хитбокс покемона
        if (kind == BossKind.DRAGON) source.noCulling = true
        dummy.id = source.id
        dummy.setPos(source.x, source.y, source.z)
        dummy.xo = source.xo
        dummy.yo = source.yo
        dummy.zo = source.zo
        dummy.xOld = source.xOld
        dummy.yOld = source.yOld
        dummy.zOld = source.zOld
        dummy.hurtTime = source.hurtTime
        dummy.hurtDuration = source.hurtDuration
        val current = BossAnimations.current(source, partialTick)
        val emerging = current?.takeIf { it.first == BossPose.EMERGE }?.second
        // Синее сияние призванного Иссушителя сходит, пока он поднимается
        if (dummy is WitherBoss && emerging != null) dummy.invulnerableTicks = (220 * (1 - emerging / 78)).toInt().coerceAtLeast(0)
        if (warden == null) return true
        frame(warden, warden.emergeAnimationState, emerging, partialTick)
        val roar = source.tickCount - roared!! + partialTick.toDouble()
        frame(warden, warden.roarAnimationState, roar.takeIf { it < ROAR_TICKS }, partialTick)
        // Звуковой удар ставит на кадр BossAnimations
        if (current?.first != BossPose.SONIC) warden.sonicBoomAnimationState.stop()
        return true
    }

    /** Ставит ванильную анимацию на тик [t]; null — выключает. */
    private fun frame(warden: Warden, state: AnimationState, t: Double?, partialTick: Float) {
        if (t == null) return state.stop()
        state.start(warden.tickCount)
        state.fastForward(1, (t - partialTick).toFloat().coerceAtLeast(0f))
    }
}
