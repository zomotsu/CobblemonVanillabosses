package com.zomotsu.bossesmod

import com.zomotsu.bossesmod.client.BossAnimations
import com.zomotsu.bossesmod.client.MoveEffects
import com.zomotsu.bossesmod.client.NeoForgeClient
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.event.NeoForgeBossEvents
import com.zomotsu.bossesmod.network.BossNetwork
import com.zomotsu.bossesmod.network.BossMovePayload
import com.zomotsu.bossesmod.network.BossPosePayload
import com.zomotsu.bossesmod.network.ClientWorldBattleFlags
import com.zomotsu.bossesmod.network.WorldBattleFlagsPayload
import com.zomotsu.bossesmod.worldgen.BossRaidCrystalFeature
import com.zomotsu.bossesmod.worldgen.ModFeatures
import net.minecraft.core.registries.Registries
import net.minecraft.world.level.levelgen.feature.Feature
import net.neoforged.api.distmarker.Dist
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.fml.common.Mod
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.config.ModConfigEvent
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.fml.loading.FMLEnvironment
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import net.neoforged.neoforge.registries.DeferredRegister

/** NeoForge entry point: connects the shared [CobblemonVanillaBosses] to NeoForge. */
@Mod(CobblemonVanillaBosses.MODID)
class CobblemonVanillaBossesNeoForge(modEventBus: IEventBus, modContainer: ModContainer) {

    private val features: DeferredRegister<Feature<*>> =
        DeferredRegister.create(Registries.FEATURE, CobblemonVanillaBosses.MODID)

    init {
        Platform.set(NeoForgePlatform())
        modContainer.registerConfig(ModConfig.Type.COMMON, BossesConfig.SPEC)

        features.register(ModFeatures.BOSS_RAID_CRYSTAL_ID.path) { -> BossRaidCrystalFeature() }
        features.register(modEventBus)

        modEventBus.addListener(RegisterPayloadHandlersEvent::class.java) { event ->
            // optional(): канал не обязателен, поэтому клиенты без мода (или со старой версией)
            // по-прежнему могут зайти на сервер — как до появления пакета.
            val registrar = event.registrar(BossNetwork.PROTOCOL_VERSION).optional()
            registrar.playToClient(
                WorldBattleFlagsPayload.TYPE,
                WorldBattleFlagsPayload.STREAM_CODEC
            ) { payload, _ -> ClientWorldBattleFlags.apply(payload) }
            // Клиентский класс загружается, только когда пакет пришёл, то есть никогда на сервере
            registrar.playToClient(BossPosePayload.TYPE, BossPosePayload.STREAM_CODEC) { payload, _ ->
                BossAnimations.onPose(payload)
            }
            registrar.playToClient(BossMovePayload.TYPE, BossMovePayload.STREAM_CODEC) { payload, _ ->
                MoveEffects.onMove(payload)
            }
        }
        modEventBus.addListener(ModConfigEvent.Reloading::class.java) { event ->
            if (event.config.spec === BossesConfig.SPEC) BossNetwork.onConfigReloaded()
        }
        modEventBus.addListener(FMLCommonSetupEvent::class.java) { event ->
            event.enqueueWork { CobblemonVanillaBosses.setup() }
        }
        NeoForge.EVENT_BUS.register(NeoForgeBossEvents)

        CobblemonVanillaBosses.init()

        if (FMLEnvironment.dist == Dist.CLIENT) {
            NeoForgeClient.init(modContainer)
        }
    }
}
