package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.core.route.Cell
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet
import kotlin.math.floor

/**
 * Avanza siguiendo el campo de flujo de su batalla: mira la flecha de su casilla y anda hacia la siguiente. No calcula
 * ninguna ruta: por eso 200 unidades cuestan casi lo mismo que una. Solo cuando no está peleando (`engaged`).
 */
class FlowFieldGoal(
	private val unit: SiegeUnit,
	/** Si está ocupado peleando: entonces no avanza. El soldado, con enemigo; el arquero, solo si tiene tiro. */
	private val engaged: () -> Boolean = { unit.target?.isAlive == true },
) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	private fun nextCell(): Cell? {
		val flow = unit.battle?.flow ?: return null
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		// Si está en el aire (saltando o cayendo), mira también la casilla de debajo.
		val here = listOf(y, y - 1, y + 1).firstOrNull { flow.distance(x, it, z) >= 0 } ?: return null
		val next = flow.next(x, here, z) ?: return null
		// Mira una casilla más allá si sigue al mismo nivel y en la misma dirección: avanza más recto, sin zigzag de
		// casilla en casilla. Si el segundo paso gira, no: recortaría la esquina (así caía al arroyo en Stonehill).
		val after = flow.next(next.x, next.y, next.z) ?: return next
		val straight = after.x - next.x == next.x - x && after.z - next.z == next.z - z
		return if (straight && after.y == here && next.y == here) after else next
	}

	override fun canUse(): Boolean = unit.battle != null && !engaged() && nextCell() != null

	override fun canContinueToUse(): Boolean = canUse()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		unit.navigation.stop()
	}

	override fun tick() {
		val next = nextCell() ?: return
		unit.moveControl.setWantedPosition(next.x + 0.5, next.y.toDouble(), next.z + 0.5, 1.0)
	}
}
