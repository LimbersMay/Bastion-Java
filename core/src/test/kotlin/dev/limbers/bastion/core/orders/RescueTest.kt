package dev.limbers.bastion.core.orders

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/** Las pruebas de Bedrock (`../Bastion/tests/rescueLogic.test.ts`) y las de las escoltas (`rescue.ts`). */
class RescueTest {
	private fun at(x: Double, z: Double = 0.0) = Point(x, 0.0, z)
	private fun ally(id: Int, x: Double, tier: Int = 1) = RescueCandidate(id, at(x), tier)

	@Test
	fun `con 3 invasores a 5 bloques o menos el jugador está rodeado, con 2 o más lejos no`() {
		assertTrue(Rescue.isSurrounded(at(0.0), listOf(at(1.0), at(-2.0), at(0.0, 4.0))))
		assertFalse(Rescue.isSurrounded(at(0.0), listOf(at(1.0), at(-2.0))))
		assertFalse(Rescue.isSurrounded(at(0.0), listOf(at(1.0), at(-2.0), at(9.0))))
	}

	@Test
	fun `acuden los 6 aliados más cercanos a 40 bloques o menos`() {
		val allies = (0 until 10).map { ally(it, 5.0 * (it + 1)) }
		assertEquals(listOf(0, 1, 2, 3, 4, 5), Rescue.pickRescuers(at(0.0), allies))
		assertEquals(listOf(0, 1), Rescue.pickRescuers(at(0.0), allies, Rescue.DEFAULTS.copy(reach = 12.0)))
	}

	@Test
	fun `con el cuerno en la mano acude una escolta de 4, estén donde estén`() {
		val allies = (0 until 10).map { ally(it, 100.0 * (it + 1)) }
		assertEquals(4, Rescue.pickRescuers(at(0.0), allies, Rescue.HORN).size)
	}

	@Test
	fun `termina cuando el jugador queda libre o pasa el tiempo`() {
		assertFalse(Rescue.rescueOver(at(0.0), listOf(at(3.0)), 5))
		assertTrue(Rescue.rescueOver(at(0.0), listOf(at(20.0)), 5))
		assertTrue(Rescue.rescueOver(at(0.0), listOf(at(3.0)), 30))
	}

	@Test
	fun `la escolta del cuerno en la mano no caduca mientras el jugador tenga invasores cerca`() {
		assertFalse(Rescue.rescueOver(at(0.0), listOf(at(3.0)), 10_000, Rescue.HORN))
	}

	@Test
	fun `a igual preferencia, el más cercano`() {
		val allies = listOf(ally(1, 5.0, 2), ally(2, 80.0, 0), ally(3, 10.0, 1), ally(4, 30.0, 0))
		assertEquals(listOf(4, 2, 3), Rescue.pickRescuers(at(0.0), allies, Rescue.HORN.copy(count = 3)))
	}

	@Test
	fun `sin cupo no acude nadie`() {
		assertEquals(emptyList<Int>(), Rescue.pickRescuers(at(0.0), listOf(ally(1, 5.0)), Rescue.HORN.copy(count = 0)))
	}

	@Test
	fun `de camino pasa a vigilar al llegar a su lado`() {
		assertEquals(EscortMode.ESCORT, Rescue.escortStep(Rescue.ESCORT_ARRIVED + 1, EscortMode.ESCORT))
		assertEquals(EscortMode.GUARD, Rescue.escortStep(Rescue.ESCORT_ARRIVED, EscortMode.ESCORT))
	}

	@Test
	fun `vigilando no se mueve por poco, y si el jugador se aleja vuelve a seguirle`() {
		assertEquals(EscortMode.GUARD, Rescue.escortStep(Rescue.ESCORT_LEASH, EscortMode.GUARD))
		assertEquals(EscortMode.ESCORT, Rescue.escortStep(Rescue.ESCORT_LEASH + 1, EscortMode.GUARD))
	}

	// --- Las escoltas ---

	private val player = UUID.randomUUID()
	private val alive = { _: Int -> true }
	private val ten = (1..10).map { ally(it, 10.0 * it) }

	/** Los 10 a 40 bloques o menos: al alcance del rescate automático. */
	private val near = (1..10).map { ally(it, 4.0 * it) }

	@Test
	fun `el cuerno llama a 4, y otro toque los completa sin pasarse`() {
		val e = Escorts()
		val first = e.call(player, at(0.0), false, ten, alive)
		assertEquals(Escorts.Call.Called(listOf(1, 2, 3, 4), refill = false), first)
		assertEquals(Escorts.Call.Full, e.call(player, at(0.0), false, ten, alive))
		// Cae uno: el siguiente toque, aún en la pausa, no llama a nadie.
		val dead = setOf(2)
		assertEquals(Escorts.Call.Cooldown(60), e.call(player, at(0.0), false, ten) { it !in dead })
		repeat(60) { e.tick(mapOf(player to at(0.0)), emptyList(), ten) { it !in dead } }
		// El pegamento solo ofrece a los que siguen en pie.
		assertEquals(Escorts.Call.Called(listOf(5), refill = true), e.call(player, at(0.0), false, ten.filter { it.id !in dead }) { it !in dead })
		assertEquals(setOf(1, 3, 4, 5), e.membersOf(player))
	}

