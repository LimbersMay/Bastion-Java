package dev.limbers.bastion.core.game

enum class Phase { IDLE, COUNTDOWN, WAVE, INTERMISSION, VICTORY, DEFEAT }

data class SiegeConfig(val totalWaves: Int, val countdownTicks: Int, val intermissionTicks: Int, val lives: Int)

data class SiegeState(
	val phase: Phase,
	/** Índice de la oleada actual, o -1 si aún no empezó. */
	val wave: Int,
	val ticksLeft: Int,
	val breached: Boolean,
	val lives: Int,
)

sealed interface SiegeEvent {
	data object Start : SiegeEvent
	data class Tick(val ticks: Int) : SiegeEvent
	data object GateDestroyed : SiegeEvent

	/** Los aliados han tapado el hueco: el muro vuelve a estar cerrado (docs/planes/reparar-muro.md). */
	data object GateRepaired : SiegeEvent
	data object WaveCleared : SiegeEvent
	data object PlayerDied : SiegeEvent

	/**
	 * No queda ningún aliado en pie ni refuerzos por salir en la oleada: la guerra está perdida aunque queden vidas
	 * (Limbers, 2026-12-15).
	 */
	data object AlliesLost : SiegeEvent
	data object Reset : SiegeEvent
}

sealed interface SiegeEffect {
	data class SpawnWave(val wave: Int) : SiegeEffect
	data object Breach : SiegeEffect
	data object GateClosed : SiegeEffect
	data object Victory : SiegeEffect
	data object Defeat : SiegeEffect

	/** Derrota por quedarse sin tropas (`SiegeEvent.AlliesLost`), no por las vidas. */
	data object Routed : SiegeEffect
}

data class StepResult(val state: SiegeState, val effects: List<SiegeEffect>)

/** Máquina de estados del asedio. Quien la usa aplica los efectos al juego. */
object Siege {
	fun initial(cfg: SiegeConfig): SiegeState = SiegeState(Phase.IDLE, -1, 0, false, cfg.lives)

	/** Fases en las que la partida está en curso. */
	fun isActive(phase: Phase): Boolean =
		phase == Phase.COUNTDOWN || phase == Phase.WAVE || phase == Phase.INTERMISSION

	fun step(state: SiegeState, event: SiegeEvent, cfg: SiegeConfig): StepResult {
		return when (event) {
			SiegeEvent.Reset -> StepResult(initial(cfg), emptyList())

			SiegeEvent.Start -> {
				if (state.phase != Phase.IDLE) return StepResult(state, emptyList())
				StepResult(initial(cfg).copy(phase = Phase.COUNTDOWN, ticksLeft = cfg.countdownTicks), emptyList())
			}

			is SiegeEvent.Tick -> {
				if (state.phase != Phase.COUNTDOWN && state.phase != Phase.INTERMISSION) {
					return StepResult(state, emptyList())
				}
				val ticksLeft = state.ticksLeft.toLong() - event.ticks
				if (ticksLeft > 0) return StepResult(state.copy(ticksLeft = ticksLeft.toInt()), emptyList())
				val wave = state.wave + 1
				StepResult(
					state.copy(phase = Phase.WAVE, wave = wave, ticksLeft = 0),
					listOf(SiegeEffect.SpawnWave(wave)),
				)
			}

			SiegeEvent.WaveCleared -> {
				if (state.phase != Phase.WAVE) return StepResult(state, emptyList())
				if (state.wave.toLong() + 1 >= cfg.totalWaves) {
					return StepResult(state.copy(phase = Phase.VICTORY, ticksLeft = 0), listOf(SiegeEffect.Victory))
				}
				StepResult(state.copy(phase = Phase.INTERMISSION, ticksLeft = cfg.intermissionTicks), emptyList())
			}

			SiegeEvent.GateDestroyed -> {
				if (!isActive(state.phase) || state.breached) return StepResult(state, emptyList())
				StepResult(state.copy(breached = true), listOf(SiegeEffect.Breach))
			}

			// Cerrada otra vez: un hueco nuevo vuelve a ser brecha.
			SiegeEvent.GateRepaired -> {
				if (!isActive(state.phase) || !state.breached) return StepResult(state, emptyList())
				StepResult(state.copy(breached = false), listOf(SiegeEffect.GateClosed))
			}

			SiegeEvent.AlliesLost -> {
				if (state.phase != Phase.WAVE) return StepResult(state, emptyList())
				StepResult(state.copy(phase = Phase.DEFEAT, ticksLeft = 0), listOf(SiegeEffect.Routed))
			}

			SiegeEvent.PlayerDied -> {
				if (!isActive(state.phase)) return StepResult(state, emptyList())
				val lives = (state.lives.toLong() - 1).coerceAtLeast(0).toInt()
				if (lives == 0) {
					return StepResult(state.copy(phase = Phase.DEFEAT, ticksLeft = 0, lives = lives), listOf(SiegeEffect.Defeat))
				}
				StepResult(state.copy(lives = lives), emptyList())
			}
		}
	}
}
