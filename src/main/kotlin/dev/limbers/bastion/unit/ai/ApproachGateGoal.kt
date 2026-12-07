package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.unit.Invader
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet

/**
 * Acercarse a la puerta por fuera cuando el campo de flujo no llega (puerta cerrada), para el arquero y el mago
 * invasores: anda con la navegación del juego hasta su destino (`Invader.destination`, delante de la puerta) y espera
 * allí a tener tiro. No pica: con un arco en la mano no abre muros. Si no encuentra camino, lo vuelve a intentar al rato.
 *
 * En una partida es el último recurso: lo normal es que suban siguiendo el campo de acercamiento
 * (`Battle.approachFlow`, con `FlowFieldGoal`, que va antes), sin buscar ruta. Esta tarea solo anda si ese campo no
 * existe o no llega a donde están.
 */
class ApproachGateGoal(private val invader: Invader, private val engaged: () -> Boolean) : Goal() {
	private var retryIn = 0

	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	private fun wanted(): Boolean {
		val battle = invader.battle ?: return false
		val dest = invader.destination ?: return false
		if (engaged() || battle.flowReaches(invader)) return false
		return invader.distanceToSqr(dest) > ARRIVED * ARRIVED
	}

	override fun canUse(): Boolean {
		if (retryIn > 0) {
			retryIn--
			return false
		}
		return wanted()
	}

	override fun canContinueToUse(): Boolean = wanted() && !invader.navigation.isDone

	override fun start() {
		val dest = invader.destination ?: return
		if (!invader.navigation.moveTo(dest.x, dest.y, dest.z, 1.0)) retryIn = RETRY_TICKS
	}

	override fun stop() {
		invader.navigation.stop()
	}

	companion object {
		/** A esta distancia del destino ya ha llegado. */
		const val ARRIVED = 2.0

		/** Pausa antes de volver a buscar camino si no lo encontró. */
		const val RETRY_TICKS = 40
	}
}
