package dev.limbers.bastion.core.route

import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.flow.FlowGraph
import dev.limbers.bastion.core.route.RouteCell.Companion.FREE
import dev.limbers.bastion.core.route.RouteCell.Companion.SOLID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FieldStepsTest {
	/** La puerta reforzada: 300 ticks con hacha de hierro, 60 pasos. Sostiene una escalera. */
	private val gate = RouteCell(cost = 60.0, ground = true)

	private class World(val blocks: MutableMap<Cell, RouteCell> = HashMap()) : CellAt {
		override fun at(x: Int, y: Int, z: Int): RouteCell = blocks[Cell(x, y, z)] ?: if (y <= 0) SOLID else FREE

		fun fill(x0: Int, y0: Int, z0: Int, x1: Int, y1: Int, z1: Int, cell: RouteCell = SOLID): World {
			for (x in x0..x1) for (y in y0..y1) for (z in z0..z1) blocks[Cell(x, y, z)] = cell
			return this
		}
	}

	private val box = Box(0, 1, 0, 20, 12, 10)
	private val goal = Cell(18, 1, 5)

	private fun field(world: CellAt, from: Cell, ladders: Int = 0): FlowField = FlowGraph(box, listOf(goal), world, ladders = ladders).also {
		it.addSource(from.x, from.y, from.z)
		while (!it.step(Int.MAX_VALUE)) Unit
	}.field

	private fun follow(field: FlowField, world: CellAt, start: Cell, ladders: Int = 0) =
		FieldSteps.follow(start, 8, Moves(world, 3, ladders), { c -> field.next(c.x, c.y, c.z) }, { c -> field.special(c.x, c.y, c.z) })

	/** Un muro de lado a lado en x 10..12, de piedra salvo una puerta reforzada en z 4..6 y de 1 a 3 de alto. */
	private fun gateWall(): World = World().fill(10, 1, 0, 12, 6, 10).fill(10, 1, 4, 12, 3, 6, gate)

	@Test
	fun `delante de la puerta da un paso por capa, picando pies y cabeza, sin buscar`() {
		val world = gateWall()
		val start = Cell(9, 1, 5)
		val field = field(world, start)
		assertTrue(field.special(start.x, start.y, start.z), "delante de la puerta el paso es especial")
		val steps = follow(field, world, start)!!
		assertEquals(listOf(10, 11, 12), steps.map { it.x }, "una capa por paso: $steps")
		for (s in steps) {
			assertEquals(1, s.y)
			assertEquals(setOf(Cell(s.x, 1, s.z), Cell(s.x, 2, s.z)), s.breaks.toSet(), "pica pies y cabeza en ${s.x}")
		}
	}

	private fun standable(world: CellAt) = { c: Cell -> world.at(c.x, c.y, c.z) == FREE && world.at(c.x, c.y + 1, c.z) == FREE && world.at(c.x, c.y - 1, c.z).ground }

	private fun alongside(field: FlowField, world: CellAt, start: Cell, claimed: Set<Cell>) =
		FieldSteps.alongside(start, follow(field, world, start)!!.first(), 3, 8, Moves(world, 3, 0), standable(world),
			{ c -> field.distance(c.x, c.y, c.z) >= 0 && !field.special(c.x, c.y, c.z) }, { it in claimed })

	@Test
	fun `si su bloque lo pica otro, abre la columna de al lado`() {
		val world = gateWall()
		val start = Cell(9, 1, 5)
		val field = field(world, start)
		val mine = follow(field, world, start)!!.first()
		val steps = alongside(field, world, start, claimed = mine.breaks.toSet())!!
		val side = steps.first()
		assertEquals(9, side.x, "se pone delante del muro: $steps")
		assertEquals(1, kotlin.math.abs(side.z - mine.z), "en la columna de al lado: $steps")
		assertTrue(side.breaks.isEmpty())
		assertEquals(listOf(10, 11, 12), steps.drop(1).map { it.x })
		assertTrue(steps.drop(1).all { it.z == side.z && it.breaks.size == 2 }, "pica recto su columna: $steps")
	}

	@Test
	fun `sin otra columna libre con puerta delante, nulo`() {
		val world = gateWall()
		val start = Cell(9, 1, 5)
		val field = field(world, start)
		// Las tres columnas de la puerta, cogidas; al lado solo hay piedra irrompible.
		val claimed = (4..6).flatMap { z -> listOf(Cell(10, 1, z), Cell(10, 2, z)) }.toSet()
		assertNull(alongside(field, world, start, claimed))
	}

	@Test
	fun `donde el paso es de andar no hay nada que reconstruir`() {
		val world = gateWall()
		val start = Cell(3, 1, 5)
		assertNull(follow(field(world, start), world, start))
	}

	@Test
	fun `si el mundo ha cambiado y la flecha ya no se puede dar, devuelve nulo`() {
		val world = gateWall()
		val start = Cell(9, 1, 5)
		val field = field(world, start)
		val first = field.next(start.x, start.y, start.z)!!
		// Alguien levanta piedra irrompible donde el campo mandaba picar.
		world.fill(first.x, 1, first.z, first.x, 2, first.z)
		assertNull(follow(field, world, start))
	}

	@Test
	fun `una escalera que pide el campo solo la reconstruye quien la lleva`() {
		// Una pared de piedra de 4 de alto, sin puerta: el campo de los que llevan escaleras pide trepar.
		val world = World().fill(10, 1, 0, 10, 4, 10)
		val start = Cell(9, 1, 5)
		val field = field(world, start, ladders = 8)
		assertTrue(field.special(start.x, start.y, start.z))
		val steps = follow(field, world, start, ladders = 8)!!
		assertNotNull(steps.first().ladder, "el primer paso pone la escalera: $steps")
		assertNull(follow(field, world, start, ladders = 0), "sin escaleras no se puede dar")
	}
}
