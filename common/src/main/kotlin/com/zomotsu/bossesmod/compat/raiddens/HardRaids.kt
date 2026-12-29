package com.zomotsu.bossesmod.compat.raiddens

import com.cobblemon.mod.common.api.battles.model.PokemonBattle
import com.cobblemon.mod.common.api.pokemon.stats.Stats
import com.cobblemon.mod.common.battles.runner.ShowdownService
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.necro.raid.dens.common.data.raid.RaidBoss
import com.necro.raid.dens.common.raids.RaidInstance
import com.necro.raid.dens.common.raids.helpers.RaidHelper
import com.necro.raid.dens.common.registry.CustomRaidRegistries
import com.necro.raid.dens.common.showdown.events.ShowdownEvents
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.battle.BossAttacks
import com.zomotsu.bossesmod.battle.RaidActors
import com.zomotsu.bossesmod.battle.RaidFinale
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CampfireBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.neoforged.neoforge.common.ModConfigSpec
import java.util.UUID

/**
 * Сложный рейд одного босса. [boss] — имя в файлах: обычный рейд raid_<boss>, сложный raid_<boss>_hard, тексты hard_raid.<boss>.
 *
 * У каждого босса своя угроза, о которой он предупреждает, и свой ответ на неё. Правила самих ударов лежат в
 * data/cobblemon_vanilla_bosses/cobblemonraiddens/showdown/conditions: [threat] вешается на босса на ход угрозы, [strike] — на
 * следующий ход, если угроза идёт два хода, [always] — на весь бой, [curse] — со второй фазы.
 */
enum class HardRaid(
    val boss: String, val threat: String, val strike: String?, val always: String?, val curse: String?,
    private val enabled: () -> ModConfigSpec.BooleanValue,
    /** Лампы арены без состояния «горит»: какой блок стоит, на что меняется в темноте и в ярости. */
    val lamp: Block, internal val lampDark: Block, internal val lampRage: Block,
    internal val dust: Block, internal val gather: ParticleOptions, internal val spark: ParticleOptions,
    internal val sounds: Sounds
) {
    /** Звуковой удар: защита или смена покемона. */
    WARDEN(
        "warden", "wardensonic", null, "wardenquiet", null, { BossesConfig.WARDEN_HARD_RAID_ENABLED },
        Blocks.SHROOMLIGHT, Blocks.SCULK, Blocks.SHROOMLIGHT, Blocks.SCULK, ParticleTypes.SCULK_CHARGE_POP, ParticleTypes.SCULK_SOUL,
        Sounds(SoundEvents.WARDEN_EMERGE, SoundEvents.WARDEN_SONIC_CHARGE, SoundEvents.WARDEN_HEARTBEAT, SoundEvents.WARDEN_ROAR)
    ),
    /** Копит разрушение и бьёт последним: сбивает сверхэффективная атака. */
    WITHER(
        "wither", "witherdoom", null, null, "witherblight", { BossesConfig.WITHER_HARD_RAID_ENABLED },
        Blocks.SHROOMLIGHT, Blocks.BLACKSTONE, Blocks.MAGMA_BLOCK, Blocks.SOUL_SAND, ParticleTypes.LARGE_SMOKE, ParticleTypes.SOUL_FIRE_FLAME,
        Sounds(SoundEvents.WITHER_SPAWN, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundEvents.SOUL_ESCAPE.value(), SoundEvents.WITHER_AMBIENT)
    ),
    /** Взлетает, и ход до него не достать, потом пикирует: защита на втором ходу. */
    DRAGON(
        "ender_dragon", "dragonsky", "dragondive", null, null, { BossesConfig.ENDER_DRAGON_HARD_RAID_ENABLED },
        Blocks.PEARLESCENT_FROGLIGHT, Blocks.PURPUR_BLOCK, Blocks.CRYING_OBSIDIAN, Blocks.END_STONE, ParticleTypes.DRAGON_BREATH, ParticleTypes.PORTAL,
        Sounds(SoundEvents.ENDER_DRAGON_GROWL, SoundEvents.ENDER_DRAGON_FLAP, SoundEvents.ENDER_DRAGON_FLAP, SoundEvents.ENDER_DRAGON_GROWL)
    ),
    /** Выставляет шипы: кто ударит в этот ход, поранится сам. */
    GUARDIAN(
        "elder_guardian", "guardianspikes", null, null, "guardianfatigue", { BossesConfig.ELDER_GUARDIAN_HARD_RAID_ENABLED },
        Blocks.SEA_LANTERN, Blocks.DARK_PRISMARINE, Blocks.SHROOMLIGHT, Blocks.PRISMARINE, ParticleTypes.BUBBLE_POP, ParticleTypes.SPLASH,
        Sounds(SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundEvents.ELDER_GUARDIAN_CURSE, SoundEvents.AMETHYST_BLOCK_CHIME, SoundEvents.ELDER_GUARDIAN_CURSE)
    );

    internal class Sounds(val enter: SoundEvent, val threat: SoundEvent, val hum: SoundEvent, val roar: SoundEvent)

    val normalId: ResourceLocation = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "raid_$boss")
    val hardId: ResourceLocation = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "raid_${boss}_hard")

    /** Настройка этого рейда. */
    val setting: ModConfigSpec.BooleanValue get() = enabled()

    fun isEnabled(): Boolean = setting.get()
}

