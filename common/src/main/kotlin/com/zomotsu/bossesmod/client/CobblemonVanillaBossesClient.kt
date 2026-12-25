package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.network.ClientWorldBattleFlags

/** Клиентская часть без API загрузчика; события подключают обёртки NeoForge и Fabric. */
object CobblemonVanillaBossesClient {

    /** Выход с сервера / из мира: забываем серверные флаги и отпускаем фиктивные сущности (и их ClientLevel). */
    fun onLoggingOut() {
        ClientWorldBattleFlags.reset()
        ClientBossCaches.clearAll()
        BubbleScene.reset()
        SceneMood.reset()
        BossAnimations.reset()
        MoveEffects.reset()
    }
}
