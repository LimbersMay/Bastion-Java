package dev.limbers.bastion.core.unit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AreaDamageTest {
	@Test
	fun `a power 1 explosion does 15 at the centre and fades to nothing past 2 blocks`() {
		assertEquals(15.0, AreaDamage.explosion(1.0, 0.0, 1.0), 1e-9)
		assertEquals(6.25, AreaDamage.explosion(1.0, 1.0, 1.0), 1e-9)
		assertEquals(3.1875, AreaDamage.explosion(1.0, 1.5, 1.0), 1e-9)
		assertEquals(1.0, AreaDamage.explosion(1.0, 2.0, 1.0), 1e-9)
		assertEquals(0.0, AreaDamage.explosion(1.0, 2.01, 1.0), 1e-9)
	}

	@Test
	fun `a hidden body only takes the minimum`() {
		assertEquals(1.0, AreaDamage.explosion(1.0, 0.5, 0.0), 1e-9)
		assertEquals(AreaDamage.explosion(1.0, 1.0, 1.0), AreaDamage.explosion(1.0, 0.0, 0.5), 1e-9)
	}

	@Test
	fun `the damage is split evenly among the victims`() {
		assertEquals(15f, AreaDamage.share(15f, 1))
		assertEquals(15f, AreaDamage.share(15f, 0))
		assertEquals(5f, AreaDamage.share(15f, 3))
		assertEquals(3.75f, AreaDamage.share(15f, 4))
	}
}
