package dev.limbers.bastion.core.route

import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.flow.FlowGraph
import dev.limbers.bastion.core.route.RouteCell.Companion.FREE
import dev.limbers.bastion.core.route.RouteCell.Companion.SOLID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * La altura real del suelo (docs/planes/ice-castle.md): el escalón del camino de Ice Castle, de una alfombra (x 4, sobre un
 * bloque) a 4 capas de nieve un bloque más arriba (x 5), sube 1,31 y no se salta. Con 2 capas sí. Suelo en y 0.
 */
class SurfaceTest {
	private val carpet = FREE.copy(top = 0.0625)
	private fun snow(layers: Int) = FREE.copy(top = (layers - 1) * 0.125)
	private val slab = RouteCell(cost = Double.POSITIVE_INFINITY, ground = true, partial = true, top = 0.5)

	/** El escalón en toda la anchura (z) que se indique; en el resto, con `elsewhere` capas en x 5. */
	private fun world(layers: Int, blocked: IntRange = -50..50, elsewhere: Int = 2) = CellAt { x, y, z ->
		when {
			y <= 0 -> SOLID
			x == 4 && y == 1 -> SOLID
			x == 4 && y == 2 -> carpet
			x >= 5 && y <= 2 -> SOLID
			x == 5 && y == 3 -> snow(if (z in blocked) layers else elsewhere)
			else -> FREE
		}
	}

	@Test
	fun `la altura del suelo cuenta la capa fina y lo alto del bloque de debajo`() {
		val w = world(4)
		assertEquals(2.0625, Surface.of(w, 4, 2, 0))
		assertEquals(3.375, Surface.of(w, 5, 3, 0))
		assertEquals(1.0, Surface.of(w, 2, 1, 0))
		val onSlab = CellAt { _, y, _ -> if (y < 0) SOLID else if (y == 0) slab else FREE }
		assertEquals(0.5, Surface.of(onSlab, 0, 1, 0))
		assertEquals(null, Surface.of(CellAt { _, _, _ -> FREE }, 0, 5, 0))
	}

	@Test
	fun `del escalon con alfombra no se sube a 4 capas de nieve, a 2 si`() {
		assertTrue(!Surface.climbable(world(4), 4, 2, 0, 5, 3, 0))
		assertTrue(Surface.climbable(world(2), 4, 2, 0, 5, 3, 0))
	}

	@Test
	fun `los campos y las rutas rodean el escalon que no se salta`() {
		// 4 capas en z -50..5; por z 6..50, 2 capas.
		val w = world(4, blocked = -50..5)
		val box = Box(0, 1, 0, 12, 6, 12)
		val goal = listOf(Cell(10, 3, 0))
		val start = Cell(0, 1, 0)
		for (field in listOf(FlowField.compute(box, goal, w), FlowGraph.compute(box, goal, listOf(start), w))) {
			var c = start
			val path = mutableListOf(c)
			while (true) { c = field.next(c.x, c.y, c.z) ?: break; path.add(c) }
			assertEquals(goal.single(), path.last(), "no llega: $path")
			assertTrue(path.zipWithNext().none { (a, b) -> a.x == 4 && b.x == 5 && b.z <= 5 }, "sube a las 4 capas: $path")
		}
		val route = RoutePlanner.plan(0.5, 1.0, 0.5, 10.5, 3.0, 0.5, w, RouteOptions())
		assertTrue(route != null && route.complete, "sin ruta: $route")
		assertTrue(route!!.steps.zipWithNext().none { (a, b) -> a.x == 4 && b.x == 5 && b.z <= 5 && b.breaks.isEmpty() }, "la ruta sube a las 4 capas: ${route.steps}")
		// Con 2 capas en todo el ancho va recto.
		val straight = FlowField.compute(box, goal, world(2))
		assertEquals(Cell(5, 3, 0), straight.next(4, 2, 0))
	}

	@Test
	fun `bajo un techo de dos bloques no se pasa por la nieve gruesa`() {
		// Pasillo en x con suelo en y 0 y techo en y 3 (en z 0), con nieve en x 5. Por z -1, sin techo, se rodea.
		fun tunnel(layers: Int) = CellAt { x, y, z ->
			when {
				y <= 0 -> SOLID
				z == 1 -> SOLID
				z == 0 && y >= 3 -> SOLID
				z == 0 && x == 5 && y == 1 -> snow(layers)
				else -> FREE
			}
		}
		val box = Box(0, 1, -1, 10, 4, 1)
		val goal = listOf(Cell(10, 1, 0))
		for ((layers, through) in listOf(2 to true, 3 to false, 4 to false)) {
			val w = tunnel(layers)
			val field = FlowField.compute(box, goal, w)
			var c = Cell(0, 1, 0)
			val path = mutableListOf(c)
			while (true) { c = field.next(c.x, c.y, c.z) ?: break; path.add(c) }
			assertEquals(goal.single(), path.last(), "$layers capas, no llega: $path")
			if (!through) assertTrue(Cell(5, 1, 0) !in path, "$layers capas, pasa por la nieve: $path")
			val route = RoutePlanner.plan(0.5, 1.0, 0.5, 10.5, 1.0, 0.5, w, RouteOptions())
			assertTrue(route != null && route.complete, "$layers capas, sin ruta: $route")
			if (!through) assertTrue(route!!.steps.none { it.x == 5 && it.z == 0 }, "$layers capas, la ruta pasa: ${route.steps}")
		}
		// Con 2 capas (0,125) sí se cabe: la casilla de la nieve es parte del campo.
		assertTrue(FlowField.compute(box, goal, tunnel(2)).distance(5, 1, 0) >= 0)
	}
}
