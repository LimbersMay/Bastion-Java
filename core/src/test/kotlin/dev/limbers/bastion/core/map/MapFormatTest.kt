package dev.limbers.bastion.core.map

import dev.limbers.bastion.core.wave.WavePlan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

/** Los mapas reales del mod (`src/main/resources/data/bastion/maps`), leídos y comprobados en cada build. */
class RealMapsTest {
	private val dir = File(System.getProperty("bastion.maps") ?: error("falta la propiedad bastion.maps (la pone core/build.gradle.kts)"))

	@Test
	fun `todos los mapas del mod se leen y pasan las comprobaciones`() {
		val files = dir.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }
		assertTrue(files.isNotEmpty(), "no hay mapas en $dir")
		for (f in files) MapFormat.parse(f.readText(), f.name)
	}

	@Test
	fun `Stonehill con los datos de Bedrock`() {
		val map = MapFormat.parse(File(dir, "stonehill.json").readText(), "stonehill.json")
		assertEquals("Stonehill Castle", map.name)
		val gate = map.gates.single()
		assertEquals(Pos(-289.5, 125.0, 207.5), gate.inside)
		assertEquals(3 * 11 * 12L, gate.walls.single().box.volume)
		assertEquals(12, map.allies.size)
		assertEquals(listOf(25, 46, 68), map.waves.map { w -> w.groups.sumOf { it.count } })
		assertEquals(4, map.invaderSpawns.size)
		// 2 de la puerta + 3 jugadores + 12 aliados + 4 invasores + 9 puestos + 3 patio + 2 pisos de la torre + salida +
		// 4 refuerzos (los 2 puestos altos de la torre se quitaron el 2026-12-06: no ven el pie de la puerta)
		assertEquals(40, map.standingPoints().size)
		assertEquals(listOf(136.0, 141.0), map.keep.map { it.y })
		assertEquals(0, map.defensePosts.count { it.at.y >= 149.0 })
		// La tropa de brecha sube desde el valle: ya no hay puntos de aparición dentro (Limbers, 2026-12-06).
		assertEquals(12, gate.breachTroops.sumOf { it.count })
		// Uno de cada cinco soldados lleva 16 tramos de escalera (Limbers, 2026-12-07): 3 de 15, 7 de 34, 10 de 52 y 2 de 12.
		assertEquals(listOf(3, 7, 10), map.waves.map { w -> w.groups.filter { it.ladders == 16 }.sumOf { it.count } })
		assertEquals(listOf(15, 34, 52), map.waves.map { w -> w.groups.filter { it.unit == "invader_soldier" }.sumOf { it.count } })
		assertEquals(2, gate.breachTroops.filter { it.ladders == 16 }.sumOf { it.count })
		// Los pirómanos, al lado de los arqueros del patio (el de lo alto de la torre no veía la puerta, 2026-12-06).
		assertEquals("allies[8] (ally_pyromancer)", map.standingPoints().first { it.second == Pos(-312.5, 129.0, 208.5) }.first)
		assertEquals(0, map.allies.count { it.at.y >= 149.0 })
	}

	@Test
	fun `Ice Castle, con dos puertas, tres lugares y la base`() {
		val map = MapFormat.parse(File(dir, "ice-castle.json").readText(), "ice-castle.json")
		assertEquals(listOf("oeste", "este"), map.gates.map { it.id })
		assertEquals(listOf("el gran salón", "la aldea", "el patio del oeste", "el patio del este"), map.sites.map { it.name })
		assertEquals(38, map.garrison)
		// Las oleadas de Stonehill por frente: el doble.
		assertEquals(listOf(50, 92, 136), map.waves.map { WavePlan.totalUnits(it) })
		// Los puntos de salida alternan el oeste y el este: media oleada por frente.
		assertEquals(listOf("oeste", "este", "oeste", "este", "oeste", "este", "oeste", "este"), map.invaderSpawns.map { p ->
			map.gates.minBy { kotlin.math.abs(it.outside.x - p.x) }.id
		})
	}

	@Test
	fun `Old Fallen Castle con los datos de Bedrock y el ataque por el lago`() {
		val map = MapFormat.parse(File(dir, "old-fallen-castle.json").readText(), "old-fallen-castle.json")
		val gate = map.gates.single()
		assertEquals(Pos(-10.5, 120.0, -438.5), gate.outside)
		assertEquals(3 * 6 * 6L, gate.walls.single().box.volume)
		assertEquals(10, map.allies.size)
		// Los tamaños de Bedrock: 25, 46 y 68.
		assertEquals(listOf(25, 46, 68), map.waves.map { w -> w.groups.sumOf { it.count } })
		// Cerca de un tercio de los soldados cruza en barco, con escaleras para la ladera.
		assertEquals(listOf(6, 12, 18), map.waves.map { w -> w.groups.filter { it.boat }.sumOf { it.count } })
		assertTrue(map.waves.all { w -> w.groups.filter { it.boat }.all { it.ladders == 32 && it.unit == "invader_soldier" } })
		assertEquals(4, map.boatSpawns.size)
		assertTrue(map.boatSpawns.all { it.y == 80.0 }, "en la playa, junto al agua (y 79)")
	}
}

