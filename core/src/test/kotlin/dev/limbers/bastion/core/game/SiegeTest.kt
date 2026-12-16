package dev.limbers.bastion.core.game

import dev.limbers.bastion.core.game.SiegeEvent.GateDestroyed
import dev.limbers.bastion.core.game.SiegeEvent.GateRepaired
import dev.limbers.bastion.core.game.SiegeEvent.PlayerDied
import dev.limbers.bastion.core.game.SiegeEvent.Reset
import dev.limbers.bastion.core.game.SiegeEvent.Start
import dev.limbers.bastion.core.game.SiegeEvent.Tick
import dev.limbers.bastion.core.game.SiegeEvent.WaveCleared
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SiegeTest {
	private val cfg = SiegeConfig(totalWaves = 2, countdownTicks = 100, intermissionTicks = 60, lives = 2)

	private fun run(vararg events: SiegeEvent, from: SiegeState = Siege.initial(cfg)): StepResult {
		var state = from
		val effects = mutableListOf<SiegeEffect>()
		for (event in events) {
			val result = Siege.step(state, event, cfg)
			state = result.state
			effects.addAll(result.effects)
		}
		return StepResult(state, effects)
	}

	@Test
	fun `la partida empieza parada y al iniciarla empieza la cuenta atrás`() {
		assertEquals(SiegeState(Phase.IDLE, -1, 0, false, 2), Siege.initial(cfg))
		val (state, effects) = run(Start)
		assertEquals(Phase.COUNTDOWN, state.phase)
		assertEquals(100, state.ticksLeft)
		assertTrue(effects.isEmpty())
	}

	@Test
	fun `se ignora el inicio si la partida ya está en curso`() {
		val state = run(Start, Tick(20), Start).state
		assertEquals(80, state.ticksLeft)
	}

	@Test
	fun `al agotar la cuenta atrás lanza la oleada 0`() {
		val (state, effects) = run(Start, Tick(100))
		assertEquals(Phase.WAVE, state.phase)
		assertEquals(0, state.wave)
		assertEquals(listOf(SiegeEffect.SpawnWave(0)), effects)
	}

	@Test
	fun `limpiar una oleada intermedia pasa al descanso y luego a la siguiente`() {
		val (rest, firstEffects) = run(Start, Tick(100), WaveCleared)
		assertEquals(Phase.INTERMISSION, rest.phase)
		assertEquals(60, rest.ticksLeft)
		val (state, effects) = run(Tick(60), from = rest)
		assertEquals(Phase.WAVE, state.phase)
		assertEquals(1, state.wave)
		assertEquals(listOf(SiegeEffect.SpawnWave(0), SiegeEffect.SpawnWave(1)), firstEffects + effects)
	}

	@Test
	fun `limpiar la última oleada da la victoria`() {
		val (state, effects) = run(Start, Tick(100), WaveCleared, Tick(60), WaveCleared)
		assertEquals(Phase.VICTORY, state.phase)
		assertEquals(SiegeEffect.Victory, effects.last())
	}

	@Test
	fun `se ignora el fin de oleada durante la cuenta atrás`() {
		val (state, effects) = run(Start, WaveCleared)
		assertEquals(Phase.COUNTDOWN, state.phase)
		assertTrue(effects.isEmpty())
	}

	@Test
	fun `la puerta destruida provoca una sola brecha y conserva la fase`() {
		val (state, effects) = run(Start, Tick(100), GateDestroyed, GateDestroyed)
		assertTrue(state.breached)
		assertEquals(Phase.WAVE, state.phase)
		assertEquals(1, effects.count { it == SiegeEffect.Breach })
	}

	@Test
	fun `reparar la puerta la cierra y un hueco nuevo vuelve a ser brecha`() {
		val (state, effects) = run(Start, Tick(100), GateDestroyed, GateRepaired, GateRepaired, GateDestroyed)
		assertTrue(state.breached)
		assertEquals(listOf(SiegeEffect.SpawnWave(0), SiegeEffect.Breach, SiegeEffect.GateClosed, SiegeEffect.Breach), effects)
	}

	@Test
	fun `reparar sin brecha no hace nada`() {
		val (state, effects) = run(Start, Tick(100), GateRepaired)
		assertFalse(state.breached)
		assertEquals(listOf(SiegeEffect.SpawnWave(0)), effects)
	}

	@Test
	fun `se ignora la destrucción de la puerta con la partida parada`() {
		val (state, effects) = run(GateDestroyed)
		assertFalse(state.breached)
		assertTrue(effects.isEmpty())
	}

	@Test
	fun `las muertes gastan vidas y al llegar a cero hay derrota`() {
		val first = run(Start, PlayerDied)
		assertEquals(1, first.state.lives)
		assertEquals(Phase.COUNTDOWN, first.state.phase)
		assertTrue(Siege.isActive(first.state.phase))

		val second = run(PlayerDied, from = first.state)
		assertEquals(0, second.state.lives)
		assertEquals(Phase.DEFEAT, second.state.phase)
		assertEquals(listOf(SiegeEffect.Defeat), second.effects)
		assertFalse(Siege.isActive(second.state.phase))
	}

	@Test
	fun `tras la derrota se ignoran los ticks y las muertes`() {
		val defeat = run(Start, PlayerDied, PlayerDied).state
		val (state, effects) = run(Tick(1000), PlayerDied, from = defeat)
		assertEquals(Phase.DEFEAT, state.phase)
		assertEquals(0, state.lives)
		assertEquals(defeat, state)
		assertTrue(effects.isEmpty())
	}

	@Test
	fun `sin aliados ni reservas en plena oleada se pierde aunque queden vidas`() {
		val (state, effects) = run(Start, Tick(100), SiegeEvent.AlliesLost)
		assertEquals(Phase.DEFEAT, state.phase)
		assertEquals(2, state.lives)
		assertEquals(listOf(SiegeEffect.SpawnWave(0), SiegeEffect.Routed), effects)
	}

	@Test
	fun `quedarse sin aliados fuera de una oleada no cuenta`() {
		val countdown = run(Start, SiegeEvent.AlliesLost)
		assertEquals(Phase.COUNTDOWN, countdown.state.phase)
		val rest = run(Start, Tick(100), WaveCleared, SiegeEvent.AlliesLost)
		assertEquals(Phase.INTERMISSION, rest.state.phase)
		assertFalse(rest.effects.contains(SiegeEffect.Routed))
	}

	@Test
	fun `reiniciar devuelve al estado inicial`() {
		val state = run(Start, Tick(100), GateDestroyed, Reset).state
		assertEquals(Siege.initial(cfg), state)
	}
}