/**
 * Ведёт сложные рейды. Бой считает Raid Dens, а здесь то, чего он не умеет: угроза с предупреждением для каждого игрока,
 * фазы, свет арены и сцены. Бой у каждого игрока свой, общее только здоровье, поэтому счёт ходов свой у каждого боя, а
 * фаза одна на рейд.
 */
object HardRaids {

    /** [from] — с какой доли здоровья идёт фаза, [every] — через сколько ходов угроза. */
    enum class Phase(val from: Float, val every: Int) { HUNT(1f, 4), DARK(0.6f, 3), RAGE(0.25f, 2) }

    /** На каком ходу первая угроза: игрок успевает осмотреться. */
    const val FIRST_THREAT = 3

    /** Сколько секунд остаётся у игроков в последней фазе. */
    const val RAGE_SECONDS = 300

    /** Не чаще одной смены фазы за столько тиков: каждую должно быть видно. */
    private const val PHASE_GAP = 60

    private const val ENTRANCE = 5

    /** Общий свет арены в темноте и в ярости; до них он 14. */
    private const val DIM = 4
    private const val GLOOM = 9

    /** Через сколько тиков после перемены показать свет: сервер считает его в фоне, второй раз — на случай, если не успел. */
    private val SHOW_LIGHT = setOf(4, 20)

    internal class Turns {
        var turn = 0
        var next = FIRST_THREAT
        /** Босс грозит этому игроку на этом ходу. */
        var charging = false
        /** На каком ходу вторая половина угрозы. */
        var strike = -1
    }

    class Fight internal constructor(val raid: HardRaid, val instance: RaidInstance, val boss: PokemonEntity) {
        var phase = Phase.HUNT
            internal set
        internal var age = 0
        internal var changed = 0
        /** Когда огни арены менялись в последний раз. */
        internal var relit = 0
        internal var health = instance.currentHealth
        internal var over = false
        internal val lights = ArrayList<BlockPos>()
        internal val lamps = ArrayList<BlockPos>()
        private val turns = HashMap<UUID, Turns>()

        internal fun turns(battle: PokemonBattle, first: () -> Unit) = turns.getOrPut(battle.battleId) { first(); Turns() }

        /** Грозит ли босс этому бою прямо сейчас. */
        fun isCharging(battle: PokemonBattle): Boolean = turns[battle.battleId]?.charging == true

        /** Идёт второй ход угрозы. */
        fun isStriking(battle: PokemonBattle): Boolean = turns[battle.battleId]?.let { it.charging && it.strike == it.turn } == true

        internal fun anyCharging() = turns.values.any { it.charging }
    }

    private val fights = LinkedHashMap<UUID, Fight>()

    fun fight(raid: UUID): Fight? = fights[raid]

    /** Чем заменить рейд кристалла, в котором записан [stored]; null — оставить как есть. */
    fun instead(level: Level?, stored: ResourceLocation?): RaidBoss? {
        if (level == null || level.isClientSide || stored == null) return null
        val raid = HardRaid.entries.firstOrNull { it.normalId == stored && it.isEnabled() } ?: return null
        return CustomRaidRegistries.RAID_REGISTRY.getRaidBoss(raid.hardId)
    }

