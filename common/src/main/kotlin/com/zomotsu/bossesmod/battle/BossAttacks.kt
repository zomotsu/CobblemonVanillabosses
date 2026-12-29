package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.api.moves.MoveTemplate
import com.cobblemon.mod.common.api.moves.Moves
import com.cobblemon.mod.common.api.moves.categories.DamageCategories
import com.cobblemon.mod.common.battles.ShowdownInterpreter
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.mixin.GuardianInvoker
import com.zomotsu.bossesmod.network.BossMovePayload
import com.zomotsu.bossesmod.network.BossPosePayload
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Атаки босса в бою видны в мире: босс двигается ([BossPose]), а луч, шары, волну или кольца рисует клиент
 * своими эффектами цвета типа атаки ([MoveStyle], MoveEffects). Бой ждёт попадания, поэтому полоска здоровья падает вместе с ударом. На урон это не влияет.
 */
object BossAttacks {

    private val STYLES = mapOf(
        "shadowball" to MoveStyle.BALL, "sludgebomb" to MoveStyle.BALL, "aurasphere" to MoveStyle.BALL, "energyball" to MoveStyle.BALL,
        "darkpulse" to MoveStyle.RINGS, "boomburst" to MoveStyle.RINGS, "hypervoice" to MoveStyle.RINGS,
        "earthquake" to MoveStyle.QUAKE, "earthpower" to MoveStyle.QUAKE,
        "surf" to MoveStyle.SURF, "muddywater" to MoveStyle.SURF,
        "flamethrower" to MoveStyle.BREATH, "dragonbreath" to MoveStyle.BREATH, "fireblast" to MoveStyle.BREATH,
        "psychic" to MoveStyle.PSYCHIC, "psyshock" to MoveStyle.PSYCHIC,
        "powergem" to MoveStyle.SHARDS
    )

    /** Варден бьёт по-своему: из груди, кулаками и скалком. */
    private val WARDEN = mapOf(
        MoveStyle.RINGS to MoveStyle.SONIC, MoveStyle.QUAKE to MoveStyle.FISSURE,
        MoveStyle.JAWS to MoveStyle.RIBS, MoveStyle.AURA to MoveStyle.HEART
    )

    /** Иссушитель бьёт головами, рёбрами и костями из песка душ. */
    private fun wither(style: MoveStyle, type: String): MoveStyle = when (style) {
        MoveStyle.RINGS -> MoveStyle.HOLE
        MoveStyle.BALL -> when (type) {
            "poison", "ground" -> MoveStyle.ROOTS
            "fighting" -> MoveStyle.SPHERE
            else -> MoveStyle.SKULL
        }
        MoveStyle.AURA -> MoveStyle.CROWN
        else -> style
    }

    /** Древний страж бьёт глазом и шипами. */
    private val GUARDIAN = mapOf(
        MoveStyle.BEAM to MoveStyle.FREEZE, MoveStyle.SURF to MoveStyle.TIDE,
        MoveStyle.PSYCHIC to MoveStyle.CAGE, MoveStyle.SHARDS to MoveStyle.GEMS
    )

    /** Дракон бьёт пастью и глазами. */
    private fun dragon(style: MoveStyle, type: String): MoveStyle = when (style) {
        MoveStyle.BREATH -> MoveStyle.BLAZE
        MoveStyle.PSYCHIC -> MoveStyle.CRYSTALS
        MoveStyle.BALL, MoveStyle.BEAM, MoveStyle.RINGS -> if (type == "dragon") MoveStyle.SERPENT else if (type == "steel") MoveStyle.COMET else style
        else -> style
    }

    /** Чем бьёт атака, видно и игроку без этого мода на клиенте: ему сервер шлёт обычные частицы. */
    private val PARTICLES = mapOf(
        "ghost" to ParticleTypes.WITCH, "dark" to ParticleTypes.SMOKE, "poison" to ParticleTypes.ITEM_SLIME,
        "fighting" to ParticleTypes.END_ROD, "ice" to ParticleTypes.SNOWFLAKE, "water" to ParticleTypes.SPLASH,
        "psychic" to ParticleTypes.WITCH, "rock" to ParticleTypes.CRIT, "steel" to ParticleTypes.FIREWORK,
        "dragon" to ParticleTypes.DRAGON_BREATH, "fire" to ParticleTypes.FLAME, "electric" to ParticleTypes.ELECTRIC_SPARK,
        "grass" to ParticleTypes.HAPPY_VILLAGER, "sculk" to ParticleTypes.SCULK_SOUL, "soul" to ParticleTypes.SOUL_FIRE_FLAME, "gem" to ParticleTypes.CRIT
    )

    /** Кусок земли: летит по [path] (номер тика жизни -> место), крутится и исчезает через [life] тиков. */
    private class Voxel(
        val entity: Entity, val life: Int, val size: Vec3, val spin: Float, val rotation: Quaternionf, val path: (Int) -> Vec3
    ) {
        var age = 0
    }

    private class Show(
        val level: ServerLevel, val viewer: ServerPlayer, val boss: LivingEntity, val target: Entity,
        val style: MoveStyle, val type: String, val pose: BossPose
    ) {
        var ticks = 0
        var hit = false
        val voxels = ArrayList<Voxel>()
        val random = level.random
        val land = pose.hitTick + style.landAfter(target.position().subtract(boss.position()).horizontalDistance())
    }

