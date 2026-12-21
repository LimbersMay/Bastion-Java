package dev.limbers.bastion.core.morale

import dev.limbers.bastion.core.morale.MoraleTracker.Member
import dev.limbers.bastion.core.morale.MoraleTracker.SquadState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Las pruebas de Bedrock (`../Bastion/tests/moraleLogic.test.ts`) y las de la cuenta por grupo (`morale.ts`). */
class MoraleTest {
	private fun at(x: Double, health: Double) = Fighter(x, 0.0, health)

	@Test
	fun `se rompe quien está superado y además ha perdido buena parte de su fuerza`() {
		// 2 soldados heridos (50 de vida en total) de un grupo que llegó a 480, frente a 5 invasores enteros (200).
		assertTrue(MoraleLogic.isBroken(Strength(own = 50.0, peak = 480.0, threat = 200.0)))
	}

	@Test
	fun `no se rompe un grupo entero aunque tenga mucho enemigo delante`() {
		assertFalse(MoraleLogic.isBroken(Strength(own = 480.0, peak = 480.0, threat = 2000.0)))
	}

	@Test
	fun `no se rompe un grupo castigado que aún puede con lo que tiene delante`() {
		assertFalse(MoraleLogic.isBroken(Strength(own = 100.0, peak = 480.0, threat = 120.0)))
	}

	@Test
	fun `sin enemigos cerca no hay de qué huir`() {
		assertFalse(MoraleLogic.isBroken(Strength(own = 10.0, peak = 480.0, threat = 0.0)))
	}

	@Test
	fun `la amenaza son los enemigos cerca de algún miembro, no los lejanos`() {
		val members = listOf(at(0.0, 60.0), at(20.0, 60.0))
		val enemies = listOf(at(5.0, 40.0), at(30.0, 40.0), at(100.0, 40.0))
		assertEquals(80.0, MoraleLogic.threatAround(members, enemies, 12.0))
	}

	@Test
	fun `de la muralla al patio y del patio a la torre, y sin torre, el patio es el final`() {
		assertEquals(Layer.COURTYARD, MoraleLogic.nextLayer(Layer.FIELD, hasCourtyard = true, hasKeep = true))
		assertEquals(Layer.KEEP, MoraleLogic.nextLayer(Layer.COURTYARD, hasCourtyard = true, hasKeep = true))
		assertNull(MoraleLogic.nextLayer(Layer.KEEP, hasCourtyard = true, hasKeep = true))
		assertNull(MoraleLogic.nextLayer(Layer.COURTYARD, hasCourtyard = true, hasKeep = false))
		assertEquals(Layer.KEEP, MoraleLogic.nextLayer(Layer.FIELD, hasCourtyard = false, hasKeep = true))
		assertNull(MoraleLogic.nextLayer(Layer.FIELD, hasCourtyard = false, hasKeep = false))
	}

	// --- La cuenta por grupo ---

	private fun member(id: Int, health: Double, layer: Layer = Layer.FIELD) = Member(id, 0.0, id.toDouble(), health, 120.0, layer)

	/** 5 invasores enteros (80 de vida cada uno) a 5 bloques: 400 de amenaza. */
	private val horde = (0 until 5).map { Fighter(5.0, it.toDouble(), 80.0) }

	@Test
	fun `la mayor vida cuenta a los caídos`() {
		val tracker = MoraleTracker()
		// 4 soldados enteros: mayor vida 480. Delante, 400 de amenaza: no están superados (480 > 200).
		assertTrue(tracker.check(0, listOf(SquadState(0, (1..4).map { member(it, 120.0) })), horde, true, true).isEmpty())
		// Caen 2 y los otros dos quedan a 60 y 50: 110 de 480 (23 %) y menos de la mitad de 400. Se rompen.
		val routs = tracker.check(20, listOf(SquadState(0, listOf(member(1, 60.0), member(2, 50.0)))), horde, true, true)
		assertEquals(listOf(listOf(1, 2)), routs.map { it.members })
		assertEquals(480.0, routs.single().peak)
	}

