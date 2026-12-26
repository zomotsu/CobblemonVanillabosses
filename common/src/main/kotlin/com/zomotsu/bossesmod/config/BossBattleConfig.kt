package com.zomotsu.bossesmod.config

import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.api.abilities.Abilities
import com.cobblemon.mod.common.api.moves.Moves
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.api.pokemon.stats.Stat
import com.cobblemon.mod.common.api.pokemon.stats.Stats
import com.cobblemon.mod.common.api.types.ElementalTypes
import com.cobblemon.mod.common.battles.runner.ShowdownService
import com.cobblemon.mod.common.pokemon.Pokemon
import com.cobblemon.mod.common.pokemon.Species
import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.mixin.PokemonSpeciesAccessor
import com.zomotsu.bossesmod.mixin.SpeciesAccessor
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import com.zomotsu.bossesmod.Platform
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * JSON-конфиг боевых параметров боссов:
 *   config/cobblemon_vanilla_bosses_battles.json
 *
 * Позволяет настраивать для каждого босса:
 * - primaryType / secondaryType (реально применяются к Species и отправляются в Showdown для STAB и эффективности)
 * - ability (Showdown ID способности)
 * - moves (до 4 Showdown ID атак)
 * - minLevel, levelOffsetFromParty, hpMultiplier
 *
 * При опечатках в конфиге пишет предупреждение в лог и безопасно откатывается на дефолт без краша.
 */
object BossBattleConfig {

    private val GSON = GsonBuilder().setPrettyPrinting().create()

    val CONFIG_FILE: File by lazy {
        Platform.get().configDir().resolve("cobblemon_vanilla_bosses_battles.json").toFile()
    }

    /**
     * 2 (1.8.0): bosses with more health, closer in level to the party. A file without the field is version 1.
     * hpMultiplier also scales the raid bosses: the health_multi of data/.../raid/boss/ is chosen for these values.
     */
    private const val CONFIG_VERSION = 2

    private val DEFAULTS = BattleConfigData(
        wither = BossEntry(
            primaryType = "dark",
            secondaryType = "ghost",
            ability = "levitate",
            moves = listOf("darkpulse", "shadowball", "sludgebomb", "aurasphere"),
            hpMultiplier = 2.0f,
            minLevel = 60,
            levelOffsetFromParty = 4,
            maxLevel = 104,
            raidLevel = 105
        ),
        warden = BossEntry(
            primaryType = "dark",
            secondaryType = "ground",
            ability = "unnerve",
            moves = listOf("boomburst", "earthquake", "crunch", "bulkup"),
            hpMultiplier = 2.0f,
            minLevel = 65,
            levelOffsetFromParty = 8,
            maxLevel = 108,
            raidLevel = 105
        ),
        enderDragon = BossEntry(
            primaryType = "dragon",
            secondaryType = "psychic",
            ability = "pressure",
            moves = listOf("dragonpulse", "flamethrower", "psychic", "flashcannon"),
            hpMultiplier = 2.2f,
            minLevel = 70,
            levelOffsetFromParty = 6,
            maxLevel = 106,
            raidLevel = 110
        ),
        elderGuardian = BossEntry(
            primaryType = "water",
            secondaryType = "psychic",
            ability = "waterveil",
            moves = listOf("surf", "psychic", "icebeam", "powergem"),
            hpMultiplier = 2.2f,
            minLevel = 50,
            levelOffsetFromParty = 5,
            maxLevel = 105,
            raidLevel = 80
        )
    )

