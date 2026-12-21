package dev.limbers.bastion.core.wall

import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.route.Cell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WallRepairTest {
	/** Un muro de 2 de grosor en x (10 y 11), de z 0 a 4 y de y 0 a 3; fuera, en x baja. */
	private val box = BlockBox(Pos(10.0, 0.0, 0.0), Pos(11.0, 3.0, 4.0))
	private val outside = Pos(5.5, 0.0, 2.5)

	@Test
	fun `el castillo queda del lado contrario a la puerta`() {
		assertTrue(WallRepair.insideHigh(box, outside))
		assertFalse(WallRepair.insideHigh(box, Pos(15.5, 0.0, 2.5)))
	}

	@Test
	fun `la capa de dentro es la 0 y la de fuera la ultima`() {
		assertEquals(0, WallRepair.depth(Cell(11, 0, 2), box, insideHigh = true))
		assertEquals(1, WallRepair.depth(Cell(10, 0, 2), box, insideHigh = true))
		assertEquals(0, WallRepair.depth(Cell(10, 0, 2), box, insideHigh = false))
	}

	@Test
	fun `el bloque de dentro tapa el de fuera de su columna`() {
		// Castillo en x alta: el de dentro (x 11) tapa el de fuera (x 10); el de fuera no tapa nada.
		assertEquals(Cell(10, 1, 2), WallRepair.behind(Cell(11, 1, 2), box, insideHigh = true))
		assertEquals(null, WallRepair.behind(Cell(10, 1, 2), box, insideHigh = true))
		// Castillo en x baja: al revés.
		assertEquals(Cell(11, 1, 2), WallRepair.behind(Cell(10, 1, 2), box, insideHigh = false))
		assertEquals(null, WallRepair.behind(Cell(11, 1, 2), box, insideHigh = false))
	}

	@Test
	fun `se repara de abajo arriba y de fuera hacia dentro`() {
		val missing = listOf(Cell(11, 1, 2), Cell(11, 0, 2), Cell(10, 1, 2), Cell(10, 0, 0), Cell(10, 0, 2))
		val order = WallRepair.order(missing, box, insideHigh = true)
		// Fila 0: la capa de fuera (x 10) antes que la de dentro (x 11), y del centro (z 2) a los lados.
		assertEquals(listOf(Cell(10, 0, 2), Cell(10, 0, 0), Cell(11, 0, 2), Cell(10, 1, 2), Cell(11, 1, 2)), order)
	}

	@Test
	fun `las casillas para ponerse estan dentro, fuera de la caja y al alcance`() {
		val target = Cell(10, 2, 2)
		val spots = WallRepair.standSpots(target, box, insideHigh = true)
		assertTrue(spots.isNotEmpty())
		for (s in spots) {
			assertTrue(s.x > box.maxX, "$s no está dentro del castillo")
			assertFalse(box.contains(s.x, s.y, s.z), "$s está en la caja del muro")
			assertTrue(WallRepair.eyeToBlock(s, target) <= WallRepair.REACH, "$s queda fuera de alcance")
		}
		// La primera, la más cercana: pegada a la cara de dentro, a la altura del bloque o justo debajo.
		assertEquals(12, spots.first().x)
		assertEquals(2, spots.first().z)
	}

	@Test
	fun `solo se repara desde el lado del castillo`() {
		// El castillo en x alto (insideHigh): pasada la cara de dentro (x 11) sí; en el muro o delante de él, no.
		assertTrue(WallRepair.onInsideSide(Cell(12, 0, 2), box, insideHigh = true))
		assertFalse(WallRepair.onInsideSide(Cell(11, 0, 2), box, insideHigh = true))
		assertFalse(WallRepair.onInsideSide(Cell(9, 0, 2), box, insideHigh = true))
		assertTrue(WallRepair.onInsideSide(Cell(9, 0, 2), box, insideHigh = false))
	}

	@Test
	fun `desde el suelo no se llega a un bloque alto`() {
		// A 7 por encima del suelo (y 0), con los ojos a 1,62: más de 4,5 de distancia. Hace falta estar más alto.
		assertTrue(WallRepair.eyeToBlock(Cell(12, 0, 2), Cell(10, 7, 2)) > WallRepair.REACH)
		assertTrue(WallRepair.standSpots(Cell(10, 7, 2), box, insideHigh = true).none { it.y <= 1 })
	}

	@Test
	fun `la distancia es a la caja del bloque, como en el juego`() {
		// De pie justo al lado, a la altura del bloque: los ojos (y + 1,62) quedan dentro de la franja del bloque de arriba.
		assertEquals(0.5, WallRepair.eyeToBlock(Cell(12, 0, 2), Cell(11, 1, 2)), 1e-9)
	}
}
