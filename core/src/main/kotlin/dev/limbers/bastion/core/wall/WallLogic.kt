package dev.limbers.bastion.core.wall

import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.route.Cell
import kotlin.math.abs
import kotlin.math.roundToInt

/** Qué hay en una casilla, visto desde el muro: nada, un bloque del muro o terreno del mapa. */
enum class WallCell { FREE, WALL, TERRAIN }

/** Eje horizontal por el que se atraviesa un muro. */
enum class WallAxis { X, Z }

/**
 * Lógica pura de los muros de puerta: qué bloques se lleva cada proyectil, adónde apuntar para seguir rompiéndolo y
 * cuándo hay un hueco por el que pasar. Viene de `../Bastion/scripts/systems/wallLogic.ts` (v0.1.55), con sus pruebas.
 * El mundo se lee con funciones (`cellAt`, `isSolid`); el pegamento con el juego es `world.GateWalls`.
 */
object WallLogic {
	/** Eje del grosor del muro: el horizontal con menos extensión (por donde se atraviesa). */
	fun thicknessAxis(box: BlockBox): WallAxis = if (box.maxX - box.minX < box.maxZ - box.minZ) WallAxis.X else WallAxis.Z

	/** El bloque tocado y sus 6 vecinos: la forma de cruz de un impacto. */
	private val NEIGHBOURS = listOf(Cell(0, 0, 0), Cell(1, 0, 0), Cell(-1, 0, 0), Cell(0, 1, 0), Cell(0, -1, 0), Cell(0, 0, 1), Cell(0, 0, -1))

	/**
	 * Bloques que se lleva un impacto: el bloque tocado y sus 6 vecinos (forma de cruz), pero solo los que están dentro
	 * de alguna de las cajas del muro. Un impacto en el suelo junto al muro también muerde el muro si un vecino cae
	 * dentro.
	 */
	fun bitePositions(hit: Cell, boxes: List<BlockBox>): List<Cell> = NEIGHBOURS
		.map { Cell(hit.x + it.x, hit.y + it.y, hit.z + it.z) }
		.filter { p -> boxes.any { it.contains(p.x, p.y, p.z) } }

	/**
	 * Sitios a los que apuntar para seguir rompiendo el muro: en cada columna vista desde `outside`, la casilla libre
	 * justo delante del primer bloque de muro. Las columnas tapadas por terreno no cuentan, porque desde fuera no se
	 * ven. Devuelve el centro de cada casilla, con `y` en su base.
	 */
	fun aimSpots(box: BlockBox, outside: Pos, cellAt: (Int, Int, Int) -> WallCell): List<Pos> {
		val alongZ = thicknessAxis(box) == WallAxis.Z
		val lo = if (alongZ) box.minZ else box.minX
		val hi = if (alongZ) box.maxZ else box.maxX
		val acrossLo = if (alongZ) box.minX else box.minZ
		val acrossHi = if (alongZ) box.maxX else box.maxZ
		val fromLow = (if (alongZ) outside.z else outside.x) < lo
		val step = if (fromLow) 1 else -1
		val first = if (fromLow) lo else hi
		fun cell(a: Int, y: Int, t: Int) = if (alongZ) cellAt(a, y, t) else cellAt(t, y, a)
		val out = ArrayList<Pos>()
		for (a in acrossLo..acrossHi) {
			for (y in box.minY..box.maxY) {
				if (cell(a, y, first - step) != WallCell.FREE) continue
				for (i in 0..hi - lo) {
					val t = first + step * i
					val here = cell(a, y, t)
					if (here == WallCell.TERRAIN) break
					if (here == WallCell.WALL) {
						val before = t - step
						out.add(if (alongZ) Pos(a + 0.5, y.toDouble(), before + 0.5) else Pos(before + 0.5, y.toDouble(), a + 0.5))
						break
					}
				}
			}
		}
		return out
	}

	/**
	 * Busca un hueco por el que pueda pasar un soldado: una columna (x o z según el grosor) de al menos 2 bloques de
	 * alto que esté libre a lo largo de TODO el grosor del muro. El borde inferior del hueco puede estar a lo sumo un
	 * bloque sobre la base del muro (un escalón se sube; una ventana alta no). Devuelve el centro del hueco (el más
	 * cercano al centro del muro) o nulo si el muro sigue cerrado.
	 */
	fun findOpening(box: BlockBox, isSolid: (Int, Int, Int) -> Boolean): Pos? {
		val alongZ = thicknessAxis(box) == WallAxis.Z
		val cx = (box.minX + box.maxX) / 2.0
		val cz = (box.minZ + box.maxZ) / 2.0
		val across = if (alongZ) box.minX..box.maxX else box.minZ..box.maxZ
		val through = if (alongZ) box.minZ..box.maxZ else box.minX..box.maxX
		var best: Pos? = null
		var bestDist = Double.MAX_VALUE
		for (a in across) {
			for (y in box.minY..minOf(box.minY + 1, box.maxY - 1)) {
				val free = through.all { t ->
					val x = if (alongZ) a else t
					val z = if (alongZ) t else a
					!isSolid(x, y, z) && !isSolid(x, y + 1, z)
				}
				if (!free) continue
				val centre = if (alongZ) Pos(a + 0.5, y + 1.0, cz + 0.5) else Pos(cx + 0.5, y + 1.0, a + 0.5)
				val dist = if (alongZ) abs(a - cx) else abs(a - cz)
				if (dist < bestDist) {
					best = centre
					bestDist = dist
				}
			}
		}
		return best
	}

	/** Porcentaje (0-100, redondeado) de muro que queda. Sin muro de partida cuenta como 0. */
	fun integrityPercent(remaining: Int, total: Int): Int =
		if (total <= 0) 0 else (remaining.toDouble() / total * 100).roundToInt().coerceIn(0, 100)
}
