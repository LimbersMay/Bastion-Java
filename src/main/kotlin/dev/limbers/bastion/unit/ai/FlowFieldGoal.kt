package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.world.Floor
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.core.route.Cell
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet
import kotlin.math.floor

/**
 * Avanza siguiendo el campo de flujo de su batalla: mira la flecha de su casilla y anda hacia la siguiente. No calcula
 * ninguna ruta: por eso 200 unidades cuestan casi lo mismo que una. Solo cuando no está peleando (`engaged`).
 */
class FlowFieldGoal(
	private val unit: SiegeUnit,
	/** Si está ocupado peleando: entonces no avanza. El soldado, con enemigo; el arquero, solo si tiene tiro. */
	private val engaged: () -> Boolean = { unit.target?.isAlive == true },
) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	private fun nextCell(): Cell? {
		val flow = unit.battle?.flowFor(unit) ?: return null
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		// Si está en el aire (saltando o cayendo), mira también la casilla de debajo.
		val here = if (flow.distance(x, y, z) >= 0) y else if (flow.distance(x, y - 1, z) >= 0) y - 1 else if (flow.distance(x, y + 1, z) >= 0) y + 1 else return null
		// Un paso especial (picar, poner una escalera, trepar) no se da andando: es cosa de `AssaultGoal`.
		if (flow.special(x, here, z)) return null
		val next = flow.next(x, here, z) ?: return null
		// Embarcar tampoco: la casilla siguiente está a flote y es cosa de `BoatGoal`. Quien ya está en el agua (se cayó del
		// barco) sí la sigue: nada hacia la orilla.
		val level = unit.level()
		val swimming = unit.isInWater
		if (!swimming && BoatGoal.afloat(level, next)) return null
		// Mira una casilla más allá si sigue al mismo nivel y en la misma dirección: avanza más recto, sin zigzag de
		// casilla en casilla. Si el segundo paso gira, no: recortaría la esquina (así caía al arroyo en Stonehill). Y si
		// el paso siguiente es especial, tampoco: hay que pararse en su casilla.
		if (flow.special(next.x, next.y, next.z)) return next
		val after = flow.next(next.x, next.y, next.z) ?: return next
		if (!swimming && BoatGoal.afloat(level, after)) return next
		val straight = after.x - next.x == next.x - x && after.z - next.z == next.z - z
		if (!straight || after.y != here || next.y != here) return next
		// Y si no hay que saltar: el juego solo salta si el destino está a menos de un bloque, y con el de más allá no lo
		// haría. Las casillas al mismo nivel pueden no serlo (una losa, nieve: `Floor`).
		val step = unit.maxUpStep().toDouble()
		val nextFloor = Floor.height(level, next.x, next.y, next.z)
		return if (nextFloor - unit.y <= step && Floor.height(level, after.x, after.y, after.z) - nextFloor <= step) after else next
	}

	override fun canUse(): Boolean = unit.battle != null && !unit.isPassenger && !engaged() && nextCell() != null

	override fun canContinueToUse(): Boolean = canUse()

	override fun requiresUpdateEveryTick(): Boolean = true

	/** Dónde estaba la última vez que avanzó, y cuántos ticks lleva sin hacerlo. */
	private var lastX = 0.0
	private var lastZ = 0.0
	private var still = 0

	override fun start() {
		unit.navigation.stop()
		lastX = unit.x
		lastZ = unit.z
		still = 0
	}

	override fun tick() {
		val next = nextCell() ?: return
		val dx = unit.x - lastX
		val dz = unit.z - lastZ
		if (dx * dx + dz * dz > 0.25) {
			lastX = unit.x
			lastZ = unit.z
			still = 0
		} else if (++still >= STILL_TICKS) {
			// Tres segundos sin avanzar medio bloque: puede que el mundo haya cambiado sin avisar. Que se relea su zona;
			// si no le ha tocado el turno (lo pidió otro hace nada), vuelve a pedirlo enseguida.
			still = if (unit.battle?.revisit(unit.blockPosition()) != false) 0 else STILL_TICKS - RETRY_TICKS
		}
		// Atascado con otros en un paso estrecho: si no le toca, deja de empujar un momento.
		if (still >= YIELD_AFTER && still % YIELD_CYCLE < YIELD_TICKS && mustYield(next)) return
		// A la altura real del suelo (`Floor`): así el juego sabe cuándo tiene que saltar.
		unit.moveControl.setWantedPosition(next.x + 0.5, Floor.height(unit.level(), next.x, next.y, next.z), next.z + 0.5, 1.0)
	}

	/**
	 * Ceder el paso. En una puerta de un bloque de ancho, dos que empujan hacia el mismo punto desde los lados se
	 * estorban y no entra ninguno. Si lleva medio segundo sin avanzar y pegado a él hay otra unidad más cerca de la
	 * casilla siguiente (a igual distancia, la de número más bajo), deja de empujar: así el otro se centra y pasa.
	 */
	private fun mustYield(next: Cell): Boolean {
		val tx = next.x + 0.5
		val tz = next.z + 0.5
		fun distance(e: SiegeUnit): Double = (e.x - tx) * (e.x - tx) + (e.z - tz) * (e.z - tz)
		val mine = distance(unit)
		return unit.level().getEntitiesOfClass(SiegeUnit::class.java, unit.boundingBox.inflate(YIELD_RANGE)) { it !== unit && it.isAlive }.any {
			val theirs = distance(it)
			theirs < mine - 0.01 || (theirs < mine + 0.01 && it.id < unit.id)
		}
	}

	companion object {
		/** Ticks sin avanzar para pedir que se relea la zona. */
		const val STILL_TICKS = 60

		/** Ticks hasta volver a pedir que se relea la zona si no le tocó el turno. */
		const val RETRY_TICKS = 5

		/** Ticks sin avanzar para plantearse ceder el paso. */
		const val YIELD_AFTER = 10

		/** De cada [YIELD_CYCLE] ticks atascado, cede como mucho [YIELD_TICKS]: si el de delante tampoco pasa, vuelve a empujar. */
		const val YIELD_CYCLE = 40
		const val YIELD_TICKS = 30

		/** A esta distancia de su caja cuenta que otra unidad está pegada a él. */
		const val YIELD_RANGE = 0.4
	}
}
