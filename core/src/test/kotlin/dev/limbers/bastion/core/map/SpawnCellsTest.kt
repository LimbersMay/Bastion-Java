package dev.limbers.bastion.core.map

import dev.limbers.bastion.core.route.Cell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class SpawnCellsTest {
	private val dry: (Cell) -> Boolean = { it.y == 10 }

	@Test
	fun `el punto del mapa si esta bien`() {
		assertEquals(Cell(0, 10, 0), SpawnCells().choose(Cell(0, 10, 0), dry))
	}

	@Test
	fun `dos en el mismo punto y tanda no nacen uno encima de otro`() {
		val s = SpawnCells()
		val a = s.choose(Cell(0, 10, 0), dry)!!
		val b = s.choose(Cell(0, 10, 0), dry)!!
		assertEquals(Cell(0, 10, 0), a)
		assertEquals(1, abs(b.x) + abs(b.z), "el segundo, en una casilla vecina: $b")
	}

	@Test
	fun `nueva tanda, el punto vuelve a estar libre`() {
		val s = SpawnCells()
		s.choose(Cell(0, 10, 0), dry)
		s.clear()
		assertEquals(Cell(0, 10, 0), s.choose(Cell(0, 10, 0), dry))
	}

	@Test
	fun `si el punto cae en agua elige la casilla seca mas cercana`() {
		val wet: (Cell) -> Boolean = { it.y == 10 && it.x >= 2 }
		assertEquals(Cell(2, 10, 0), SpawnCells().choose(Cell(0, 10, 0), wet))
	}

	@Test
	fun `admite un bloque de desnivel`() {
		assertEquals(Cell(0, 11, 0), SpawnCells().choose(Cell(0, 10, 0)) { it.y == 11 })
	}

	@Test
	fun `sin casilla buena en el 5x5, nula`() {
		assertNull(SpawnCells().choose(Cell(0, 10, 0)) { it.x > 2 })
	}

	@Test
	fun `con separacion nadie queda pegado y caben 25 en el 9x9`() {
		val cells = SpawnCells(radius = 4, spacing = 2)
		val got = generateSequence { cells.choose(Cell(0, 0, 0)) { it.y == 0 } }.take(40).toList()
		assertEquals(25, got.size)
		for (a in got) for (b in got) if (a != b) assertTrue(kotlin.math.abs(a.x - b.x) >= 2 || kotlin.math.abs(a.z - b.z) >= 2, "$a y $b pegadas")
	}

	@Test
	fun `con separacion respeta las casillas reservadas`() {
		val cells = SpawnCells(radius = 4, spacing = 2)
		cells.reserve(Cell(0, 0, 0))
		val c = cells.choose(Cell(0, 0, 0)) { it.y == 0 }!!
		assertTrue(kotlin.math.abs(c.x) >= 2 || kotlin.math.abs(c.z) >= 2, "pegada a la reservada: $c")
	}
}
