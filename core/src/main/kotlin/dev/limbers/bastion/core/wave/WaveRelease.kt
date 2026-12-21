package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.Pacing
import dev.limbers.bastion.core.map.UnitCount

/** La etapa de una oleada por etapas. Con `Pacing.STEADY`, toda la oleada es una sola etapa, `CLASH`. */
enum class WaveStage {
	/** Una parte pequeña tantea la defensa. */
	SKIRMISH,

	/** El grueso de la oleada. */
	CLASH,

	/** Nadie sale durante un rato. */
	BREATHER,

	/** El resto, de una vez. */
	PUSH,

	/** Ya ha salido todo. */
	DONE,
}

/**
 * Cuándo sale cada invasor de una oleada (Fase 7, bloque B, docs/planes/fase-7.md). Lógica pura: la partida le
 * pregunta en cada tick (`due`) con los invasores en pie y el tope, y hace nacer lo que le devuelve.
 *
 * - **Tandas:** de `batchSize`, una cada `batchIntervalTicks` como pronto, sin mezclar dos etapas en una tanda.
 * - **Tope** (el mismo para los dos bandos, `FieldCap`): una tanda sale solo si cabe entera en el campo. Si no, espera
 *   a que caigan los de delante y entra de una vez: la reserva entra por grupos, no de uno en uno.
 * - **Etapas** (Limbers, 2026-12-15): escaramuza (el 15 % de cada grupo), choque fuerte (el 50 %), respiro de
 *   `breatherTicks` sin que salga nadie, y nuevo empuje con el resto. El choque empieza cuando ha caído la mitad de la
 *   escaramuza o han pasado `clashDelayTicks` desde que salió su último hombre. Cada etapa lleva su parte de cada grupo
 *   (soldados, escaleras, barcos, arqueros y magos), repartidos a lo largo de la etapa.
 * - **Seguidas** (`Pacing.STEADY`): las tandas en el orden de los grupos del mapa, como hasta la Fase 6.
 *
 * Los puntos de aparición van en rotación por orden de salida (`SpawnOrder.pointIndex`), como en `WavePlan`.
 */
