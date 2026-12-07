package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.core.unit.Ranged
import dev.limbers.bastion.unit.Archery
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.item.BowItem
import java.util.EnumSet

/**
 * Disparar con arco, para los dos bandos. Con un enemigo vivo a su alcance (distancia 3D de la ficha), a la vista y
 * con la curva de la flecha libre de bloques, se para, lo mira, tensa el arco 20 ticks como un jugador o un esqueleto y suelta. Entre sueltas espera lo que diga la
 * ficha (`ArcherTiming`): de 1,5 a 2 s el aliado, de 2 a 3 s el invasor, contando la tensión.
 *
 * No persigue ni se aparta: si el enemigo sale de su alcance o de su vista, deja el arco y hacen su trabajo las otras
 * tareas (volver al puesto, seguir el campo de flujo). Perder la vista a mitad de tensión la cancela.
 */
class ArcherBowGoal(
	private val archer: SiegeUnit,
	/** Si ahora le toca disparar (el arquero invasor deja el arco al entrar andando: `ArcherAdvance`). */
	private val allowed: () -> Boolean = { true },
) : Goal() {
	/**
	 * La ficha de disparo. Se lee al usarla, no al crear la tarea: el juego crea las tareas desde el constructor de la
	 * criatura, antes de que tenga su ficha.
	 */
	private val ranged: Ranged get() = archer.unit.ranged ?: error("${archer.unit.id} no tiene ficha de disparo")

	/** Ticks que faltan para empezar a tensar. La primera flecha exige una tensión entera. */
	private var cooldown = 0

	/** Sueltas, para las pruebas y el registro. */
	var shots = 0
		private set

	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	/** Último cálculo de la curva de la flecha (`Archery.canHit`): a quién, en qué tick y si llegaba. */
	private var checkedTarget: LivingEntity? = null
	private var checkedAt = 0
	private var canHit = false

	/**
	 * Tiene a quién disparar: enemigo vivo, a su alcance, a la vista y sin bloques en la curva de la flecha. La curva se
	 * calcula como mucho cada [RECHECK_TICKS] con el mismo blanco: varias tareas preguntan en el mismo tick.
	 */
	fun hasShot(): Boolean {
		if (!allowed()) return false
		val target = archer.target ?: return false
		if (!target.isAlive || !inRange(target)) return false
		if (target !== checkedTarget || archer.tickCount - checkedAt >= RECHECK_TICKS) {
			checkedTarget = target
			checkedAt = archer.tickCount
			canHit = Archery.canHit(archer, target)
		}
		return canHit
	}

	private fun inRange(target: LivingEntity) = archer.distanceToSqr(target) <= ranged.radius * ranged.radius

	override fun canUse(): Boolean = hasShot()

	override fun canContinueToUse(): Boolean = hasShot()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		archer.navigation.stop()
	}

	override fun stop() {
		archer.stopUsingItem()
	}

	override fun tick() {
		val target = archer.target ?: return
		archer.navigation.stop()
		archer.lookControl.setLookAt(target, 30f, 30f)
		if (!archer.isUsingItem) {
			if (cooldown > 0) cooldown--
			if (cooldown <= 0) archer.startUsingItem(InteractionHand.MAIN_HAND)
			return
		}
		val drawn = archer.ticksUsingItem
		if (drawn >= ArcherTiming.DRAW_TICKS) {
			archer.stopUsingItem()
			// Al soltar se mira otra vez, sin la caché: la aspillera puede haberse tapado en los últimos ticks. Sin tiro,
			// baja el arco sin flecha y vuelve a tensar.
			if (!target.isAlive || !inRange(target) || !Archery.canHit(archer, target)) {
				canHit = false
				checkedAt = archer.tickCount
				return
			}
			val arrow = Archery.shoot(archer, ranged, target, BowItem.getPowerForTime(drawn)) ?: return
			archer.battle?.archerShot(archer, target, arrow.id)
			shots++
			cooldown = ArcherTiming.drawDelay(ArcherTiming.intervalTicks(ranged, archer.random.nextDouble()))
		}
	}

	companion object {
		/** Cada cuántos ticks se vuelve a calcular la curva de la flecha con el mismo blanco. */
		const val RECHECK_TICKS = 5
	}
}