    private const val MAX_TICKS = 110

    private val shows = ArrayList<Show>()

    /** Босс применил атаку: Cobblemon зовёт это из очереди боя, перед уроном. */
    fun onUseMove(actor: BossBattleActor, target: BattlePokemon?) {
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        val battle = actor.battle
        val active = BossBattleManager.getActiveBattle(actor.entity) ?: return
        val message = ShowdownInterpreter.lastCauser[battle.battleId] ?: return
        val move = message.effectAt(1)?.id?.let(Moves::getByName) ?: return
        val pokemon = target?.takeIf { it !== actor.battlePokemon }?.entity
            ?: battle.getActor(active.player)?.activePokemon?.firstOrNull()?.battlePokemon?.entity
        val landed = try {
            show(active.player, active.boss, pokemon ?: active.player, move, message.hasOptionalArgument("miss"))
        } catch (t: Throwable) {
            // Украшение не должно ломать бой
            CobblemonVanillaBosses.LOGGER.error("[BossBattle] Could not show the move {}", move.name, t)
            return
        }
        battle.dispatchToFront { UntilDispatch { landed() || battle.ended } }
    }

    /** Атака босса сложного рейда ([RaidActors]). Бои игроков идут разом, и каждый видит босса в своём бою. */
    fun onRaidMove(user: BattlePokemon, target: BattlePokemon?) {
        val boss = RaidActors.of(user) ?: return
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        val battle = user.actor.battle
        val viewer = battle.players.firstOrNull() ?: return
        val message = ShowdownInterpreter.lastCauser[battle.battleId] ?: return
        val move = message.effectAt(1)?.id?.let(Moves::getByName) ?: return
        val pokemon = target?.takeIf { it !== user }?.entity ?: battle.getActor(viewer)?.activePokemon?.firstOrNull()?.battlePokemon?.entity
        val aim = pokemon ?: viewer
        val landed = try {
            show(viewer, boss, aim, move, message.hasOptionalArgument("miss"), if (RaidActors.isDiving(battle)) MoveStyle.JAWS else null)
        } catch (t: Throwable) {
            CobblemonVanillaBosses.LOGGER.error("[HardRaid] Could not show the move {}", move.name, t)
            return
        }
        battle.dispatchToFront { UntilDispatch { landed() || battle.ended } }
    }

    /** Босс рейда появляется на арене. */
    fun emerge(boss: LivingEntity) {
        if (BossesConfig.BATTLE_ANIMATIONS.get()) sendPose(boss, boss, BossPose.EMERGE)
    }

    /** Босс рейда грозит игроку. */
    fun charge(boss: LivingEntity, player: ServerPlayer) {
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        face(boss, player)
        sendPose(boss, player, if (BossKind.of(boss) == BossKind.DRAGON) BossPose.SOAR else BossPose.CHARGE, player)
    }

    /** Угроза прошла. Если босс всё ещё замер в ней, клиент вернёт его на место. */
    fun settle(boss: LivingEntity, player: ServerPlayer) {
        if (BossesConfig.BATTLE_ANIMATIONS.get()) sendPose(boss, player, BossPose.SETTLE, player)
    }

    /** Рёв при смене фазы рейда. */
    fun raidRoar(boss: LivingEntity) {
        if (BossesConfig.BATTLE_ANIMATIONS.get()) sendPose(boss, boss, BossPose.ROAR)
    }

    /** Свой эффект Cobblemon поверх нашей атаки не нужен: он чужой по виду и задерживает урон. */
    @JvmStatic
    fun drawsOwnEffect(user: BattlePokemon): Boolean = (user.actor is BossBattleActor || RaidActors.of(user) != null) && BossesConfig.BATTLE_ANIMATIONS.get()

    /** Показывает атаку [move]; возвращает проверку «удар уже достиг цели». [missed] — атака уйдёт мимо [target]. */
    fun show(player: ServerPlayer, boss: LivingEntity, target: Entity, move: MoveTemplate, missed: Boolean = false, look: MoveStyle? = null): () -> Boolean {
        val aim = if (missed) aside(player, boss, target) ?: target else target
        val show = start(player, boss, aim, move, look)
        return { show.hit || show !in shows }
    }

    /** Невидимые цели промахов: кому показываем и сколько тиков осталось. */
    private class Decoy(val entity: Entity, val viewer: ServerPlayer, var left: Int)

    private val decoys = ArrayList<Decoy>()

