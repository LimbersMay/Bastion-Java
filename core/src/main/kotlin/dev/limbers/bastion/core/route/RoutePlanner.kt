package dev.limbers.bastion.core.route

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor

/*
 * Buscador de rutas para unidades de 2 bloques de alto. Lógica pura: no toca el juego, lee el mundo a través de
 * `CellAt`, así que se prueba sin Minecraft (RoutePlannerTest).
 *
 * Traducido de `routeLogic.ts` del proyecto de Bedrock (v0.1.55), con sus pruebas. Una ruta puede pasar a través de
 * bloques: romperlos cuesta más que caminar, de modo que la unidad rodea si el rodeo es corto y atraviesa si no lo
 * es. También puede poner escaleras de mano para subir una pared o bajar un desnivel.
 *
 * Diferencia con Bedrock: allí el juego no seguía la ruta y el director llevaba a la unidad a mano. Aquí la ruta es
 * lo que la unidad ejecuta: camina, pica y coloca ella misma (AssaultGoal).
 */

/** Cómo cuenta un bloque para quien quiere pasar. */
data class RouteCell(
	/** Lo que cuesta quitarlo, en pasos de camino. 0 si se atraviesa sin más; infinito si no se puede. */
	val cost: Double,
	/** ¿Se puede estar de pie encima? */
	val ground: Boolean,
	/** Una escalera de mano: se sube y se baja por dentro. */
	val climb: Boolean = false,
	/** No se puede subir a él de un salto, como una valla. */
	val noStep: Boolean = false,
	/** No es un bloque entero (losa, escalón, vidrio fino...): una escalera de mano no se sostiene en él. */
	val partial: Boolean = false,
	/** Arde (madera, lana...): sostiene una escalera, pero se prefiere una cara que no arda. */
	val flammable: Boolean = false,
	/** Agua (no lava): ni se cruza a pie ni se pisa, pero un barco flota encima (`Moves`, con `boats`). */
	val water: Boolean = false,
	/**
	 * Hasta dónde llega su forma, de 0 a 1: un bloque entero, 1; una losa de abajo, 0,5. En una casilla que se atraviesa, el
	 * grosor de la capa fina que cubre el suelo (nieve, alfombra), o 0 (`Surface`).
	 */
	val top: Double = if (ground) 1.0 else 0.0,
) {
	val breakable: Boolean get() = cost > 0 && cost.isFinite()

	companion object {
		val FREE = RouteCell(cost = 0.0, ground = false)
		val CLIMB = RouteCell(cost = 0.0, ground = true, climb = true)

		/** Sólido que no se rompe, pero que se puede pisar. */
		val SOLID = RouteCell(cost = Double.POSITIVE_INFINITY, ground = true)

		/** Ni se cruza ni se pisa: lava, y el agua dentro de un bloque (escalones o losas anegados). */
		val HAZARD = RouteCell(cost = Double.POSITIVE_INFINITY, ground = false)

		/** Agua: a pie es como [HAZARD]; en barco se navega por encima. */
		val WATER = RouteCell(cost = Double.POSITIVE_INFINITY, ground = false, water = true)
	}
}

fun interface CellAt {
	fun at(x: Int, y: Int, z: Int): RouteCell
}

data class Cell(val x: Int, val y: Int, val z: Int)

/** Una casilla de una escalera de mano por poner, y hacia dónde mira (dx, dz): de la pared hacia fuera. */
data class LadderCell(val x: Int, val y: Int, val z: Int, val dx: Int, val dz: Int)

/** Una escalera de mano por poner. Las casillas van de abajo arriba. */
data class LadderMove(val up: Boolean, val cells: List<LadderCell>)

data class RouteStep(
	val x: Int,
	val y: Int,
	val z: Int,
	/** Bloques que hay que quitar para dar este paso, en orden. */
	val breaks: List<Cell> = emptyList(),
	/** El paso se da por una escalera de mano que hay que poner: se llega aquí desde el anterior por ella. */
	val ladder: LadderMove? = null,
)

data class Route(
	val steps: List<RouteStep>,
	/** `true` si llega a la meta; `false` si es lo más cerca que se pudo con el presupuesto. */
	val complete: Boolean,
	/** Casillas exploradas: mide lo que costó calcularla. */
	val nodes: Int,
)

