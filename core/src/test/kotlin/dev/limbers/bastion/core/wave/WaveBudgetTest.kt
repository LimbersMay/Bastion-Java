package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.MapFormat
import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.Wave
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class WaveBudgetTest {
	private val groups = listOf(UnitCount("invader_soldier", 12), UnitCount("invader_soldier", 3, ladders = 16), UnitCount("invader_archer", 5), UnitCount("invader_wizard", 5))

	@Test
	fun `costes de Limbers - soldado 1, arquero y mago 2`() {
		assertEquals(1, WaveBudget.cost("invader_soldier"))
		assertEquals(2, WaveBudget.cost("invader_archer"))
		assertEquals(2, WaveBudget.cost("invader_wizard"))
		assertEquals(12 + 3 + 10 + 10, WaveBudget.points(groups))
	}

	@Test
	fun `con el presupuesto del mapa sale la oleada del mapa`() {
		assertSame(groups, WaveBudget.spend(groups, WaveBudget.points(groups)))
		val maps = File(System.getProperty("bastion.maps")!!).listFiles { f -> f.extension == "json" }!!.map { MapFormat.parse(it.readText(), it.name) }
		for (map in maps) for (wave in map.waves) {
			assertEquals(wave.groups, WaveBudget.spend(wave.groups, WaveBudget.adjusted(wave, 1.0)), "${map.id} ${wave.name}")
		}
	}

	@Test
	fun `el ajuste no pasa del 20 por ciento`() {
		assertEquals(1.0, WaveBudget.factor(players = 1, alliesAlive = 12, garrison = 12), 1e-9)
		assertEquals(1.0, WaveBudget.factor(players = 0, alliesAlive = 12, garrison = 12), 1e-9)
		assertEquals(1.1, WaveBudget.factor(players = 2, alliesAlive = 12, garrison = 12), 1e-9)
		assertEquals(0.95, WaveBudget.factor(players = 1, alliesAlive = 6, garrison = 12), 1e-9)
		assertEquals(0.9, WaveBudget.factor(players = 1, alliesAlive = 0, garrison = 12), 1e-9)
		assertEquals(1.2, WaveBudget.factor(players = 8, alliesAlive = 40, garrison = 12), 1e-9)
		assertEquals(1.0, WaveBudget.factor(players = 1, alliesAlive = 3, garrison = 0), 1e-9)
		for (p in 0..10) for (a in 0..50) {
			val f = WaveBudget.factor(p, a, 12)
			assertTrue(f in 0.8..1.2, "$p jugadores, $a aliados: $f")
		}
	}

	@Test
	fun `gasta el presupuesto entero con la mezcla del mapa`() {
		for (budget in 10..60) {
			val spent = WaveBudget.spend(groups, budget)
			val points = WaveBudget.points(spent)
			// Solo puede sobrar un punto, si lo único que queda por pagar cuesta 2.
			assertTrue(points in budget - 1..budget, "presupuesto $budget: gastados $points ($spent)")
			// Las escaleras siguen en su grupo.
			assertTrue(spent.all { it.unit != "invader_soldier" || it.ladders in listOf(0, 16) })
		}
		// Un 20 % más: 42 puntos. Cada grupo crece en proporción.
		val more = WaveBudget.spend(groups, 42)
		assertEquals(42, WaveBudget.points(more))
		assertEquals(listOf(14, 4, 6, 6), more.map { it.count }, "$more")
		// Un 20 % menos: 28 puntos.
		val less = WaveBudget.spend(groups, 28)
		assertEquals(28, WaveBudget.points(less))
		assertEquals(listOf(10, 2, 4, 4), less.map { it.count }, "$less")
	}

	@Test
	fun `un presupuesto propio en la oleada manda sobre los grupos`() {
		val wave = Wave("Prueba", groups, batchSize = 5, batchIntervalTicks = 40, budget = 70)
		assertEquals(70, WaveBudget.base(wave))
		assertEquals(70, WaveBudget.points(WaveBudget.spend(wave.groups, WaveBudget.adjusted(wave, 1.0))))
	}
}
