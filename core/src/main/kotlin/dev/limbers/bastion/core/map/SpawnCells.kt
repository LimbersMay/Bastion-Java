package dev.limbers.bastion.core.map

import dev.limbers.bastion.core.route.Cell

/**
 * Dónde nace cada invasor de una tanda (plan de Astra, docs/planes/arquero-arroyo.md). En Stonehill varios salían el
 * mismo tick por el mismo punto, unos encima de otros: se empujaban y alguno acababa en el arroyo.
 *
 * Se queda con el punto del mapa si está bien (seco, con suelo y libre) y nadie lo ha cogido en esta tanda; si no, la
 * casilla buena más cercana dentro del cuadrado de 5x5 alrededor (el margen que el mapa de Stonehill ya da a sus
 * salidas), a la misma altura o un bloque arriba o abajo. Nula si no hay ninguna.
 */
class SpawnCells(private val radius: Int = RADIUS) {
	private val taken = HashSet<Cell>()

	/** Nueva tanda: las casillas vuelven a estar libres (los de la anterior ya se han movido). */
	fun clear() = taken.clear()

	/** Da por cogida una casilla (la que ya tiene otro). */
	fun reserve(cell: Cell) {
		taken.add(cell)
	}

	/** Elige y reserva la casilla para un invasor que sale en `point`. `good`: seca, con suelo y sitio para el cuerpo. */
	fun choose(point: Cell, good: (Cell) -> Boolean): Cell? {
		val candidates = buildList {
			for (dx in -radius..radius) for (dz in -radius..radius) for (dy in listOf(0, 1, -1)) add(Cell(point.x + dx, point.y + dy, point.z + dz))
		}.sortedBy { (it.x - point.x) * (it.x - point.x) + (it.z - point.z) * (it.z - point.z) } // estable: a igual distancia, la misma altura primero
		return candidates.firstOrNull { it !in taken && good(it) }?.also { taken.add(it) }
	}

	companion object {
		/** Cuadrado de 5x5. */
		const val RADIUS = 2
	}
}
