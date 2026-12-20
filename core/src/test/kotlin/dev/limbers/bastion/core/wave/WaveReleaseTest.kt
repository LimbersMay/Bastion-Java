package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.Pacing
import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.Wave
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WaveReleaseTest {
	private val stonehill1 = listOf(UnitCount("invader_soldier", 12), UnitCount("invader_soldier", 3, ladders = 16), UnitCount("invader_archer", 5), UnitCount("invader_wizard", 5))

	/** Hace correr la oleada tick a tick; `alive(t, salidos)` dice cuántos siguen en pie. Devuelve (tick, unidades). */
	private fun run(release: WaveRelease, cap: Int = 1000, ticks: Int = 5000, alive: (Long, Int) -> Int = { _, out -> out }): List<Pair<Long, List<SpawnOrder>>> {
		val out = ArrayList<Pair<Long, List<SpawnOrder>>>()
		var spawned = 0
		for (t in 0L until ticks) {
			val due = release.due(t, alive(t, spawned), cap)
			if (due.isNotEmpty()) {
				out.add(t to due)
				spawned += due.size
			}
			if (release.stage == WaveStage.DONE) break
		}
		return out
	}

	@Test
	fun `seguidas, como WavePlan - mismas unidades, puntos y ticks`() {
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 4), UnitCount("invader_archer", 2), UnitCount("invader_wizard", 1)), batchSize = 2, batchIntervalTicks = 20)
		val release = WaveRelease(wave.groups, Pacing.STEADY, wave.batchSize, wave.batchIntervalTicks, pointCount = 2, breatherTicks = 500)
		val got = run(release).flatMap { (t, us) -> us.map { it.copy(delayTicks = t.toInt()) } }
		assertEquals(WavePlan.plan(wave, 2), got)
		assertEquals(WaveStage.DONE, release.stage)
	}

	@Test
	fun `por etapas - reparte cada grupo 15, 50 y 35 por ciento, sin perder a nadie`() {
		val stages = WaveRelease.split(stonehill1)
		assertEquals(listOf(4, 12, 9), stages.map { s -> s.sumOf { it.count } })
		// Cada grupo, entero entre las tres.
		for (g in stonehill1) {
			val total = stages.flatten().filter { it.unit == g.unit && it.ladders == g.ladders }.sumOf { it.count }
			assertEquals(g.count, total, "$g")
		}
		// Un grupo de uno va al choque.
		assertEquals(listOf(0, 1, 0), WaveRelease.split(listOf(UnitCount("invader_wizard", 1))).map { s -> s.sumOf { it.count } })
	}

	@Test
	fun `por etapas - magos y arqueros repartidos a lo largo de la etapa, no al final`() {
		val clash = WaveRelease.interleave(WaveRelease.split(stonehill1)[1])
		val firstHalf = clash.take(clash.size / 2)
		assertTrue(firstHalf.any { it.unit == "invader_wizard" } && firstHalf.any { it.unit == "invader_archer" }, "$clash")
	}

	@Test
	fun `escaramuza, choque al caer la mitad, respiro y empuje`() {
		val release = WaveRelease(stonehill1, Pacing.STAGES, batchSize = 5, batchIntervalTicks = 40, pointCount = 3, breatherTicks = 500)
		// La escaramuza (4) cae entera en el tick 100.
		val out = run(release) { t, spawned -> if (t < 100) spawned else spawned - 4 }
		val ticks = out.map { it.first }
		val sizes = out.map { it.second.size }
		// Escaramuza: 4 en el tick 0. Choque al caer la mitad (tick 100): 12 en tandas de 5 cada 40. Respiro de 500 desde
		// la última tanda del choque (180). Empuje: 9 desde el tick 680.
		assertEquals(listOf(0L, 100L, 140L, 180L, 680L, 720L), ticks)
		assertEquals(listOf(4, 5, 5, 2, 5, 4), sizes)
		assertEquals(25, sizes.sum())
		assertEquals(WaveStage.DONE, release.stage)
		// Los puntos de aparición, en rotación por orden de salida.
		assertEquals((0 until 25).map { it % 3 }, out.flatMap { it.second }.map { it.pointIndex })
	}

	@Test
	fun `si la escaramuza aguanta, el choque llega a los 20 s igual`() {
		val release = WaveRelease(stonehill1, Pacing.STAGES, batchSize = 5, batchIntervalTicks = 40, pointCount = 1, breatherTicks = 500)
		val out = run(release)
		assertEquals(0L, out[0].first)
		assertEquals(WaveRelease.CLASH_DELAY_TICKS.toLong(), out[1].first)
	}

	@Test
	fun `el respiro - nadie sale mientras dura`() {
		val release = WaveRelease(stonehill1, Pacing.STAGES, batchSize = 5, batchIntervalTicks = 40, pointCount = 1, breatherTicks = 400)
		val out = run(release)
		// Escaramuza en 0; choque en 400, 440 y 480; empuje tras el respiro.
		val lastClash = out[3].first
		val firstPush = out[4].first
		assertEquals(400L, firstPush - lastClash)
	}

	@Test
	fun `el tope - la tanda espera a caber entera y entra de una vez`() {
		val groups = listOf(UnitCount("invader_soldier", 30))
		val release = WaveRelease(groups, Pacing.STEADY, batchSize = 5, batchIntervalTicks = 20, pointCount = 1, breatherTicks = 0)
		// Tope de 12. Hasta el tick 200 no cae nadie; desde entonces, uno cada 10 ticks.
		var maxAlive = 0
		val out = run(release, cap = 12) { t, spawned ->
			val dead = if (t < 200) 0 else ((t - 200) / 10 + 1).toInt()
			(spawned - dead).also { maxAlive = maxOf(maxAlive, it) }
		}
		val sizes = out.map { it.second.size }
		// 5 y 5 salen enseguida; la tercera tanda (5) no cabe con 10 en pie y espera a que caigan 3.
		assertEquals(listOf(5, 5), sizes.take(2))
		assertTrue(out[2].first >= 220, "la tercera tanda salió en el tick ${out[2].first}")
		assertTrue(sizes.all { it == 5 }, "tandas partidas: $sizes")
		assertEquals(30, sizes.sum())
		assertTrue(maxAlive <= 12, "hubo $maxAlive en pie")
	}

	@Test
	fun `un tope menor que la tanda no la bloquea para siempre`() {
		val release = WaveRelease(listOf(UnitCount("invader_soldier", 6)), Pacing.STEADY, batchSize = 5, batchIntervalTicks = 0, pointCount = 1, breatherTicks = 0)
		val out = run(release, cap = 2) { _, _ -> 0 }
		assertEquals(listOf(2, 2, 2), out.map { it.second.size })
	}

	@Test
	fun `con el campo lleno la tanda queda bloqueada, y en el respiro no`() {
		val release = WaveRelease(listOf(UnitCount("invader_soldier", 4)), Pacing.STEADY, batchSize = 2, batchIntervalTicks = 0, pointCount = 1, breatherTicks = 0)
		// Tope 2: salen 2, y con 1 en pie (el otro ha caído) la siguiente tanda de 2 no cabe. La red de seguridad lo sabe.
		assertEquals(2, release.due(0, 0, 2).size)
		assertTrue(release.blocked(alive = 1, cap = 2))
		assertTrue(!release.blocked(alive = 0, cap = 2))
		assertEquals(2, release.due(1, 0, 2).size)
		// Ya no queda nadie: nada que bloquear.
		assertTrue(!release.blocked(alive = 2, cap = 2))
		val staged = WaveRelease(listOf(UnitCount("invader_soldier", 20)), Pacing.STAGES, batchSize = 20, batchIntervalTicks = 0, pointCount = 1, breatherTicks = 400)
		while (staged.stage != WaveStage.BREATHER) staged.due(0, 0, 1000)
		assertTrue(!staged.blocked(alive = 1000, cap = 1000), "el respiro termina solo")
	}

	@Test
	fun `cuenta los que faltan sin copiarlos`() {
		val release = WaveRelease(listOf(UnitCount("invader_soldier", 3), UnitCount("invader_archer", 2)), Pacing.STEADY, batchSize = 1, batchIntervalTicks = 0, pointCount = 1, breatherTicks = 0)
		assertEquals(3, release.pendingCount { it.unit == "invader_soldier" })
		release.due(0, 0, 100)
		assertEquals(4, release.pendingCount { true })
	}

	@Test
	fun `los refuerzos tampoco pasan del tope`() {
		assertEquals(2, WavePlan.reinforcementsDue(alive = 10, minField = 20, reserve = 30, batch = 5, cap = 12))
		assertEquals(0, WavePlan.reinforcementsDue(alive = 12, minField = 20, reserve = 30, batch = 5, cap = 12))
		assertEquals(5, WavePlan.reinforcementsDue(alive = 0, minField = 20, reserve = 30, batch = 5))
	}
}
