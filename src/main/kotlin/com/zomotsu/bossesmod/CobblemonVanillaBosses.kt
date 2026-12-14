package com.zomotsu.bossesmod

import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.client.CobblemonVanillaBossesClient
import com.zomotsu.bossesmod.compat.raiddens.RaidDensCompat
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.event.BossEventListener
import com.zomotsu.bossesmod.network.BossNetwork
import com.zomotsu.bossesmod.worldgen.ModFeatures
import net.neoforged.api.distmarker.Dist
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.fml.ModList
import net.neoforged.fml.common.Mod
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.fml.loading.FMLEnvironment
import net.neoforged.neoforge.common.NeoForge
import org.slf4j.Logger
import org.slf4j.LoggerFactory

@Mod(CobblemonVanillaBosses.MODID)
class CobblemonVanillaBosses(modEventBus: IEventBus, modContainer: ModContainer) {

    companion object {
        const val MODID = "cobblemon_vanilla_bosses"
        val LOGGER: Logger = LoggerFactory.getLogger(MODID)
    }

    init {
        LOGGER.info("Инициализация Cobblemon: Vanilla Bosses...")

        modContainer.registerConfig(ModConfig.Type.COMMON, BossesConfig.SPEC)

        ModFeatures.register(modEventBus)
        BossNetwork.register(modEventBus)
        modEventBus.addListener(this::commonSetup)
        NeoForge.EVENT_BUS.register(BossEventListener)

        if (ModList.get().isLoaded("cobblemonraiddens")) {
            RaidDensCompat.init()
        }

        if (FMLEnvironment.dist == Dist.CLIENT) {
            CobblemonVanillaBossesClient.init(modEventBus, modContainer)
        }
    }

    private fun commonSetup(event: FMLCommonSetupEvent) {
        event.enqueueWork {
            // JSON-конфиг ходов/типов/способностей (читается после инициализации директорий FML)
            BossBattleConfig.init()
            // Cobblemon battle event hooks
            BossBattleManager.init()
        }
        LOGGER.info("Cobblemon: Vanilla Bosses common setup завершён.")
    }
}