class MapFormatTest {
	/** Un mapa mínimo válido; `extra` se añade dentro del objeto. */
	private fun map(extra: String = "", id: String = "prueba", wall: String = """{ "from": [0, 0, 0], "to": [2, 3, 0], "block": "minecraft:oak_planks" }""") = """
		// Comentario permitido
		{
			"id": "$id",
			"name": "Prueba",
			"area": { "from": [-10, -10, -10], "to": [10, 10, 10] },
			"gates": [{ "id": "g", "outside": [0, 0, -2], "inside": [0, 0, 2], "walls": [$wall] }],
			"playerSpawns": [[0, 5, 0]],
			"invaderSpawns": [[0, 0, -8]],
			"waves": [{ "groups": [{ "unit": "invader_soldier", "count": 3 }], "batchSize": 3, "batchIntervalTicks": 20 }],
			"lives": 1, "countdownSeconds": 0, "intermissionSeconds": 0,
			$extra
		}
	""".trimIndent()

	private fun problems(text: String, source: String = "prueba.json"): List<String> =
		assertThrows<MapException> { MapFormat.parse(text, source) }.problems

	@Test
	fun `un mapa minimo con comentarios y coma final se lee`() {
		val m = MapFormat.parse(map(), "prueba.json")
		assertEquals(Pos(0.0, 0.0, 2.0), m.gates[0].inside)
		assertEquals("minecraft:overworld", m.dimension)
	}

	@Test
	fun `los aliados del principio caben bajo el tope`() {
		val allies = """"allies": [{ "unit": "ally_warrior", "at": [0, 0, 1] }, { "unit": "ally_warrior", "at": [1, 0, 1] }, { "unit": "ally_warrior", "at": [-1, 0, 1] }],"""
		assertTrue(problems(map(allies + """"fieldCap": 2,""")).single().contains("fieldCap"))
		MapFormat.parse(map(allies + """"fieldCap": 3,"""), "prueba.json")
	}

	@Test
	fun `un campo con errata es un error`() {
		assertTrue(problems(map(""""keeep": [0, 0, 0],""")).single().contains("keeep"))
	}

	@Test
	fun `un punto necesita 3 numeros`() {
		assertTrue(problems(map(""""sortiePoint": [0, 0],""")).single().contains("3 números"))
	}

	@Test
	fun `un punto fuera del area`() {
		assertTrue(problems(map(""""keep": [[0, 0, 0], [50, 0, 0]],""")).single().startsWith("keep[1]:"))
	}

	@Test
	fun `una unidad que no existe o del bando contrario`() {
		val p = problems(map(""""allies": [{ "unit": "dragon", "at": [0, 0, 0] }, { "unit": "invader_soldier", "at": [0, 0, 0] }],"""))
		assertEquals(2, p.size)
		assertTrue(p[0].contains("desconocida"))
		assertTrue(p[1].contains("bando ally"))
	}

	@Test
	fun `las escaleras son de quien las pone y caben en un monton`() {
		val group = """{ "unit": "invader_soldier", "count": 3 }"""
		fun with(other: String) = map().replace(group, other)
		assertEquals(0, MapFormat.parse(map(), "prueba.json").waves.single().groups.single().ladders)
		assertEquals(16, MapFormat.parse(with("""{ "unit": "invader_soldier", "count": 3, "ladders": 16 }"""), "prueba.json").waves.single().groups.single().ladders)
		for (bad in listOf("""{ "unit": "invader_archer", "count": 1, "ladders": 4 }""", """{ "unit": "invader_soldier", "count": 1, "ladders": 65 }""", """{ "unit": "invader_soldier", "count": 1, "ladders": -1 }""")) {
			assertTrue(problems(with(bad)).any { "ladders" in it }, bad)
		}
	}

	@Test
	fun `la meta dentro del muro`() {
		assertTrue(problems(map(wall = """{ "from": [-1, 0, 1], "to": [1, 3, 3], "block": "minecraft:oak_planks" }""")).any { it.contains("inside") })
	}

	@Test
	fun `bloques que el muro sustituye`() {
		fun wall(replace: String) = map(wall = """{ "from": [0, 0, 0], "to": [2, 3, 0], "block": "minecraft:oak_planks", "replace": $replace }""")
		val ok = MapFormat.parse(wall("""{ "from": [1, 0, 0], "to": [1, 3, 0], "blocks": ["minecraft:spruce_planks"] }"""), "prueba.json")
		assertEquals(listOf("minecraft:spruce_planks"), ok.gates.single().walls.single().replace!!.blocks)
		assertTrue(problems(wall("""{ "from": [1, 0, 0], "to": [3, 3, 0], "blocks": ["minecraft:spruce_planks"] }""")).any { "dentro del tramo" in it })
		assertTrue(problems(wall("""{ "from": [1, 0, 0], "to": [1, 3, 0], "blocks": [] }""")).any { "replace.blocks" in it })
		assertTrue(problems(wall("""{ "from": [1, 0, 0], "to": [1, 3, 0], "blocks": ["Mal Bloque"] }""")).any { "no válido" in it })
	}

	@Test
	fun `un muro de un solo bloque de alto`() {
		assertTrue(problems(map(wall = """{ "from": [0, 0, 0], "to": [2, 0, 0], "block": "minecraft:oak_planks" }""")).any { it.contains("2 bloques de alto") })
	}

	@Test
	fun `flancos sin zona de picar`() {
		assertTrue(problems(map(""""flankSpawns": [[5, 0, 5]],""")).single().contains("digZones"))
	}

	@Test
	fun `el archivo debe llamarse como el id`() {
		assertTrue(problems(map(), "otro.json").single().contains("prueba.json"))
	}

	@Test
	fun `los puestos tienen sitios por defecto`() {
		assertEquals(3, DefensePost(Pos(0.0, 0.0, 0.0), PostKind.FRONT).slots)
		assertEquals(2, DefensePost(Pos(0.0, 0.0, 0.0), PostKind.HIGH).slots)
		assertEquals(5, DefensePost(Pos(0.0, 0.0, 0.0), PostKind.SIDE, 5).slots)
	}
}