class WaveRelease(
	groups: List<UnitCount>,
	private val pacing: Pacing,
	private val batchSize: Int,
	private val batchIntervalTicks: Int,
	private val pointCount: Int,
	private val breatherTicks: Int,
	private val clashDelayTicks: Int = CLASH_DELAY_TICKS,
) {
	init {
		require(batchSize > 0) { "WaveRelease: batchSize debe ser mayor que 0" }
		require(batchIntervalTicks >= 0 && breatherTicks >= 0 && clashDelayTicks >= 0) { "WaveRelease: tiempos negativos" }
		require(pointCount > 0) { "WaveRelease: se necesita al menos un punto de aparición" }
	}

	/** Las unidades de cada etapa que sale (escaramuza, choque y empuje), en su orden de salida. */
	private val queues: List<ArrayDeque<UnitCount>> = if (pacing == Pacing.STEADY) {
		listOf(ArrayDeque(), ArrayDeque(expand(groups)), ArrayDeque())
	} else split(groups).map { ArrayDeque(interleave(it)) }

	/** Cuántos salieron en la escaramuza: el choque empieza cuando ha caído la mitad. */
	private val skirmishSize = queues[0].size

	var stage: WaveStage = firstStage()
		private set

	/** Cuántas unidades faltan por salir. */
	val pending: Int get() = queues.sumOf { it.size }

	/** Cuántas de las que faltan cumplen `test` (la escolta de los arqueros cuenta los cuerpo a cuerpo), sin copiar la reserva. */
	fun pendingCount(test: (UnitCount) -> Boolean): Int = queues.sumOf { q -> q.count(test) }

	/**
	 * La tanda que toca no cabe bajo el tope con `alive` en pie, y no cabrá mientras no caiga alguno. La red de seguridad
	 * (`WaveStall`) lo cuenta como «no sale nadie más»: si los que hay están atascados, no esperan a la reserva que nunca
	 * sale (revisión de cierre de la Fase 7).
	 */
	fun blocked(alive: Int, cap: Int): Boolean {
		val queue = when (stage) {
			WaveStage.SKIRMISH -> queues[0]
			WaveStage.CLASH -> queues[1]
			WaveStage.PUSH -> queues[2]
			WaveStage.BREATHER, WaveStage.DONE -> return false
		}
		if (queue.isEmpty()) return false
		return cap - alive < minOf(batchSize, queue.size, cap.coerceAtLeast(1))
	}

	/** Tick en que puede salir la siguiente tanda; -1 hasta la primera llamada. */
	private var nextAt = -1L
	private var lastRelease = -1L
	private var breatherEnds = -1L
	private var released = 0

	private fun firstStage(): WaveStage = when {
		queues[0].isNotEmpty() -> WaveStage.SKIRMISH
		queues[1].isNotEmpty() -> WaveStage.CLASH
		queues[2].isNotEmpty() -> WaveStage.PUSH
		else -> WaveStage.DONE
	}

	/**
	 * Lo que sale en el tick `now`, con `alive` invasores en pie y un tope de `cap` en el campo. Vacío si no toca, si es
	 * el respiro o si la tanda no cabe aún.
	 */
	fun due(now: Long, alive: Int, cap: Int): List<SpawnOrder> {
		if (nextAt < 0) nextAt = now
		advanceStage(now, alive)
		val queue = when (stage) {
			WaveStage.SKIRMISH -> queues[0]
			WaveStage.CLASH -> queues[1]
			WaveStage.PUSH -> queues[2]
			WaveStage.BREATHER, WaveStage.DONE -> return emptyList()
		}
		if (now < nextAt || queue.isEmpty()) return emptyList()
		// La tanda entera, o lo que quede de la etapa; si el tope es menor que una tanda, lo que quepa con el campo vacío.
		val batch = minOf(batchSize, queue.size, cap.coerceAtLeast(1))
		if (cap - alive < batch) return emptyList()
		val out = List(batch) {
			val u = queue.removeFirst()
			SpawnOrder(u.unit, released++ % pointCount, 0, u.ladders, u.boat)
		}
		lastRelease = now
		nextAt = now + batchIntervalTicks
		advanceStage(now, alive + batch)
		return out
	}

	private fun advanceStage(now: Long, alive: Int) {
		while (true) {
			stage = when (stage) {
				WaveStage.SKIRMISH -> {
					if (queues[0].isNotEmpty()) return
					// La escaramuza ya salió: el choque, cuando ha caído la mitad o pasado el plazo.
					if (alive > skirmishSize / 2 && now - lastRelease < clashDelayTicks) return
					nextAt = now
					if (queues[1].isNotEmpty()) WaveStage.CLASH else WaveStage.BREATHER
				}
				WaveStage.CLASH -> {
					if (queues[1].isNotEmpty()) return
					if (queues[2].isEmpty()) WaveStage.DONE
					else if (pacing == Pacing.STEADY || breatherTicks == 0) WaveStage.PUSH
					else {
						breatherEnds = lastRelease + breatherTicks
						WaveStage.BREATHER
					}
				}
				WaveStage.BREATHER -> {
					if (queues[2].isEmpty()) WaveStage.DONE
					else {
						if (breatherEnds < 0) breatherEnds = now + breatherTicks
						if (now < breatherEnds) return
						nextAt = now
						WaveStage.PUSH
					}
				}
				WaveStage.PUSH -> {
					if (queues[2].isNotEmpty()) return
					WaveStage.DONE
				}
				WaveStage.DONE -> return
			}
		}
	}

	companion object {
		/** La parte de cada grupo que va en la escaramuza y, sumada, hasta el final del choque (Limbers, 2026-12-15). */
		const val SKIRMISH_SHARE = 0.15
		const val CLASH_SHARE = 0.50

		/** El choque empieza a más tardar 20 s después del último hombre de la escaramuza. */
		const val CLASH_DELAY_TICKS = 400

		/** El respiro, de 20 a 30 s (Limbers, 2026-12-15); la partida elige uno al azar por oleada. */
		const val BREATHER_MIN_TICKS = 400
		const val BREATHER_MAX_TICKS = 600

		/** Las unidades de los grupos, una a una, en el orden del mapa. */
		fun expand(groups: List<UnitCount>): List<UnitCount> = groups.flatMap { g -> List(g.count) { g.copy(count = 1) } }

		/**
		 * Reparte cada grupo entre las tres etapas que salen, redondeando sobre lo acumulado: así la suma es siempre el
		 * grupo entero, y un grupo de uno va al choque.
		 */
		fun split(groups: List<UnitCount>): List<List<UnitCount>> {
			val stages = List(3) { ArrayList<UnitCount>() }
			for (g in groups) {
				val toSkirmish = Math.round(g.count * SKIRMISH_SHARE).toInt()
				val toClash = Math.round(g.count * (SKIRMISH_SHARE + CLASH_SHARE)).toInt() - toSkirmish
				val counts = listOf(toSkirmish, toClash, g.count - toSkirmish - toClash)
				counts.forEachIndexed { i, n -> if (n > 0) stages[i].add(g.copy(count = n)) }
			}
			return stages
		}

		/**
		 * Las unidades de una etapa mezcladas, cada grupo repartido a lo largo de la etapa (la unidad k de un grupo de n
		 * sale hacia (k + ½) / n): los magos y los arqueros no salen todos al final.
		 */
		fun interleave(groups: List<UnitCount>): List<UnitCount> =
			groups.withIndex()
				.flatMap { (gi, g) -> List(g.count) { k -> Triple((k + 0.5) / g.count, gi, g.copy(count = 1)) } }
				.sortedWith(compareBy({ it.first }, { it.second }))
				.map { it.third }
	}
}
