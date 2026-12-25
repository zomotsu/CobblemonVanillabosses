package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.api.battles.model.actor.AIBattleActor
import com.cobblemon.mod.common.api.battles.model.actor.ActorType
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor
import com.cobblemon.mod.common.api.battles.model.actor.FleeableBattleActor
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI
import com.cobblemon.mod.common.battles.ai.StrongBattleAI
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3

class BossBattleActor(
    val bossEntity: LivingEntity,
    val battlePokemon: BattlePokemon,
    override val fleeDistance: Float = 64.0f,
    ai: BattleAI = StrongBattleAI(5)
) : AIBattleActor(bossEntity.uuid, listOf(battlePokemon), ai),
    EntityBackedBattleActor<LivingEntity>,
    FleeableBattleActor {

    override val initialPos: Vec3? = bossEntity.position()

    override val entity: LivingEntity
        get() = bossEntity

    override fun getName(): MutableComponent =
        (bossEntity.customName ?: bossEntity.displayName)?.copy() ?: Component.literal("Boss")

    override fun onUseMove(user: BattlePokemon, target: BattlePokemon?) {
        super.onUseMove(user, target)
        BossAttacks.onUseMove(this, target)
    }

    override fun nameOwned(name: String): MutableComponent =
        Component.literal(name)

    override fun getWorldAndPosition(): Pair<ServerLevel, Vec3>? {
        val level = bossEntity.level() as? ServerLevel ?: return null
        return level to bossEntity.position()
    }

    override val type: ActorType = ActorType.WILD
}
