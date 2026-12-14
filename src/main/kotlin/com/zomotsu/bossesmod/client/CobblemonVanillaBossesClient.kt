package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.network.ClientWorldBattleFlags
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.common.NeoForge

object CobblemonVanillaBossesClient {

    fun init(modEventBus: IEventBus, modContainer: ModContainer) {
        modEventBus.addListener(this::onClientSetup)
        modContainer.registerExtensionPoint(
            IConfigScreenFactory::class.java,
            IConfigScreenFactory { container, parent -> ConfigurationScreen(container, parent) }
        )

        // Выход с сервера / из мира: забываем серверные флаги и отпускаем фиктивные сущности (и их ClientLevel)
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut::class.java) { _ ->
            ClientWorldBattleFlags.reset()
            ClientBossCaches.clearAll()
        }
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
