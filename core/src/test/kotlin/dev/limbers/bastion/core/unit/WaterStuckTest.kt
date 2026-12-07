package dev.limbers.bastion.core.unit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WaterStuckTest {
	@Test
	fun `empujando la orilla sin moverse se atasca a los 3 s`() {
		val w = WaterStuck()
		// El primer tick fija el punto de partida; luego 60 sin moverse.
		for (t in 0 until 60) assertFalse(w.update(5.5, 2.5, inWater = true), "tick $t")
		assertTrue(w.update(5.5, 2.5, inWater = true))
		assertEquals(61, w.waterTicks)
	}

	@Test
	fun `nadando en linea no se atasca`() {
		val w = WaterStuck()
		for (t in 0 until 200) assertFalse(w.update(5.5, 2.5 + t * 0.1, inWater = true))
	}

	@Test
	fun `el vaiven de menos de un bloque no cuenta como avance`() {
		val w = WaterStuck()
		var stuck = false
		for (t in 0..60) stuck = w.update(5.5 + if (t % 2 == 0) 0.4 else -0.4, 2.5, inWater = true)
		assertTrue(stuck)
	}

	@Test
	fun `al salir del agua se olvida`() {
		val w = WaterStuck()
		repeat(80) { w.update(5.5, 2.5, inWater = true) }
		assertFalse(w.update(7.5, 2.5, inWater = false))
		assertEquals(0, w.waterTicks)
		assertFalse(w.update(5.5, 2.5, inWater = true))
	}

	@Test
	fun `tras un intento vuelve a contar desde cero`() {
		val w = WaterStuck()
		repeat(61) { w.update(5.5, 2.5, inWater = true) }
		w.restart(5.5, 2.5)
		assertFalse(w.update(5.5, 2.5, inWater = true))
		assertEquals(62, w.waterTicks, "los ticks en el agua siguen sumando")
	}
}
