package dev.limbers.bastion.core.unit

/**
 * Cuándo deja el arquero invasor de apoyar desde fuera y entra andando (plan de Astra, docs/planes/empate-arqueros.md;
 * decisión de Limbers del 2026-12-06).
 *
 * Mientras quedan invasores cuerpo a cuerpo (vivos o por salir) el arquero los cubre desde fuera. Sin escolta, mira
 * sus últimas [window] flechas: si, dado el tiempo de vuelo a la última, entre todas quitaron menos de [minDamage]
 * puntos y ninguna mató, su fuego no sirve y entra (`ADVANCE`). Una vez en marcha no se para otra vez por un blanco
 * nuevo ni por un impacto tardío. Al cruzar la puerta pasa a `INSIDE` y pelea dentro.
 *
 * Las cifras son propuesta de Astra: la referencia de Bedrock es una flecha de 4 cada 2-3 s a 20 bloques.
 */
class ArcherAdvance(
	private val window: Int = WINDOW,
	private val flightTicks: Int = FLIGHT_TICKS,
	private val minDamage: Double = MIN_DAMAGE,
) {
	enum class State { SUPPORT, ADVANCE, INSIDE }

	var state = State.SUPPORT
		private set

	private class Shot(val arrow: Int, val tick: Long) {
		var damage = 0.0
		var kill = false
	}

	/** Las últimas sueltas sin escolta, de la más antigua a la más reciente. */
	private val shots = ArrayDeque<Shot>()

	/** Ha soltado la flecha `arrow` en el tick `tick`. Con escolta no cuenta: aún está cubriendo a los suyos. */
	fun shot(arrow: Int, tick: Long, escorted: Boolean) {
		if (state != State.SUPPORT || escorted) return
		shots.addLast(Shot(arrow, tick))
		while (shots.size > window) shots.removeFirst()
	}

	/** La flecha `arrow` ha quitado `damage` puntos. */
	fun hit(arrow: Int, damage: Double) {
		shots.firstOrNull { it.arrow == arrow }?.let { it.damage += damage }
	}

	/** La flecha `arrow` ha matado: fuego eficaz. */
	fun killed(arrow: Int) {
		shots.firstOrNull { it.arrow == arrow }?.kill = true
	}

	/**
	 * Revisa el estado. `escorted`: quedan invasores cuerpo a cuerpo vivos o por salir. `canWalkIn`: hay camino a pie
	 * hasta dentro (el campo de flujo llega a donde está).
	 */
	fun update(tick: Long, escorted: Boolean, canWalkIn: Boolean): State {
		if (state != State.SUPPORT) return state
		if (escorted) {
			shots.clear()
			return state
		}
		if (!canWalkIn || shots.size < window) return state
		if (tick - shots.last().tick < flightTicks) return state
		if (shots.any { it.kill } || shots.sumOf { it.damage } >= minDamage) return state
		state = State.ADVANCE
		shots.clear()
		return state
	}

	/** Vuelve a apoyar desde fuera, sin historial (al terminar la batalla: recupera su IA de siempre). */
	fun reset() {
		state = State.SUPPORT
		shots.clear()
	}

	/** Ha cruzado la puerta: ya está dentro. */
	fun crossed() {
		if (state == State.ADVANCE) state = State.INSIDE
	}

	companion object {
		/** Sueltas que se miran (propuesta de Astra). */
		const val WINDOW = 4

		/** Ticks de vuelo que se dan a la última flecha antes de juzgar (propuesta de Astra). */
		const val FLIGHT_TICKS = 30

		/** Daño que deben sumar las sueltas de la ventana para seguir fuera (propuesta de Astra). */
		const val MIN_DAMAGE = 4.0
	}
}
