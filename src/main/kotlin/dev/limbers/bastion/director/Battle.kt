package dev.limbers.bastion.director

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.AllyArcher
import dev.limbers.bastion.unit.Archery
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.InvaderArcher
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.flow.SpatialGrid
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Una batalla: sus unidades, el campo de flujo que siguen los invasores hacia su meta, y las rejillas de cada bando
 * para elegir enemigo. Las unidades de una batalla no buscan enemigo por su cuenta (`NearestAttackableTargetGoal` del
 * juego mira a todas las entidades cercanas): se lo asigna `BattleDirector`, por turnos.
 */
class Battle(val level: ServerLevel, flow: FlowField) {
	/** El campo de flujo; la partida lo cambia cuando cambia el terreno (por ejemplo, al abrirse una brecha). */
	var flow: FlowField = flow

	val invaders = ArrayList<Invader>()
	val defenders = ArrayList<Defender>()

	internal val invaderGrid = SpatialGrid<Invader>(GRID_CELL)
	internal val defenderGrid = SpatialGrid<Defender>(GRID_CELL)
	internal var cursor = 0
	internal var ticks = 0L

	fun add(unit: SiegeUnit) {
		unit.battle = this
		when (unit) {
			is Invader -> invaders.add(unit)
			is Defender -> defenders.add(unit)
		}
	}

	/**
	 * Si el campo de flujo llega a donde está la unidad (en el aire mira también la casilla de arriba y la de abajo).
	 * Si no llega (por ejemplo, fuera del castillo con la puerta cerrada), el invasor planea su propia ruta.
	 */
	fun flowReaches(unit: SiegeUnit): Boolean {
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		return flow.distance(x, y, z) >= 0 || flow.distance(x, y - 1, z) >= 0 || flow.distance(x, y + 1, z) >= 0
	}

	val alive: Boolean get() = invaders.isNotEmpty() || defenders.isNotEmpty()

	/**
	 * Una batalla de partida (`game.SiegeGame`) no termina sola cuando se queda sin unidades (entre oleadas puede no
	 * haber invasores): la termina la partida con `BattleDirector.stop`.
	 */
	var persistent: Boolean = false

	companion object {
		/** Lado de las casillas de la rejilla, en bloques. */
		const val GRID_CELL = 8
	}
}

/**
 * El director de las batallas: cada tick rellena las rejillas y asigna enemigo a una décima parte de las unidades.
 * Así cada unidad revisa su objetivo cada 10 ticks (medio segundo) y el coste se reparte entre ticks.
 */
object BattleDirector {
	private val battles = ArrayList<Battle>()

	/** Las batallas en marcha. */
	val active: List<Battle> get() = battles

	/** A esta distancia o menos (en horizontal) se elige enemigo. */
	const val ENGAGE_RADIUS = 16.0

	/** Diferencia de altura máxima con un enemigo para ir a por él cuerpo a cuerpo (bloques). */
	const val MELEE_HEIGHT = 4.0

	/** Cada unidad revisa su objetivo una vez cada tantos ticks. */
	const val RETARGET_TICKS = 10

	fun start(battle: Battle) {
		battles.add(battle)
		Bastion.LOGGER.info("[bastion] Batalla: empieza con ${battle.invaders.size} invasores y ${battle.defenders.size} defensores")
	}

	/** Invasores y defensores en pie, sumando todas las batallas. */
	fun counts(): Pair<Int, Int> = battles.sumOf { it.invaders.size } to battles.sumOf { it.defenders.size }

	/** Termina una batalla: sus unidades se quedan, ya sin director (buscan enemigo por su cuenta). */
	fun stop(battle: Battle) {
		(battle.invaders + battle.defenders).forEach { it.battle = null }
		battles.remove(battle)
	}

	/** Termina todas las batallas (las unidades se quedan, ya sin director). */
	fun stopAll() {
		for (b in battles) (b.invaders + b.defenders).forEach { it.battle = null }
		battles.clear()
	}

	fun register() {
		ServerTickEvents.END_LEVEL_TICK.register { level ->
			val iterator = battles.iterator()
			while (iterator.hasNext()) {
				val battle = iterator.next()
				if (battle.level !== level) continue
				tick(battle)
				if (!battle.alive && !battle.persistent) {
					Bastion.LOGGER.info("[bastion] Batalla: terminada")
					iterator.remove()
				}
			}
		}
	}

	/**
	 * Sin defensores cerca, el invasor va a por el jugador más cercano (en supervivencia o aventura): si no, cuando cae
	 * la guarnición los invasores se quedarían al lado de los jugadores sin hacerles nada.
	 */
	private fun nearestPlayer(b: Battle, u: Invader): Player? = nearestPlayer(b.level.players(), u.x, u.z) { reachable(u, it) }