    /** Defaults up to 1.7.2 (files without configVersion). Only for [migrateFromV1]. */
    private val DEFAULTS_V1 = BattleConfigData(
        wither = BossEntry(
            primaryType = "dark",
            secondaryType = "ghost",
            ability = "levitate",
            moves = listOf("darkpulse", "shadowball", "sludgebomb", "nastyplot"),
            hpMultiplier = 1.2f,
            minLevel = 65,
            levelOffsetFromParty = 12,
            maxLevel = 112,
            raidLevel = 105
        ),
        warden = BossEntry(
            primaryType = "dark",
            secondaryType = "ground",
            ability = "unnerve",
            moves = listOf("boomburst", "earthquake", "crunch", "bulkup"),
            hpMultiplier = 1.15f,
            minLevel = 75,
            levelOffsetFromParty = 18,
            maxLevel = 118,
            raidLevel = 105
        ),
        enderDragon = BossEntry(
            primaryType = "dragon",
            secondaryType = "psychic",
            ability = "pressure",
            moves = listOf("dragonpulse", "flamethrower", "psychic", "flashcannon"),
            hpMultiplier = 1.0f,
            minLevel = 80,
            levelOffsetFromParty = 20,
            maxLevel = 120,
            raidLevel = 90
        ),
        elderGuardian = BossEntry(
            primaryType = "water",
            secondaryType = "psychic",
            ability = "waterveil",
            moves = listOf("surf", "psychic", "icebeam"),
            hpMultiplier = 1.0f,
            minLevel = 55,
            levelOffsetFromParty = 8,
            maxLevel = 108,
            raidLevel = 80
        )
    )

    @Volatile
    private var config: BattleConfigData = DEFAULTS

    @Volatile
    private var lastLoadedModified: Long = -1L

    @Volatile
    private var initialized = false

    private val originalBaseHp = ConcurrentHashMap<ResourceLocation, Int>()
    private val lastSyncedFingerprints = ConcurrentHashMap<ResourceLocation, String>()

    // Защита от рекурсии, когда сами вызываем allShowdownSpecies$common()
    @Volatile
    private var isApplyingInShowdownHook = false

