package dev.limbers.bastion.core.game

/**
 * Red de seguridad para que una oleada termine si sus últimos invasores se quedan atrapados en el agua (plan de Astra,
 * docs/planes/arquero-arroyo.md; decisión de Limbers del 2026-12-06: retirarlos a los 45 s).
 *
 * Es una trampa de último recurso: la partida los retira (sin botín ni baja) y lo registra. Solo cuando han salido
 * todas las tandas y **todos** los invasores que quedan están atrapados: llevan [limit] ticks seguidos en el agua, ahora
 * no avanzan y ya han probado todas sus salidas (`ShoreEscapeGoal`). Un soldado que cruza un canal largo o un arquero
 * que nada hacia su orilla no lo están. Y en ese tiempo no ha pasado nada en la batalla: ni bajas, ni daño (también a
 * un jugador), ni brecha. Cualquier progreso vuelve a empezar la espera.
 *
 * La cifra es la de Bedrock (`stallLogic.ts`: 45 s), que allí excluía a los nadadores porque tenían su propio regreso.
 */
class WaveStall(private val limit: Int = LIMIT) {
	private var lastProgress = 0L

	/** Un invasor que queda: ticks seguidos en el agua y si está atrapado (atascado y sin salidas que probar). */
	data class Swimmer(val waterTicks: Int, val trapped: Boolean)

	/** Ha pasado algo en la batalla en el tick `tick` (una baja, daño, una brecha). */
	fun progress(tick: Long) {
		lastProgress = tick
	}

	/** Si hay que retirar a los invasores que quedan (`left`). `allSpawned`: no quedan tandas por salir. */
	fun stranded(tick: Long, allSpawned: Boolean, left: List<Swimmer>): Boolean =
		allSpawned && left.isNotEmpty() && left.all { it.trapped && it.waterTicks >= limit } && tick - lastProgress >= limit

	companion object {
		/** 45 s. */
		const val LIMIT = 900
	}
}
