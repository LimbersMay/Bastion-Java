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
	 * Busca un hueco por el que pueda pasar un soldado: un paso de al menos 2 bloques de alto que atraviese TODO el grosor
	 * del muro, recto o torciendo dentro de él (un paso de lado entre dos columnas abiertas también se anda), subiendo o
	 * bajando un bloque como mucho en cada paso. El suelo del paso puede estar a lo sumo un bloque sobre la base del muro
	 * (un escalón se sube; una ventana alta no). Y que tenga salida por las dos caras: la casilla de delante de cada boca,
	 * libre para el cuerpo (o un escalón más arriba). Un túnel que da contra algo de detrás del muro (la hoja abierta de
	 * la puerta del castillo, en Stonehill) no deja pasar a nadie. Devuelve el centro de la boca de fuera (la más cercana
	 * al centro del muro) o nulo si el muro sigue cerrado.
	 */
	fun findOpening(box: BlockBox, isSolid: (Int, Int, Int) -> Boolean): Pos? {
		val alongZ = thicknessAxis(box) == WallAxis.Z
		val cx = (box.minX + box.maxX) / 2.0
		val cz = (box.minZ + box.maxZ) / 2.0
		val across = if (alongZ) box.minX..box.maxX else box.minZ..box.maxZ
		val through = if (alongZ) box.minZ..box.maxZ else box.minX..box.maxX
		val levels = box.minY..minOf(box.minY + 1, box.maxY - 1)
		fun free(t: Int, a: Int, y: Int): Boolean = if (alongZ) !isSolid(a, y, t) else !isSolid(t, y, a)
		// Una casilla del paso: cabe el cuerpo (2 de alto).
		fun cell(t: Int, a: Int, y: Int): Boolean = t in through && a in across && y in levels && free(t, a, y) && free(t, a, y + 1)
		// La boca de cada cara: se sale andando (cuerpo libre) o subiendo un escalón (con sitio para la cabeza al subirlo).
		fun exit(a: Int, mouth: Int, past: Int, y: Int): Boolean =
			(free(past, a, y) && free(past, a, y + 1)) || (free(past, a, y + 1) && free(past, a, y + 2) && free(mouth, a, y + 2))
		val centre = if (alongZ) cx else cz
		val entries = across.flatMap { a -> levels.map { y -> a to y } }
			.filter { (a, y) -> cell(through.first, a, y) && exit(a, through.first, through.first - 1, y) }
			.sortedBy { (a, _) -> abs(a - centre) }
		val seen = HashSet<Triple<Int, Int, Int>>()
		for ((a0, y0) in entries) {
			val start = Triple(through.first, a0, y0)
			if (!seen.add(start)) continue
			val queue = ArrayDeque(listOf(start))
			while (queue.isNotEmpty()) {
				val (t, a, y) = queue.removeFirst()
				if (t == through.last && exit(a, through.last, through.last + 1, y)) {
					return if (alongZ) Pos(a0 + 0.5, y0 + 1.0, cz + 0.5) else Pos(cx + 0.5, y0 + 1.0, a0 + 0.5)
				}
				for ((dt, da) in STEPS) for (dy in -1..1) {
					val n = Triple(t + dt, a + da, y + dy)
					if (n in seen || !cell(n.first, n.second, n.third)) continue
					// Subir un escalón: sitio para la cabeza encima de donde está.
					if (dy == 1 && !free(t, a, y + 2)) continue
					seen.add(n)
					queue.addLast(n)
				}
			}
		}
		return null
	}

	/** Los pasos del hueco: hacia el otro lado del muro y de lado, sin diagonales. */
	private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

	/** Porcentaje (0-100, redondeado) de muro que queda. Sin muro de partida cuenta como 0. */
	fun integrityPercent(remaining: Int, total: Int): Int =
		if (total <= 0) 0 else (remaining.toDouble() / total * 100).roundToInt().coerceIn(0, 100)
}
