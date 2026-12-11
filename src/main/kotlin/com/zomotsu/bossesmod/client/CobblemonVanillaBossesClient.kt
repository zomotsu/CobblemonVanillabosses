package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory

object CobblemonVanillaBossesClient {

    fun init(modEventBus: IEventBus, modContainer: ModContainer) {
        modEventBus.addListener(this::onClientSetup)
        modContainer.registerExtensionPoint(
            IConfigScreenFactory::class.java,
            IConfigScreenFactory { container, parent -> ConfigurationScreen(container, parent) }
        )
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