    fun init() {
        ensureLoaded()
        initialized = true
    }

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (!CONFIG_FILE.exists()) {
            writeDefaults()
        }
        val modified = CONFIG_FILE.lastModified()
        if (modified != lastLoadedModified) {
            loadFromDisk(modified)
            return true
        }
        return false
    }

    private fun writeDefaults() {
        writeConfig(DEFAULTS)
        CobblemonVanillaBosses.LOGGER.info(
            "[BossBattleConfig] Создан конфиг по умолчанию: ${CONFIG_FILE.absolutePath}"
        )
    }

    private fun writeConfig(data: BattleConfigData) {
        try {
            CONFIG_FILE.parentFile.mkdirs()
            CONFIG_FILE.writeText(GSON.toJson(data))
        } catch (e: Exception) {
            CobblemonVanillaBosses.LOGGER.error("[BossBattleConfig] Не удалось записать конфиг", e)
        }
    }

    private fun loadFromDisk(modified: Long) {
        try {
            val parsed = GSON.fromJson(CONFIG_FILE.readText(), RawBattleConfigData::class.java)
            if (parsed == null) {
                CobblemonVanillaBosses.LOGGER.warn("[BossBattleConfig] Пустой JSON, используем дефолты.")
                config = DEFAULTS
                lastLoadedModified = modified
            } else {
                val outdated = (parsed.configVersion ?: 1) < CONFIG_VERSION
                fun entry(name: String, raw: RawBossEntry?, current: BossEntry, v1: BossEntry): BossEntry =
                    if (outdated && raw != null) migrateFromV1(sanitizeEntry(name, raw, v1), v1, current)
                    else sanitizeEntry(name, raw, current)

                val merged = BattleConfigData(
                    wither = entry("wither", parsed.wither, DEFAULTS.wither, DEFAULTS_V1.wither),
                    warden = entry("warden", parsed.warden, DEFAULTS.warden, DEFAULTS_V1.warden),
                    enderDragon = entry("enderDragon", parsed.enderDragon, DEFAULTS.enderDragon, DEFAULTS_V1.enderDragon),
                    elderGuardian = entry("elderGuardian", parsed.elderGuardian, DEFAULTS.elderGuardian, DEFAULTS_V1.elderGuardian)
                )
                config = merged
                val needsUpgrade = outdated
                    || parsed.wither == null
                    || parsed.warden == null
                    || parsed.enderDragon == null
                    || parsed.elderGuardian == null
                    || parsed.wither.needsUpgrade()
                    || parsed.warden.needsUpgrade()
                    || parsed.enderDragon.needsUpgrade()
                    || parsed.elderGuardian.needsUpgrade()
                if (needsUpgrade) {
                    writeConfig(merged)
                    lastLoadedModified = CONFIG_FILE.lastModified()
                    CobblemonVanillaBosses.LOGGER.info(
                        "[BossBattleConfig] Обновлён старый конфиг ${CONFIG_FILE.name}: новые значения по умолчанию и недостающие поля."
                    )
                } else {
                    lastLoadedModified = modified
                }
            }
            CobblemonVanillaBosses.LOGGER.info("[BossBattleConfig] Загружен конфиг ${CONFIG_FILE.name}")
        } catch (e: Exception) {
            CobblemonVanillaBosses.LOGGER.error(
                "[BossBattleConfig] Ошибка чтения ${CONFIG_FILE.name}: ${e.message}. Используем дефолтные значения."
            )
            config = DEFAULTS
            lastLoadedModified = modified
        }
    }

    /**
     * Moves a boss of a version 1 file to the current defaults, keeping what the player changed. Health and the levels
     * in the world are balanced together, so they move only if none of them was changed.
     */
    private fun migrateFromV1(entry: BossEntry, v1: BossEntry, current: BossEntry): BossEntry {
        val balanceUntouched = entry.hpMultiplier == v1.hpMultiplier
            && entry.minLevel == v1.minLevel
            && entry.levelOffsetFromParty == v1.levelOffsetFromParty
            && entry.maxLevel == v1.maxLevel
            && entry.fixedLevel == v1.fixedLevel
        val balance = if (balanceUntouched) current else entry
        return entry.copy(
            moves = if (entry.moves == v1.moves) current.moves else entry.moves,
            hpMultiplier = balance.hpMultiplier,
            minLevel = balance.minLevel,
            levelOffsetFromParty = balance.levelOffsetFromParty,
            maxLevel = balance.maxLevel,
            raidLevel = if (entry.raidLevel == v1.raidLevel) current.raidLevel else entry.raidLevel
        )
    }

    private fun sanitizeEntry(name: String, raw: RawBossEntry?, fallback: BossEntry): BossEntry {
        if (raw == null) return fallback
        val safeMinLevel = (raw.minLevel ?: fallback.minLevel).coerceIn(1, 9999)
        val safeOffset = (raw.levelOffsetFromParty ?: fallback.levelOffsetFromParty).coerceIn(-9999, 9999)
        val safeFixedLevel = (raw.fixedLevel ?: fallback.fixedLevel).coerceIn(0, 9999)
        val safeMaxLevel = (raw.maxLevel ?: fallback.maxLevel).coerceIn(0, 9999)
        val safeRaidLevel = (raw.raidLevel ?: fallback.raidLevel).coerceIn(0, 9999)
        val rawHpMult = raw.hpMultiplier ?: fallback.hpMultiplier
        val safeHpMult = if (rawHpMult.isFinite() && rawHpMult > 0.05f) {
            rawHpMult.coerceIn(0.1f, 20.0f)
        } else {
            CobblemonVanillaBosses.LOGGER.warn(
                "[BossBattleConfig] Некорректный hpMultiplier=$rawHpMult для $name, откат на ${fallback.hpMultiplier}"
            )
            fallback.hpMultiplier
        }
        return BossEntry(
            templateSpecies = raw.templateSpecies?.trim() ?: fallback.templateSpecies,
            primaryType = raw.primaryType ?: fallback.primaryType,
            secondaryType = raw.secondaryType ?: "",
            ability = raw.ability ?: fallback.ability,
            moves = raw.moves ?: fallback.moves,
            hpMultiplier = safeHpMult,
            minLevel = safeMinLevel,
            levelOffsetFromParty = safeOffset,
            fixedLevel = safeFixedLevel,
            maxLevel = safeMaxLevel,
            raidLevel = safeRaidLevel
        )
    }

    fun getEntry(boss: LivingEntity): BossEntry? {
        ensureLoaded()
        return when (boss) {
            is WitherBoss -> config.wither
            is Warden -> config.warden
            is EnderDragon -> config.enderDragon
            is ElderGuardian -> config.elderGuardian
            else -> null
        }
    }

    fun getEntry(speciesId: ResourceLocation): BossEntry? {
        ensureLoaded()
        if (speciesId.namespace != CobblemonVanillaBosses.MODID) return null
        return when (speciesId.path) {
            "vanilla_wither", "raid_wither" -> config.wither
            "vanilla_warden", "raid_warden" -> config.warden
            "vanilla_ender_dragon", "raid_ender_dragon" -> config.enderDragon
            "vanilla_elder_guardian", "raid_elder_guardian" -> config.elderGuardian
            else -> null
        }
    }

    fun getRaidLevel(speciesId: ResourceLocation): Int = getEntry(speciesId)?.raidLevel ?: 0

    /**
     * Вызывается из PokemonSpeciesMixin перед сериализацией видов для Showdown
     * (при запуске игры, /reload или /reloadshowdown).
     */
    fun onShowdownSpeciesSync() {
        if (isApplyingInShowdownHook) return
        ensureLoaded()
        applyOverridesToAllSpecies(recordFingerprint = true)
    }

    /**
     * Вызывается перед созданием покемона босса для боя.
     * Если JSON был отредактирован на лету, обновляет виды и переотправляет их в Showdown.
     */
    fun prepareBossSpeciesForBattle() {
        val reloaded = ensureLoaded()
        val changed = applyOverridesToAllSpecies(recordFingerprint = false)
        if (reloaded || changed) {
            pushBossSpeciesToShowdownIfChanged()
        }
    }

    /**
     * Применяет primaryType, secondaryType и hpMultiplier ко всем 3 зарегистрированным Species.
     * Возвращает true, если какие-то данные изменились по сравнению с последним sync в Showdown.
     */
    private fun applyOverridesToAllSpecies(recordFingerprint: Boolean): Boolean {
        var anyChanged = false
        val entries = listOf(
            Triple(BossUtils.WITHER_SPECIES_ID, config.wither, DEFAULTS.wither),
            Triple(BossUtils.WARDEN_SPECIES_ID, config.warden, DEFAULTS.warden),
            Triple(BossUtils.DRAGON_SPECIES_ID, config.enderDragon, DEFAULTS.enderDragon),
            Triple(BossUtils.ELDER_GUARDIAN_SPECIES_ID, config.elderGuardian, DEFAULTS.elderGuardian)
        )

        for ((speciesId, entry, fallback) in entries) {
            val species = PokemonSpecies.getByIdentifier(speciesId) ?: continue
            val changed = applyOverridesToSpecies(speciesId, species, entry, fallback, recordFingerprint)
            if (changed) anyChanged = true
        }
        return anyChanged
    }

    private fun resolveTemplateSpecies(rawTemplate: String, ownerLabel: Any): Species? {
        val trimmed = rawTemplate.trim().lowercase()
        if (trimmed.isEmpty()) return null

        val resolved = if (trimmed.contains(':')) {
            ResourceLocation.tryParse(trimmed)?.let { PokemonSpecies.getByIdentifier(it) }
        } else {
            PokemonSpecies.getByName(trimmed)
        }

        if (resolved == null) {
            CobblemonVanillaBosses.LOGGER.warn(
                "[BossBattleConfig] Неизвестный templateSpecies '$rawTemplate' для $ownerLabel — откат на ручные настройки"
            )
        }
        return resolved
    }

    private fun applyOverridesToSpecies(
        speciesId: ResourceLocation,
        species: Species,
        entry: BossEntry,
        fallback: BossEntry,
        recordFingerprint: Boolean
    ): Boolean {
        val accessor = (species as Any) as SpeciesAccessor
        val template = resolveTemplateSpecies(entry.templateSpecies, speciesId)

        val primary = template?.primaryType ?: (ElementalTypes.get(entry.primaryType.trim()) ?: run {
            CobblemonVanillaBosses.LOGGER.warn(
                "[BossBattleConfig] Неизвестный primaryType '${entry.primaryType}' для $speciesId — откат на '${fallback.primaryType}'"
            )
            ElementalTypes.getOrException(fallback.primaryType)
        })
        accessor.`bossesmod$setPrimaryType`(primary)

        val secondary = if (template != null) {
            template.secondaryType
        } else if (entry.secondaryType.isBlank()) {
            null
        } else {
            ElementalTypes.get(entry.secondaryType.trim()) ?: run {
                CobblemonVanillaBosses.LOGGER.warn(
                    "[BossBattleConfig] Неизвестный secondaryType '${entry.secondaryType}' для $speciesId — откат на '${fallback.secondaryType}'"
                )
                if (fallback.secondaryType.isBlank()) null else ElementalTypes.get(fallback.secondaryType)
            }
        }
        accessor.`bossesmod$setSecondaryType`(secondary)

        // Сохраняем исходное базовое HP вида и масштабируем его через hpMultiplier
        val baseHp = originalBaseHp.computeIfAbsent(speciesId) {
            species.baseStats[Stats.HP] ?: 100
        }
        val scaledHp = (baseHp * entry.hpMultiplier).roundToInt().coerceIn(1, 255 * 10)
        (species.baseStats as? MutableMap<*, *>)?.let {
            species.baseStats[Stats.HP] = scaledHp
        }
        // Easy and hard battles in the world use forms of their own; raids stay with the species.
        for (difficulty in BossDifficulty.entries) {
            val stats = difficulty.form?.let { species.getFormByName(it).baseStats } as? MutableMap<Stat, Int> ?: continue
            if (stats === species.baseStats) continue
            stats[Stats.HP] = (baseHp * entry.hpMultiplier * difficulty.healthFactor).roundToInt().coerceIn(1, 255 * 10)
        }

        val fingerprint = "${template?.resourceIdentifier ?: ""}|${primary.name}|${secondary?.name ?: ""}|$scaledHp"
        val prev = lastSyncedFingerprints[speciesId]
        if (recordFingerprint) {
            lastSyncedFingerprints[speciesId] = fingerprint
        }
        return prev != null && prev != fingerprint
    }

    /**
     * Точечно обновляет записи наших 3 боссов в JS-движке Showdown без полного рестарта.
     */
    private fun pushBossSpeciesToShowdownIfChanged() {
        val bossKeys = setOf(
            "cobblemonvanillabossesvanillawither",
            "cobblemonvanillabossesvanillawarden",
            "cobblemonvanillabossesvanillaenderdragon",
            "cobblemonvanillabossesvanillaelderguardian"
        )

        Cobblemon.showdownThread.queue { service ->
            try {
                isApplyingInShowdownHook = true
                val allMap = (PokemonSpecies as Any as PokemonSpeciesAccessor).`bossesmod$invokeAllShowdownSpecies`()
                val bossOnly = allMap.filterKeys { key -> bossKeys.any { key.startsWith(it) } }
                if (bossOnly.isNotEmpty()) {
                    service.sendRegistryData(bossOnly, "species")
                    service.indicateSpeciesInitialized()
                    applyOverridesToAllSpecies(recordFingerprint = true)
                    CobblemonVanillaBosses.LOGGER.info(
                        "[BossBattleConfig] Обновлены типы/HP боссов в Showdown: ${bossOnly.keys}"
                    )
                }
            } catch (e: Throwable) {
                CobblemonVanillaBosses.LOGGER.error(
                    "[BossBattleConfig] Ошибка обновления видов в Showdown", e
                )
            } finally {
                isApplyingInShowdownHook = false
            }
        }
    }

    /**
     * Применяет ходы и способность из JSON-конфига к экземпляру Pokemon босса перед стартом боя.
     */
    fun applyToPokemon(boss: LivingEntity, pokemon: Pokemon) {
        val entry = getEntry(boss) ?: return
        val template = resolveTemplateSpecies(entry.templateSpecies, boss.type.description.string)

        if (template != null) {
            val templateMon = template.create(pokemon.level)
            val templateMoves = templateMon.moveSet.getMoves().take(4)
            if (templateMoves.isNotEmpty()) {
                pokemon.moveSet.clear()
                for (move in templateMoves) {
                    pokemon.moveSet.add(move.template.create())
                }
            }
            pokemon.updateAbility(templateMon.ability.template.create(true))
            CobblemonVanillaBosses.LOGGER.debug(
                "[BossBattleConfig] Применён шаблон '${template.resourceIdentifier}' для ${boss.type.description.string}"
            )
            return
        }

        // Ходы (до 4 валидных ID Showdown)
        if (entry.moves.isNotEmpty()) {
            val validTemplates = entry.moves.take(4).mapNotNull { rawMoveId ->
                val moveId = rawMoveId.trim().lowercase()
                val template = Moves.getByName(moveId)
                if (template == null) {
                    CobblemonVanillaBosses.LOGGER.warn(
                        "[BossBattleConfig] Неизвестная атака '$rawMoveId' для ${boss.type.description.string}, пропуск"
                    )
                }
                template
            }

            if (validTemplates.isNotEmpty()) {
                pokemon.moveSet.clear()
                for (template in validTemplates) {
                    pokemon.moveSet.add(template.create())
                }
                CobblemonVanillaBosses.LOGGER.debug(
                    "[BossBattleConfig] Применены атаки для ${boss.type.description.string}: ${validTemplates.map { it.name }}"
                )
            } else {
                CobblemonVanillaBosses.LOGGER.warn(
                    "[BossBattleConfig] Ни одна атака из конфига для ${boss.type.description.string} не найдена — оставлен дефолтный мувсет вида"
                )
            }
        }

        // Способность
        if (entry.ability.isNotBlank()) {
            val abilityId = entry.ability.trim().lowercase()
            val template = Abilities.get(abilityId)
            if (template != null) {
                pokemon.updateAbility(template.create(true))
                CobblemonVanillaBosses.LOGGER.debug(
                    "[BossBattleConfig] Применена способность '${template.name}' для ${boss.type.description.string}"
                )
            } else {
                CobblemonVanillaBosses.LOGGER.warn(
                    "[BossBattleConfig] Неизвестная способность '${entry.ability}' для ${boss.type.description.string}, оставлена дефолтная"
                )
            }
        }
    }

    data class BossEntry(
        @SerializedName("templateSpecies") val templateSpecies: String = "",
        @SerializedName("primaryType") val primaryType: String = "normal",
        @SerializedName("secondaryType") val secondaryType: String = "",
        @SerializedName("ability") val ability: String = "",
        @SerializedName("moves") val moves: List<String> = emptyList(),
        @SerializedName("hpMultiplier") val hpMultiplier: Float = 1.0f,
        @SerializedName("minLevel") val minLevel: Int = 60,
        @SerializedName("levelOffsetFromParty") val levelOffsetFromParty: Int = 15,
        @SerializedName("fixedLevel") val fixedLevel: Int = 0,
        @SerializedName("maxLevel") val maxLevel: Int = 0,
        @SerializedName("raidLevel") val raidLevel: Int = 0
    )

    data class BattleConfigData(
        @SerializedName("configVersion") val configVersion: Int = CONFIG_VERSION,
        @SerializedName("wither") val wither: BossEntry = BossEntry(),
        @SerializedName("warden") val warden: BossEntry = BossEntry(),
        @SerializedName("enderDragon") val enderDragon: BossEntry = BossEntry(),
        @SerializedName("elderGuardian") val elderGuardian: BossEntry = BossEntry()
    )

    private data class RawBossEntry(
        @SerializedName("templateSpecies") val templateSpecies: String? = null,
        @SerializedName("primaryType") val primaryType: String? = null,
        @SerializedName("secondaryType") val secondaryType: String? = null,
        @SerializedName("ability") val ability: String? = null,
        @SerializedName("moves") val moves: List<String>? = null,
        @SerializedName("hpMultiplier") val hpMultiplier: Float? = null,
        @SerializedName("minLevel") val minLevel: Int? = null,
        @SerializedName("levelOffsetFromParty") val levelOffsetFromParty: Int? = null,
        @SerializedName("fixedLevel") val fixedLevel: Int? = null,
        @SerializedName("maxLevel") val maxLevel: Int? = null,
        @SerializedName("raidLevel") val raidLevel: Int? = null
    ) {
        fun needsUpgrade(): Boolean = templateSpecies == null
            || fixedLevel == null
            || maxLevel == null
            || raidLevel == null
    }

    private data class RawBattleConfigData(
        @SerializedName("configVersion") val configVersion: Int? = null,
        @SerializedName("wither") val wither: RawBossEntry? = null,
        @SerializedName("warden") val warden: RawBossEntry? = null,
        @SerializedName("enderDragon") val enderDragon: RawBossEntry? = null,
        @SerializedName("elderGuardian") val elderGuardian: RawBossEntry? = null
    )
}
