package com.zomotsu.bossesmod

import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.compat.raiddens.RaidDensCompat
import com.zomotsu.bossesmod.config.BossBattleConfig
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * The mod, independent of the loader. The NeoForge and Fabric entry points set the [Platform], register the config,
 * the network channel, the feature and the events, and call [init] and [setup].
 */
object CobblemonVanillaBosses {

    const val MODID = "cobblemon_vanilla_bosses"
    val LOGGER: Logger = LoggerFactory.getLogger(MODID)

    /** At mod construction, after the config is registered. */
    fun init() {
        LOGGER.info("Инициализация Cobblemon: Vanilla Bosses...")
        // Cobblemon не умеет записать покемона выше своего предела уровня: автосохранение посреди рейда роняло бы сервер.
        // Рейд не переживает перезапуск, поэтому его босс в мире и не нужен.
        CobblemonEvents.POKEMON_ENTITY_SAVE_TO_WORLD.subscribe { event ->
            val pokemon = event.pokemonEntity.pokemon
            if (pokemon.level > Cobblemon.config.maxPokemonLevel && pokemon.species.resourceIdentifier.namespace == MODID) event.cancel()
        }

        if (Platform.get().isModLoaded("cobblemonraiddens")) {
            RaidDensCompat.init()
        }
    }

    /** Once mods are loaded (NeoForge: common setup; Fabric: right after [init]). */
    fun setup() {
        // JSON-конфиг ходов/типов/способностей (читается после инициализации директорий загрузчика)
        BossBattleConfig.init()
        // Cobblemon battle event hooks
        BossBattleManager.init()
        LOGGER.info("Cobblemon: Vanilla Bosses common setup завершён.")
    }
}