data class RouteOptions(
	/** Tope de casillas a explorar. */
	val maxNodes: Int = 1500,
	/** A esta distancia horizontal de la meta ya se ha llegado. */
	val reach: Double = 1.5,
	/** Y a esta diferencia de altura. 0: hay que acabar a la altura exacta de la meta (para subir o bajar un solo bloque). */
	val reachY: Int = 1,
	/** Máxima altura de caída voluntaria: más que esto hace daño. */
	val maxFall: Int = 3,
	/**
	 * Puede poner escaleras de mano de hasta esta altura, para bajar donde la caída es mayor que `maxFall` o para
	 * subir una pared de 2 o más bloques. Solo en casillas libres y apoyadas en un bloque macizo. 0: ninguna.
	 */
	val ladders: Int = 0,
)

object RoutePlanner {
	/** Por encima de 1 busca más deprisa a cambio de rutas algo menos cortas. */
	private const val GREED = 1.2

	/** ¿Sostiene una escalera de mano? Un bloque entero que se pisa, que no es otra escalera ni una valla. */
	fun holdsLadder(c: RouteCell): Boolean = Moves.holdsLadder(c)

	private class Node(
		val x: Int,
		val y: Int,
		val z: Int,
		val g: Double,
		val f: Double,
		val from: Node?,
		val breaks: List<Cell>,
		val ladder: LadderMove?,
	) {
		var closed = false
	}

	private fun keyOf(x: Int, y: Int, z: Int): Long =
		((x + 33_554_432L) shl 38) or ((z + 33_554_432L) shl 12) or (y + 2048L)

	/** Calcula la ruta de una vez. `null` si no hay ni un paso útil que dar. Los movimientos y sus costes, en `Moves`. */
	fun plan(startX: Double, startY: Double, startZ: Double, goalX: Double, goalY: Double, goalZ: Double, cellAt: CellAt, options: RouteOptions = RouteOptions()): Route? {
		val reach = options.reach
		val gx = floor(goalX).toInt()
		val gy = floor(goalY).toInt()
		val gz = floor(goalZ).toInt()

		fun estimate(x: Int, y: Int, z: Int): Int = abs(x - gx) + abs(y - gy) + abs(z - gz)
		fun arrived(n: Node): Boolean {
			val dx = (n.x - gx).toDouble()
			val dz = (n.z - gz).toDouble()
			return dx * dx + dz * dz <= reach * reach && abs(n.y - gy) <= options.reachY
		}

		val sx = floor(startX).toInt()
		val sy = floor(startY).toInt()
		val sz = floor(startZ).toInt()
		val first = Node(sx, sy, sz, 0.0, 0.0, null, emptyList(), null)
		val seen = HashMap<Long, Node>()
		seen[keyOf(sx, sy, sz)] = first
		val open = PriorityQueue<Node>(compareBy { it.f })
		open.add(first)

		var best = first
		var bestH = estimate(sx, sy, sz)
		var nodes = 0
		val moves = Moves(cellAt, options.maxFall, options.ladders)

		fun offer(from: Node, x: Int, y: Int, z: Int, cost: Double, breaks: List<Cell>, ladder: LadderMove?) {
			val g = from.g + cost
			val key = keyOf(x, y, z)
			val known = seen[key]
			if (known != null && known.g <= g) return
			val node = Node(x, y, z, g, g + GREED * estimate(x, y, z), from, breaks, ladder)
			known?.closed = true // la versión antigua queda descartada en la cola
			seen[key] = node
			open.add(node)
		}

		while (open.isNotEmpty() && nodes < options.maxNodes) {
			val n = open.poll()
			if (n.closed) continue
			n.closed = true
			nodes++

			if (arrived(n)) return Route(unwind(n), complete = true, nodes = nodes)
			val h = estimate(n.x, n.y, n.z)
			if (h < bestH) {
				best = n
				bestH = h
			}
			moves.expand(n.x, n.y, n.z) { x, y, z, cost, breaks, ladder -> offer(n, x, y, z, cost, breaks, ladder) }
		}

		if (best === first) return null
		return Route(unwind(best), complete = false, nodes = nodes)
	}

	private fun unwind(last: Node): List<RouteStep> {
		val steps = ArrayList<RouteStep>()
		var n: Node? = last
		while (n?.from != null) {
			steps.add(RouteStep(n.x, n.y, n.z, n.breaks, n.ladder))
			n = n.from
		}
		return steps.reversed()
	}
}
