package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.api.battles.model.PokemonBattle
import com.cobblemon.mod.common.battles.BattleRegistry
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.LivingEntity
import java.util.UUID

/**
 * Боссы сложных рейдов, которые двигаются и бьют как боссы мира. В рейде босс — это [PokemonEntity], а бой у каждого
 * игрока свой, поэтому здесь записано, какой бой к какому боссу относится. О классах Raid Dens этот файл не знает.
 */
object RaidActors {

    private val battles = HashMap<UUID, PokemonEntity>()

    fun join(battle: PokemonBattle, boss: PokemonEntity) {
        battles[battle.battleId] = boss
    }

    /** Бои, в которых следующая атака босса — пике сверху. */
    private val dives = HashSet<UUID>()

    fun dive(battle: PokemonBattle, on: Boolean) {
        if (on) dives.add(battle.battleId) else dives.remove(battle.battleId)
    }

    fun isDiving(battle: PokemonBattle): Boolean = battle.battleId in dives

    fun forget(boss: PokemonEntity) {
        dives.removeIf { battles[it] === boss }
        battles.values.removeIf { it === boss }
    }

    /** Босс рейда, если атакует именно он; null — это покемон игрока или обычный бой. */
    fun of(user: BattlePokemon): PokemonEntity? {
        if (battles.isEmpty() || user.actor is PlayerBattleActor) return null
        return battles[user.actor.battle.battleId]
    }

    /** Игрок сам бьётся с этим боссом, и чужие движения ему видеть незачем: в его бою босс занят другим. */
    fun isBusy(player: ServerPlayer, boss: LivingEntity): Boolean {
        if (boss !is PokemonEntity || battles.isEmpty()) return false
        val battle = BattleRegistry.getBattleByParticipatingPlayer(player) ?: return false
        return battles[battle.battleId] === boss
    }

    /** Варден мира или Варден рейда. */
    fun isWarden(boss: LivingEntity): Boolean = BossKind.of(boss) == BossKind.WARDEN
}
