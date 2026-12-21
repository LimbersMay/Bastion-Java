package dev.limbers.bastion.core.wall

import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.route.Cell
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lógica pura de la reparación del muro de la puerta (docs/planes/reparar-muro.md): en qué orden se ponen los bloques
 * que faltan y desde qué casillas puede ponerlos un soldado que está dentro del castillo. El pegamento con el juego es
 * `world.GateWalls` y `unit.ai.RepairWallGoal`.
 */
object WallRepair {
	/** Alcance para poner bloques: el del jugador (atributo `block_interaction_range` del juego). */
	const val REACH = 4.5

	/**
	 * Altura de los ojos sobre los pies por defecto: la del jugador de pie (`Player.getStandingEyeHeight`). Las unidades
	 * pasan la suya (1,53 los soldados, de 1,8 de alto): con la del jugador, la casilla elegida veía bloques que el
	 * soldado, al llegar, no veía.
	 */
	const val EYE_HEIGHT = 1.62

	/** Hasta cuántas casillas por delante de la cara de dentro, y a cada lado, se busca dónde ponerse. */
	const val STAND_DEPTH = 3
	const val STAND_SIDE = 3

	/**
	 * Si el castillo queda en las coordenadas altas del eje del grosor del muro: `outside` (delante de la puerta) está
	 * en las bajas. Como `WallLogic.aimSpots`.
	 */
	fun insideHigh(box: BlockBox, outside: Pos): Boolean {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		return (if (alongZ) outside.z else outside.x) < (if (alongZ) box.minZ else box.minX)
	}

	/** Capa del muro en que está la casilla, contando desde dentro: 0, la de dentro; grosor - 1, la de fuera. */
	fun depth(cell: Cell, box: BlockBox, insideHigh: Boolean): Int {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		val t = if (alongZ) cell.z else cell.x
		val lo = if (alongZ) box.minZ else box.minX
		val hi = if (alongZ) box.maxZ else box.maxX
		return if (insideHigh) hi - t else t - lo
	}

	/**
	 * La casilla de la capa siguiente hacia fuera en la misma columna, la que `cell` dejaría tapada desde dentro si se
	 * pusiera antes; nula si `cell` ya es de la capa de fuera. Con dos soldados reparando a la vez, el que va por delante
	 * espera a que el de fuera esté puesto: si no, lo emparedaría y nadie podría ponerlo desde dentro.
	 */
	fun behind(cell: Cell, box: BlockBox, insideHigh: Boolean): Cell? {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		val thickness = if (alongZ) box.maxZ - box.minZ + 1 else box.maxX - box.minX + 1
		if (depth(cell, box, insideHigh) >= thickness - 1) return null
		val step = if (insideHigh) -1 else 1
		return if (alongZ) cell.copy(z = cell.z + step) else cell.copy(x = cell.x + step)
	}

	/**
	 * El orden en que se ponen los bloques que faltan: de abajo arriba (cada uno se pega al de debajo) y, en la misma
	 * fila, de fuera hacia dentro: desde dentro no se ve la cara de fuera de un bloque de la capa del medio, así que la
	 * capa de fuera va antes. A igualdad, del centro de la puerta hacia los lados.
	 */
	fun order(missing: Collection<Cell>, box: BlockBox, insideHigh: Boolean): List<Cell> {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		val centre = if (alongZ) (box.minX + box.maxX) / 2.0 else (box.minZ + box.maxZ) / 2.0
		return missing.sortedWith(
			compareBy<Cell> { it.y }
				.thenByDescending { depth(it, box, insideHigh) }
				.thenBy { abs((if (alongZ) it.x else it.z) - centre) },
		)
	}

	/**
	 * Casillas de pie (la de los pies) desde las que se pone `target`: por delante de la cara de dentro del muro, nunca
	 * dentro de su caja (no se mete en el hueco ni sale), y con el bloque a [REACH] o menos de los ojos. Desde 5 por
	 * debajo hasta 1 por encima del bloque (desde arriba se pone mirando hacia abajo). De la más cercana
	 * al bloque a la más lejana. Si de verdad se puede estar en ellas (suelo, sitio para el cuerpo) y si se ve el bloque
	 * lo mira quien las usa, con el mundo.
	 */
	fun standSpots(target: Cell, box: BlockBox, insideHigh: Boolean, eyeHeight: Double = EYE_HEIGHT): List<Cell> {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		val face = if (alongZ) (if (insideHigh) box.maxZ else box.minZ) else (if (insideHigh) box.maxX else box.minX)
		val step = if (insideHigh) 1 else -1
		val across = if (alongZ) target.x else target.z
		val out = ArrayList<Pair<Cell, Double>>()
		for (k in 1..STAND_DEPTH) {
			val t = face + step * k
			for (a in across - STAND_SIDE..across + STAND_SIDE) {
				for (y in target.y - 5..target.y + 1) {
					val feet = if (alongZ) Cell(a, y, t) else Cell(t, y, a)
					val d = eyeToBlock(feet, target, eyeHeight)
					if (d <= REACH) out.add(feet to d)
				}
			}
		}
		return out.sortedBy { it.second }.map { it.first }
	}

	/**
	 * Si quien tiene los pies en `feet` está en el lado del castillo, pasada la cara de dentro del muro: solo desde ahí
	 * se repara. Un soldado que vuelve de fuera por el hueco no pone bloques por el camino (se emparedaría fuera).
	 */
	fun onInsideSide(feet: Cell, box: BlockBox, insideHigh: Boolean): Boolean {
		val alongZ = WallLogic.thicknessAxis(box) == WallAxis.Z
		val t = if (alongZ) feet.z else feet.x
		return if (insideHigh) t > (if (alongZ) box.maxZ else box.maxX) else t < (if (alongZ) box.minZ else box.minX)
	}

	/** Distancia de los ojos de quien está de pie en `feet` a la caja del bloque `target` (como el juego al interactuar). */
	fun eyeToBlock(feet: Cell, target: Cell, eyeHeight: Double = EYE_HEIGHT): Double {
		val ex = feet.x + 0.5
		val ey = feet.y + eyeHeight
		val ez = feet.z + 0.5
		val dx = ex - ex.coerceIn(target.x.toDouble(), target.x + 1.0)
		val dy = ey - ey.coerceIn(target.y.toDouble(), target.y + 1.0)
		val dz = ez - ez.coerceIn(target.z.toDouble(), target.z + 1.0)
		return sqrt(dx * dx + dy * dy + dz * dz)
	}
}
