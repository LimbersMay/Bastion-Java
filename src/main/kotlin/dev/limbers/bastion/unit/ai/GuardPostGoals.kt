package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.game.GuardSortie
import dev.limbers.bastion.unit.Defender
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.PathfinderMob
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal
import java.util.EnumSet

/*
 * Defender un puesto, como los puestos de Bedrock (`postLogic`): el defensor pelea con quien llegue a su puesto,
 * pero no lo persigue por los muros. Sin puesto (`post()` nulo), pelea como cualquier criatura.
 */

/** Ataque cuerpo a cuerpo solo contra quien esté a `radius` bloques del puesto. */
class GuardPostMeleeGoal(
	private val guard: PathfinderMob,
	private val post: () -> BlockPos?,
	private val radius: () -> Double,
) : MeleeAttackGoal(guard, 1.0, true) {
	private fun targetNearPost(): Boolean {
		val p = post() ?: return true
		val target = guard.target ?: return false
		val r = radius()
		return target.distanceToSqr(p.x + 0.5, p.y.toDouble(), p.z + 0.5) <= r * r
	}

	override fun canUse(): Boolean = targetNearPost() && super.canUse()

	override fun canContinueToUse(): Boolean = targetNearPost() && super.canContinueToUse()
}

/** Vuelve a su puesto si se ha apartado más de un bloque y medio. */
class ReturnToPostGoal(private val mob: PathfinderMob, private val post: () -> BlockPos?) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	private fun away(): Boolean {
		val p = post() ?: return false
		return mob.distanceToSqr(p.x + 0.5, p.y.toDouble(), p.z + 0.5) > 1.5 * 1.5
	}

	override fun canUse(): Boolean = away()

	override fun canContinueToUse(): Boolean = away() && !mob.navigation.isDone

	override fun start() {
		val p = post() ?: return
		// Con el campo de andar si el camino del juego no llega: un refuerzo que va a la torre, un replegado que vuelve de
		// ella en el descanso (`WalkTo`).
		WalkTo.start(mob, p, 1.0)
	}
}

/**
 * La salida de la guardia (`GuardSortie`): el soldado va andando a por el tirador que le asignó el director y le pega
 * como `MeleeAttackGoal` (alcance, vista y un golpe por segundo). Solo con una ruta completa cuyos pasos queden a
 * [GuardSortie.MAX_DISTANCE] bloques o menos de su puesto; si no la hay, deja la salida y vuelve.
 */
class SortieGoal(private val guard: Defender) : Goal() {
	private var repathIn = 0
	private var attackIn = 0

	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	override fun canUse(): Boolean = guard.sortieTarget?.isAlive == true

	override fun canContinueToUse(): Boolean = canUse()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		repathIn = 0
	}

	override fun stop() {
		guard.navigation.stop()
	}

	override fun tick() {
		val target = guard.sortieTarget ?: return
		guard.lookControl.setLookAt(target, 30f, 30f)
		if (--repathIn <= 0) {
			repathIn = REPATH_TICKS
			if (!follow(target)) {
				guard.sortieTarget = null
				return
			}
		}
		if (attackIn > 0) attackIn--
		val level = guard.level() as? ServerLevel ?: return
		if (attackIn <= 0 && guard.isWithinMeleeAttackRange(target) && guard.sensing.hasLineOfSight(target)) {
			guard.swingForAttack(InteractionHand.MAIN_HAND)
			guard.doHurtTarget(level, target)
			attackIn = ATTACK_TICKS
		}
	}

	/** Pide ruta hasta el tirador y la sigue si es completa y no se aleja demasiado del puesto. */
	private fun follow(target: net.minecraft.world.entity.LivingEntity): Boolean {
		val post = guard.post ?: return false
		val path = guard.navigation.createPath(target, 0) ?: return false
		if (!path.canReach()) return false
		val max = GuardSortie.MAX_DISTANCE * GuardSortie.MAX_DISTANCE
		for (i in 0 until path.nodeCount) {
			val n = path.getNode(i)
			val dx = n.x - post.x
			val dy = n.y - post.y
			val dz = n.z - post.z
			if ((dx * dx + dy * dy + dz * dz).toDouble() > max) return false
		}
		return guard.navigation.moveTo(path, 1.0)
	}

	companion object {
		/** Cada cuánto se vuelve a pedir ruta (el tirador se mueve). */
		const val REPATH_TICKS = 20

		/** Ticks entre golpes, los de `MeleeAttackGoal`. */
		const val ATTACK_TICKS = 20
	}
}
