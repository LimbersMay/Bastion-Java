package dev.limbers.bastion.core.flow

import kotlin.math.abs
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.CellAt
import dev.limbers.bastion.core.route.RouteCell
import dev.limbers.bastion.core.route.RouteCell.Companion.FREE
import dev.limbers.bastion.core.route.RouteCell.Companion.SOLID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class FlowGraphTest {
	/** Tablones: se pican, cuestan 2 pasos cada uno (10 ticks con hacha de hierro) y sostienen una escalera. */
	private val planks = RouteCell(cost = 2.0, ground = true, flammable = true)

	/** Un mundo que se puede cambiar: suelo irrompible en y <= 0, aire encima, y los bloques que se pongan. */
	private class World(val blocks: MutableMap<Cell, RouteCell> = HashMap()) : CellAt {
		override fun at(x: Int, y: Int, z: Int): RouteCell = blocks[Cell(x, y, z)] ?: if (y <= 0) SOLID else FREE

		fun fill(x0: Int, y0: Int, z0: Int, x1: Int, y1: Int, z1: Int, cell: RouteCell = SOLID): World {
			for (x in x0..x1) for (y in y0..y1) for (z in z0..z1) blocks[Cell(x, y, z)] = cell
			return this
		}
	}

	private val box = Box(0, 1, 0, 20, 12, 10)
	private val goal = Cell(18, 1, 5)
	private val source = Cell(2, 1, 5)

	private fun graph(world: CellAt, ladders: Int = 0) = FlowGraph(box, listOf(goal), world, ladders = ladders).also {
		it.addSource(source.x, source.y, source.z)
		while (!it.step(Int.MAX_VALUE)) Unit
	}

	/** Sigue las flechas desde `start` hasta que se acaban; devuelve el recorrido. */
	private fun follow(field: FlowField, start: Cell, max: Int = 500): List<Cell> {
		val path = mutableListOf(start)
		var c = start
		repeat(max) {
			val n = field.next(c.x, c.y, c.z) ?: return path
			path.add(n)
			c = n
		}
		return path
	}

	private fun specials(field: FlowField, path: List<Cell>) = path.filter { field.special(it.x, it.y, it.z) }

	/**
	 * Las mismas distancias que el campo calculado de cero. Con `extra`, el campo puesto al día puede conocer además
	 * casillas a las que ya no se llega desde la fuente (las exploró antes y no las olvida): esas no se comparan.
	 */
	private fun assertSameDistances(expected: FlowField, actual: FlowField, what: String, extra: Boolean = false) {
		// La fuente se compara siempre: si de cero no hay camino desde ella, puesto al día tampoco puede haberlo.
		assertEquals(expected.distance(source.x, source.y, source.z), actual.distance(source.x, source.y, source.z), "$what: distancia en la fuente")
		for (x in box.minX..box.maxX) for (y in box.minY..box.maxY) for (z in box.minZ..box.maxZ) {
			val e = expected.distance(x, y, z)
			if (extra && e < 0) continue
			assertEquals(e, actual.distance(x, y, z), "$what: distancia en $x, $y, $z")
		}
	}

	@Test
	fun `en campo abierto cuesta dos medios pasos por casilla y nada es especial`() {
		val field = graph(World()).field
		assertEquals(0, field.distance(goal.x, goal.y, goal.z))
		assertEquals(2 * 16, field.distance(source.x, source.y, source.z))
		val path = follow(field, source)
		assertEquals(goal, path.last())
		assertEquals(17, path.size)
		assertEquals(emptyList<Cell>(), specials(field, path))
	}

	@Test
	fun `un muro que se pica - el campo lo atraviesa y marca el paso especial`() {
		// Muralla irrompible de lado a lado en x = 10, con una puerta de tablones en z = 5 (2 de alto).
		val world = World().fill(10, 1, 0, 10, 6, 10).fill(10, 1, 5, 10, 2, 5, planks)
		val field = graph(world).field
		val path = follow(field, source)
		assertEquals(goal, path.last())
		assertTrue(Cell(10, 1, 5) in path, "no pasa por la puerta: $path")
		// 16 pasos andando (32) más los dos tablones (2 pasos cada uno: 8 medios pasos).
		assertEquals(32 + 8, field.distance(source.x, source.y, source.z))
		// El paso especial es el que entra en la puerta: desde la casilla de delante.
		assertEquals(listOf(Cell(9, 1, 5)), specials(field, path))
	}

	@Test
	fun `sin nada que picar ni escaleras, el otro lado del muro no tiene camino`() {
		val world = World().fill(10, 1, 0, 10, 6, 10)
		val field = graph(world).field
		assertEquals(-1, field.distance(source.x, source.y, source.z))
		assertEquals(0, field.distance(goal.x, goal.y, goal.z))
	}

	@Test
	fun `rodea si el rodeo es corto y pica si es largo`() {
		// Un poste de tablones de 2 de alto en x = 10, z = 5: rodearlo son 2 pasos de más y picarlo 4.
		val short = graph(World().fill(10, 1, 5, 10, 2, 5, planks)).field
		assertEquals(emptyList<Cell>(), specials(short, follow(short, source)))
		// De lado a lado menos un hueco en z = 0: rodear son 10 pasos de más.
		val long = graph(World().fill(10, 1, 1, 10, 2, 10, planks)).field
		assertEquals(1, specials(long, follow(long, source)).size)
	}

	@Test
	fun `con escaleras sube la muralla y el paso especial esta al pie`() {
		// Muralla irrompible de 4 de alto y 2 de grosor: arriba se anda y por el otro lado se cae 4 (demasiado): otra escalera.
		val world = World().fill(10, 1, 0, 11, 4, 10)
		val none = graph(world).field
		assertEquals(-1, none.distance(source.x, source.y, source.z))
		val field = graph(world, ladders = 8).field
		val path = follow(field, source)
		assertEquals(goal, path.last())
		val special = specials(field, path)
		// Al pie de la muralla, para subir; y en el borde de arriba, para bajar.
		assertEquals(listOf(Cell(9, 1, 5), Cell(11, 5, 5)), special)
		assertTrue(Cell(10, 5, 5) in path, "no sale por encima de la muralla: $path")
	}

	@Test
	fun `trepa por una escalera ya puesta aunque no lleve ninguna`() {
		// Una plataforma irrompible de 4 de alto desde x = 10 hasta el final, con la meta arriba y una escalera puesta.
		val world = World().fill(10, 1, 0, 20, 4, 10)
		for (y in 1..4) world.blocks[Cell(9, y, 5)] = RouteCell.CLIMB
		val up = Cell(18, 5, 5)
		val g = FlowGraph(box, listOf(up), world).also {
			it.addSource(source.x, source.y, source.z)
			while (!it.step(Int.MAX_VALUE)) Unit
		}
		val path = follow(g.field, source)
		assertEquals(up, path.last())
		assertTrue(Cell(9, 3, 5) in path, "no sube por la escalera: $path")
		assertTrue(g.field.special(9, 2, 5), "trepar no está marcado como especial")
	}

	@Test
	fun `al romperse la puerta el campo se pone al dia sin empezar de cero`() {
		val world = World().fill(10, 1, 0, 10, 6, 10).fill(10, 1, 5, 10, 2, 5, planks)
		val g = graph(world)
		val before = g.field.distance(source.x, source.y, source.z)
		val exploredBefore = g.explored
		world.blocks.remove(Cell(10, 1, 5))
		g.invalidate(10, 1, 5)
		world.blocks.remove(Cell(10, 2, 5))
		g.invalidate(10, 2, 5)
		assertFalse(g.idle)
		// El campo publicado no cambia hasta que termina el cálculo nuevo.
		assertEquals(before, g.field.distance(source.x, source.y, source.z))
		val version = g.version
		while (!g.step(64)) Unit
		assertTrue(g.version > version)
		assertEquals(32, g.field.distance(source.x, source.y, source.z))
		assertEquals(emptyList<Cell>(), specials(g.field, follow(g.field, source)))
		assertEquals(exploredBefore, g.explored)
		assertSameDistances(graph(world).field, g.field, "tras romper la puerta")
	}

	@Test
	fun `al taparse el paso el campo deja de llegar y al abrirse vuelve`() {
		val world = World().fill(10, 1, 0, 10, 6, 10)
		world.blocks.remove(Cell(10, 1, 5))
		world.blocks.remove(Cell(10, 2, 5))
		val g = graph(world)
		assertEquals(32, g.field.distance(source.x, source.y, source.z))
		world.blocks[Cell(10, 1, 5)] = SOLID
		g.invalidate(10, 1, 5)
		while (!g.step(64)) Unit
		assertEquals(-1, g.field.distance(source.x, source.y, source.z))
		world.blocks.remove(Cell(10, 1, 5))
		g.invalidate(10, 1, 5)
		while (!g.step(64)) Unit
		assertEquals(32, g.field.distance(source.x, source.y, source.z))
	}

	@Test
	fun `una escalera recien puesta abre camino a quien no lleva`() {
		val world = World().fill(10, 1, 0, 20, 4, 10)
		val up = Cell(18, 5, 5)
		val g = FlowGraph(box, listOf(up), world).also {
			it.addSource(source.x, source.y, source.z)
			while (!it.step(Int.MAX_VALUE)) Unit
		}
		assertEquals(-1, g.field.distance(source.x, source.y, source.z))
		for (y in 1..4) {
			world.blocks[Cell(9, y, 5)] = RouteCell.CLIMB
			g.invalidate(9, y, 5)
		}
		while (!g.step(64)) Unit
		assertEquals(up, follow(g.field, source).last())
	}

	@Test
	fun `si se rompe el apoyo de una escalera, sus tramos caen y el campo se entera`() {
		// Una plataforma de 4 de alto con una escalera puesta en su cara; la primera columna de la plataforma es de tablones.
		val world = World().fill(10, 1, 0, 20, 4, 10).fill(10, 1, 5, 10, 4, 5, planks)
		for (y in 1..4) world.blocks[Cell(9, y, 5)] = RouteCell.CLIMB
		val up = Cell(18, 5, 5)
		val g = FlowGraph(box, listOf(up), world).also {
			it.addSource(source.x, source.y, source.z)
			while (!it.step(Int.MAX_VALUE)) Unit
		}
		assertEquals(up, follow(g.field, source).last())
		// Rompen los tablones en que se apoyan los tramos de y = 2 y 3: el juego quita esos tramos, pero solo se avisa de
		// los tablones. (Con un solo tramo de menos, las reglas del buscador aún dejan trepar.)
		for (y in 2..3) {
			world.blocks.remove(Cell(10, y, 5))
			world.blocks.remove(Cell(9, y, 5))
			g.invalidate(10, y, 5)
		}
		while (!g.step(64)) Unit
		assertEquals(-1, g.field.distance(source.x, source.y, source.z))
	}

	@Test
	fun `una distancia que no cabe cuenta como sin camino`() {
		// Un pasillo de 1.100 casillas de bloques durísimos (cada paso, el coste máximo): la suma pasa del tope. Antes
		// de eso las distancias suben sin pasarse a negativo; después, la casilla cuenta como sin camino.
		val hard = RouteCell(cost = 1e9, ground = true)
		val long = Box(0, 1, 0, 1203, 3, 0)
		// Con techo irrompible: si no, se subiría encima y andaría por arriba.
		val world = World().fill(1, 1, 0, 1100, 2, 0, hard).fill(1, 3, 0, 1100, 4, 0)
		val g = FlowGraph(long, listOf(Cell(1102, 1, 0)), world).also {
			it.addSource(0, 1, 0)
			while (!it.step(Int.MAX_VALUE)) Unit
		}
		assertEquals(2, g.field.distance(1101, 1, 0))
		// Salir del último bloque duro ya es andar; lo caro es entrar en cada uno.
		assertEquals(4, g.field.distance(1100, 1, 0))
		assertEquals(4 + FlowGraph.MAX_COST, g.field.distance(1099, 1, 0))
		assertEquals(-1, g.field.distance(0, 1, 0))
		for (x in 0..1203) assertTrue(g.field.distance(x, 1, 0) >= -1, "distancia negativa en x = $x")
		assertTrue((0..1100).any { g.field.distance(it, 1, 0) > 900_000_000 }, "ninguna distancia se acerca al tope")
	}

	@Test
	fun `con cambios al azar, por zonas da lo mismo que de cero`() {
		val random = Random(20261207)
		val world = World().fill(10, 1, 0, 11, 5, 10).fill(10, 1, 3, 11, 2, 7, planks).fill(5, 1, 2, 5, 3, 8, planks)
		val g = graph(world, ladders = 8)
		repeat(60) { round ->
			repeat(1 + random.nextInt(3)) {
				val c = Cell(4 + random.nextInt(10), 1 + random.nextInt(6), random.nextInt(11))
				when (random.nextInt(4)) {
					0 -> world.blocks.remove(c)
					1 -> world.blocks[c] = planks
					2 -> world.blocks[c] = SOLID
					else -> world.blocks[c] = RouteCell.CLIMB
				}
				g.invalidate(c.x, c.y, c.z)
			}
			// A veces los cambios llegan a mitad de un cálculo.
			if (round % 3 == 0) g.step(40)
			if (round % 4 == 0) return@repeat
			while (!g.step(50)) Unit
			assertSameDistances(graph(world, ladders = 8).field, g.field, "ronda $round", extra = true)
		}
		while (!g.step(50)) Unit
		assertSameDistances(graph(world, ladders = 8).field, g.field, "al final", extra = true)
	}

	@Test
	fun `solo se explora desde las fuentes`() {
		// Dos recintos sin paso entre ellos; la fuente y la meta, en el de la izquierda.
		val world = World().fill(10, 1, 0, 10, 11, 10)
		val g = FlowGraph(box, listOf(Cell(8, 1, 5)), world)
		g.addSource(source.x, source.y, source.z)
		while (!g.step(Int.MAX_VALUE)) Unit
		assertEquals(2 * 6, g.field.distance(source.x, source.y, source.z))
		assertEquals(-1, g.field.distance(15, 1, 5))
		val explored = g.explored
		// Una fuente nueva al otro lado se explora, pero desde allí no hay camino.
		g.addSource(15, 1, 5)
		assertFalse(g.idle)
		while (!g.step(Int.MAX_VALUE)) Unit
		assertTrue(g.explored > explored)
		assertEquals(-1, g.field.distance(15, 1, 5))
	}

	// --- Barcos (docs/planes/barcos.md) ---

	/** Un lago de orilla a orilla en x 6..14 (agua en y = 0): a pie no se cruza. */
	private fun lake(): World = World().fill(6, 0, 0, 14, 0, 10, RouteCell.WATER)

	private fun boatGraph(world: CellAt, boats: Boolean) = FlowGraph(box, listOf(goal), world, boats = boats).also {
		it.addSource(source.x, source.y, source.z)
		while (!it.step(Int.MAX_VALUE)) Unit
	}

	@Test
	fun sinBarcosNoSeCruzaElLago() {
		assertEquals(-1, boatGraph(lake(), boats = false).field.distance(source.x, source.y, source.z))
	}

	@Test
	fun conBarcosSeEmbarcaSeRemaYSeDesembarca() {
		val field = boatGraph(lake(), boats = true).field
		val path = follow(field, source)
		assertEquals(goal, path.last(), "no llega a la meta: $path")
		val afloat = path.filter { it.x in 6..14 }
		assertEquals(9, afloat.size, "una casilla a flote por cada columna del lago: $afloat")
		assertTrue(afloat.all { it.y == 1 }, "a flote, encima del agua: $afloat")
		assertTrue(specials(field, path).isEmpty(), "embarcar y remar no son pasos especiales")
	}

	@Test
	fun conBarcosSeCruzaAunqueHayaPuenteSiEsMasCorto() {
		// Un puente en z = 0: a pie son 16 + 2 × 5 pasos; en barco, 6 a pie, embarcar, 8 remadas y desembarcar.
		val world = lake().fill(6, 0, 0, 14, 0, 0)
		val walking = follow(boatGraph(world, boats = false).field, source)
		assertEquals(goal, walking.last())
		assertTrue(walking.any { it.z == 0 }, "sin barco va por el puente")
		val rowing = follow(boatGraph(world, boats = true).field, source)
		assertEquals(goal, rowing.last())
		assertTrue(rowing.none { it.z == 0 } && rowing.any { it.x == 10 && it.z == 5 }, "con barco cruza el lago: $rowing")
	}

	@Test
	fun conBarcosPrefiereElPuenteSiElRodeoEsCorto() {
		// El puente pasa por la línea recta: andar es más barato que embarcar.
		val world = lake().fill(6, 0, 4, 14, 0, 6)
		val path = follow(boatGraph(world, boats = true).field, source)
		assertEquals(goal, path.last())
		assertTrue(path.none { world.at(it.x, it.y - 1, it.z).water }, "ha embarcado sin necesidad: $path")
	}

	@Test
	fun desembarcaSoloDondeLaOrillaEstaALaAlturaDelAgua() {
		// La orilla de llegada sube un bloque sobre el agua, salvo una playa baja en z = 9; la meta, en lo alto.
		val world = lake().fill(15, 1, 0, 20, 1, 8)
		val g = FlowGraph(box, listOf(Cell(18, 2, 5)), world, boats = true).also {
			it.addSource(source.x, source.y, source.z)
			while (!it.step(Int.MAX_VALUE)) Unit
		}
		val path = follow(g.field, source)
		assertEquals(Cell(18, 2, 5), path.last(), "no llega: $path")
		val i = path.indexOfFirst { it.x == 15 }
		assertEquals(Cell(14, 1, 9), path[i - 1], "desembarca en la playa baja: $path")
		assertEquals(Cell(15, 1, 9), path[i])
	}

	@Test
	fun noRozaElAguaQueSobresaleDelLago() {
		// Un manantial suelto encima del lago, en la línea recta (10, 1, 5): un barco que lo roza se hunde.
		val world = lake().fill(10, 1, 5, 10, 1, 5, RouteCell.WATER)
		val path = follow(boatGraph(world, boats = true).field, source)
		assertEquals(goal, path.last(), "no llega: $path")
		assertTrue(path.none { abs(it.x - 10) <= 2 && abs(it.z - 5) <= 2 && it.y == 1 }, "pasa rozando el manantial: $path")
	}

	@Test
	fun elBarcoNoCabeEnUnHuecoDeUnBloque() {
		// Una pared de lado a lado del lago en x = 10, con un hueco: de 1 bloque no cabe el barco (1,375 de ancho); de 2, sí.
		fun walled(gap: IntRange) = lake().also { w -> for (z in 0..10) if (z !in gap) w.fill(10, 1, z, 10, 3, z) }
		assertEquals(-1, boatGraph(walled(5..5), boats = true).field.distance(source.x, source.y, source.z), "cruza por un hueco de 1")
		val path = follow(boatGraph(walled(5..6), boats = true).field, source)
		assertEquals(goal, path.last(), "no cruza por un hueco de 2: $path")
	}

	@Test
	fun noEmbarcaDondeNoCabeSentado() {
		// Un techo sobre el lago a y = 2: no hay sitio para ir sentado.
		val world = lake().fill(6, 2, 0, 14, 2, 10)
		assertEquals(-1, boatGraph(world, boats = true).field.distance(source.x, source.y, source.z))
	}
}