    fun tick(server: MinecraftServer) {
        // Raid Dens читает рейды с диска в фоне и забывает через полчаса; сложный должен быть под рукой, когда игрок нажмёт на кристалл
        if (server.tickCount % 100 == 0) HardRaid.entries.filter { it.isEnabled() }.forEach { CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(it.hardId) }
        val raids = RaidHelper.ACTIVE_RAIDS
        if (raids.isEmpty() && fights.isEmpty()) return
        for ((id, session) in raids.toMap()) {
            val raid = session.boss()?.id?.let { id -> HardRaid.entries.firstOrNull { it.hardId == id } } ?: continue
            val instance = session.active ?: continue
            if (fights[id]?.instance !== instance) {
                fights.remove(id)?.let(::leave)
                fights[id] = Fight(raid, instance, instance.bossEntity ?: continue)
            }
        }
        val iterator = fights.entries.iterator()
        while (iterator.hasNext()) {
            val (id, fight) = iterator.next()
            if (raids[id]?.active === fight.instance && !fight.boss.isRemoved) try {
                tick(fight, raids.getValue(id).activePlayers().toList())
                continue
            } catch (t: Throwable) {
                // Рейд доиграет и без наших сцен
                CobblemonVanillaBosses.LOGGER.error("[HardRaid] The {} raid lost its scenes", fight.raid.boss, t)
                fight.over = true
                continue
            }
            leave(fight)
            iterator.remove()
        }
    }

    private fun leave(fight: Fight) = RaidActors.forget(fight.boss)

    private fun tick(fight: Fight, players: List<ServerPlayer>) {
        if (fight.over) return
        val instance = fight.instance
        val level = fight.boss.level() as? ServerLevel ?: return
        fight.age++
        enter(fight, level)
        if (fight.age - fight.relit in SHOW_LIGHT) showLight(fight, level, players)
        if (instance.maxHealth <= 0) return
        val health = instance.currentHealth
        if (health <= 0) {
            fight.over = true
            RaidFinale.begin(level, fight.boss, players)
            return
        }

        for (battle in instance.battles.toList()) {
            if (battle.ended) continue
            val turns = fight.turns(battle) {
                RaidActors.join(battle, fight.boss)
                // Прошлый бой этого игрока мог оборваться посреди угрозы
                battle.players.forEach { BossAttacks.settle(fight.boss, it) }
                fight.raid.always?.let { rule(battle, it) }
                if (fight.phase != Phase.HUNT) fight.raid.curse?.let { rule(battle, it) }
                if (fight.phase == Phase.DARK) instance.sendEvent(ShowdownEvents.ShieldAddShowdownEvent(), battle)
            }
            if (battle.turn != turns.turn) {
                turns.turn = battle.turn
                if (turns.charging && turns.turn != turns.strike) battle.players.forEach { BossAttacks.settle(fight.boss, it) }
                turns.charging = false
                RaidActors.dive(battle, false)
                if (turns.turn == turns.strike) strike(fight, battle, turns)
                else if (turns.turn >= turns.next) threat(fight, battle, turns)
            }
        }
        if (fight.anyCharging() && fight.age % 8 == 0) hum(fight, level)

        if (health < fight.health) players.firstOrNull()?.let { BossAttacks.onBossHurt(it, fight.boss, (fight.health - health) / instance.maxHealth) }
        fight.health = health

        val part = health / instance.maxHealth
        val next = Phase.entries.getOrNull(fight.phase.ordinal + 1)
        if (next != null && part <= next.from && fight.age - fight.changed >= PHASE_GAP) {
            fight.changed = fight.age
            fight.phase = next
            change(fight, level, players)
        }
    }

    // ---- Появление

    /** Варден выкапывается из пола, остальные являются по-своему. Первые тики он спрятан: клиент ещё не знает о сущности, и анимация потерялась бы. */
    private fun enter(fight: Fight, level: ServerLevel) {
        val boss = fight.boss
        when (fight.age) {
            1 -> {
                fight.changed = -PHASE_GAP
                findLights(fight, level)
                light(fight, level)
                if (BossesConfig.BATTLE_ANIMATIONS.get()) boss.isInvisible = true
            }
            ENTRANCE -> {
                BossAttacks.emerge(boss)
                boss.isInvisible = false
                play(level, boss, fight.raid.sounds.enter, 3f, 1f)
            }
        }
        if (fight.age in ENTRANCE..ENTRANCE + 70 && fight.age % 2 == 0) {
            level.sendParticles(
                BlockParticleOption(ParticleTypes.BLOCK, fight.raid.dust.defaultBlockState()), boss.x, boss.y + 0.2, boss.z, 14, 0.9, 0.1, 0.9, 0.1
            )
        }
    }

