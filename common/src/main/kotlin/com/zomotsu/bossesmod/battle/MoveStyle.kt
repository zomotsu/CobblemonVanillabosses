package com.zomotsu.bossesmod.battle

/**
 * Как выглядит атака босса. [land] — через сколько тиков после [BossPose.hitTick] удар достигает цели: сервер в этот
 * момент отпускает бой дальше, а клиент рисует попадание.
 */
enum class MoveStyle(private val land: Int) {
    BALL(9), BEAM(3), BREATH(9), RINGS(8), QUAKE(0), SURF(11), PSYCHIC(12), SHARDS(8), JAWS(0), AURA(0);

    fun landAfter(distance: Double): Int =
        if (this == QUAKE) Math.ceil((distance.coerceAtMost(15.0) - 1.5) / QUAKE_SPEED).toInt().coerceAtLeast(0) else land

    companion object {
        /** Сколько блоков за тик проходит волна землетрясения. */
        const val QUAKE_SPEED = 1.1
    }
}
