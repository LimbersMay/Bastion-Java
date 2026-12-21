package dev.limbers.bastion.debug

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.lab.FieldStats
import dev.limbers.bastion.core.lab.FieldUnit
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.world.LevelCells
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * La pelea en campo abierto, para medir la «bolita» (docs/planes/bolita.md): la misma prueba que Bedrock hace en
 * `tools/lab/field.ts`. Un llano de 48 x 48 cerrado con barreras; los aliados salen a la caza (la orden de ataque:
 * `Defender.hunting`) desde un lado y los invasores marchan desde el otro siguiendo el campo de flujo. Una vez por
 * segundo se toman las cifras de [FieldStats], y al acabar (un bando sin nadie, o 240 s) se escribe el informe.
 *
 * Coordenadas locales como en `BattleScene`: `f` hacia delante (de los aliados a los invasores), `s` a lo ancho.
 */
class FieldScene(private val level: ServerLevel, private val origin: BlockPos, private val facing: Direction) {
	private val right: Direction = facing.clockWise

	fun pos(f: Int, y: Int, s: Int): BlockPos = origin.relative(facing, f).relative(right, s).above(y)

	/** Monta el campo y la pelea. La medida empieza ya: la sigue [FieldLab]. */
	fun build(allies: Int, invaders: Int): Battle {
		buildField()
		val flow = computeFlow()
		val battle = Battle(level, flow)
		// Los aliados, en filas desde f 3 hacia el borde; los invasores, desde f 44 hacia el otro. Como `spawnRows`.
		for ((i, p) in rows(allies, SIZE_MIN + 3, -1).withIndex()) {
			val ally = BastionEntities.ALLY_SOLDIER.type.spawn(level, p, EntitySpawnReason.COMMAND) ?: continue
			ally.snapTo(ally.position(), facing.toYRot(), 0f)
			ally.post = p
			ally.postRadius = POST_RADIUS
			ally.hunting = true
			ally.setPersistenceRequired()
			battle.add(ally)
			if (i == 0) Bastion.LOGGER.info("[bastion] Campo: el primer aliado en ${p.toShortString()}")
		}
		for (p in rows(invaders, SIZE_MAX - 3, 1)) {
			val invader = BastionEntities.INVADER_SOLDIER.type.spawn(level, p, EntitySpawnReason.COMMAND) ?: continue
			invader.snapTo(invader.position(), facing.opposite.toYRot(), 0f)
			invader.setPersistenceRequired()
			battle.add(invader)
		}
		BattleDirector.start(battle)
		FieldLab.begin(level, battle)
		Bastion.LOGGER.info("[bastion] Campo en ${origin.toShortString()} mirando al ${facing.serializedName}: " +
			"${battle.defenders.size} aliados a la caza contra ${battle.invaders.size} invasores; campo de flujo de ${flow.reachable} casillas")
		return battle
	}

	/**
	 * Las casillas de `count` unidades en filas de [PER_ROW], repartidas a lo ancho dejando 4 a cada lado, a 1,5 bloques
	 * entre filas: la primera fila en `f`, las siguientes hacia el borde (`dir`). Las cifras de `field.ts`.
	 */
	private fun rows(count: Int, f: Int, dir: Int): List<BlockPos> {
		val rows = ceil(count / PER_ROW.toDouble()).toInt()
		val first = f - dir * (rows - 1) * 1.5
		return (0 until count).map { i ->
			val row = i / PER_ROW
			val col = i % PER_ROW
			val s = SIZE_MIN + 4 + col * ((SIZE_MAX - SIZE_MIN - 8) / (PER_ROW - 1.0))
			pos(floor(first + row * dir * 1.5).toInt(), 1, floor(s).toInt())
		}
	}

	private fun buildField() {
		val stone = Blocks.STONE.defaultBlockState()
		val grass = Blocks.GRASS_BLOCK.defaultBlockState()
		val barrier = Blocks.BARRIER.defaultBlockState()
		val air = Blocks.AIR.defaultBlockState()
		for (f in SIZE_MIN - 1..SIZE_MAX + 1) for (s in SIZE_MIN - 1..SIZE_MAX + 1) {
			set(f, -1, s, stone)
			set(f, 0, s, grass)
			val edge = f < SIZE_MIN || f > SIZE_MAX || s < SIZE_MIN || s > SIZE_MAX
			for (y in 1..HEIGHT) set(f, y, s, if (edge && y <= 3) barrier else air)
		}
	}

