package dev.limbers.bastion.core.game

/**
 * Red de seguridad para que una oleada termine si sus últimos invasores se quedan atrapados en el agua (plan de Astra,
 * docs/planes/arquero-arroyo.md; decisión de Limbers del 2026-12-06: retirarlos a los 45 s) o atascados en tierra
 * (Limbers, 2026-12-08: en Stonehill uno en la cueva del risco y otro encima de la hoja de la puerta paraban la oleada 1;
 * [STUCK_LIMIT] sin acercarse ni hacer nada, `Advance`).
 *
 * Es una trampa de último recurso: la partida los retira (sin botín ni baja) y lo registra. Solo cuando han salido
 * todas las tandas y **todos** los invasores que quedan están atrapados: llevan [limit] ticks seguidos en el agua, ahora
 * no avanzan y ya han probado todas sus salidas (`ShoreEscapeGoal`). Un soldado que cruza un canal largo o un arquero
 * que nada hacia su orilla no lo están. Y en ese tiempo no ha pasado nada en la batalla: ni bajas, ni daño (también a
 * un jugador), ni brecha. Cualquier progreso vuelve a empezar la espera.
 *
 * La cifra es la de Bedrock (`stallLogic.ts`: 45 s), que allí excluía a los nadadores porque tenían su propio regreso.
 */
class WaveStall(private val limit: Int = LIMIT, private val stuckLimit: Int = STUCK_LIMIT) {
	private var lastProgress = 0L

	/**
	 * Un invasor que queda: ticks seguidos en el agua, si está atrapado en ella (atascado y sin salidas que probar) y
	 * ticks sin avanzar (`Advance`).
	 */
	data class Swimmer(val waterTicks: Int, val trapped: Boolean, val stuckTicks: Long = 0)

	/**
	 * Lo que avanza un invasor: la menor distancia a su meta (la del campo de flujo; -1 si no se sabe) y su trabajo
	 * (bloques picados, tramos de escalera puestos, golpes dados: cualquier número que crece al hacer algo). Si ni se
	 * acerca ni trabaja, está atascado: salta, empuja una pared o replanea el mismo paso sin moverse de sitio.
	 */
	class Advance {
		private var best = Int.MAX_VALUE
		private var work = Long.MIN_VALUE
		private var since = 0L

		/** Apunta lo de ahora (`tick`) y devuelve cuántos ticks lleva sin acercarse ni trabajar. */
		fun update(tick: Long, distance: Int, work: Long): Long {
			val closer = distance in 0 until best
			if (closer || work != this.work) {
				if (closer) best = distance
				this.work = work
				since = tick
			}
			return tick - since
		}
	}

	/** Ha pasado algo en la batalla en el tick `tick` (una baja, daño, una brecha). */
	fun progress(tick: Long) {
		lastProgress = tick
	}

	/** Si hay que retirar a los invasores que quedan (`left`). `allSpawned`: no quedan tandas por salir. */
	fun stranded(tick: Long, allSpawned: Boolean, left: List<Swimmer>): Boolean =
		allSpawned && left.isNotEmpty() && left.all { (it.trapped && it.waterTicks >= limit) || it.stuckTicks >= stuckLimit } &&
			tick - lastProgress >= limit

	companion object {
		/** 45 s. */
		const val LIMIT = 900

		/** 60 s sin acercarse ni hacer nada: más que picar un bloque de la puerta reforzada (15 s) varias veces. */
		const val STUCK_LIMIT = 1200
	}
}