	@Test
	fun `agachado se despide a la escolta`() {
		val e = Escorts()
		assertEquals(Escorts.Call.NothingToDismiss, e.call(player, at(0.0), true, ten, alive))
		e.call(player, at(0.0), false, ten, alive)
		assertEquals(Escorts.Call.Dismissed(listOf(1, 2, 3, 4)), e.call(player, at(0.0), true, ten, alive))
		assertFalse(e.isEscort(1))
	}

	@Test
	fun `sin nadie libre no se gasta el cuerno`() {
		val e = Escorts()
		assertEquals(Escorts.Call.Nobody, e.call(player, at(0.0), false, emptyList(), alive))
		assertTrue(e.call(player, at(0.0), false, ten, alive) is Escorts.Call.Called)
	}

	@Test
	fun `dos jugadores no se quitan los escoltas`() {
		val e = Escorts()
		val other = UUID.randomUUID()
		e.call(player, at(0.0), false, ten, alive)
		assertEquals(Escorts.Call.Called(listOf(5, 6, 7, 8), refill = false), e.call(other, at(0.0), false, ten, alive))
	}

	@Test
	fun `rodeado acuden 6, y vuelven cuando queda libre`() {
		val e = Escorts()
		val foes = listOf(at(1.0), at(-1.0), at(0.0, 2.0))
		val t = e.tick(mapOf(player to at(0.0)), foes, near, alive)
		assertEquals(listOf(1, 2, 3, 4, 5, 6), t.rescues[player])
		assertTrue(e.isEscort(6))
		// Siguen rodeándole: se quedan.
		assertTrue(e.tick(mapOf(player to at(0.0)), foes, near, alive).released.isEmpty())
		// Ya no hay nadie a 8 bloques: vuelven.
		val free = e.tick(mapOf(player to at(0.0)), listOf(at(30.0)), near, alive)
		assertEquals(listOf(1, 2, 3, 4, 5, 6), free.released[player])
		assertFalse(e.isEscort(1))
	}

	@Test
	fun `el rescate automático termina a los 30 s, y hasta pasada la pausa no vuelve a sonar`() {
		val e = Escorts()
		val foes = listOf(at(1.0), at(-1.0), at(0.0, 2.0))
		e.tick(mapOf(player to at(0.0)), foes, near, alive)
		var last = Escorts.Tick(emptyMap(), emptyMap())
		var seconds = 0
		while (last.released.isEmpty() && seconds < 100) {
			seconds++
			last = e.tick(mapOf(player to at(0.0)), foes, near, alive)
			if (seconds < 30) assertTrue(last.rescues.isEmpty(), "ha vuelto a sonar en el segundo $seconds")
		}
		assertEquals(30, seconds)
		// La pausa es de 30 revisiones desde que sonó: en la misma revisión, si sigue rodeado, vuelve a sonar (Bedrock).
		assertTrue(last.rescues.containsKey(player))
	}

	@Test
	fun `el rescate automático no se lleva a la escolta del cuerno de la mano`() {
		val e = Escorts()
		e.call(player, at(0.0), false, near, alive)
		val foes = listOf(at(1.0), at(-1.0), at(0.0, 2.0))
		assertEquals(listOf(5, 6, 7, 8, 9, 10), e.tick(mapOf(player to at(0.0)), foes, near, alive).rescues[player])
		val free = e.tick(mapOf(player to at(0.0)), emptyList(), near, alive)
		assertEquals(listOf(5, 6, 7, 8, 9, 10), free.released[player])
		assertEquals(setOf(1, 2, 3, 4), e.membersOf(player))
	}

	@Test
	fun `si el jugador se va, todos vuelven`() {
		val e = Escorts()
		e.call(player, at(0.0), false, ten, alive)
		assertEquals(listOf(1, 2, 3, 4), e.tick(emptyMap(), emptyList(), ten, alive).released[player])
		assertFalse(e.isEscort(1))
	}

	@Test
	fun `un caído deja de contar`() {
		val e = Escorts()
		e.call(player, at(0.0), false, ten, alive)
		e.tick(mapOf(player to at(0.0)), emptyList(), ten) { it != 3 }
		assertEquals(setOf(1, 2, 4), e.membersOf(player))
	}

	@Test
	fun `al acabar la oleada se despiden todos y se olvidan las pausas`() {
		val e = Escorts()
		e.call(player, at(0.0), false, ten, alive)
		assertEquals(mapOf(player to (listOf(1, 2, 3, 4) to true)), e.dismissAll())
		assertTrue(e.call(player, at(0.0), false, ten, alive) is Escorts.Call.Called)
	}
}
