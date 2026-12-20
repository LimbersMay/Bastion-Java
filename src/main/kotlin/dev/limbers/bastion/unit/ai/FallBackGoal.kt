package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.Defender
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet

/**
 * El repliegue por la moral (docs/planes/moral.md), y la orden de retirada del jugador (docs/planes/ordenes-y-cuerno.md):
 * el aliado corre él mismo, por su camino, a su casilla del patio o de
 * la torre (`Defender.fallBackTo`, que pone `game.DefenseLines`). No se para a pelear: al invasor que tenga al alcance del
 * brazo y a la vista le da un tajo al pasar (en Bedrock respondía solo al enemigo a 5 bloques). Al llegar, defiende esa
 * casilla como su puesto; si a los 45 s no ha llegado (más, si va a otro lugar: `Defender.fallBackLimit`), se queda donde está y pelea (como en Bedrock).
 */
class FallBackGoal(private val guard: Defender) : Goal() {
	private var repathIn = 0
	private var attackIn = 0

	/** Lo más cerca que ha estado de su casilla y cuándo se acercó por última vez: para ver si se ha atascado. */
	private var bestDistance = Double.MAX_VALUE
	private var improvedAt = 0

	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	override fun canUse(): Boolean = guard.fallBackTo != null

	override fun canContinueToUse(): Boolean = canUse()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		repathIn = 0
		bestDistance = Double.MAX_VALUE
		improvedAt = guard.tickCount
	}

	override fun stop() {
		guard.navigation.stop()
	}

	override fun tick() {
		val spot = guard.fallBackTo ?: return
		val x = spot.x + 0.5
		val z = spot.z + 0.5
		if (guard.distanceToSqr(x, spot.y.toDouble(), z) <= ARRIVED * ARRIVED) {
			guard.fallBackTo = null
			return
		}
		if (guard.tickCount - guard.fallBackStart >= guard.fallBackLimit) {
			Bastion.LOGGER.info("[bastion] Moral: el aliado ${guard.id} no ha llegado a ${spot.toShortString()} en ${guard.fallBackLimit / 20} s; se queda en ${guard.blockPosition().toShortString()}")
			// Su puesto de antes, para volver a él en el descanso (`DefenseLines.recall`).
			if (guard.homePost == null) guard.homePost = guard.post
			guard.post = guard.blockPosition()
			guard.fallBackTo = null
			return
		}
		val distance = guard.distanceToSqr(x, spot.y.toDouble(), z)
		if (distance < bestDistance - 1.0) {
			bestDistance = distance
			improvedAt = guard.tickCount
		}
		// Sin acercarse en 3 s, el camino del juego le hace empujar contra algo: unos pasos por el campo de andar. En la
		// torre de Stonehill, la barandilla de trampillas abiertas de la escalera del piso 3, que el buscador cree que se
		// puede cruzar (docs/planes/torre-por-pisos.md).
		val stuck = guard.tickCount - improvedAt >= STUCK_TICKS
		if (--repathIn <= 0) {
			repathIn = REPATH_TICKS
			// Con el campo de andar si el camino del juego no llega (la torre de Stonehill, `WalkTo`).
			if (WalkTo.start(guard, spot, RUN_SPEED, preferFlow = stuck) && stuck) improvedAt = guard.tickCount - STUCK_TICKS / 2
		}
		strikeInPassing()
	}

	/** Un tajo al invasor que tenga al alcance del brazo y a la vista, sin pararse: un golpe por segundo, como `MeleeAttackGoal`. */
	private fun strikeInPassing() {
		if (attackIn > 0) {
			attackIn--
			return
		}
		val level = guard.level() as? ServerLevel ?: return
		val grid = guard.battle?.invaderGrid ?: return
		val enemy = grid.nearest(guard.x, guard.z, REACH) { it.isAlive && guard.isWithinMeleeAttackRange(it) && guard.sensing.hasLineOfSight(it) } ?: return
		guard.lookControl.setLookAt(enemy, 30f, 30f)
		guard.swingForAttack(InteractionHand.MAIN_HAND)
		guard.doHurtTarget(level, enemy)
		attackIn = SortieGoal.ATTACK_TICKS
	}

	companion object {
		/** A esta distancia de su casilla ya ha llegado (la de `ReturnToPostGoal`). */
		const val ARRIVED = 1.5

		/** Si a los 45 s no ha llegado, se queda donde está (Bedrock, `RETREAT_MAX_TICKS`). */
		const val MAX_TICKS = 45 * 20

		/** Corre: la velocidad de un jugador al correr, +30 % (el sprint del juego). */
		const val RUN_SPEED = 1.3

		/** Cada cuánto se vuelve a pedir ruta. */
		const val REPATH_TICKS = 20

		/** Sin acercarse a su casilla en tanto tiempo (3 s), está atascado. */
		const val STUCK_TICKS = 60

		/** Dónde se buscan invasores para el tajo al pasar (en horizontal); el alcance lo decide el juego. */
		const val REACH = 4.0
	}
}
