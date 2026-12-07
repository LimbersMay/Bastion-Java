package dev.limbers.bastion.core.unit

import dev.limbers.bastion.core.route.Cell
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ShoreEscapeTest {
	/**
	 * Terreno de prueba: suelo de piedra hasta `ground(x, z)` (la altura de los pies) y agua en las casillas de `water`
	 * (de y 1 a y 2: la superficie es la capa 2).
	 */
	private class Map(val ground: (Int, Int) -> Int, val water: Set<Pair<Int, Int>>) : ShoreEscape.Terrain {
		override fun water(x: Int, y: Int, z: Int) = (x to z) in water && y in 1..2
		override fun solid(x: Int, y: Int, z: Int) = (x to z) !in water && y < ground(x, z) || (x to z) in water && y < 1
		override fun open(x: Int, y: Int, z: Int) = !solid(x, y, z) && !water(x, y, z)
	}

	/** Arroyo de 2 de ancho (x 5 y 6) a lo largo de z 0..10, en una zanja: las dos orillas a 2 bloques sobre el agua. */
	private val trench = (0..10).flatMap { z -> listOf(5 to z, 6 to z) }.toSet()

	@Test
	fun `con dos bloques de pared delante sale por el escalon de un lado`() {
		// Pies a y 4 en todo el llano; en x 7, z 8..9, un escalón con los pies a y 3: un bloque sobre el agua.
		val map = Map({ x, z -> if (x == 7 && z in 8..9) 3 else 4 }, trench)
		val exit = ShoreEscape.find(Cell(6, 2, 2), map)!!
		assertEquals(Cell(7, 3, 8), exit.shore)
		assertEquals(Cell(6, 2, 2), exit.path.first())
		assertEquals(Cell(6, 2, 8), exit.path.last())
		assertEquals(7, exit.path.size)
	}

	@Test
	fun `nada desde el fondo a la superficie`() {
		val map = Map({ x, z -> if (x == 7 && z in 8..9) 3 else 4 }, trench)
		assertEquals(Cell(6, 2, 2), ShoreEscape.find(Cell(6, 1, 2), map)!!.path.first())
	}

	@Test
	fun `sin orilla al alcance no hay salida`() {
		assertNull(ShoreEscape.find(Cell(6, 2, 2), Map({ _, _ -> 4 }, trench)))
	}

	@Test
	fun `fuera del agua no busca`() {
		assertNull(ShoreEscape.find(Cell(2, 4, 2), Map({ _, _ -> 4 }, trench)))
	}

	@Test
	fun `una orilla ya intentada se salta`() {
		val map = Map({ x, z -> if (x == 7 && z in 8..9) 3 else 4 }, trench)
		assertEquals(Cell(7, 3, 9), ShoreEscape.find(Cell(6, 2, 2), map, skip = setOf(Cell(7, 3, 8)))!!.shore)
	}

	@Test
	fun `prefiere la orilla que lleva a su destino aunque este mas lejos`() {
		// Escalón cerca en la orilla de atrás (x 4, z 3) y otro lejos en la de delante (x 7, z 9).
		val map = Map({ x, z -> if (x == 4 && z == 3 || x == 7 && z == 9) 3 else 4 }, trench)
		assertEquals(Cell(4, 3, 3), ShoreEscape.find(Cell(5, 2, 2), map)!!.shore, "sin preferencia, la más cercana")
		val toGate: (Cell) -> Int? = { if (it.x > 6) 10 else null }
		assertEquals(Cell(7, 3, 9), ShoreEscape.find(Cell(5, 2, 2), map, rank = toGate)!!.shore)
	}

	@Test
	fun `no busca mas alla de su radio`() {
		val map = Map({ x, z -> if (x == 7 && z in 8..9) 3 else 4 }, trench)
		assertNull(ShoreEscape.find(Cell(6, 2, 0), map, radius = 5))
	}
}
