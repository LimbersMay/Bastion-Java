package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.Wave

data class SpawnOrder(val unit: String, val pointIndex: Int, val delayTicks: Int)

/** Lógica pura de oleadas. Decide qué sale, por dónde y cuándo. */
object WavePlan {
	fun totalUnits(wave: Wave): Int = wave.groups.sumOf { it.count }

	/** Reparte las unidades entre los puntos de aparición en rotación y las agrupa en tandas. */
	fun plan(wave: Wave, pointCount: Int): List<SpawnOrder> {
		require(pointCount > 0) { "planWave: se necesita al menos un punto de aparición." }
		require(wave.batchSize > 0) { "planWave: batchSize debe ser un entero mayor que 0." }
		require(wave.batchIntervalTicks >= 0) { "planWave: batchIntervalTicks no puede ser negativo." }

		val units = mutableListOf<String>()
		for (group in wave.groups) {
			require(group.count >= 0) { "planWave: cantidad inválida para ${group.unit}." }
			repeat(group.count) { units.add(group.unit) }
		}

		return units.mapIndexed { index, unit ->
			SpawnOrder(unit, index % pointCount, (index / wave.batchSize) * wave.batchIntervalTicks)
		}
	}

	/** Repone hasta el mínimo sin sobrepasar el tamaño de la tanda ni la reserva. */
	fun reinforcementsDue(alive: Int, minField: Int, reserve: Int, batch: Int): Int =
		minOf(minField.toLong() - alive, reserve.toLong(), batch.toLong()).coerceAtLeast(0).toInt()
}