	/** El campo de flujo de los invasores: todo el llano, con la meta en el borde de los aliados. */
	private fun computeFlow(): FlowField {
		val a = pos(SIZE_MIN, 1, SIZE_MIN)
		val b = pos(SIZE_MAX, 3, SIZE_MAX)
		val box = Box(min(a.x, b.x), min(a.y, b.y), min(a.z, b.z), max(a.x, b.x), max(a.y, b.y), max(a.z, b.z))
		val goals = (SIZE_MIN..SIZE_MAX).map { s -> pos(SIZE_MIN, 1, s).let { Cell(it.x, it.y, it.z) } }
		return FlowField.compute(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE)))
	}

	private fun set(f: Int, y: Int, s: Int, state: BlockState) {
		level.setBlock(pos(f, y, s), state, 2)
	}

	companion object {
		const val SIZE_MIN = 0
		const val SIZE_MAX = 47
		const val HEIGHT = 6
		const val PER_ROW = 20

		/** Sin importancia: a la caza, el aliado no tiene puesto (`Defender.anchor`); vuelve a él solo sin nadie que cazar. */
		const val POST_RADIUS = 14.0
	}
}

/**
 * Sigue la pelea de [FieldScene]: apunta los golpes cuerpo a cuerpo, toma las cifras una vez por segundo y al acabar
 * escribe el informe en el registro y en el chat. Una pelea a la vez.
 */
object FieldLab {
	private class Fight(val level: ServerLevel, val battle: Battle, val started: Long, val allies: Int, val invaders: Int) {
		val stats = FieldStats()
		val startedNanos = System.nanoTime()
	}

	private var fight: Fight? = null

	/** 240 s, como en Bedrock. */
	private const val TIMEOUT_TICKS = 240 * 20L

	fun register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register { victim, source, _, taken, _ ->
			val f = fight ?: return@register
			val by = source.entity
			// Solo los golpes cuerpo a cuerpo (el que pega es el que toca), entre unidades de esta pelea.
			if (taken <= 0f || by !is SiegeUnit || source.directEntity !== by) return@register
			if ((victim as? SiegeUnit)?.battle !== f.battle || by.battle !== f.battle) return@register
			f.stats.hit(victim.id, (by as LivingEntity).id, f.level.gameTime)
		}
		ServerTickEvents.END_SERVER_TICK.register { _ ->
			val f = fight ?: return@register
			val now = f.level.gameTime
			val elapsed = now - f.started
			if (elapsed % 20 != 0L) return@register
			val allies = f.battle.defenders.filter { it.isAlive && !it.isRemoved }
			val invaders = f.battle.invaders.filter { it.isAlive && !it.isRemoved }
			f.stats.sample(allies.map { unit(it, true) } + invaders.map { unit(it, false) }, now)
			if ((elapsed > 100 && (allies.isEmpty() || invaders.isEmpty())) || elapsed >= TIMEOUT_TICKS) finish(f, elapsed, allies, invaders)
		}
	}

	fun begin(level: ServerLevel, battle: Battle) {
		fight?.let { BattleDirector.stop(it.battle) }
		fight = Fight(level, battle, level.gameTime, battle.defenders.size, battle.invaders.size)
	}

	private fun unit(e: LivingEntity, ally: Boolean) = FieldUnit(e.id, ally, e.x, e.y, e.z)

	private fun finish(f: Fight, elapsed: Long, allies: List<Defender>, invaders: List<LivingEntity>) {
		fight = null
		val winner = when {
			invaders.isEmpty() && allies.isNotEmpty() -> "ganan los aliados"
			allies.isEmpty() && invaders.isNotEmpty() -> "ganan los invasores"
			else -> "sin ganador"
		}
		val line = "FIN campo ${f.allies}v${f.invaders}: ${elapsed / 20} s (${(System.nanoTime() - f.startedNanos) / 1_000_000_000} s reales), " +
			"$winner; quedan ${allies.size} aliados y ${invaders.size} invasores | ${f.stats.summary()}"
		Bastion.LOGGER.info("[bastion] Campo: $line")
		f.level.server.playerList.broadcastSystemMessage(Component.literal(line), false)
		(allies + invaders).forEach { it.discard() }
		BattleDirector.stop(f.battle)
	}
}