	@Test
	fun `tras replegarse tiene 30 s para llegar, y después, si sigue igual, a la capa siguiente`() {
		val tracker = MoraleTracker()
		val wounded = SquadState(0, listOf(member(1, 30.0), member(2, 30.0)))
		assertEquals(Layer.COURTYARD, tracker.check(0, listOf(wounded), horde, true, true).single().to)
		// Ya en el patio, con la horda encima: dentro de los 30 s no se rompe.
		val there = SquadState(0, listOf(member(1, 20.0, Layer.COURTYARD), member(2, 20.0, Layer.COURTYARD)))
		assertTrue(tracker.check(599, listOf(there), horde, true, true).isEmpty())
		// Pasados, sí: a la torre.
		assertEquals(Layer.KEEP, tracker.check(600, listOf(there), horde, true, true).single().to)
	}

	@Test
	fun `al romperse empieza de cero y los caídos dejan de contar`() {
		val tracker = MoraleTracker()
		// 4 enteros: mayor vida 480.
		tracker.check(0, listOf(SquadState(0, (1..4).map { member(it, 120.0) })), horde, true, true)
		// Caen 2; los otros, con 75 cada uno (150 de 480): se rompen.
		val survivors = listOf(member(1, 75.0), member(2, 75.0))
		assertEquals(1, tracker.check(20, listOf(SquadState(0, survivors)), horde, true, true).size)
		// Pasados los 30 s, en el patio y con la horda encima: 150 de 240 (62,5 %), no están castigados.
		val there = survivors.map { it.copy(layer = Layer.COURTYARD) }
		assertTrue(tracker.check(620, listOf(SquadState(0, there)), horde, true, true).isEmpty())
	}

	@Test
	fun `un grupo nuevo con el número de otro no hereda su mayor vida`() {
		val tracker = MoraleTracker()
		// 8 invasores enteros: 640 de amenaza.
		val big = (0 until 8).map { Fighter(5.0, it.toDouble(), 80.0) }
		// El grupo 0, 8 soldados enteros (960): no están superados (960 > 320).
		assertTrue(tracker.check(0, listOf(SquadState(0, (1..8).map { member(it, 120.0) })), big, true, true).isEmpty())
		// Caen todos, y dos refuerzos enteros forman un grupo nuevo que coge el número 0. Superados (240 < 320), pero con su
		// mayor vida (240) no están castigados: con la del grupo de antes (960) se habrían replegado con la vida entera.
		val fresh = SquadState(0, listOf(member(10, 120.0), member(11, 120.0)))
		assertTrue(tracker.check(20, listOf(fresh), big, true, true).isEmpty())
	}

	@Test
	fun `olvidar la cuenta (el descanso) deja romperse otra vez enseguida`() {
		val tracker = MoraleTracker()
		val wounded = SquadState(0, listOf(member(1, 30.0), member(2, 30.0)))
		assertEquals(1, tracker.check(0, listOf(wounded), horde, true, true).size)
		tracker.clear()
		assertEquals(1, tracker.check(20, listOf(wounded), horde, true, true).size)
	}

	@Test
	fun `cada miembro va a la capa siguiente a la suya, y desde la última nadie se mueve`() {
		val tracker = MoraleTracker()
		val mixed = SquadState(0, listOf(member(1, 10.0), member(2, 10.0, Layer.COURTYARD), member(3, 10.0, Layer.KEEP)))
		val routs = tracker.check(0, listOf(mixed), horde, true, true)
		assertEquals(mapOf(Layer.COURTYARD to listOf(1), Layer.KEEP to listOf(2)), routs.associate { it.to to it.members })
	}

	@Test
	fun `sin enemigos cerca nadie se repliega, por herido que esté`() {
		val tracker = MoraleTracker()
		val far = (0 until 5).map { Fighter(40.0, it.toDouble(), 80.0) }
		assertTrue(tracker.check(0, listOf(SquadState(0, listOf(member(1, 5.0)))), far, true, true).isEmpty())
	}

	@Test
	fun `con varios lugares cada miembro va adonde le toca y solo cuentan los que le amenazan`() {
		val tracker = MoraleTracker()
		val broken = SquadState(0, listOf(member(1, 30.0).copy(site = 1), member(2, 30.0).copy(site = 1), member(3, 30.0)))
		assertTrue(tracker.check(0, listOf(broken), { emptyList() }) { Station(0, Layer.KEEP) }.isEmpty(), "nadie le amenaza")
		// Los de la aldea, a la base; el de la base no tiene adónde ir y resiste.
		val routs = tracker.check(20, listOf(broken), { horde }) { m -> if (m.site == 1) Station(0, Layer.COURTYARD) else null }
		assertEquals(listOf(listOf(1, 2)), routs.map { it.members })
		assertEquals(0 to Layer.COURTYARD, routs.single().let { it.site to it.to })
	}
}