    // ---- Угроза

    private fun rule(battle: PokemonBattle, name: String) = ShowdownService.service.send(battle.battleId, arrayOf(">setvolatile $name 1"))

    /** Ход начался, игрок ещё выбирает: предупреждаем его и велим боссу действовать на этом ходу. */
    private fun threat(fight: Fight, battle: PokemonBattle, turns: Turns) {
        turns.next = turns.turn + fight.phase.every
        if (fight.raid.strike != null) {
            // Два хода угрозы и хотя бы ход передышки
            turns.strike = turns.turn + 1
            turns.next = maxOf(turns.next, turns.turn + 3)
        }
        rule(battle, fight.raid.threat)
        warn(fight, battle, turns, "threat")
    }

    private fun strike(fight: Fight, battle: PokemonBattle, turns: Turns) {
        rule(battle, fight.raid.strike ?: return)
        RaidActors.dive(battle, true)
        warn(fight, battle, turns, "strike")
    }

    private fun warn(fight: Fight, battle: PokemonBattle, turns: Turns, key: String) {
        turns.charging = true
        val boss = fight.boss
        // Во второй ход угрозы Дракон уже в небе
        if (key == "threat") battle.players.forEach { BossAttacks.charge(boss, it) }
        play(boss.level() as ServerLevel, boss, fight.raid.sounds.threat, 3f, 0.8f)
        battle.broadcastChatMessage(text(fight.raid, key).withStyle(ChatFormatting.AQUA))
        battle.players.forEach { title(it, fight.raid, key, ChatFormatting.AQUA, 60) }
    }

    /** Пока босс грозит, вокруг него гудит воздух. */
    private fun hum(fight: Fight, level: ServerLevel) {
        val boss = fight.boss
        level.sendParticles(fight.raid.gather, boss.x, boss.y + 1.7, boss.z, 12, 1.1, 0.8, 1.1, 0.02)
        level.sendParticles(fight.raid.spark, boss.x, boss.y + 0.2, boss.z, 3, 1.4, 0.1, 1.4, 0.05)
        if (fight.age % 16 == 0) play(level, boss, fight.raid.sounds.hum, 3f, 1.1f)
    }

    // ---- Фазы

    private fun change(fight: Fight, level: ServerLevel, players: List<ServerPlayer>) {
        val boss = fight.boss
        val instance = fight.instance
        val dark = fight.phase == Phase.DARK
        val battles = instance.battles.filterNot { it.ended }
        for (battle in battles) {
            if (dark) {
                fight.raid.curse?.let { rule(battle, it) }
                instance.sendEvent(ShowdownEvents.ShieldAddShowdownEvent(), battle)
            } else {
                instance.sendEvent(ShowdownEvents.ShieldRemoveShowdownEvent(), battle)
                instance.sendEvent(ShowdownEvents.RaidBoostShowdownEvent(Stats.ATTACK, 1), battle)
                instance.sendEvent(ShowdownEvents.RaidBoostShowdownEvent(Stats.SPECIAL_ATTACK, 1), battle)
            }
            battle.broadcastChatMessage(text(fight.raid, if (dark) "dark" else "rage").withStyle(if (dark) ChatFormatting.DARK_AQUA else ChatFormatting.RED))
        }
        // Это событие Raid Dens само рассылает во все бои рейда
        if (dark) battles.firstOrNull()?.let { instance.sendEvent(ShowdownEvents.ResetPlayerShowdownEvent(), it) }
        else instance.initTimer(RAGE_SECONDS)

        for (player in players) {
            title(player, fight.raid, if (dark) "dark" else "rage", if (dark) ChatFormatting.DARK_AQUA else ChatFormatting.RED, 50)
            if (dark) player.addEffect(MobEffectInstance(MobEffects.DARKNESS, 160, 0, false, false))
        }
        relight(fight, level)
        BossAttacks.raidRoar(boss)
        play(level, boss, fight.raid.sounds.roar, 4f, if (dark) 0.8f else 1.1f)
        play(level, boss, if (dark) SoundEvents.BEACON_DEACTIVATE else SoundEvents.SHIELD_BREAK, 3f, 0.5f)
        level.sendParticles(fight.raid.spark, boss.x, boss.y + 1.5, boss.z, 60, 2.0, 1.5, 2.0, 0.12)
        if (!dark && fight.raid == HardRaid.WARDEN) level.sendParticles(ParticleTypes.SONIC_BOOM, boss.x, boss.y + 1.7, boss.z, 1, 0.0, 0.0, 0.0, 0.0)
    }

