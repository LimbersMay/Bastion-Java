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
}
