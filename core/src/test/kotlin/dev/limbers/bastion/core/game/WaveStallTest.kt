package dev.limbers.bastion.core.game

import dev.limbers.bastion.core.game.WaveStall.Swimmer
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
}
