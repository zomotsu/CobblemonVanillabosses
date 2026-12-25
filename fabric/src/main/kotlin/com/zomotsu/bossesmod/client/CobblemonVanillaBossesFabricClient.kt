package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.network.BossMovePayload
import com.zomotsu.bossesmod.network.BossPosePayload
import com.zomotsu.bossesmod.network.ClientWorldBattleFlags
import com.zomotsu.bossesmod.network.WorldBattleFlagsPayload
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.client.ConfigScreenFactoryRegistry
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.neoforged.neoforge.client.gui.ConfigurationScreen

/** Client side on Fabric: the config screen (shown by Mod Menu), the flags payload and the logout event. */
class CobblemonVanillaBossesFabricClient : ClientModInitializer {

    override fun onInitializeClient() {
        ConfigScreenFactoryRegistry.INSTANCE.register(CobblemonVanillaBosses.MODID) { modId, parent ->
            ConfigurationScreen(modId, parent, ::SettingsScreen)
        }
        ClientPlayNetworking.registerGlobalReceiver(WorldBattleFlagsPayload.TYPE) { payload, _ ->
            ClientWorldBattleFlags.apply(payload)
        }
        ClientPlayNetworking.registerGlobalReceiver(BossPosePayload.TYPE) { payload, _ -> BossAnimations.onPose(payload) }
        ClientPlayNetworking.registerGlobalReceiver(BossMovePayload.TYPE) { payload, _ -> MoveEffects.onMove(payload) }
        ClientTickEvents.END_CLIENT_TICK.register { _ ->
            BubbleScene.tick()
            SceneMood.tick()
            MoveEffects.tick()
        }
        // Крупная геометрия — вместе с сущностями: так её видят шейдеры
        WorldRenderEvents.AFTER_ENTITIES.register { context ->
            SolidEffects.render(context.camera().position, context.tickCounter().getGameTimeDeltaPartialTick(false))
        }
        // После облаков: иначе они рисуются поверх пузыря и эффектов
        WorldRenderEvents.LAST.register { context ->
            SceneMood.render(context.camera().position, context.tickCounter().getGameTimeDeltaPartialTick(false))
            BubbleScene.render(context.camera().position, context.tickCounter().getGameTimeDeltaPartialTick(false))
            MoveEffects.render(context.camera().position, context.tickCounter().getGameTimeDeltaPartialTick(false))
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> CobblemonVanillaBossesClient.onLoggingOut() }
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
