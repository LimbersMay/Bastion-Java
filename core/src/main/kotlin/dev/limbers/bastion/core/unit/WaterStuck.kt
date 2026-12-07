package dev.limbers.bastion.core.unit

import kotlin.math.hypot

/**
 * Si una unidad está atascada en el agua: lleva [window] ticks en el agua sin alejarse [minGain] bloques en horizontal
 * del sitio donde empezó a contar (plan de Astra, docs/planes/arquero-arroyo.md). El vaivén de flotar (vertical) no
 * cuenta, ni empujar una orilla que no puede subir. Fuera del agua se olvida.
 *
 * Las cifras: 3 s, la escala con la que Bedrock detectaba que un nadador no avanzaba (`returnLogic.ts`) y la del
 * vigilante de atascos del soldado (`AssaultGoal.watchProgress`).
 */
class WaterStuck(private val window: Int = WINDOW, private val minGain: Double = MIN_GAIN) {
	private var anchorX = 0.0
	private var anchorZ = 0.0
	private var still = 0

	/** Ticks seguidos en el agua (para la red de seguridad de la oleada, `WaveStall`). */
	var waterTicks = 0
		private set

	/** Si está atascado (lo dice el último `update`). */
	var stuck = false
		private set

	/** Un tick más; devuelve si está atascado. */
	fun update(x: Double, z: Double, inWater: Boolean): Boolean {
		if (!inWater) {
			waterTicks = 0
			still = 0
			stuck = false
			return false
		}
		if (waterTicks++ == 0 || hypot(x - anchorX, z - anchorZ) >= minGain) {
			anchorX = x
			anchorZ = z
			still = 0
		} else {
			still++
		}
		stuck = still >= window
		return stuck
	}

	/** Empieza a contar de nuevo desde aquí (tras un intento de salida). */
	fun restart(x: Double, z: Double) {
		anchorX = x
		anchorZ = z
		still = 0
		stuck = false
	}

	companion object {
		const val WINDOW = 60
		const val MIN_GAIN = 1.0
	}
}
