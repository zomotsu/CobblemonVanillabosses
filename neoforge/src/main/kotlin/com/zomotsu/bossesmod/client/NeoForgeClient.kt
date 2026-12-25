package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.systems.RenderSystem
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.neoforged.fml.ModContainer
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.common.NeoForge

/** Client side on NeoForge: the config screen and the logout event. */
object NeoForgeClient {

    fun init(modContainer: ModContainer) {
        modContainer.registerExtensionPoint(
            IConfigScreenFactory::class.java,
            IConfigScreenFactory { container, parent -> ConfigurationScreen(container, parent, ::SettingsScreen) }
        )
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut::class.java) { _ ->
            CobblemonVanillaBossesClient.onLoggingOut()
        }
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post::class.java) { _ ->
            BubbleScene.tick()
            SceneMood.tick()
            MoveEffects.tick()
        }
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent::class.java) { event ->
            // Крупная геометрия — вместе с сущностями: так её видят шейдеры
            if (event.stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
                SolidEffects.render(event.camera.position, event.partialTick.getGameTimeDeltaPartialTick(false))
            }
            // После всего мира: раньше облака рисуются поверх эффектов, а в графике «Превосходная» слои сводятся без них.
            // Матрицу вида к этому времени уже убрали, поэтому возвращаем её на время отрисовки
            if (event.stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                val stack = RenderSystem.getModelViewStack()
                stack.pushMatrix()
                stack.mul(event.modelViewMatrix)
                RenderSystem.applyModelViewMatrix()
                SceneMood.render(event.camera.position, event.partialTick.getGameTimeDeltaPartialTick(false))
                BubbleScene.render(event.camera.position, event.partialTick.getGameTimeDeltaPartialTick(false))
                MoveEffects.render(event.camera.position, event.partialTick.getGameTimeDeltaPartialTick(false))
                stack.popMatrix()
                RenderSystem.applyModelViewMatrix()
            }
        }
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
