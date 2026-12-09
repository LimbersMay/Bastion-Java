package dev.limbers.bastion.core.unit

import kotlin.math.roundToInt

object ArcherTiming {
	private const val TICKS_PER_SECOND = 20

	/** Ticks que tarda en tensarse del todo el arco de Minecraft. */
	const val DRAW_TICKS = 20

	/**
	 * Interpola entre los segundos mínimo y máximo de [ranged], convierte a ticks y redondea.
	 * El intervalo es de al menos [DRAW_TICKS]. [unit] va de 0 incluido a 1 excluido. Con [breached], el intervalo de
	 * tras la brecha (el del mago contra las unidades).
	 */
	fun intervalTicks(ranged: Ranged, unit: Double, breached: Boolean = false): Int {
		require(unit >= 0.0 && unit < 1.0) { "unit debe ir de 0 incluido a 1 excluido: $unit" }
		val min = ranged.minInterval(breached)
		val seconds = min + unit * (ranged.maxInterval(breached) - min)
		return (seconds * TICKS_PER_SECOND).roundToInt().coerceAtLeast(DRAW_TICKS)
	}

	/** Ticks de espera tras una suelta para que la siguiente carga termine al cumplirse [intervalTicks]. */
	fun drawDelay(intervalTicks: Int): Int = intervalTicks.coerceAtLeast(DRAW_TICKS) - DRAW_TICKS

	/**
	 * Daño base de la flecha para que el impacto haga de media [damage]. El juego multiplica la base por la velocidad
	 * al impactar (1,6 al salir) y redondea hacia arriba, lo que suma medio punto de media: se resta antes de dividir.
	 * Nunca baja de medio punto de impacto.
	 */
	fun arrowBaseDamage(damage: Double, speed: Double = 1.6): Double = (damage - 0.5).coerceAtLeast(0.5) / speed
}