    /** Место сбоку от [target], куда уйдёт промах: где свободно и подальше от глаз игрока. */
    private fun aside(player: ServerPlayer, boss: LivingEntity, target: Entity): Entity? {
        val level = player.serverLevel()
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        val away = target.bbWidth + 2.6
        val middle = target.boundingBox.center
        fun clip(from: Vec3, to: Vec3) = level.clip(ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target))
        val spots = listOf(1.0, -1.0).map { middle.add(way.z * away * it, 0.0, -way.x * away * it) }
        val spot = spots.filter { clip(middle, it).type == HitResult.Type.MISS }.ifEmpty { spots }.maxBy { it.distanceToSqr(player.eyePosition) }
        val floor = clip(spot, spot.subtract(0.0, middle.y - target.y + 3, 0.0))
        val y = if (floor.type == HitResult.Type.MISS) target.y else floor.location.y
        val decoy = SceneParts.decoy(level, Vec3(spot.x, y, spot.z), target.bbWidth, target.bbHeight) ?: return null
        decoys.add(Decoy(decoy, player, MAX_TICKS + 60))
        return decoy
    }

    private fun start(player: ServerPlayer, boss: LivingEntity, target: Entity, move: MoveTemplate, forced: MoveStyle?): Show {
        val type = move.elementalType.name.lowercase()
        val kind = BossKind.of(boss)
        val style = forced ?: when {
            move.damageCategory == DamageCategories.STATUS -> MoveStyle.AURA
            else -> STYLES[move.name] ?: if (move.damageCategory == DamageCategories.PHYSICAL) MoveStyle.JAWS
                else if (type == "fire") MoveStyle.BREATH else MoveStyle.BEAM
        }.let {
            when {
                RaidActors.isWarden(boss) -> WARDEN[it] ?: it
                kind == BossKind.WITHER -> wither(it, type)
                kind == BossKind.GUARDIAN -> GUARDIAN[it] ?: it
                kind == BossKind.DRAGON -> dragon(it, type)
                else -> it
            }
        }
        val look = if (RaidActors.isWarden(boss) && (style in WARDEN.values || type in setOf("normal", "dark"))) "sculk"
            else if (style == MoveStyle.SPHERE) "soul" else if (style == MoveStyle.CROWN) "dark"
            else if (style == MoveStyle.GEMS) "gem" else type
        val pose = when {
            style == MoveStyle.AURA -> BossPose.AURA
            style == MoveStyle.JAWS -> if (forced != null) BossPose.DIVE else BossPose.LUNGE
            style == MoveStyle.QUAKE || style == MoveStyle.SURF -> BossPose.SLAM
            style == MoveStyle.SONIC -> BossPose.SONIC
            style == MoveStyle.FISSURE -> BossPose.POUND
            style == MoveStyle.RIBS -> BossPose.CLAMP
            style == MoveStyle.HEART -> BossPose.HEART
            style == MoveStyle.HOLE -> BossPose.VORTEX
            style == MoveStyle.SKULL -> BossPose.SPIT
            style == MoveStyle.ROOTS -> BossPose.UPROOT
            style == MoveStyle.SPHERE -> BossPose.WEAVE
            style == MoveStyle.CROWN -> BossPose.CROWN
            style == MoveStyle.FREEZE -> BossPose.FREEZE
            style == MoveStyle.TIDE -> BossPose.TIDE
            style == MoveStyle.CAGE -> BossPose.GAZE
            style == MoveStyle.GEMS -> BossPose.VOLLEY
            style == MoveStyle.SERPENT -> BossPose.UNLEASH
            style == MoveStyle.BLAZE -> BossPose.BLAZE
            style == MoveStyle.CRYSTALS -> BossPose.STARE
            style == MoveStyle.COMET -> BossPose.HURL
            else -> BossPose.SHOOT
        }
        val show = Show(player.serverLevel(), player, boss, target, style, look, pose)
        shows.add(show)
        face(boss, target)
        // Ванильная анимация звукового удара: её увидит и игрок без этого мода
        if (pose == BossPose.SONIC && boss is Warden) show.level.broadcastEntityEvent(boss, 62.toByte())
        sendPose(boss, target, pose, player)
        send(boss, BossMovePayload(boss.id, target.id, style.ordinal, look, pose.hitTick), player)
        // Игроку без этого мода на клиенте остаётся ванильный луч
        if (boss is ElderGuardian && pose == BossPose.FREEZE && !Platform.get().canSend(player, BossMovePayload.TYPE)) {
            (boss as GuardianInvoker).`bossesmod$setBeamTarget`(target.id)
        }
        return show
    }

    /** Рёв в начале боя, как крик покемона, выпущенного из шара. */
    fun roar(player: ServerPlayer, boss: LivingEntity) {
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        sendPose(boss, player, BossPose.ROAR)
        val (sound, pitch) = when (boss) {
            is WitherBoss -> SoundEvents.WITHER_AMBIENT to 0.7f
            is Warden -> SoundEvents.WARDEN_ROAR to 1f
            is EnderDragon -> SoundEvents.ENDER_DRAGON_GROWL to 1f
            else -> SoundEvents.ELDER_GUARDIAN_AMBIENT to 0.7f
        }
        player.serverLevel().playSound(null, boss.blockPosition(), sound, SoundSource.HOSTILE, 2f, pitch)
        if (boss is Warden) boss.pose = Pose.ROARING
    }

    /** Босс побеждён: начинается его последнее движение. */
    fun perish(player: ServerPlayer, boss: LivingEntity) {
        face(boss, player)
        sendPose(boss, player, BossFinale.pose(boss) ?: return)
    }

    /** Рёв Вардена — это ванильная поза; её надо снять, иначе он останется с ней после боя. */
    fun stopRoar(boss: LivingEntity) {
        if (boss is Warden && boss.pose == Pose.ROARING) boss.pose = Pose.STANDING
        if (boss is ElderGuardian) (boss as GuardianInvoker).`bossesmod$setBeamTarget`(0)
    }

    /** Покемон игрока попал: [part] — какую часть здоровья снял удар. */
    fun onBossHurt(player: ServerPlayer, boss: LivingEntity, part: Float) {
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        val level = player.serverLevel()
        sendPose(boss, player, BossPose.HURT)
        GroundScene.flinch(boss)
        val sound = when (BossKind.of(boss)) {
            BossKind.WITHER -> SoundEvents.WITHER_HURT
            BossKind.WARDEN -> SoundEvents.WARDEN_HURT
            BossKind.DRAGON -> SoundEvents.ENDER_DRAGON_HURT
            else -> SoundEvents.ELDER_GUARDIAN_HURT
        }
        level.playSound(null, boss.blockPosition(), sound, SoundSource.HOSTILE, 1.5f, 1f)
        val at = boss.boundingBox.center
        level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10 + (part * 60).toInt(), 0.6, 0.8, 0.6, 0.5)
        if (part > 0.3f) level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 3, 0.8, 0.8, 0.8, 0.0)
    }

    private fun sendPose(boss: LivingEntity, target: Entity, pose: BossPose, viewer: ServerPlayer? = null) =
        send(boss, BossPosePayload(boss.id, target.id, pose.ordinal), viewer)

    /** [viewer] — чей это бой; null — движение видно всем. */
    private fun send(boss: LivingEntity, payload: CustomPacketPayload, viewer: ServerPlayer? = null) {
        val level = boss.level() as? ServerLevel ?: return
        for (player in level.players()) {
            if (viewer != null && player !== viewer && RaidActors.isBusy(player, boss)) continue
            if (player.distanceToSqr(boss) < 96.0 * 96.0 && Platform.get().canSend(player, payload.type())) {
                Platform.get().send(player, payload)
            }
        }
    }

    private fun face(boss: LivingEntity, target: Entity) {
        if (boss is EnderDragon) return
        val way = target.position().subtract(boss.position())
        if (way.horizontalDistance() < 0.5) return
        boss.yRot = Math.toDegrees(Math.atan2(-way.x, way.z)).toFloat()
        boss.yHeadRot = boss.yRot
        boss.yBodyRot = boss.yRot
    }

    fun tick() {
        decoys.removeIf { decoy -> (--decoy.left <= 0).also { if (it) SceneParts.discard(decoy.entity) } }
        val iterator = shows.iterator()
        while (iterator.hasNext()) {
            val show = iterator.next()
            show.ticks++
            move(show)
            val alive = !show.boss.isRemoved && show.boss.level() === show.level
            if (alive && show.ticks < MAX_TICKS) play(show)
            val finished = show.ticks > show.pose.hitTick + 4 && show.hit && show.voxels.isEmpty()
            if (finished || !alive || show.ticks >= MAX_TICKS) {
                show.voxels.forEach { SceneParts.discard(it.entity) }
                iterator.remove()
            }
        }
    }

    /** Игрок вышел: сервер может остановиться следом. */
    fun onPlayerLoggedOut(player: ServerPlayer) {
        decoys.removeIf { decoy -> (decoy.viewer === player).also { if (it) SceneParts.discard(decoy.entity) } }
        shows.removeIf { show ->
            if (show.viewer !== player) return@removeIf false
            show.voxels.forEach { SceneParts.discard(it.entity) }
            true
        }
    }

    private fun move(show: Show) {
        val iterator = show.voxels.iterator()
        while (iterator.hasNext()) {
            val voxel = iterator.next()
            voxel.age++
            val at = voxel.path(voxel.age)
            // Блок у самых глаз закрыл бы весь экран
            if (voxel.age > voxel.life || at.distanceToSqr(show.viewer.eyePosition) < 2.4 * 2.4) {
                SceneParts.discard(voxel.entity)
                iterator.remove()
                continue
            }
            voxel.entity.setPos(at.x, at.y, at.z)
            if (voxel.age == (voxel.life - 4).coerceAtLeast(1)) {
                SceneParts.morphCube(voxel.entity, voxel.size.scale(0.05), voxel.rotation, 4)
            } else if (voxel.age % 3 == 1 && voxel.age < voxel.life - 4) {
                voxel.rotation.rotateXYZ(voxel.spin * 2, voxel.spin * 3, voxel.spin)
                SceneParts.morphCube(voxel.entity, voxel.size, voxel.rotation, 3)
            }
        }
    }

    // ---- Атаки

    private fun mouth(show: Show): Vec3 {
        val boss = show.boss
        val way = show.target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        // Части тела дракона на сервере стоят, пока его двигает сцена, поэтому рот считаем сами
        if (BossKind.of(boss) == BossKind.DRAGON) return boss.position().add(way.scale(7.5)).add(0.0, 1.2, 0.0)
        return boss.position().add(0.0, boss.bbHeight * 0.7, 0.0).add(way.scale(boss.bbWidth / 2 + 0.6))
    }

    private fun goal(show: Show): Vec3 = show.target.boundingBox.center

    /** Сервер отвечает за звуки, летящие куски земли и миг удара; остальное рисует клиент (MoveEffects). */
    private fun play(show: Show) {
        val t = show.ticks
        val hit = show.pose.hitTick
        val mouth = mouth(show)
        when (show.style) {
            MoveStyle.BALL -> {
                val count = if (BossKind.of(show.boss) == BossKind.WITHER) 3 else 1
                val shot = if (BossKind.of(show.boss) == BossKind.WITHER) SoundEvents.WITHER_SHOOT else SoundEvents.ENDER_DRAGON_SHOOT
                for (i in 0 until count) if (t == hit + i * 4) sound(show, mouth, shot, 1.5f, 0.9f)
            }
            MoveStyle.BEAM -> if (t == hit) {
                sound(show, mouth, SoundEvents.WARDEN_SONIC_BOOM, 1.2f, 1.5f)
                sound(show, goal(show), SoundEvents.AMETHYST_BLOCK_BREAK, 2f, 0.7f)
            }
            MoveStyle.BREATH -> if (t in hit..hit + 16 && t % 5 == 0) sound(show, mouth, SoundEvents.BLAZE_SHOOT, 1.5f, 0.6f)
            MoveStyle.RINGS -> if (t in hit..hit + 9 && (t - hit) % 3 == 0) {
                sound(show, mouth, if (show.boss is Warden) SoundEvents.WARDEN_SONIC_BOOM else SoundEvents.WITHER_SHOOT, 1.6f, 0.7f)
            }
            MoveStyle.SONIC -> {
                // Ванильный заряд длиннее нашего, поэтому звучит быстрее
                if (t == 1) sound(show, mouth, SoundEvents.WARDEN_SONIC_CHARGE, 3f, 1.25f)
                if (t == 6 || t == 16) sound(show, mouth, SoundEvents.WARDEN_HEARTBEAT, 3f, 0.8f)
                if (t == hit) sound(show, mouth, SoundEvents.WARDEN_SONIC_BOOM, 3f, 0.9f)
                // Пока грудь держит луч, каждый обруч звука гудит
                if (t in hit + 5..hit + 24 && t % 5 == 0) sound(show, goal(show), SoundEvents.WARDEN_SONIC_BOOM, 0.7f, 1.3f + (t - hit) * 0.02f)
                if (t == show.land - 10 || t == show.land - 4) sound(show, goal(show), SoundEvents.WARDEN_HEARTBEAT, 3f, 0.6f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.WARDEN_SONIC_BOOM, 3f, 0.6f)
                    sound(show, goal(show), SoundEvents.SCULK_CATALYST_BLOOM, 3f, 0.6f)
                }
            }
            MoveStyle.FISSURE -> {
                if (t == 1) sound(show, mouth, SoundEvents.WARDEN_ANGRY, 2f, 0.8f)
                if (t == hit) stomp(show)
                if (t in hit..hit + 18 && (t - hit) % 3 == 0) {
                    val part = (t - hit) / 18.0
                    sound(show, show.boss.position().lerp(show.target.position(), part), SoundEvents.DEEPSLATE_BREAK, 3f, 0.5f)
                }
                if (t in hit + 18..hit + 24 && t % 3 == 0) sound(show, goal(show), SoundEvents.DEEPSLATE_PLACE, 3f, 0.5f)
                if (t == show.land - 16) sound(show, mouth, SoundEvents.WARDEN_ROAR, 2f, 1.5f)
                if (t == show.land) {
                    stomp(show)
                    sound(show, goal(show), SoundEvents.MACE_SMASH_GROUND_HEAVY, 3f, 0.6f)
                }
                if (t in show.land + 4..show.land + 24 && t % 5 == 0) sound(show, goal(show), SoundEvents.DEEPSLATE_BREAK, 2f, 0.6f)
            }
            MoveStyle.RIBS -> {
                if (t == 2) sound(show, mouth, SoundEvents.WARDEN_AGITATED, 2f, 0.8f)
                if (t in 4..16 && t % 4 == 0) sound(show, goal(show), SoundEvents.SCULK_BLOCK_SPREAD, 3f, 0.7f)
                if (t == hit - 6 || t == hit) sound(show, goal(show), SoundEvents.BONE_BLOCK_BREAK, 2f, 0.5f)
                // Рёбра скрипят, пока сжимают
                if (t in hit + 9..hit + 20 && t % 4 == 0) sound(show, goal(show), SoundEvents.BONE_BLOCK_HIT, 3f, 0.5f)
                if (t == show.land - 14) sound(show, mouth, SoundEvents.WARDEN_ANGRY, 2f, 0.7f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.WARDEN_ATTACK_IMPACT, 3f, 0.8f)
                    sound(show, goal(show), SoundEvents.EVOKER_FANGS_ATTACK, 2f, 0.7f)
                }
                if (t == show.land + 5) sound(show, goal(show), SoundEvents.SOUL_ESCAPE.value(), 3f, 0.8f)
                if (t == show.land + 8 || t == show.land + 14) sound(show, goal(show), SoundEvents.BONE_BLOCK_BREAK, 3f, 0.8f)
            }
            MoveStyle.HEART -> if (t == hit - 34 || t == hit - 22 || t == hit - 10 || t == hit) {
                sound(show, mouth, if (t == hit) SoundEvents.WARDEN_ROAR else SoundEvents.WARDEN_HEARTBEAT, 3f, if (t == hit) 1.3f else 0.7f)
                // Вспыхивают усики на голове
                show.level.broadcastEntityEvent(show.boss, 61.toByte())
            }
            MoveStyle.HOLE -> {
                if (t == 2) sound(show, mouth, SoundEvents.RESPAWN_ANCHOR_CHARGE, 2f, 0.5f)
                if (t == hit) {
                    sound(show, mouth, SoundEvents.WITHER_SHOOT, 2f, 0.5f)
                    sound(show, mouth, SoundEvents.ENDERMAN_TELEPORT, 2f, 0.5f)
                }
                if (t in hit + 4..hit + 22 && t % 6 == 0) sound(show, goal(show), SoundEvents.SOUL_ESCAPE.value(), 3f, 0.5f)
                if (t == show.land - 12) sound(show, goal(show), SoundEvents.RESPAWN_ANCHOR_CHARGE, 2f, 0.5f)
                if (t == show.land) sound(show, goal(show), SoundEvents.WITHER_BREAK_BLOCK, 1f, 0.6f)
            }
            MoveStyle.SKULL -> {
                if (t == 2) sound(show, mouth, SoundEvents.WITHER_AMBIENT, 1.5f, 0.6f)
                if (t == hit) sound(show, mouth, SoundEvents.WITHER_SHOOT, 2f, 0.6f)
                if (t == hit + 17) sound(show, goal(show), SoundEvents.EVOKER_FANGS_ATTACK, 3f, 0.5f)
                if (t in hit + 19..show.land - 4 && t % 4 == 0) sound(show, goal(show), SoundEvents.BONE_BLOCK_HIT, 3f, 0.5f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.BONE_BLOCK_BREAK, 3f, 0.6f)
                    sound(show, goal(show), SoundEvents.WITHER_BREAK_BLOCK, 1f, 0.7f)
                }
            }
            MoveStyle.ROOTS -> {
                if (t == 4 || t == 9) sound(show, show.boss.position(), SoundEvents.SOUL_SAND_BREAK, 3f, 0.6f)
                if (t == 13) {
                    sound(show, show.boss.position(), SoundEvents.BONE_BLOCK_BREAK, 3f, 0.5f)
                    sound(show, mouth, SoundEvents.WITHER_HURT, 1.2f, 0.6f)
                }
                if (t in hit..show.land - 14 && t % 6 == 0) sound(show, mouth, SoundEvents.SLIME_BLOCK_PLACE, 3f, 0.5f)
                if (t == show.land - 7) sound(show, mouth, SoundEvents.PLAYER_ATTACK_SWEEP, 3f, 0.5f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.BONE_BLOCK_BREAK, 3f, 0.6f)
                    sound(show, goal(show), SoundEvents.SLIME_BLOCK_BREAK, 3f, 0.5f)
                }
            }
            MoveStyle.SPHERE -> {
                if (t in 4..28 && t % 5 == 4) sound(show, mouth, SoundEvents.SOUL_ESCAPE.value(), 3f, 0.7f + t * 0.02f)
                if (t == hit) sound(show, mouth, SoundEvents.WITHER_SHOOT, 2f, 1.2f)
                // Сверлит
                if (t in hit + 8..show.land - 8 && t % 3 == 0) sound(show, goal(show), SoundEvents.GRINDSTONE_USE, 1f, 1f + (t - hit) * 0.03f)
                if (t == show.land) sound(show, goal(show), SoundEvents.WARDEN_SONIC_BOOM, 1.5f, 1.4f)
            }
            MoveStyle.CROWN -> {
                if (t == 2) sound(show, mouth, SoundEvents.RESPAWN_ANCHOR_CHARGE, 2f, 0.5f)
                if (t in 3..12 && t % 3 == 0) sound(show, mouth, SoundEvents.AMETHYST_CLUSTER_PLACE, 3f, 0.5f)
                if (t in hit - 14..hit - 5 && t % 3 == 0) sound(show, mouth, SoundEvents.AMETHYST_BLOCK_HIT, 3f, 0.5f)
                if (t == hit) {
                    sound(show, mouth, SoundEvents.WITHER_AMBIENT, 2f, 0.5f)
                    sound(show, mouth, SoundEvents.WITHER_BREAK_BLOCK, 1f, 0.6f)
                }
            }
            MoveStyle.FREEZE -> {
                if (t == 1) sound(show, mouth, SoundEvents.GUARDIAN_ATTACK, 2f, 1.4f)
                if (t == hit) sound(show, mouth, SoundEvents.WARDEN_SONIC_BOOM, 1f, 1.8f)
                if (t in 4..18 && t % 5 == 0) sound(show, mouth, SoundEvents.AMETHYST_BLOCK_CHIME, 3f, 0.5f + t * 0.05f)
                if (t in hit + 3..hit + 24 && t % 4 == 0) sound(show, goal(show), SoundEvents.POWDER_SNOW_STEP, 3f, 0.6f + (t - hit) * 0.03f)
                // Лёд трещит в тишине
                if (t == show.land - 12 || t == show.land - 7 || t == show.land - 3) sound(show, goal(show), SoundEvents.GLASS_HIT, 3f, 0.6f)
                if (t == show.land) sound(show, goal(show), SoundEvents.GLASS_BREAK, 3f, 0.7f)
            }
            MoveStyle.TIDE -> {
                if (t == 2) sound(show, mouth, SoundEvents.ELDER_GUARDIAN_FLOP, 2f, 0.7f)
                if (t in 4..show.land - 8 && t % 6 == 0) sound(show, mouth, SoundEvents.PLAYER_SPLASH, 2f, 0.7f)
                if (t == hit) sound(show, mouth, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 3f, 0.5f)
                if (t == show.land) sound(show, goal(show), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 3f, 0.8f)
            }
            MoveStyle.CAGE -> {
                if (t == 1) sound(show, mouth, SoundEvents.ELDER_GUARDIAN_AMBIENT, 2f, 0.6f)
                if (t in hit..hit + 24 && t % 4 == 0) sound(show, goal(show), SoundEvents.AMETHYST_BLOCK_CHIME, 3f, 0.5f + (t - hit) * 0.04f)
                if (t == show.land - 4) sound(show, goal(show), SoundEvents.EVOKER_FANGS_ATTACK, 2f, 0.6f)
                if (t == show.land) sound(show, goal(show), SoundEvents.ELDER_GUARDIAN_CURSE, 0.6f, 1.6f)
            }
            MoveStyle.GEMS -> {
                if (t in 2..18 && t % 4 == 0) sound(show, mouth, SoundEvents.AMETHYST_CLUSTER_PLACE, 3f, 0.6f + t * 0.04f)
                if (t in hit..hit + 21 && (t - hit) % 3 == 0) sound(show, mouth, SoundEvents.TRIDENT_THROW.value(), 1f, 1.5f)
                if (t in hit + 8..hit + 29 && (t - hit - 8) % 3 == 0) sound(show, goal(show), SoundEvents.AMETHYST_BLOCK_HIT, 3f, 0.8f + (t - hit) * 0.02f)
                if (t == show.land) sound(show, goal(show), SoundEvents.AMETHYST_CLUSTER_BREAK, 3f, 0.6f)
            }
            MoveStyle.SERPENT -> {
                if (t == 2) sound(show, mouth, SoundEvents.ENDER_DRAGON_AMBIENT, 2f, 0.7f)
                if (t == hit) {
                    sound(show, mouth, SoundEvents.ENDER_DRAGON_SHOOT, 3f, 0.6f)
                    sound(show, mouth, SoundEvents.ENDER_DRAGON_GROWL, 2f, 1.3f)
                }
                if (t in hit + 4..show.land - 14 && t % 5 == 0) sound(show, goal(show), SoundEvents.ENDER_DRAGON_FLAP, 2f, 1.3f)
                // Змей шипит, замерев над целью
                if (t == show.land - 11) sound(show, goal(show), SoundEvents.ENDER_DRAGON_AMBIENT, 2f, 1.6f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.DRAGON_FIREBALL_EXPLODE, 3f, 0.7f)
                    sound(show, goal(show), SoundEvents.MACE_SMASH_GROUND_HEAVY, 3f, 0.7f)
                }
            }
            MoveStyle.BLAZE -> {
                if (t == 2) sound(show, mouth, SoundEvents.ENDER_DRAGON_AMBIENT, 2f, 0.6f)
                if (t in 5..hit - 4 && t % 5 == 0) sound(show, mouth, SoundEvents.FIRECHARGE_USE, 1.5f, 0.6f)
                if (t == hit) sound(show, mouth, SoundEvents.ENDER_DRAGON_SHOOT, 2f, 1.2f)
                if (t in hit..show.land - 14 && t % 4 == 0) sound(show, mouth, SoundEvents.BLAZE_SHOOT, 1.5f, 1.1f)
                // Вдох
                if (t == show.land - 12) sound(show, mouth, SoundEvents.ENDER_DRAGON_FLAP, 3f, 0.5f)
                if (t == show.land - 4) sound(show, mouth, SoundEvents.ENDER_DRAGON_GROWL, 3f, 1.2f)
                if (t in show.land - 4..show.land + 8 && t % 3 == 0) sound(show, mouth, SoundEvents.BLAZE_SHOOT, 3f, 0.5f)
                if (t == show.land) sound(show, goal(show), SoundEvents.DRAGON_FIREBALL_EXPLODE, 3f, 0.8f)
                if (t in show.land + 8..show.land + 32 && t % 6 == 0) sound(show, goal(show), SoundEvents.FIRE_AMBIENT, 2f, 0.8f)
            }
            MoveStyle.CRYSTALS -> {
                if (t == 2 || t == 6 || t == 10) sound(show, mouth, SoundEvents.AMETHYST_CLUSTER_PLACE, 3f, 0.6f + t * 0.03f)
                if (t == 15 || t == 19 || t == 23) sound(show, goal(show), SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.5f, 0.8f + t * 0.02f)
                if (t == hit) sound(show, mouth, SoundEvents.ENDER_EYE_DEATH, 3f, 0.6f)
                if (t in hit + 3..show.land - 12 && t % 4 == 0) sound(show, goal(show), SoundEvents.AMETHYST_BLOCK_CHIME, 3f, 0.6f + (t - hit) * 0.04f)
                if (t == show.land - 5) sound(show, mouth, SoundEvents.ENDER_DRAGON_FLAP, 3f, 0.6f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.GLASS_BREAK, 3f, 0.6f)
                    sound(show, goal(show), SoundEvents.GENERIC_EXPLODE.value(), 3f, 0.7f)
                }
            }
            MoveStyle.COMET -> {
                if (t in 3..19 && t % 4 == 0) sound(show, mouth, SoundEvents.IRON_GOLEM_REPAIR, 1.5f, 0.8f + t * 0.02f)
                if (t == hit) sound(show, mouth, SoundEvents.ENDER_DRAGON_SHOOT, 3f, 0.7f)
                if (t == hit + 14) {
                    sound(show, goal(show), SoundEvents.IRON_TRAPDOOR_OPEN, 3f, 0.6f)
                    sound(show, goal(show), SoundEvents.BEACON_POWER_SELECT, 2f, 1.4f)
                }
                if (t == show.land - 9) sound(show, goal(show), SoundEvents.IRON_DOOR_CLOSE, 3f, 0.6f)
                if (t == show.land) {
                    sound(show, goal(show), SoundEvents.ANVIL_LAND, 2f, 0.5f)
                    sound(show, goal(show), SoundEvents.DRAGON_FIREBALL_EXPLODE, 3f, 0.8f)
                }
                if (t in show.land + 6..show.land + 30 && t % 8 == 0) sound(show, goal(show), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 2f, 0.7f)
            }
            MoveStyle.QUAKE -> {
                if (t == hit) stomp(show)
                if (t in hit..hit + 14) quake(show, 1.5 + (t - hit) * MoveStyle.QUAKE_SPEED)
            }
            MoveStyle.SURF -> if (t == hit) {
                stomp(show)
                sound(show, mouth, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2f, 0.6f)
            }
            MoveStyle.PSYCHIC -> if (t == 2) sound(show, goal(show), SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, 1.6f, 0.8f)
            MoveStyle.SHARDS -> if (t == 2) sound(show, mouth, SoundEvents.AMETHYST_BLOCK_CHIME, 3f, 0.6f)
            MoveStyle.JAWS -> Unit
            MoveStyle.AURA -> if (t == hit) sound(show, mouth, SoundEvents.BEACON_POWER_SELECT, 1.5f, 0.8f)
        }
        if (t == 1 && show.style in CHARGED) sound(show, mouth, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.4f, 0.7f)
        if (t == show.land) impact(show)
        if (t == show.land + 2 && show.boss is ElderGuardian) (show.boss as GuardianInvoker).`bossesmod$setBeamTarget`(0)
    }

    private val CHARGED = setOf(MoveStyle.BALL, MoveStyle.BEAM, MoveStyle.BREATH, MoveStyle.RINGS)

    private fun stomp(show: Show) {
        val at = show.boss.position()
        sound(show, at, SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 0.6f)
        sound(show, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 2f, 0.7f)
    }

    /** Земля подпрыгивает кольцом: летят копии настоящих блоков, сами блоки мира на месте. */
    private fun quake(show: Show, radius: Double) {
        val center = show.boss.position()
        val count = (radius * 4.5).toInt()
        val offset = show.random.nextDouble() * PI
        for (i in 0 until count) {
            val angle = offset + 2 * PI * i / count
            val x = center.x + sin(angle) * radius
            val z = center.z + cos(angle) * radius
            val pos = (2 downTo -4).map { BlockPos.containing(x, center.y + it - 0.5, z) }.firstOrNull {
                show.level.isLoaded(it) && !show.level.getBlockState(it).getCollisionShape(show.level, it).isEmpty
            }
            val state = pos?.let(show.level::getBlockState)
            val block = state?.block?.takeIf { state.renderShape == RenderShape.MODEL } ?: Blocks.DIRT
            val y = (pos?.y ?: BlockPos.containing(center).below().y) + 0.7
            val height = 0.9 + show.random.nextDouble() * 1.4
            val turn = Quaternionf().rotationXYZ(show.random.nextFloat(), show.random.nextFloat() * 6, show.random.nextFloat())
            val size = 0.55 + show.random.nextDouble() * 0.45
            val scale = Vec3(size, size, size)
            val entity = SceneParts.spawnCube(show.level, Vec3(x, y, z), block.defaultBlockState(), scale, turn, 2) ?: return
            show.voxels.add(Voxel(entity, 11, scale, 0.12f, turn) { age -> Vec3(x, y + height * sin(PI * (age / 11.0).coerceAtMost(1.0)), z) })
        }
        if (((radius - 1.5) / 1.1).toInt() % 3 == 0) sound(show, center, SoundEvents.GRAVEL_BREAK, 2f, 0.5f)
    }

    // ---- Попадание

    private fun impact(show: Show) {
        show.hit = true
        GroundScene.strike(show.boss, goal(show), show.style != MoveStyle.AURA && show.style != MoveStyle.HEART)
        if (show.style == MoveStyle.AURA || show.style == MoveStyle.HEART || show.style == MoveStyle.CROWN) return
        val at = goal(show)
        sound(show, at, SoundEvents.GENERIC_EXPLODE.value(), 1f, 1.2f)
        if (!Platform.get().canSend(show.viewer, BossMovePayload.TYPE)) {
            show.level.sendParticles(PARTICLES[show.type] ?: ParticleTypes.CLOUD, at.x, at.y, at.z, 40, 0.6, 0.8, 0.6, 0.15)
        }
    }

    private fun sound(show: Show, at: Vec3, sound: SoundEvent, volume: Float, pitch: Float) {
        show.level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch)
    }
}
