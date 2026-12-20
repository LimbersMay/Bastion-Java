package dev.limbers.bastion.core.map

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Las pruebas de Bedrock (`../Bastion/tests/intruderLogic.test.ts`), con los mapas reales del mod. */
class BaseZoneTest {
	private val dir = File(System.getProperty("bastion.maps") ?: error("falta la propiedad bastion.maps (la pone core/build.gradle.kts)"))
	private val maps = dir.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }.map { MapFormat.parse(it.readText(), it.name) }

	@Test
	fun `el castillo entero (aliados, puestos, patio, torre, puertas) queda dentro`() {
		for (map in maps) {
			val zone = BaseZone.of(map)!!
			for (p in BaseZone.points(map)) assertTrue(zone.inside(p.x, p.y, p.z), "${map.id}: $p fuera")
		}
	}

	@Test
	fun `los puntos de aparición de los invasores quedan fuera`() {
		for (map in maps) {
			val zone = BaseZone.of(map)!!
			for (p in map.invaderSpawns + map.flankSpawns) assertFalse(zone.inside(p.x, p.y, p.z), "${map.id}: $p dentro")
		}
	}

	@Test
	fun `deja holgura alrededor del castillo, pero no cuenta lo que está muy por debajo`() {
		val zone = BaseZone.of(maps.first())!!
		assertTrue(zone.inside(zone.centerX + zone.radius - BaseZone.MARGIN / 2, zone.centerY, zone.centerZ))
		assertFalse(zone.inside(zone.centerX, zone.minY - 1, zone.centerZ))
		assertFalse(zone.inside(zone.centerX + zone.radius + 1, zone.centerY, zone.centerZ))
	}

	@Test
	fun `un mapa sin lugares tiene uno solo, con los datos de siempre, y cada lugar nuevo trae su zona`() {
		val single = maps.filter { it.places.isEmpty() }
		for (map in single) {
			val base = map.sites.single()
			assertTrue(base.allies == map.allies && base.rallyPoints == map.rallyPoints && base.keep == map.keep && base.defensePosts == map.defensePosts)
			assertTrue(BaseZone.ofSites(map) == listOf(BaseZone.of(map)))
		}
		val map = single.first()
		val away = map.invaderSpawns.first()
		val two = map.copy(places = listOf(Place("aldea", "la aldea", rallyPoints = listOf(away))))
		val zones = BaseZone.ofSites(two)
		assertTrue(zones[0] == BaseZone.of(map), "la zona de la base no cambia")
		assertTrue(zones[1]!!.inside(away.x, away.y, away.z))
		assertTrue(two.places.single().toName == "a la aldea" && map.sites.single().toName == "al castillo" && map.sites.single().ofName == "del castillo")
		assertTrue(MapValidator.validate(two).isEmpty(), "${MapValidator.validate(two)}")
		val bad = map.copy(places = listOf(Place("aldea", "la aldea"), Place("aldea", "", rallyPoints = listOf(Pos(9e6, 0.0, 0.0)))))
		val errors = MapValidator.validate(bad)
		for (e in listOf("places[0].rallyPoints", "places[1].id", "places[1].name", "places[1].rallyPoints[0]")) assertTrue(errors.any { it.startsWith(e) }, "falta $e en $errors")
	}
}
