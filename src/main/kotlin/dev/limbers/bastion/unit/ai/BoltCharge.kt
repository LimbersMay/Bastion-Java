package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.unit.SiegeUnit

/**
 * La cuenta de carga y de espera de quien lanza proyectiles (el pirómano aliado y el mago invasor): carga
 * [CHARGE_TICKS] como el Ghast antes de soltar, y entre sueltas espera el intervalo de su ficha contando la carga (la
 * misma cuenta que el arco, `ArcherTiming`: la carga del Ghast dura lo mismo que tensar un arco).
 *
 * La espera se cuenta con el reloj de la criatura y no con un contador de la tarea, para que siga corriendo aunque se
 * quede sin tiro: perder el tiro o cambiar de blanco cancela la carga, pero no adelanta la siguiente suelta.
 */
class BoltCharge(private val caster: SiegeUnit) {
	/** Tick (de la criatura) desde el que puede empezar a cargar: la última suelta más el intervalo menos la carga. */
	private var readyAt = 0

	/** Tick en que empezó a cargar; -1, sin cargar. */
	private var start = -1

	/** A qué va la carga (una criatura o un punto): si cambia, empieza otra vez. */
	private var aimedAt: Any? = null

	/**
	 * Un tick apuntando a `aim`. Devuelve `true` el tick en que la carga termina y toca soltar; quien llama mira
	 * entonces si aún tiene tiro y, si suelta, lo dice con [released].
	 */
	fun tick(aim: Any): Boolean {
		val now = caster.tickCount
		if (start >= 0 && aim != aimedAt) start = -1
		if (start < 0) {
			if (now < readyAt) return false
			start = now
			aimedAt = aim
			caster.isAggressive = true
		}
		if (now - start < CHARGE_TICKS) return false
		cancel()
		return true
	}

	/** Deja la carga a medias (sin tiro, o al soltar). La espera desde la última suelta sigue corriendo. */
	fun cancel() {
		start = -1
		aimedAt = null
		caster.isAggressive = false
	}

	/** Ha soltado: la siguiente carga terminará `intervalTicks` después de esta suelta. */
	fun released(intervalTicks: Int) {
		readyAt = caster.tickCount + ArcherTiming.drawDelay(intervalTicks)
	}

	companion object {
		/** Carga antes de soltar, la del Ghast (`Ghast.GhastShootFireballGoal`: suelta a los 20 ticks). */
		const val CHARGE_TICKS = ArcherTiming.DRAW_TICKS
	}
}
