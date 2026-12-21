package dev.limbers.bastion.core.place

import dev.limbers.bastion.core.map.BaseZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Las decisiones entre lugares (docs/planes/lugares.md). */
class PlacesTest {
	private val calm = SiteState(own = 360.0, threat = 0.0, alive = 3, garrison = 3)
	private val empty = SiteState(own = 0.0, threat = 0.0, alive = 0, garrison = 3)
	private val overrun = SiteState(own = 100.0, threat = 800.0, alive = 3, garrison = 3)

	private fun steps(vararg d: Int): (Int) -> Int = { d[it] }

	@Test
	fun `un lugar resiste por fuerza, no por número`() {
		assertTrue(Places.holds(calm))
		// La mitad justa de la amenaza, la cifra de la moral, aún aguanta.
		assertTrue(Places.holds(SiteState(own = 100.0, threat = 200.0)))
		assertFalse(Places.holds(SiteState(own = 99.0, threat = 200.0)))
		assertFalse(Places.holds(empty))
		assertFalse(Places.holds(calm.copy(fallen = true)))
	}

	@Test
	fun `se retiran al lugar más cercano andando que resista`() {
		assertEquals(2, Places.refuge(1, listOf(calm, overrun, calm), steps(80, 0, 40)))
		// El más cercano no resiste, ha caído o no se llega: al otro.
		assertEquals(0, Places.refuge(1, listOf(calm, overrun, overrun), steps(80, 0, 40)))
		assertEquals(0, Places.refuge(1, listOf(calm, overrun, calm.copy(fallen = true)), steps(80, 0, 40)))
		assertEquals(0, Places.refuge(1, listOf(calm, overrun, calm), steps(80, 0, -1)))
	}

	@Test
	fun `sin ninguno que resista, a la base, y sin camino, a ningún sitio`() {
		assertEquals(0, Places.refuge(1, listOf(empty, overrun, empty), steps(80, 0, 40)))
		assertNull(Places.refuge(1, listOf(calm, overrun, empty), steps(-1, 0, 40)))
	}

	@Test
	fun `de la base no se va nadie`() {
		assertNull(Places.refuge(Places.BASE, listOf(overrun, calm), steps(0, 10)))
	}

	@Test
	fun `el refuerzo va al atacado con menos fuerza y, sin ataque, al que más ha perdido`() {
		val hard = SiteState(own = 240.0, threat = 160.0, alive = 2, garrison = 3)
		assertEquals(2, Places.neediest(listOf(calm, hard, overrun)) { true })
		// Un lugar vacío pero tranquilo espera detrás de uno atacado.
		assertEquals(1, Places.neediest(listOf(empty, hard, calm)) { true })
		assertEquals(1, Places.neediest(listOf(calm, calm.copy(alive = 1), calm.copy(alive = 2))) { true })
		// En empate, la base.
		assertEquals(0, Places.neediest(listOf(calm, calm)) { true })
	}

	@Test
	fun `el refuerzo no va a un lugar caído ni a uno al que no se llega`() {
		assertEquals(0, Places.neediest(listOf(calm, overrun.copy(fallen = true))) { true })
		assertEquals(0, Places.neediest(listOf(calm, overrun)) { it == 0 })
		assertEquals(0, Places.neediest(listOf(empty.copy(fallen = true))) { true })
	}

	@Test
	fun `un punto está en el lugar que le pilla más al centro, o en ninguno`() {
		val zones = listOf(BaseZone(0.0, 64.0, 0.0, 20.0, 56.0, 76.0), null, BaseZone(30.0, 64.0, 0.0, 15.0, 56.0, 76.0))
		assertEquals(0, Places.siteAt(zones, 2.0, 64.0, 0.0))
		assertEquals(2, Places.siteAt(zones, 18.0, 64.0, 0.0))
		assertNull(Places.siteAt(zones, 100.0, 64.0, 0.0))
		assertNull(Places.siteAt(zones, 0.0, 120.0, 0.0))
	}
}
