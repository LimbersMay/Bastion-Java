package dev.limbers.bastion.core.wall

import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.route.Cell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Las pruebas de `../Bastion/tests/wallLogic.test.ts`, caso por caso. */
class WallLogicTest {
	private fun box(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int) =
		BlockBox(Pos(x1.toDouble(), y1.toDouble(), z1.toDouble()), Pos(x2.toDouble(), y2.toDouble(), z2.toDouble()))

	/** Muro de 9 de ancho (x 0..8), 4 de alto (y 10..13) y 3 de grosor (z 0..2): se atraviesa por z. */
	private val wall = box(0, 10, 0, 8, 13, 2)

	/** Un mundo de juguete: el conjunto de bloques sólidos. */
	private fun world(solid: Set<Cell>) = { x: Int, y: Int, z: Int -> Cell(x, y, z) in solid }

	private fun full(b: BlockBox): MutableSet<Cell> {
		val s = HashSet<Cell>()
		for (x in b.minX..b.maxX) for (y in b.minY..b.maxY) for (z in b.minZ..b.maxZ) s.add(Cell(x, y, z))
		return s
	}

	// --- cajas ---

	@Test
	fun `volumen y pertenencia sin importar el orden de las esquinas`() {
		val flipped = BlockBox(wall.to, wall.from)
		assertEquals(9L * 4 * 3, wall.volume)
		assertEquals(9L * 4 * 3, flipped.volume)
		assertTrue(flipped.contains(4, 11, 1))
		assertFalse(flipped.contains(9, 11, 1))
	}

	@Test
	fun `el grosor es el eje horizontal mas corto`() {
		assertEquals(WallAxis.Z, WallLogic.thicknessAxis(wall))
		assertEquals(WallAxis.X, WallLogic.thicknessAxis(box(0, 0, 0, 1, 3, 8)))
	}

	// --- bitePositions ---

	@Test
	fun `el bloque y sus 6 vecinos cuando estan dentro del muro`() {
		assertEquals(7, WallLogic.bitePositions(Cell(4, 11, 1), listOf(wall)).size)
	}

	@Test
	fun `descarta lo que cae fuera del muro`() {
		val bite = WallLogic.bitePositions(Cell(0, 10, 0), listOf(wall))
		assertEquals(4, bite.size) // centro, +x, +y, +z
		assertTrue(bite.all { wall.contains(it.x, it.y, it.z) })
	}

	@Test
	fun `un impacto en el suelo junto al muro muerde el muro`() {
		assertEquals(listOf(Cell(4, 10, 0)), WallLogic.bitePositions(Cell(4, 10, -1), listOf(wall)))
	}

	@Test
	fun `un impacto lejos no se lleva nada`() {
		assertEquals(emptyList<Cell>(), WallLogic.bitePositions(Cell(50, 10, 50), listOf(wall)))
	}

	// --- findOpening ---

	@Test
	fun `un muro entero no tiene hueco`() {
		assertNull(WallLogic.findOpening(wall, world(full(wall))))
	}

	@Test
	fun `un tunel de 2 de alto que atraviesa todo el grosor`() {
		val s = full(wall)
		for (z in 0..2) for (y in listOf(10, 11)) s.remove(Cell(3, y, z))
		val open = WallLogic.findOpening(wall, world(s))
		assertNotNull(open)
		assertEquals(3.5, open!!.x)
	}

