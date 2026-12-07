package dev.limbers.bastion.core.game

/**
 * La salida de la guardia (plan de Astra, docs/planes/empate-arqueros.md; decisión de Limbers del 2026-12-06): si un
 * arquero enemigo dispara a los soldados de los puestos desde donde no pueden responder, sale un grupo pequeño a por
 * él y luego vuelve. Una salida a la vez por batalla; siempre se queda alguien guardando.
 *
 * Cuenta sueltas, no impactos: debe salir aunque casi todas fallen. El pegamento decide qué suelta cuenta (dirigida a
 * un soldado en su puesto, desde fuera de su radio) y comprueba rutas y distancias; aquí solo van los números.
 * Las cifras son propuesta de Astra.
 */
class GuardSortie(
	private val maxOut: Int = MAX_OUT,
	private val minGuard: Int = MIN_GUARD,
	private val shotsToTrigger: Int = SHOTS_TO_TRIGGER,
	private val shotWindow: Long = SHOT_WINDOW_TICKS,
	private val maxTicks: Long = MAX_TICKS,
	private val cooldownTicks: Long = COOLDOWN_TICKS,
) {
	/** Un soldado que podría salir: su identificador y su distancia al tirador. */
	data class Guard(val id: Int, val distance: Double)

	/** La salida en marcha: a por quién, quiénes y desde cuándo. */
	class Sortie(val shooter: Int, val guards: MutableSet<Int>, val start: Long)

	var active: Sortie? = null
		private set

	/** Los que han salido y aún no han vuelto a su puesto, con el tick en que empezaron a volver. */
	private val returningSince = HashMap<Int, Long>()

	/** Los que han salido y aún no han vuelto a su puesto. */
	val returning: Set<Int> get() = returningSince.keys

	private var cooldownUntil = 0L

	/** Sueltas recientes de cada tirador (ticks). */
	private val recent = HashMap<Int, ArrayDeque<Long>>()

	/** El tirador `shooter` ha disparado a un soldado que no puede responderle. */
	fun shotAt(shooter: Int, tick: Long) {
		val ticks = recent.getOrPut(shooter) { ArrayDeque() }
		ticks.addLast(tick)
		while (ticks.size > shotsToTrigger) ticks.removeFirst()
	}

	/**
	 * El tirador que merece una salida ahora, o nulo: sin salida en marcha, todos de vuelta y pasada la pausa. Se
	 * olvidan los tiradores que llevan más de [shotWindow] sin disparar y los que ya no están (`alive`).
	 */
	fun trigger(tick: Long, alive: (Int) -> Boolean = { true }): Int? {
		recent.entries.removeIf { (shooter, ticks) -> tick - ticks.last() > shotWindow || !alive(shooter) }
		if (active != null || returning.isNotEmpty() || tick < cooldownUntil) return null
		return recent.entries.firstOrNull { (_, ticks) -> ticks.size >= shotsToTrigger && tick - ticks.first() <= shotWindow }?.key
	}

	/**
	 * Los que llevan más de [RETURN_TIMEOUT_TICKS] volviendo sin llegar (un desnivel que bajaron y no pueden subir):
	 * dejan de contar como fuera para no bloquear las salidas siguientes.
	 */
	fun stuck(tick: Long): List<Int> = returningSince.filter { (_, since) -> tick - since > RETURN_TIMEOUT_TICKS }.keys.toList()

	/**
	 * Quiénes salen de entre los soldados disponibles (vivos y en su puesto): los más cercanos al tirador, hasta
	 * [maxOut], dejando al menos [minGuard]. Con [minGuard] o menos, nadie.
	 */
	fun choose(available: List<Guard>): List<Int> {
		val count = minOf(maxOut, available.size - minGuard)
		if (count <= 0) return emptyList()
		return available.sortedBy { it.distance }.take(count).map { it.id }
	}

	fun start(shooter: Int, guards: Collection<Int>, tick: Long) {
		if (guards.isEmpty()) return
		active = Sortie(shooter, guards.toMutableSet(), tick)
		recent.remove(shooter)
	}

	/** Se ha agotado el tiempo de la salida. */
	fun expired(tick: Long): Boolean = active?.let { tick - it.start >= maxTicks } ?: false

	/** Un participante deja la salida (sin ruta, demasiado lejos): vuelve a su puesto. */
	fun drop(id: Int, tick: Long) {
		val sortie = active ?: return
		if (sortie.guards.remove(id)) returningSince[id] = tick
		if (sortie.guards.isEmpty()) end(tick)
	}

	/** Termina la salida: todos vuelven. */
	fun end(tick: Long) {
		val sortie = active ?: return
		for (id in sortie.guards) returningSince[id] = tick
		active = null
		settle(tick)
	}

	/** Un participante ha vuelto a su puesto, o ha caído. */
	fun back(id: Int, tick: Long) {
		active?.guards?.remove(id)
		returningSince.remove(id)
		if (active?.guards?.isEmpty() == true) active = null
		settle(tick)
	}

	/** Con la salida terminada y todos de vuelta empieza la pausa, y hacen falta sueltas nuevas para salir otra vez. */
	private fun settle(tick: Long) {
		if (active == null && returning.isEmpty()) {
			cooldownUntil = tick + cooldownTicks
			recent.clear()
		}
	}

	companion object {
		/** Como mucho salen dos (propuesta de Astra). */
		const val MAX_OUT = 2

		/** Siempre se queda al menos uno de guardia (propuesta de Astra). */
		const val MIN_GUARD = 1

		/** Sueltas del mismo tirador que hacen salir (propuesta de Astra)... */
		const val SHOTS_TO_TRIGGER = 2

		/** ...en este tiempo, en ticks (propuesta de Astra). */
		const val SHOT_WINDOW_TICKS = 100L

		/**
		 * Duración máxima de la persecución, en ticks. Astra propuso 160, pero los soldados andan a unos 2-3 bloques por
		 * segundo y en 8 s apenas llegaban a 16 bloques: 15 s cubren la ida hasta el límite de 20 bloques y la pelea.
		 */
		const val MAX_TICKS = 300L

		/** Pausa tras volver, en ticks (propuesta de Astra). */
		const val COOLDOWN_TICKS = 100L

		/** Hasta dónde se alejan de su puesto, en bloques (3D, propuesta de Astra). */
		const val MAX_DISTANCE = 20.0

		/** Tiempo máximo volviendo antes de dejar de contar como fuera, en ticks (20 s). */
		const val RETURN_TIMEOUT_TICKS = 400L

		/** A esta distancia de su puesto ya ha vuelto (la de `ReturnToPostGoal`). */
		const val BACK_DISTANCE = 1.5
	}
}
