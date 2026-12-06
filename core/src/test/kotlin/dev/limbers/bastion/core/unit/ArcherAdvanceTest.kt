package dev.limbers.bastion.core.unit

import dev.limbers.bastion.core.unit.ArcherAdvance.State
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ArcherAdvanceTest {
	/** Cuatro sueltas sin escolta en los ticks 0, 40, 80 y 120. */
	private fun fourShots(a: ArcherAdvance, escorted: Boolean = false) {
		for (i in 0 until 4) a.shot(i, i * 40L, escorted)
	}

	@Test
	fun `sin escolta y sin dano entra al dar tiempo de vuelo a la ultima`() {
		val a = ArcherAdvance()
		fourShots(a)
		assertEquals(State.SUPPORT, a.update(149, escorted = false, canWalkIn = true), "la última aún vuela")
		assertEquals(State.ADVANCE, a.update(150, escorted = false, canWalkIn = true))
	}

	@Test
	fun `tres sueltas no bastan`() {
		val a = ArcherAdvance()
		for (i in 0 until 3) a.shot(i, i * 40L, false)
		assertEquals(State.SUPPORT, a.update(500, escorted = false, canWalkIn = true))
	}

	@Test
	fun `con escolta viva o por salir sigue apoyando y la ventana se descarta`() {
		val a = ArcherAdvance()
		fourShots(a, escorted = true)
		assertEquals(State.SUPPORT, a.update(500, escorted = false, canWalkIn = true), "las sueltas con escolta no cuentan")
		fourShots(a)
		assertEquals(State.SUPPORT, a.update(500, escorted = true, canWalkIn = true))
		assertEquals(State.SUPPORT, a.update(501, escorted = false, canWalkIn = true), "la escolta descartó la ventana")
	}

	@Test
	fun `fuego eficaz sigue fuera durante otra ventana completa`() {
		val a = ArcherAdvance()
		fourShots(a)
		a.hit(3, 4.0)
		assertEquals(State.SUPPORT, a.update(500, escorted = false, canWalkIn = true), "4 puntos justos: eficaz")
		for (i in 4 until 7) a.shot(i, 500L + i, false)
		assertEquals(State.SUPPORT, a.update(600, escorted = false, canWalkIn = true), "el acierto sigue en la ventana")
		a.shot(7, 510, false)
		assertEquals(State.ADVANCE, a.update(600, escorted = false, canWalkIn = true), "cuatro sueltas nuevas sin daño")
	}

	@Test
	fun `poco dano o una baja`() {
		val a = ArcherAdvance()
		fourShots(a)
		a.hit(0, 1.5)
		a.hit(3, 2.0)
		assertEquals(State.ADVANCE, a.update(500, escorted = false, canWalkIn = true), "3,5 < 4")
		val b = ArcherAdvance()
		fourShots(b)
		b.killed(1)
		assertEquals(State.SUPPORT, b.update(500, escorted = false, canWalkIn = true), "una baja es fuego eficaz")
	}

	@Test
	fun `sin camino a pie espera y una vez en marcha no vuelve atras`() {
		val a = ArcherAdvance()
		fourShots(a)
		assertEquals(State.SUPPORT, a.update(500, escorted = false, canWalkIn = false))
		assertEquals(State.ADVANCE, a.update(501, escorted = false, canWalkIn = true))
		a.shot(9, 502, false)
		a.hit(9, 10.0)
		assertEquals(State.ADVANCE, a.update(600, escorted = true, canWalkIn = false), "ni la escolta ni un impacto tardío la paran")
		a.crossed()
		assertEquals(State.INSIDE, a.state)
	}
}
