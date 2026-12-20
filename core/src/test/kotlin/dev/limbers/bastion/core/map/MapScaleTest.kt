package dev.limbers.bastion.core.map

import dev.limbers.bastion.core.wave.WavePlan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class MapScaleTest {
	private val dir = File(System.getProperty("bastion.maps") ?: error("falta la propiedad bastion.maps (la pone core/build.gradle.kts)"))
	private val maps = dir.listFiles { f -> f.extension == "json" }!!.sortedBy { it.name }.map { MapFormat.parse(it.readText(), it.name) }

	@Test
	fun `por 1 es el mismo mapa`() {
		for (map in maps) assertSame(map, MapScale.scaled(map, 1))
	}

	@Test
	fun `multiplica oleadas, tandas, brecha y refuerzos, y deja a los aliados del principio`() {
		for (map in maps) {
			val x3 = MapScale.scaled(map, 3)
			map.waves.zip(x3.waves).forEach { (a, b) ->
				assertEquals(WavePlan.totalUnits(a) * 3, WavePlan.totalUnits(b), map.id)
				assertEquals(a.batchSize * 3, b.batchSize, map.id)
				assertEquals(a.batchIntervalTicks, b.batchIntervalTicks, map.id)
				// Las escaleras y los barcos van por grupo: siguen igual.
				assertEquals(a.groups.map { it.unit to it.ladders to it.boat }, b.groups.map { it.unit to it.ladders to it.boat }, map.id)
			}
			map.gates.zip(x3.gates).forEach { (a, b) -> assertEquals(a.breachTroops.sumOf { it.count } * 3, b.breachTroops.sumOf { it.count }, map.id) }
			val r = map.reinforcements!!
			val r3 = x3.reinforcements!!
			assertEquals(listOf(r.minField * 3, r.reservePerWave * 3, r.batch * 3), listOf(r3.minField, r3.reservePerWave, r3.batch), map.id)
			assertEquals(map.allies, x3.allies, map.id)
			// Sigue siendo un mapa válido.
			assertEquals(emptyList<String>(), MapValidator.validate(x3), map.id)
		}
	}

	@Test
	fun `el presupuesto de la oleada tambien se multiplica`() {
		val map = maps.first()
		val withBudget = map.copy(waves = map.waves.map { it.copy(budget = 10) })
		assertEquals(listOf(30), MapScale.scaled(withBudget, 3).waves.map { it.budget }.distinct())
		assertEquals(map.waves.map { it.budget }, MapScale.scaled(map, 3).waves.map { it.budget })
	}

	@Test
	fun `por 0 no vale`() {
		assertThrows<IllegalArgumentException> { MapScale.scaled(maps.first(), 0) }
	}
}