    /** Огни арены: лампы, свечи и костры. Их места известны заранее, поэтому свет меняется за один тик. */
    private fun findLights(fight: Fight, level: ServerLevel) {
        val center = fight.boss.blockPosition()
        for (pos in BlockPos.betweenClosed(center.offset(-32, -4, -26), center.offset(32, 26, 48))) {
            val state = level.getBlockState(pos)
            if (state.hasProperty(BlockStateProperties.LIT) || state.`is`(Blocks.LIGHT)) fight.lights.add(pos.immutable())
            else if (state.`is`(fight.raid.lamp)) fight.lamps.add(pos.immutable())
        }
    }

    /**
     * Raid Dens, очищая место под рейд, выключает там свет от блоков, и лампы горели бы, ничего не освещая.
     * Со ScalableLux он считает свет иначе, и включать нечего.
     */
    private fun light(fight: Fight, level: ServerLevel) {
        if (Platform.get().isModLoaded("scalablelux")) return
        (fight.lights + fight.lamps).map(::ChunkPos).toSet().forEach(level.chunkSource.lightEngine::propagateLightSources)
    }

    /** Пересчитанный свет сервер сам не рассылает тем, кто стоит рядом: считает, что клиент справится без него. */
    private fun showLight(fight: Fight, level: ServerLevel, players: List<ServerPlayer>) {
        val chunks = (fight.lights + fight.lamps).map(::ChunkPos).toSet().flatMap { ChunkPos.rangeClosed(it, 1).toList() }.toSet()
        for (chunk in chunks) {
            val packet = ClientboundLightUpdatePacket(chunk, level.lightEngine, null, null)
            players.forEach { it.connection.send(packet) }
        }
    }

    /** Темнота гасит все огни, ярость зажигает костры красным. */
    private fun relight(fight: Fight, level: ServerLevel) {
        fight.relit = fight.age
        val lamp = if (fight.phase == Phase.DARK) fight.raid.lampDark else fight.raid.lampRage
        fight.lamps.forEach { level.setBlock(it, lamp.defaultBlockState(), 2 or 16) }
        for (pos in fight.lights) {
            val state = level.getBlockState(pos)
            if (state.`is`(Blocks.LIGHT)) {
                level.setBlock(pos, state.setValue(BlockStateProperties.LEVEL, if (fight.phase == Phase.DARK) DIM else GLOOM), 2 or 16)
                continue
            }
            if (!state.hasProperty(BlockStateProperties.LIT)) continue
            val lit = fight.phase == Phase.RAGE && state.block is CampfireBlock
            val now = if (lit) Blocks.CAMPFIRE.withPropertiesOf(state) else state
            level.setBlock(pos, now.setValue(BlockStateProperties.LIT, lit), 2 or 16)
        }
    }

    // ---- Мелочи

    private fun text(raid: HardRaid, key: String) = Component.translatable("cobblemon_vanilla_bosses.hard_raid.${raid.boss}.$key")

    private fun title(player: ServerPlayer, raid: HardRaid, key: String, color: ChatFormatting, stay: Int) {
        player.connection.send(ClientboundSetTitlesAnimationPacket(6, stay, 12))
        player.connection.send(ClientboundSetSubtitleTextPacket(text(raid, "$key.subtitle")))
        player.connection.send(ClientboundSetTitleTextPacket(text(raid, "$key.title").withStyle(color)))
    }

    private fun play(level: ServerLevel, boss: PokemonEntity, sound: SoundEvent, volume: Float, pitch: Float) =
        level.playSound(null, boss.blockPosition(), sound, SoundSource.HOSTILE, volume, pitch)
}
