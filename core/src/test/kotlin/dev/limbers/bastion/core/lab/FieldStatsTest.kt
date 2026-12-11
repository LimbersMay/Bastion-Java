package dev.limbers.bastion.core.lab

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FieldStatsTest {
	private fun ally(id: Int, x: Double, z: Double) = FieldUnit(id, true, x, 0.0, z)
	private fun invader(id: Int, x: Double, z: Double) = FieldUnit(id, false, x, 0.0, z)

	@Test
	fun `sin golpes nadie pelea ni hay vecinos que contar`() {
		val stats = FieldStats()
		stats.sample(listOf(ally(1, 0.0, 0.0), invader(2, 1.0, 0.0)), 100)
		assertEquals(0.0, stats.neighbors)
		assertEquals(0.0, stats.underAttack)
		// El enemigo está al alcance aunque no haya golpes.
		assertEquals(1.0, stats.crowd)
	}

	@Test
	fun `una bola cuenta muchos vecinos y rodeados`() {
		val stats = FieldStats()
		// Un aliado en el centro con 6 invasores a 1 bloque, que le han pegado todos.
		val units = listOf(ally(0, 0.0, 0.0)) + (1..6).map { invader(it, kotlin.math.cos(it.toDouble()), kotlin.math.sin(it.toDouble())) }
		for (i in 1..6) stats.hit(0, i, 90)
		stats.sample(units, 100)
		assertEquals(6.0, stats.neighbors)
		assertEquals(6.0, stats.hitters)
		// El aliado tiene 6 enemigos al alcance (rodeado); cada invasor, 1.
		assertEquals(1.0 / 7, stats.crowded, 1e-9)
	}

	@Test
	fun `un golpe deja de contar pasada la ventana`() {
		val stats = FieldStats()
		stats.hit(1, 2, 0)
		stats.sample(listOf(ally(1, 0.0, 0.0), invader(2, 1.0, 0.0)), FieldStats.HIT_WINDOW + 1)
		assertEquals(0.0, stats.underAttack)
		assertEquals(1, stats.hitCount)
	}
}
