package dev.limbers.bastion.core.route

import kotlin.math.abs

/**
 * Los pasos que pide el campo de asalto, reconstruidos sobre el mundo de ahora (docs/planes/puerta-reforzada.md). El
 * campo guarda en cada casilla hacia dónde ir, pero no qué hay que hacer para llegar (picar, poner una escalera). Hasta
 * ahora la unidad lo redescubría con el buscador (`RoutePlanner`) hasta el final del paso especial. Con bloques que
 * tardan mucho en picarse (la puerta reforzada, 60 pasos por bloque), el buscador probaba antes todos los rodeos más
 * baratos, se quedaba sin presupuesto y la unidad acababa planeando su ruta entera. Aquí, en cada flecha, se pide a
 * [Moves] el movimiento que lleva justo a la casilla siguiente: las mismas reglas y costes con que se calculó el campo.
 */
object FieldSteps {
	/**
	 * Desde `start`, sigue las flechas (`next`) mientras el paso sea especial (`special`), como mucho `maxSteps`, y
	 * devuelve un paso por flecha. Termina en la primera casilla cuyo paso ya es de andar.
	 *
	 * Si una flecha no se puede reproducir (el mundo ha cambiado, o pide una escalera que la unidad no lleva), devuelve
	 * nulo, y entonces se planea con el buscador. Si hay varias formas de llegar a la casilla siguiente, se queda con la
	 * más barata, como el campo.
	 */
	fun follow(start: Cell, maxSteps: Int, moves: Moves, next: (Cell) -> Cell?, special: (Cell) -> Boolean): List<RouteStep>? {
		if (!special(start)) return null
		val steps = ArrayList<RouteStep>()
		var cell = start
		for (i in 0 until maxSteps) {
			val to = next(cell) ?: break
			steps.add(cheapest(cell, to, moves) ?: return null)
			cell = to
			if (!special(to)) break
		}
		return steps.ifEmpty { null }
	}

	/**
	 * Otra columna del mismo muro, para quien llega y encuentra su bloque ya picado por otro (Limbers, 2026-12-08: que no
	 * se amontonen todos en el mismo bloque). El campo manda a todos por el mismo sitio, el más barato. Aquí se prueba a
	 * un lado y a otro de `start`, hasta `maxSide` casillas en perpendicular a la dirección del primer paso (`first`),
	 * empezando por las más cercanas. En cada una se pica en línea recta, como el primer paso, hasta llegar a una casilla
	 * en la que `done` diga que ya se anda (el otro lado del muro, en el campo).
	 *
	 * Vale la primera columna en la que se pueda estar de pie (`standable`), que tenga muro delante y en la que ningún
	 * bloque esté cogido por otro (`claimed`). Devuelve el paso a esa casilla y los de picar. Nulo si no hay ninguna: se
	 * queda con el bloque de siempre.
	 */
	fun alongside(
		start: Cell, first: RouteStep, maxSide: Int, maxSteps: Int, moves: Moves,
		standable: (Cell) -> Boolean, done: (Cell) -> Boolean, claimed: (Cell) -> Boolean,
	): List<RouteStep>? {
		val dx = first.x - start.x
		val dz = first.z - start.z
		if (abs(dx) + abs(dz) != 1 || first.y != start.y) return null
		for (k in 1..maxSide) for (sign in intArrayOf(1, -1)) {
			val side = Cell(start.x + dz * k * sign, start.y, start.z + dx * k * sign)
			if (!standable(side)) continue
			val dig = straight(side, dx, dz, maxSteps, moves, done) ?: continue
			if (dig.first().breaks.isEmpty() || dig.any { s -> s.breaks.any(claimed) }) continue
			return listOf(RouteStep(side.x, side.y, side.z)) + dig
		}
		return null
	}

	/** Pasos en línea recta desde `from`, al mismo nivel, picando lo que haga falta, hasta que `done`. Nulo si no llega. */
	private fun straight(from: Cell, dx: Int, dz: Int, maxSteps: Int, moves: Moves, done: (Cell) -> Boolean): List<RouteStep>? {
		val steps = ArrayList<RouteStep>()
		var cell = from
		for (i in 0 until maxSteps) {
			val to = Cell(cell.x + dx, cell.y, cell.z + dz)
			steps.add(cheapest(cell, to, moves) ?: return null)
			cell = to
			if (done(to)) return steps
		}
		return null
	}

	/** El movimiento más barato de `from` a `to`, como lo da [Moves], o nulo si no hay ninguno. */
	private fun cheapest(from: Cell, to: Cell, moves: Moves): RouteStep? {
		var best: RouteStep? = null
		var bestCost = Double.POSITIVE_INFINITY
		moves.expand(from.x, from.y, from.z) { x, y, z, cost, breaks, ladder ->
			if (x == to.x && y == to.y && z == to.z && cost < bestCost) {
				bestCost = cost
				best = RouteStep(x, y, z, breaks, ladder)
			}
		}
		return best
	}
}
