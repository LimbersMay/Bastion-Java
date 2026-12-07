package dev.limbers.bastion.core.unit

import dev.limbers.bastion.core.route.Cell
import kotlin.math.hypot

/**
 * Salir del agua por una orilla (plan de Astra, docs/planes/arquero-arroyo.md).
 *
 * Desde la casilla de agua donde flota la unidad, recorre el agua de su misma capa (la superficie) y busca orillas a
 * las que se pueda subir nadando: una casilla seca con suelo debajo, sitio para el cuerpo y como mucho un bloque por
 * encima del agua (lo que el juego deja salir de un empujón; con dos bloques de pared delante se queda empujando).
 * Devuelve el recorrido por el agua hasta ella. No mueve nada: lo ejecuta la unidad nadando (`ShoreEscapeGoal`).
 */
object ShoreEscape {
	/** Lo que hace falta saber del terreno. Lo lee el pegamento (`LevelCells` no distingue agua de lava). */
	interface Terrain {
		/** Agua (fuente o corriente): se nada por ella. */
		fun water(x: Int, y: Int, z: Int): Boolean

		/** Se puede estar de pie encima: tiene forma de choque y no es líquido. */
		fun solid(x: Int, y: Int, z: Int): Boolean

		/** Cabe el cuerpo: sin forma de choque y sin líquido. */
		fun open(x: Int, y: Int, z: Int): Boolean
	}

	/** Una orilla: dónde pisa seco (`shore`, la casilla de los pies) y el recorrido por el agua hasta ella. */
	data class Exit(val shore: Cell, val path: List<Cell>)

	private val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

	/**
	 * La mejor orilla a menos de [radius] bloques en horizontal, o nula. `skip`: orillas ya intentadas sin éxito.
	 * `rank`: preferencia de una orilla (menor, mejor; nulo, sin preferencia), p. ej. la distancia del campo de flujo
	 * hasta la puerta: así sale por el lado que le lleva a su destino. Con el mismo rango, la de recorrido más corto.
	 */
	fun find(start: Cell, terrain: Terrain, radius: Int = RADIUS, skip: Set<Cell> = emptySet(), rank: (Cell) -> Int? = { null }): Exit? {
		// Sube a la superficie: flota arriba (FloatGoal) y por ahí sale.
		var y = start.y
		if (!terrain.water(start.x, y, start.z)) return null
		while (terrain.water(start.x, y + 1, start.z)) y++
		val origin = Cell(start.x, y, start.z)

		val parent = HashMap<Cell, Cell?>()
		parent[origin] = null
		val queue = ArrayDeque(listOf(origin))
		var best: Triple<Cell, Cell, Pair<Int, Int>>? = null // orilla, casilla de agua desde la que sale, (rango, largo)
		val length = HashMap<Cell, Int>().apply { put(origin, 0) }

		while (queue.isNotEmpty()) {
			val c = queue.removeFirst()
			val steps = length.getValue(c)
			for ((dx, dz) in SIDES) {
				val nx = c.x + dx
				val nz = c.z + dz
				if (hypot((nx - origin.x).toDouble(), (nz - origin.z).toDouble()) > radius) continue
				val n = Cell(nx, y, nz)
				if (terrain.water(nx, y, nz)) {
					if (n !in parent) {
						parent[n] = c
						length[n] = steps + 1
						queue.addLast(n)
					}
					continue
				}
				val shore = shoreAt(nx, nz, y, terrain) ?: continue
				if (shore in skip) continue
				// Para saltar a un bloque más alto necesita aire sobre su casilla de agua.
				if (shore.y > y && !terrain.open(c.x, y + 1, c.z)) continue
				val key = (rank(shore) ?: Int.MAX_VALUE) to steps + 1
				if (best == null || compareValuesBy(key, best.third, { it.first }, { it.second }) < 0) best = Triple(shore, c, key)
			}
		}
		val (shore, from, _) = best ?: return null
		val path = generateSequence(from) { parent[it] }.toList().reversed()
		return Exit(shore, path)
	}

	/** La casilla de los pies si en la columna (x, z) se puede salir del agua de la capa `y`: a su altura o una más. */
	private fun shoreAt(x: Int, z: Int, y: Int, terrain: Terrain): Cell? {
		for (feet in listOf(y, y + 1)) {
			if (terrain.solid(x, feet - 1, z) && terrain.open(x, feet, z) && terrain.open(x, feet + 1, z)) return Cell(x, feet, z)
		}
		return null
	}

	/** Hasta dónde busca orilla, en bloques en horizontal. */
	const val RADIUS = 12
}
