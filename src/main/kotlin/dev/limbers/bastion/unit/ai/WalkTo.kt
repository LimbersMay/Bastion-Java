package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.PathfinderMob
import net.minecraft.world.level.pathfinder.Path
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Ir andando a una casilla lejana (docs/planes/torre-por-pisos.md).
 *
 * Primero se prueba el camino del buscador del juego. Si no llega a la casilla, el aliado da unos pasos por el campo de
 * andar de la batalla, siempre que ese campo le acerque a la casilla, y vuelve a probar al siguiente intento.
 *
 * Hace falta en Stonehill: de la puerta a los pisos de la torre, la sala de abajo queda justo debajo y es un callejón sin
 * salida. Al buscador (con el alcance del aliado, 32) se le acababa la búsqueda dentro de la sala y llevaba al soldado
 * al punto más cercano en línea recta: encima de la mesa, bajo su casilla, para siempre. El campo de andar sí da la
 * vuelta por el patio, la escalera de fuera y la puerta del piso 2. Con la línea en la torre, su meta es el último piso.
 *
 * Los pasos los da el aliado andando, con el buscador del juego hasta cada paso: no hay teletransporte.
 */
object WalkTo {
	/** Hasta cuántas casillas del campo se adelanta cada paso. */
	const val FLOW_STEPS = 8

	/**
	 * Atascado, pasos más cortos: el buscador del juego lleva hasta cada paso, y con uno lejano volvería a cortar por donde
	 * no se pasa (la barandilla de trampillas).
	 */
	const val STUCK_STEPS = 3

	/** Como mucho un aviso de «no avanza» por unidad cada tanto (10 s). */
	const val REPORT_TICKS = 200

	/** Desde aquí, lejos: el alcance de búsqueda del aliado (`Defender.createAttributes`). */
	const val FAR = 32.0

	/** Un camino que no llega «avanza» si acaba al menos tantos bloques más cerca de la casilla. */
	const val ADVANCE = 2.0

	/**
	 * Pide el camino a `target` y echa a andar. Devuelve si se mueve. Con `preferFlow` (atascado con el camino del juego)
	 * prueba antes el paso por el campo.
	 */
	fun start(mob: PathfinderMob, target: BlockPos, speed: Double, preferFlow: Boolean = false): Boolean {
		val navigation = mob.navigation
		// A otro lugar del mapa, lejos: el buscador del juego no llega tan allá, y pedírselo cada segundo a todo un grupo
		// cuesta. Directo por el campo de ese lugar (docs/planes/lugares.md).
		if (farAway(mob, target)) flowStep(mob, target, FLOW_STEPS)?.let { return navigation.moveTo(it.x + 0.5, it.y.toDouble(), it.z + 0.5, speed) }
		if (preferFlow) flowStep(mob, target, STUCK_STEPS)?.let { return navigation.moveTo(it.x + 0.5, it.y.toDouble(), it.z + 0.5, speed) }
		val path = navigation.createPath(target, 0)
		if (path != null && path.canReach()) return navigation.moveTo(path, speed)
		// El camino no llega: unos pasos por el campo hacia la casilla. Si el campo no acerca a ella y el camino tampoco
		// avanza (el que vuelve a su puesto de la puerta desde el rellano del piso 2: el campo del descanso lleva al patio,
		// que está más cerca de la meta que la puerta), hacia la meta del campo: el patio o la torre, el centro del castillo,
		// desde donde el buscador sí llega.
		val advances = advances(mob, path, target)
		val step = flowStep(mob, target, FLOW_STEPS) ?: if (!advances) flowStep(mob, null, FLOW_STEPS) else null
		if (step != null) return navigation.moveTo(step.x + 0.5, step.y.toDouble(), step.z + 0.5, speed)
		// Sin camino (nulo) es que ahora no se puede buscar: en el aire, a mitad de un escalón. Eso pasa solo.
		if (!advances && path != null) report(mob, target, path)
		return path != null && navigation.moveTo(path, speed)
	}

	/** En un mapa con varios lugares, `target` queda fuera del alcance del buscador del juego. */
	private fun farAway(mob: PathfinderMob, target: BlockPos): Boolean =
		(mob as? SiegeUnit)?.battle?.severalSites == true && mob.distanceToSqr(target.x + 0.5, target.y.toDouble(), target.z + 0.5) > FAR * FAR

	/** Cuándo se apuntó por última vez a cada unidad sin manera de avanzar: una vez cada [REPORT_TICKS] como mucho. */
	private val reported = java.util.WeakHashMap<PathfinderMob, Int>()

	/** Deja en el registro por qué no avanza: dónde está, adónde va, dónde acaba el camino del juego y qué dice el campo. */
	private fun report(mob: PathfinderMob, target: BlockPos, path: Path) {
		val last = reported[mob]
		if (last != null && mob.tickCount - last < REPORT_TICKS) return
		reported[mob] = mob.tickCount
		val flow = (mob as? SiegeUnit)?.let { it.battle?.flowOf(it) }
		val here = mob.blockPosition()
		fun d(p: BlockPos) = flow?.let { f -> listOf(p.y, p.y - 1, p.y + 1).map { f.distance(p.x, it, p.z) }.firstOrNull { it >= 0 } ?: -1 }
		Bastion.LOGGER.info("[bastion] Andar: ${mob.id} en ${here.toShortString()} no avanza hacia ${target.toShortString()}: el camino del juego " +
			"acaba en ${path.endNode?.asBlockPos()?.toShortString()}; campo aquí ${d(here)}, allí ${d(target)}")
	}

	/** El camino, aunque no llegue, acaba al menos [ADVANCE] bloques más cerca de `target` que donde está. */
	private fun advances(mob: PathfinderMob, path: Path?, target: BlockPos): Boolean {
		val end = path?.endNode ?: return false
		val here = mob.distanceToSqr(target.x + 0.5, target.y.toDouble(), target.z + 0.5)
		val there = end.asBlockPos().distSqr(target).toDouble()
		return sqrt(there) <= sqrt(here) - ADVANCE
	}

	/**
	 * El paso por el campo de andar: hasta `steps` casillas cuesta abajo del campo desde donde está, sin pasar de la
	 * distancia (a la meta del campo) que tiene `target`. Nulo si el campo no llega a alguno de los dos, o si no le acerca:
	 * `target` está más lejos de la meta del campo que él, o el siguiente paso es especial (picar o trepar). Sin `target`,
	 * hacia la meta del campo, hasta llegar a ella.
	 */
	private fun flowStep(mob: PathfinderMob, target: BlockPos?, steps: Int): Cell? {
		val flow = (mob as? SiegeUnit)?.let { it.battle?.flowOf(it) } ?: return null
		val x = floor(mob.x).toInt()
		val z = floor(mob.z).toInt()
		val y = floor(mob.y + 0.01).toInt()
		val here = listOf(y, y - 1, y + 1).firstOrNull { flow.distance(x, it, z) >= 0 } ?: return null
		val goal = if (target == null) 0
			else listOf(target.y, target.y - 1, target.y + 1).map { flow.distance(target.x, it, target.z) }.firstOrNull { it >= 0 } ?: return null
		val start = Cell(x, here, z)
		if (flow.distance(x, here, z) <= goal) return null
		var c = start
		for (i in 0 until steps) {
			val n = flow.next(c.x, c.y, c.z) ?: break
			if (flow.special(n.x, n.y, n.z) || flow.distance(n.x, n.y, n.z) < goal) break
			c = n
		}
		return c.takeIf { it != start }
	}
}
