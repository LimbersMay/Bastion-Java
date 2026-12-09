package dev.limbers.bastion.core.game

import dev.limbers.bastion.core.game.WaveStall.Swimmer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WaveStallTest {
	private fun trapped(ticks: Int) = Swimmer(ticks, trapped = true)

	@Test
	fun `el ultimo atrapado se retira a los 45 s y no antes`() {
		val s = WaveStall()
		assertFalse(s.stranded(899, allSpawned = true, left = listOf(trapped(899))))
		assertTrue(s.stranded(900, allSpawned = true, left = listOf(trapped(900))))
	}

	@Test
	fun `con tandas por salir espera`() {
		assertFalse(WaveStall().stranded(2000, allSpawned = false, left = listOf(trapped(2000))))
	}

	@Test
	fun `si otro invasor sigue fuera del agua espera`() {
		assertFalse(WaveStall().stranded(2000, allSpawned = true, left = listOf(trapped(2000), Swimmer(0, trapped = false))))
	}

	@Test
	fun `quien lleva mucho en el agua pero avanza o aun tiene salidas no se retira`() {
		assertFalse(WaveStall().stranded(2000, allSpawned = true, left = listOf(Swimmer(2000, trapped = false))))
	}

	@Test
	fun `un dano o una baja vuelven a empezar la espera`() {
		val s = WaveStall()
		s.progress(500)
		assertFalse(s.stranded(1399, allSpawned = true, left = listOf(trapped(1399))))
		assertTrue(s.stranded(1400, allSpawned = true, left = listOf(trapped(1400))))
	}

	@Test
	fun `sin invasores no hay nada que retirar`() {
		assertFalse(WaveStall().stranded(2000, allSpawned = true, left = emptyList()))
	}

	// --- Atascados en tierra ---

	@Test
	fun `atascados en tierra se retiran a los 60 s si la batalla esta quieta`() {
		val s = WaveStall()
		assertFalse(s.stranded(2000, allSpawned = true, left = listOf(Swimmer(0, trapped = false, stuckTicks = 1199))))
		assertTrue(s.stranded(2000, allSpawned = true, left = listOf(Swimmer(0, trapped = false, stuckTicks = 1200))))
	}

	@Test
	fun `uno atascado y otro que avanza no se retiran`() {
		val left = listOf(Swimmer(0, trapped = false, stuckTicks = 2000), Swimmer(0, trapped = false, stuckTicks = 20))
		assertFalse(WaveStall().stranded(3000, allSpawned = true, left = left))
	}

	@Test
	fun `uno en el agua y otro atascado en tierra si`() {
		val left = listOf(trapped(900), Swimmer(0, trapped = false, stuckTicks = 1200))
		assertTrue(WaveStall().stranded(3000, allSpawned = true, left = left))
	}

	@Test
	fun `acercarse o trabajar vuelve a empezar la cuenta`() {
		val a = WaveStall.Advance()
		assertEquals(0L, a.update(0, distance = 50, work = 0))
		assertEquals(100L, a.update(100, distance = 50, work = 0))
		// Más cerca: vuelve a cero.
		assertEquals(0L, a.update(200, distance = 49, work = 0))
		// Más lejos no cuenta como avanzar.
		assertEquals(100L, a.update(300, distance = 60, work = 0))
		// Picar un bloque, sí.
		assertEquals(0L, a.update(400, distance = 60, work = 1))
		// Fuera del campo (-1) solo cuenta el trabajo.
		assertEquals(300L, a.update(700, distance = -1, work = 1))
	}
}
