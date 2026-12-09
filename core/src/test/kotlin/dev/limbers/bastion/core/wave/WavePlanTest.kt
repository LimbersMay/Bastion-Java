package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.Wave
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class WavePlanTest {
	private val wave = Wave(groups = listOf(UnitCount("invader_soldier", 7)), batchSize = 3, batchIntervalTicks = 40)

	@Test
	fun `genera una orden por unidad`() {
		assertEquals(7, WavePlan.plan(wave, 2).size)
		assertEquals(7, WavePlan.totalUnits(wave))
	}

	@Test
	fun `reparte los puntos de aparición en rotación`() {
		val points = WavePlan.plan(wave, 3).map { it.pointIndex }
		assertEquals(listOf(0, 1, 2, 0, 1, 2, 0), points)
	}

	@Test
	fun `agrupa en tandas separadas por el intervalo`() {
		val delays = WavePlan.plan(wave, 1).map { it.delayTicks }
		assertEquals(listOf(0, 0, 0, 40, 40, 40, 80), delays)
	}

	@Test
	fun `respeta el orden de los grupos`() {
		val mixed = Wave(
			groups = listOf(UnitCount("ally_soldier", 1), UnitCount("invader_soldier", 2)),
			batchSize = 5,
			batchIntervalTicks = 0,
		)
		assertEquals(listOf("ally_soldier", "invader_soldier", "invader_soldier"), WavePlan.plan(mixed, 1).map { it.unit })
	}

	@Test
	fun `cada unidad sale con las escaleras de su grupo`() {
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 2), UnitCount("invader_soldier", 1, ladders = 16), UnitCount("invader_archer", 1)), batchSize = 2, batchIntervalTicks = 20)
		assertEquals(listOf(0, 0, 16, 0), WavePlan.plan(wave, 2).map { it.ladders })
	}

	@Test
	fun `rechaza parámetros inválidos`() {
		val noPoints = assertThrows<IllegalArgumentException> { WavePlan.plan(wave, 0) }
		assertEquals("planWave: se necesita al menos un punto de aparición.", noPoints.message)
		val badBatch = assertThrows<IllegalArgumentException> { WavePlan.plan(wave.copy(batchSize = 0), 1) }
		assertEquals("planWave: batchSize debe ser un entero mayor que 0.", badBatch.message)
		val badInterval = assertThrows<IllegalArgumentException> { WavePlan.plan(wave.copy(batchIntervalTicks = -1), 1) }
		assertEquals("planWave: batchIntervalTicks no puede ser negativo.", badInterval.message)
		val badGroup = Wave(groups = listOf(UnitCount("invader_soldier", -2)), batchSize = 1, batchIntervalTicks = 0)
		val badCount = assertThrows<IllegalArgumentException> { WavePlan.plan(badGroup, 1) }
		assertEquals("planWave: cantidad inválida para invader_soldier.", badCount.message)
	}

	@Test
	fun `repone hasta el mínimo tanda a tanda`() {
		assertEquals(3, WavePlan.reinforcementsDue(2, 6, 20, 3))
		assertEquals(1, WavePlan.reinforcementsDue(5, 6, 20, 3))
	}

	@Test
	fun `los refuerzos se limitan a lo que queda en la reserva`() {
		assertEquals(2, WavePlan.reinforcementsDue(0, 6, 2, 3))
		assertEquals(0, WavePlan.reinforcementsDue(0, 6, 0, 3))
	}

	@Test
	fun `el campo cubierto no recibe refuerzos`() {
		assertEquals(0, WavePlan.reinforcementsDue(6, 6, 20, 3))
		assertEquals(0, WavePlan.reinforcementsDue(9, 6, 20, 3))
	}
}
