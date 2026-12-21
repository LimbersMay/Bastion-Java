package dev.limbers.bastion.core.squad

import dev.limbers.bastion.core.unit.Side
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** Las pruebas de `regroup` de Bedrock (`../Bastion/tests/squadLogic.test.ts`, «grupos»). */
class SquadsTest {
	private fun unit(id: Int, side: Side, x: Double, z: Double = 0.0, groupable: Boolean = true) = SquadUnit(id, side, x, 0.0, z, groupable)

	/** `n` unidades en fila, a 1 bloque, desde `x`, con números desde `first`. */
	private fun line(first: Int, side: Side, n: Int, x: Double, z: Double = 0.0) = (0 until n).map { unit(first + it, side, x, z + it) }

	@Test
	fun `las unidades cercanas forman grupos de 8 como mucho, cada bando por su lado`() {
		val squads = Squads.regroup(emptyList(), line(0, Side.ALLY, 10, 0.0) + line(100, Side.INVADER, 5, 3.0))
		assertEquals(listOf(Side.ALLY to 8, Side.ALLY to 2, Side.INVADER to 5), squads.map { it.side to it.members.size })
	}

	@Test
	fun `los jugadores y los que disparan no entran en grupos`() {
		val squads = Squads.regroup(emptyList(), listOf(unit(1, Side.ALLY, 0.0, groupable = false), unit(2, Side.ALLY, 1.0)))
		assertEquals(listOf(2), squads.flatMap { it.members })
	}

	@Test
	fun `un grupo conserva su número y pierde a los muertos y a quien se aleja`() {
		val before = listOf(Squad(3, Side.ALLY, mutableListOf(1, 2, 3, 99)))
		val squads = Squads.regroup(before, listOf(unit(1, Side.ALLY, 0.0), unit(2, Side.ALLY, 1.0), unit(3, Side.ALLY, 80.0)))
		assertEquals(listOf(1, 2), squads.single { it.slot == 3 }.members)
		// Quien se alejó forma su propio grupo, con otro número.
		assertNotEquals(3, squads.single { 3 in it.members }.slot)
	}

	@Test
	fun `dos grupos pequeños cercanos se juntan y dos lejanos no`() {
		val before = listOf(
			Squad(0, Side.ALLY, mutableListOf(1, 2)),
			Squad(1, Side.ALLY, mutableListOf(3)),
			Squad(2, Side.ALLY, mutableListOf(4)),
		)
		val squads = Squads.regroup(before, listOf(unit(1, Side.ALLY, 0.0), unit(2, Side.ALLY, 1.0), unit(3, Side.ALLY, 4.0), unit(4, Side.ALLY, 60.0)))
		assertEquals(listOf(1, 3), squads.map { it.members.size }.sorted())
	}

	@Test
	fun `sin números libres, las sueltas siguen sueltas`() {
		val squads = Squads.regroup(emptyList(), line(0, Side.ALLY, 30, 0.0), SquadOptions(slots = 2))
		assertEquals(2, squads.size)
		assertEquals(16, squads.sumOf { it.members.size })
	}
}
