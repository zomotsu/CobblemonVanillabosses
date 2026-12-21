package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden

/**
 * Клиентская копия серверных флагов *_WORLD_BATTLE_ENABLED.
 * Без клиентских импортов: на сервере класс просто не используется.
 */
object ClientWorldBattleFlags {

    @Volatile
    private var synced: WorldBattleFlagsPayload? = null

    fun apply(payload: WorldBattleFlagsPayload) {
        synced = payload
    }

    fun reset() {
        synced = null
    }

    /**
     * Значение с сервера; пока пакет не пришёл — локальный конфиг (прежнее поведение).
     */
    fun isWorldBattleEnabled(boss: LivingEntity): Boolean {
        val flags = synced ?: return BossUtils.isBossWorldBattleEnabled(boss)
        return when (boss) {
            is WitherBoss -> flags.wither
            is Warden -> flags.warden
            is EnderDragon -> flags.enderDragon
            is ElderGuardian -> flags.elderGuardian
            else -> false
        }
    }
}