	@Test
	fun `un agujero que no atraviesa todo el grosor no cuenta`() {
		val s = full(wall)
		for (y in listOf(10, 11)) {
			s.remove(Cell(3, y, 0))
			s.remove(Cell(3, y, 1))
		}
		assertNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `un tunel que da contra un bloque de detras del muro no cuenta`() {
		// Como en Stonehill: el mago abre el borde del arco y detrás está la hoja abierta de la puerta del castillo.
		val s = full(wall)
		for (z in 0..2) for (y in listOf(10, 11)) s.remove(Cell(3, y, z))
		s.add(Cell(3, 10, -1))
		s.add(Cell(3, 11, -1))
		assertNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `un tunel que sale a un escalon si cuenta`() {
		val s = full(wall)
		for (z in 0..2) for (y in listOf(10, 11, 12)) s.remove(Cell(3, y, z))
		s.add(Cell(3, 10, 3))
		assertNotNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `un paso que tuerce dentro del muro tambien cuenta`() {
		// Entra por x 3 en la cara de z 0, da un paso de lado en z 1 y sale por x 4 en la cara de z 2.
		val s = full(wall)
		for (y in listOf(10, 11)) {
			s.remove(Cell(3, y, 0))
			s.remove(Cell(3, y, 1))
			s.remove(Cell(4, y, 1))
			s.remove(Cell(4, y, 2))
		}
		val open = WallLogic.findOpening(wall, world(s))
		assertNotNull(open)
		assertEquals(3.5, open!!.x)
	}

	@Test
	fun `dos medios agujeros que no se tocan no cuentan`() {
		val s = full(wall)
		for (y in listOf(10, 11)) {
			s.remove(Cell(3, y, 0))
			s.remove(Cell(3, y, 1))
			s.remove(Cell(5, y, 1))
			s.remove(Cell(5, y, 2))
		}
		assertNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `un hueco de 1 de alto no deja pasar`() {
		val s = full(wall)
		for (z in 0..2) s.remove(Cell(3, 10, z))
		assertNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `una ventana alta no cuenta`() {
		val s = full(wall)
		for (z in 0..2) for (y in listOf(12, 13)) s.remove(Cell(3, y, z))
		assertNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `un hueco con un escalon de un bloque si cuenta`() {
		val s = full(wall)
		for (z in 0..2) for (y in listOf(11, 12)) s.remove(Cell(3, y, z))
		assertNotNull(WallLogic.findOpening(wall, world(s)))
	}

	@Test
	fun `elige el hueco mas cercano al centro`() {
		val s = full(wall)
		for (x in listOf(1, 4)) for (z in 0..2) for (y in listOf(10, 11)) s.remove(Cell(x, y, z))
		assertEquals(4.5, WallLogic.findOpening(wall, world(s))!!.x)
	}

	@Test
	fun `muros que se atraviesan por x`() {
		val side = box(0, 10, 0, 2, 13, 8)
		val s = full(side)
		for (x in 0..2) for (y in listOf(10, 11)) s.remove(Cell(x, y, 5))
		assertEquals(5.5, WallLogic.findOpening(side, world(s))?.z)
	}

	// --- aimSpots ---

	/** Muro de 3 de ancho (x 0..2), 2 de alto (y 10..11) y 2 de grosor (z 0..1); los invasores vienen desde z alto. */
	private val small = box(0, 10, 0, 2, 11, 1)
	private val outside = Pos(1.0, 10.0, 9.0)

	private fun cells(overrides: Map<Cell, WallCell> = emptyMap()) = { x: Int, y: Int, z: Int ->
		overrides[Cell(x, y, z)] ?: if (small.contains(x, y, z)) WallCell.WALL else WallCell.FREE
	}

	@Test
	fun `con el muro entero apunta delante de la cara exterior`() {
		val spots = WallLogic.aimSpots(small, outside, cells())
		assertEquals(6, spots.size)
		assertTrue(Pos(0.5, 10.0, 2.5) in spots)
		assertTrue(spots.all { it.z == 2.5 })
	}

	@Test
	fun `si falta el bloque exterior apunta al de detras`() {
		val spots = WallLogic.aimSpots(small, outside, cells(mapOf(Cell(1, 10, 1) to WallCell.FREE)))
		assertTrue(Pos(1.5, 10.0, 1.5) in spots)
		assertFalse(Pos(1.5, 10.0, 2.5) in spots)
	}

	@Test
	fun `ignora las columnas tapadas por terreno y las ya abiertas`() {
		val spots = WallLogic.aimSpots(small, outside, cells(mapOf(
			Cell(0, 10, 2) to WallCell.TERRAIN, Cell(1, 10, 1) to WallCell.TERRAIN, Cell(2, 10, 1) to WallCell.FREE, Cell(2, 10, 0) to WallCell.FREE,
		)))
		assertFalse(Pos(0.5, 10.0, 2.5) in spots)
		assertFalse(spots.any { it.x == 1.5 && it.y == 10.0 })
		assertFalse(spots.any { it.x == 2.5 && it.y == 10.0 })
	}

	@Test
	fun `un muro que se atraviesa por x viniendo desde x bajo`() {
		val side = box(0, 10, 0, 1, 11, 2)
		val spots = WallLogic.aimSpots(side, Pos(-9.0, 10.0, 1.0)) { x, y, z -> if (side.contains(x, y, z)) WallCell.WALL else WallCell.FREE }
		assertEquals(6, spots.size)
		assertTrue(spots.all { it.x == -0.5 })
	}

	// --- integrityPercent ---

	@Test
	fun `el porcentaje redondea y acota`() {
		assertEquals(100, WallLogic.integrityPercent(108, 108))
		assertEquals(50, WallLogic.integrityPercent(54, 108))
		assertEquals(0, WallLogic.integrityPercent(0, 108))
		assertEquals(0, WallLogic.integrityPercent(5, 0))
		assertEquals(100, WallLogic.integrityPercent(200, 100))
	}
}
