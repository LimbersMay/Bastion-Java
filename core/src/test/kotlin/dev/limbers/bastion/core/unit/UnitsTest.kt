package dev.limbers.bastion.core.unit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class UnitsTest {
	@Test
	fun `las 7 unidades de Bedrock con ids distintos`() {
		assertEquals(7, Units.ALL.size)
		assertEquals(Units.ALL.size, Units.ALL.map { it.id }.toSet().size)
		assertEquals(4, Units.ALL.count { it.side == Side.ALLY })
	}

	@Test
	fun `se buscan por id`() {
		assertSame(Units.INVADER_SOLDIER, Units.byId("invader_soldier"))
		assertNull(Units.byId("dragon"))
	}

	@Test
	fun `las cifras de la ficha de Bedrock, con la vida por 2`() {
		assertEquals(2.0, Units.HEALTH_SCALE)
		val s = Units.ALLY_SOLDIER
		assertEquals(listOf(120.0, 10.0, 0.29), listOf(s.health, s.damage, s.speed))
		val i = Units.INVADER_SOLDIER
		assertEquals(listOf(80.0, 9.0, 0.28), listOf(i.health, i.damage, i.speed))
		assertEquals(48.0, Units.INVADER_ARCHER.health)
		assertEquals(1.0, Units.ALLY_WARRIOR.knockbackResistance)
		assertEquals(24.0, Units.ALLY_ARCHER.ranged!!.radius)
		assertEquals(4.0, Units.INVADER_ARCHER.ranged!!.damage)
	}

	@Test
	fun `el piromano de Bedrock dispara desde lejos y pega poco cuerpo a cuerpo`() {
		val p = Units.ALLY_PYROMANCER
		assertEquals(listOf(60.0, 2.0, 0.24), listOf(p.health, p.damage, p.speed))
		val r = p.ranged!!
		assertEquals(listOf(3.0, 4.0, 6.0), listOf(r.minInterval, r.maxInterval, r.damage))
		assertEquals(32.0, r.radius(breached = false))
		assertEquals(40.0, r.radius(breached = true))
		// Sin alcance aparte, el mismo antes y después de la brecha.
		assertEquals(24.0, Units.ALLY_ARCHER.ranged!!.radius(breached = true))
	}

	@Test
	fun `el mago de Bedrock dispara mas despacio a las unidades que al muro`() {
		val m = Units.INVADER_WIZARD
		assertEquals(listOf(48.0, 2.0, 0.24), listOf(m.health, m.damage, m.speed))
		val r = m.ranged!!
		assertEquals(listOf(16.0, 6.0), listOf(r.radius(breached = false), r.damage))
		assertEquals(16.0, r.radius(breached = true))
		assertEquals(listOf(2.0, 3.0), listOf(r.minInterval(breached = false), r.maxInterval(breached = false)))
		assertEquals(listOf(3.0, 5.0), listOf(r.minInterval(breached = true), r.maxInterval(breached = true)))
		// Sin intervalo aparte, el mismo antes y después de la brecha.
		assertEquals(3.0, Units.ALLY_PYROMANCER.ranged!!.minInterval(breached = true))
	}

	@Test
	fun `una ficha mal hecha no se acepta`() {
		assertThrows<IllegalArgumentException> { UnitDef("Soldado", Side.ALLY, Role.MELEE, 10.0, 1.0, 0.2, "minecraft:stick", 1) }
		assertThrows<IllegalArgumentException> { UnitDef("a", Side.ALLY, Role.MELEE, 10.0, 1.0, 0.2, "minecraft:stick", 0) }
		assertThrows<IllegalArgumentException> { UnitDef("a", Side.ALLY, Role.ARCHER, 10.0, 1.0, 0.2, "minecraft:bow", 1) }
		assertThrows<IllegalArgumentException> { UnitDef("a", Side.ALLY, Role.MELEE, 10.0, 1.0, 0.2, "minecraft:stick", 1, ranged = Ranged(1.0, 2.0, 10.0, 1.0)) }
		assertThrows<IllegalArgumentException> { UnitDef("a", Side.INVADER, Role.CASTER, 10.0, 1.0, 0.2, "minecraft:stick", 1) }
		assertThrows<IllegalArgumentException> { Ranged(1.0, 2.0, 32.0, 6.0, breachRadius = 20.0) }
		assertThrows<IllegalArgumentException> { Ranged(1.0, 2.0, 32.0, 6.0, breachMinInterval = 3.0, breachMaxInterval = 2.0) }
	}
}

class VariationTest {
	@Test
	fun `el margen es el 10 por ciento redondeado`() {
		assertEquals(6, Variation.spread(60.0))
		assertEquals(4, Variation.spread(40.0))
		assertEquals(1, Variation.spread(9.0))
		assertEquals(1, Variation.spread(13.0))
	}

	@Test
	fun `las cifras pequenas no varian`() {
		assertEquals(0, Variation.spread(3.0))
		assertEquals(2.0, Variation.roll(2.0, 0.0))
		assertEquals(3.0, Variation.roll(3.0, 1.0))
	}

	@Test
	fun `va de menos a mas margen y la media es la ficha`() {
		assertEquals(54.0, Variation.roll(60.0, 0.0))
		assertEquals(60.0, Variation.roll(60.0, 0.5))
		assertEquals(66.0, Variation.roll(60.0, 1.0))
		assertEquals(8.0, Variation.roll(9.0, 0.0))
		assertEquals(10.0, Variation.roll(9.0, 1.0))
	}

	@Test
	fun `fuera de 0 a 1 es un error`() {
		assertThrows<IllegalArgumentException> { Variation.roll(10.0, 1.5) }
	}
}
