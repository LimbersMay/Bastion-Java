package dev.limbers.bastion.core.unit

import kotlin.math.ceil
import kotlin.math.nextDown
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ArcherTimingTest {
	@Test
	fun `the ally archer releases every 30 to 40 ticks`() {
		val ranged = Units.ALLY_ARCHER.ranged!!
		assertEquals(30, ArcherTiming.intervalTicks(ranged, 0.0))
		assertEquals(35, ArcherTiming.intervalTicks(ranged, 0.45))
		assertEquals(40, ArcherTiming.intervalTicks(ranged, 1.0.nextDown()))
	}

	@Test
	fun `the invader archer releases every 40 to 60 ticks`() {
		val ranged = Units.INVADER_ARCHER.ranged!!
		assertEquals(40, ArcherTiming.intervalTicks(ranged, 0.0))
		assertEquals(60, ArcherTiming.intervalTicks(ranged, 1.0.nextDown()))
	}

	@Test
	fun `the pyromancer releases every 60 to 80 ticks after a 20 tick charge`() {
		// La carga del Ghast (20 ticks) es la misma que la tensión del arco: el pirómano usa esta cadencia.
		val ranged = Units.ALLY_PYROMANCER.ranged!!
		assertEquals(60, ArcherTiming.intervalTicks(ranged, 0.0))
		assertEquals(80, ArcherTiming.intervalTicks(ranged, 1.0.nextDown()))
		assertEquals(40, ArcherTiming.drawDelay(60))
		assertEquals(60, ArcherTiming.drawDelay(80))
	}

	@Test
	fun `the mage releases every 40 to 60 ticks at the wall and every 60 to 100 at units`() {
		val ranged = Units.INVADER_WIZARD.ranged!!
		assertEquals(40, ArcherTiming.intervalTicks(ranged, 0.0))
		assertEquals(60, ArcherTiming.intervalTicks(ranged, 1.0.nextDown()))
		assertEquals(60, ArcherTiming.intervalTicks(ranged, 0.0, breached = true))
		assertEquals(100, ArcherTiming.intervalTicks(ranged, 1.0.nextDown(), breached = true))
		// Sin intervalo aparte, la brecha no cambia la cadencia.
		assertEquals(60, ArcherTiming.intervalTicks(Units.ALLY_PYROMANCER.ranged!!, 0.0, breached = true))
	}

	@Test
	fun `the interval allows time for a full draw`() {
		val ranged = Ranged(0.5, 0.75, 24.0, 5.0)
		assertEquals(20, ArcherTiming.DRAW_TICKS)
		assertEquals(ArcherTiming.DRAW_TICKS, ArcherTiming.intervalTicks(ranged, 0.0))
		assertEquals(ArcherTiming.DRAW_TICKS, ArcherTiming.intervalTicks(ranged, 1.0.nextDown()))
	}

	@Test
	fun `the roll includes zero and excludes one`() {
		val ranged = Units.ALLY_ARCHER.ranged!!
		assertThrows<IllegalArgumentException> { ArcherTiming.intervalTicks(ranged, -0.01) }
		assertThrows<IllegalArgumentException> { ArcherTiming.intervalTicks(ranged, 1.0) }
	}

	@Test
	fun `the delay and draw add up to the release interval`() {
		assertEquals(0, ArcherTiming.drawDelay(20))
		assertEquals(10, ArcherTiming.drawDelay(30))
		assertEquals(40, ArcherTiming.drawDelay(60))
	}

	@Test
	fun `the ally arrow deals five damage at launch speed`() {
		val baseDamage = ArcherTiming.arrowBaseDamage(5.0)
		assertEquals(4.5 / 1.6, baseDamage)
		assertEquals(5.0, ceil(baseDamage * 1.6))
		// Con la tirada de ±10 % (4,5 a 5,5) el impacto queda en 4 o 5, nunca en 6.
		assertEquals(4.0, ceil(ArcherTiming.arrowBaseDamage(4.5) * 1.6))
		assertEquals(5.0, ceil(ArcherTiming.arrowBaseDamage(5.5) * 1.6))
		assertEquals(1.8, ArcherTiming.arrowBaseDamage(5.0, speed = 2.5))
	}
}
