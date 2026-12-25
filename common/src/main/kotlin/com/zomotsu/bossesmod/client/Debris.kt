package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Общие крупные детали атак Вардена и Иссушителя: обломки, обручи и столбы света

private val UP = Vec3(0.0, 1.0, 0.0)
private const val GRAVITY = 0.022

/** 1 вдали, 0 у самых глаз: крупная деталь перед камерой закрыла бы экран. */
internal fun clear(at: Vec3, from: Double = 2.0): Double =
    ((at.distanceTo(Minecraft.getInstance().gameRenderer.mainCamera.position) - from) / 1.5).coerceIn(0.0, 1.0)

/** Число от 0 до 1, своё у каждого обломка и одинаковое в каждом кадре. */
internal fun seed(i: Int, salt: Int = 37): Double = Math.floorMod(i * salt + salt, 61) / 61.0

/** Повёрнутая глыба с полуразмером [size]. */
internal fun chunk(pen: Pen, at: Vec3, size: Double, spin: Double, row: Int, flat: Double = 0.8) {
    val half = size * clear(at)
    if (half < 0.015) return
    val a = Vec3(cos(spin), 0.45 * sin(spin * 1.3), sin(spin)).normalize()
    val b = a.cross(UP).normalize()
    pen.lightAt(at.add(0.0, 0.3, 0.0))
    pen.box(at, a.scale(half), b.scale(half * 0.9), a.cross(b).scale(half * flat), (spin.toInt() and 1) * 0.5f, row)
}

/** Сколько тиков падает то, что подбросили вверх со скоростью [lift] с высоты [high]. */
private fun falls(high: Double, lift: Double) = (lift + Math.sqrt(lift * lift + 4 * GRAVITY * high.coerceAtLeast(0.0))) / (2 * GRAVITY)

/** Где обломок через [age] тиков после броска: летит, падает на [floor], чуть скользит и лежит. */
internal fun thrown(from: Vec3, floor: Double, speed: Vec3, age: Double): Vec3 {
    val falls = falls(from.y - floor, speed.y)
    val air = age.coerceAtMost(falls)
    val along = air + (age - falls).coerceIn(0.0, 6.0) * 0.3
    return Vec3(from.x + speed.x * along, (from.y + speed.y * air - GRAVITY * air * air).coerceAtLeast(floor), from.z + speed.z * along)
}

/** Поворот обломка: крутится, пока летит, и замирает на земле. */
internal fun tumble(i: Int, from: Vec3, floor: Double, lift: Double, age: Double): Double =
    i + age.coerceIn(0.0, falls(from.y - floor, lift)) * (0.2 + 0.25 * seed(i, 13))

/** Взрыв: [count] обломков разлетаются из столба высотой [tall] над [center], лежат на земле и уменьшаются. */
internal fun debris(pen: Pen, center: Vec3, tall: Double, count: Int, power: Double, size: Double, age: Double, phase: Double, row: (Int) -> Int) {
    if (age < 0 || age > 48) return
    for (i in 0 until count) {
        val left = 1 - smooth(24.0 + 14 * seed(i), 32.0 + 14 * seed(i), age)
        if (left < 0.03) continue
        val angle = phase + i * 2.4
        val push = (0.07 + 0.19 * seed(i)) * power
        val lift = (0.16 + 0.26 * seed(i, 23)) * power
        val from = center.add(sin(angle) * 0.4, tall * (i + 0.5) / count, cos(angle) * 0.4)
        val half = size * (0.45 + 0.75 * seed(i, 17)) * left
        val at = thrown(from, center.y + half * 0.6, Vec3(sin(angle) * push, lift, cos(angle) * push), age)
        chunk(pen, at, half, tumble(i, from, center.y, lift, age), row(i))
    }
}

/** Столб света вверх из [at]; [age] — тиков после удара. */
internal fun pillar(pen: Pen, at: Vec3, age: Double, row: Int, wide: Double = 1.1, tall: Double = 7.0, life: Double = 12.0) {
    if (age < 0 || age > life) return
    val width = wide * smooth(0.0, 1.5, age) * (1 - smooth(life * 0.25, life, age))
    val height = tall * smooth(0.0, 4.0, age)
    if (width < 0.02 || height < 0.1) return
    pen.lightAt(at)
    val turn = Vec3(cos(age * 0.2), 0.0, sin(age * 0.2))
    val near = width * clear(at.add(0.0, 1.0, 0.0), 2.4)
    for (i in 0 until 6) pen.bar(at.add(0.0, height * i / 6, 0.0), at.add(0.0, height * (i + 1) / 6, 0.0), turn, near, near, i * 0.25f, row)
}

/** Гранёный обруч с осью [axis]: [width] — вдоль оси, [thick] — поперёк. */
internal fun wheel(pen: Pen, at: Vec3, axis: Vec3, radius: Double, width: Double, thick: Double, turn: Double, row: Int, count: Int = 18) {
    if (radius < 0.05 || width < 0.015) return
    val (a, b) = frame(axis)
    fun out(i: Int): Vec3 {
        val angle = turn + 2 * PI * i / count
        return a.scale(cos(angle)).add(b.scale(sin(angle)))
    }
    pen.lightAt(at)
    for (i in 0 until count) {
        val from = at.add(out(i).scale(radius))
        val near = clear(from, 1.8)
        pen.bar(from, at.add(out(i + 1).scale(radius)), out(i), width * near, thick * near, i * 0.25f, row)
    }
}

/** Лучи света, рвущиеся изнутри [at] наружу перед взрывом. */
internal fun rays(pen: Pen, at: Vec3, reach: Double, count: Int, phase: Double, row: Int, width: Double = 0.12) {
    if (reach < 0.05) return
    pen.lightAt(at)
    for (i in 0 until count) {
        val y = 1 - 2 * (i + 0.5) / count
        val flat = Math.sqrt(1 - y * y)
        val out = Vec3(cos(i * 2.39996 + phase) * flat, y, sin(i * 2.39996 + phase) * flat)
        val end = at.add(out.scale(reach * (0.7 + 0.5 * seed(i))))
        pen.bar(at, at.lerp(end, 0.6), out.cross(UP).normalize(), width, width, i * 0.25f, row)
        pen.bar(at.lerp(end, 0.6), end, out.cross(UP).normalize(), width * 0.5, width * 0.5, i * 0.25f, row)
    }
}
