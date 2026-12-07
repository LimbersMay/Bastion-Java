package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.unit.ShoreEscape
import dev.limbers.bastion.unit.Invader
import net.minecraft.core.BlockPos
import net.minecraft.tags.FluidTags
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Salir del agua nadando cuando se ha atascado (plan de Astra, docs/planes/arquero-arroyo.md). Si lleva 3 s en el
 * agua sin avanzar (`Invader.water`), busca una orilla a la que pueda subir (`ShoreEscape`), con preferencia por la que
 * el campo de flujo conecta con su destino, y nada hasta ella por el agua. Sale como sale el juego: empujando contra
 * el borde mientras flota (`FloatGoal` salta; el juego le da el impulso para subir un bloque). Sin teletransportes.
 *
 * Si en 3 s no gana terreno, da esa orilla por imposible y prueba otra; sin ninguna, espera 2 s y vuelve a buscar con
 * todas. En cuanto pisa seco, devuelve el control (al campo de flujo o a `ApproachGateGoal`).
 */
class ShoreEscapeGoal(private val invader: Invader) : Goal() {
	private var exit: ShoreEscape.Exit? = null
	private var index = 0
	private var lastIndex = 0
	private var bestDistance = Double.MAX_VALUE
	private var still = 0
	private var retryIn = 0
	private val tried = HashSet<Cell>()
	private val pos = BlockPos.MutableBlockPos()

	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	private val terrain = object : ShoreEscape.Terrain {
		private val level get() = invader.level()

		/** Agua por la que se nada: sin forma de choque (una valla o una losa anegadas no dejan pasar). */
		override fun water(x: Int, y: Int, z: Int): Boolean {
			val state = level.getBlockState(pos.set(x, y, z))
			return state.fluidState.`is`(FluidTags.WATER) && state.getCollisionShape(level, pos).isEmpty
		}

		override fun solid(x: Int, y: Int, z: Int): Boolean {
			val state = level.getBlockState(pos.set(x, y, z))
			return state.fluidState.isEmpty && !state.getCollisionShape(level, pos).isEmpty
		}

		override fun open(x: Int, y: Int, z: Int): Boolean {
			val state = level.getBlockState(pos.set(x, y, z))
			return state.fluidState.isEmpty && state.getCollisionShape(level, pos).isEmpty
		}
	}

	/**
	 * Ha probado todas las orillas a su alcance en esta estancia en el agua (o no hay ninguna). Con esto y atascado, está
	 * atrapado: lo que mira la red de seguridad de la oleada (`WaveStall`).
	 */
	var outOfExits = false
		private set

	override fun canUse(): Boolean {
		if (invader.water.waterTicks == 0) outOfExits = false
		if (retryIn > 0) {
			retryIn--
			return false
		}
		if (!invader.water.stuck) return false
		var here = Cell(floor(invader.x).toInt(), floor(invader.y + 0.01).toInt(), floor(invader.z).toInt())
		if (!terrain.water(here.x, here.y, here.z)) here = here.below() // con la cabeza fuera, los pies por debajo
		val flow = invader.battle?.flow
		val rank: (Cell) -> Int? = { c -> flow?.distance(c.x, c.y, c.z)?.takeIf { it >= 0 } }
		val found = ShoreEscape.find(here, terrain, skip = tried, rank = rank)
		if (found == null) {
			// Sigue atascado (no se reinicia el vigilante): al rato lo vuelve a intentar con todas las orillas.
			if (!outOfExits) log("sin orillas que probar en ${invader.blockPosition().toShortString()} (${tried.size} intentadas)")
			outOfExits = true
			tried.clear()
			retryIn = RETRY_TICKS
			return false
		}
		exit = found
		return true
	}

	override fun start() {
		val e = exit ?: return
		invader.navigation.stop()
		index = 0
		lastIndex = 0
		bestDistance = Double.MAX_VALUE
		still = 0
		log("atascado en el agua en ${invader.blockPosition().toShortString()}: nada a la orilla ${e.shore.x} ${e.shore.y} ${e.shore.z} (${e.path.size} casillas)")
	}

	/**
	 * Pisa seco: fuera del agua, con los pies en el suelo y sin agua bajo su centro. A mitad del salto de salida aún no
	 * ha salido; con medio cuerpo en el borde de la orilla, tampoco: el campo de flujo aún no le guiaría.
	 */
	private fun ashore(): Boolean {
		if (invader.isInWater || !invader.onGround()) return false
		return !terrain.water(floor(invader.x).toInt(), floor(invader.y - 0.5).toInt(), floor(invader.z).toInt())
	}

	override fun canContinueToUse(): Boolean = exit != null && !ashore()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun tick() {
		val e = exit ?: return
		// Avanza por las casillas de agua hasta la última; desde ahí, empuja hacia la orilla.
		while (index < e.path.size && hypot(e.path[index].x + 0.5 - invader.x, e.path[index].z + 0.5 - invader.z) < 0.5) index++
		val target = if (index < e.path.size) e.path[index] else e.shore
		invader.moveControl.setWantedPosition(target.x + 0.5, target.y.toDouble(), target.z + 0.5, 1.0)
		invader.lookControl.setLookAt(e.shore.x + 0.5, e.shore.y + 1.0, e.shore.z + 0.5)

		// Si en 3 s no pasa a la siguiente casilla del recorrido ni se acerca a la orilla, no puede: la da por imposible.
		// Se mide por el recorrido y no en línea recta: en un canal con curva, nadar alejándose de la orilla es avanzar.
		val d = hypot(e.shore.x + 0.5 - invader.x, e.shore.z + 0.5 - invader.z)
		if (index > lastIndex || d < bestDistance - 0.25) {
			lastIndex = index
			bestDistance = d
			still = 0
		} else if (++still > GIVE_UP_TICKS) {
			log("no sube a la orilla ${e.shore.x} ${e.shore.y} ${e.shore.z}: prueba otra")
			tried.add(e.shore)
			exit = null
		}
	}

	override fun stop() {
		if (exit != null && ashore()) {
			log("ha salido del agua en ${invader.blockPosition().toShortString()}")
			tried.clear()
			outOfExits = false
			escapes++
			invader.water.restart(invader.x, invader.z)
		}
		// Si la ha dado por imposible, sigue atascado: el próximo intento, con otra orilla.
		exit = null
	}

	/** Veces que ha salido del agua por sí mismo (para las pruebas). */
	var escapes = 0
		private set

	private fun log(msg: String) = Bastion.LOGGER.info("[bastion] Invasor ${invader.id}: $msg")

	private fun Cell.below() = Cell(x, y - 1, z)

	companion object {
		/** Sin acercarse a la orilla en este tiempo, la da por imposible (3 s, como el atasco). */
		const val GIVE_UP_TICKS = 60

		/** Sin ninguna orilla, espera esto antes de volver a buscar (como `ApproachGateGoal`). */
		const val RETRY_TICKS = 40
	}
}