	/**
	 * Al alcance de un golpe, en altura: el que pelea cuerpo a cuerpo no se fija en un enemigo muy por encima o por
	 * debajo (un arquero en lo alto de una torre). Si no, se quedaría al pie de la torre mirando hacia arriba en vez de
	 * seguir el campo de flujo hasta los que sí puede alcanzar.
	 */
	private fun reachable(u: SiegeUnit, enemy: LivingEntity): Boolean = abs(enemy.y - u.y) <= MELEE_HEIGHT

	/**
	 * El jugador más cercano en horizontal a (x, z), a `radius` o menos, vivo, ni en creativo ni espectador, y que
	 * cumpla `accept`.
	 */
	fun nearestPlayer(players: Collection<Player>, x: Double, z: Double, radius: Double = ENGAGE_RADIUS, accept: (Player) -> Boolean = { true }): Player? = players
		.filter { it.isAlive && !it.isSpectator && !it.isCreative && hypot(it.x - x, it.z - z) <= radius }
		.sortedBy { hypot(it.x - x, it.z - z) }
		.firstOrNull(accept)

	/** Tiro limpio: vivo, a su alcance (distancia 3D), a la vista y con la curva de la flecha libre (`Archery.canHit`). */
	private fun clearShot(u: SiegeUnit, target: LivingEntity, radius: Double): Boolean =
		target.isAlive && u.distanceToSqr(target) <= radius * radius && Archery.canHit(u, target)

	/**
	 * Enemigo para un arquero: se queda con el que tiene mientras siga teniendo tiro limpio (no cambia de blanco a mitad
	 * de tensar); si no, el más cercano con tiro limpio, aunque haya otro más cerca tapado. Los invasores, después de los
	 * defensores, tiran a los jugadores (y no se quedan con un jugador si aparece un defensor con tiro). Sin tiro limpio,
	 * nadie: el invasor sigue avanzando.
	 */
	private fun <E : SiegeUnit> archerTarget(b: Battle, u: SiegeUnit, enemies: SpatialGrid<E>, players: Boolean): LivingEntity? {
		val radius = u.unit.ranged!!.radius
		// Solo se conserva un blanco del otro bando: la represalia (`HurtByTargetGoal`) puede haberle dado un compañero.
		val current = u.target
		if (current is SiegeUnit && current.unit.side != u.unit.side && clearShot(u, current, radius)) return current
		enemies.nearest(u.x, u.z, radius) { clearShot(u, it, radius) }?.let { return it }
		if (!players) return null
		// Al jugador, solo si no hay tropas con tiro.
		if (current is Player && clearShot(u, current, radius)) return current
		return nearestPlayer(b.level.players(), u.x, u.z, radius) { clearShot(u, it, radius) }
	}

	private fun tick(b: Battle) {
		b.ticks++
		b.invaders.removeIf { !it.isAlive || it.isRemoved }
		b.defenders.removeIf { !it.isAlive || it.isRemoved }

		b.invaderGrid.clear()
		b.defenderGrid.clear()
		for (u in b.invaders) b.invaderGrid.add(u.x, u.z, u)
		for (u in b.defenders) b.defenderGrid.add(u.x, u.z, u)

		// Una décima parte de las unidades por tick, por turnos.
		val all = b.invaders.size + b.defenders.size
		if (all == 0) return
		val slice = ceil(all / RETARGET_TICKS.toDouble()).toInt()
		repeat(slice) {
			val i = b.cursor++ % all
			if (i < b.invaders.size) {
				val u = b.invaders[i]
				u.target = if (u.unit.ranged != null) archerTarget(b, u, b.defenderGrid, players = true)
				else b.defenderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && reachable(u, it) } ?: nearestPlayer(b, u)
			} else {
				val u = b.defenders[i - b.invaders.size]
				u.target = if (u.unit.ranged != null) archerTarget(b, u, b.invaderGrid, players = false)
				else b.invaderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && reachable(u, it) }
			}
		}

		if (b.ticks % 200 == 0L) {
			Bastion.LOGGER.info("[bastion] Batalla: ${b.invaders.size} invasores y ${b.defenders.size} defensores en pie")
			// Sueltas de cada arquero aliado (con su altura) y de los invasores en total: para ver si los puestos tienen tiro.
			val allies = b.defenders.filterIsInstance<AllyArcher>()
			val invaders = b.invaders.filterIsInstance<InvaderArcher>()
			if (allies.isNotEmpty() || invaders.isNotEmpty()) {
				Bastion.LOGGER.info("[bastion] Batalla: sueltas de arqueros aliados ${allies.map { "y${it.blockY}=${it.bow.shots}" }}, " +
					"de ${invaders.size} invasores ${invaders.sumOf { it.bow.shots }}")
			}
		}
	}
}
