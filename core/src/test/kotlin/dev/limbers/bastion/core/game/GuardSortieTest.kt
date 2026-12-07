package dev.limbers.bastion.core.game

import dev.limbers.bastion.core.game.GuardSortie.Guard
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuardSortieTest {
	@Test
	fun `dos sueltas del mismo tirador en 100 ticks hacen salir`() {
		val s = GuardSortie()
		s.shotAt(7, 0)
		assertNull(s.trigger(10), "una sola suelta")
		s.shotAt(7, 100)
		assertEquals(7, s.trigger(100))
		val t = GuardSortie()
		t.shotAt(7, 0)
		t.shotAt(7, 101)
		assertNull(t.trigger(101), "demasiado separadas")
		t.shotAt(8, 50)
		assertNull(t.trigger(101), "de tiradores distintos no se suman")
	}

	@Test
	fun `salen los dos mas cercanos y siempre queda uno`() {
		val s = GuardSortie()
		assertEquals(listOf(2, 3), s.choose(listOf(Guard(1, 9.0), Guard(2, 4.0), Guard(3, 6.0))))
		assertEquals(listOf(2), s.choose(listOf(Guard(1, 9.0), Guard(2, 4.0))))
		assertTrue(s.choose(listOf(Guard(1, 9.0))).isEmpty(), "con uno solo nadie sale")
	}

	@Test
	fun `una salida a la vez, tiempo maximo y pausa tras volver`() {
		val s = GuardSortie()
		s.shotAt(7, 0)
		s.shotAt(7, 10)
		s.start(7, listOf(1, 2), 10)
		s.shotAt(8, 20)
		s.shotAt(8, 30)
		assertNull(s.trigger(30), "ya hay una salida")
		assertEquals(false, s.expired(309))
		assertEquals(true, s.expired(310))
		s.end(170)
		assertEquals(setOf(1, 2), s.returning)
		assertNull(s.trigger(180), "aún no han vuelto")
		s.back(1, 200)
		s.back(2, 210)
		assertNull(s.trigger(300), "pausa de 100 ticks y sueltas viejas olvidadas")
		s.shotAt(8, 320)
		s.shotAt(8, 330)
		assertEquals(8, s.trigger(330))
	}

	@Test
	fun `si todos dejan la salida termina`() {
		val s = GuardSortie()
		s.start(7, listOf(1, 2), 0)
		s.drop(1, 5)
		assertEquals(setOf(2), s.active!!.guards)
		s.back(2, 6)
		assertNull(s.active, "el último cayó")
		assertEquals(setOf(1), s.returning)
	}

	@Test
	fun `el que no consigue volver deja de bloquear y los tiradores caidos se olvidan`() {
		val s = GuardSortie()
		s.start(7, listOf(1), 0)
		s.end(10)
		assertTrue(s.stuck(410).isEmpty())
		assertEquals(listOf(1), s.stuck(411))
		s.back(1, 411)
		s.shotAt(8, 600)
		s.shotAt(8, 610)
		assertNull(s.trigger(610) { it != 8 }, "el tirador 8 ya no está")
		s.shotAt(9, 620)
		s.shotAt(9, 630)
		assertEquals(9, s.trigger(630))
	}
}
