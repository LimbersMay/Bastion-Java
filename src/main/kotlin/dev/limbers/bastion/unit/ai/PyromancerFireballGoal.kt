package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.core.unit.Ranged
import dev.limbers.bastion.unit.Pyromancy
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet

/**
 * Lanzar la bola de fuego del pirómano aliado (`AllyBolt`). Con un enemigo vivo a su alcance (3D; mayor tras la
 * brecha), a la vista y con la línea de la bola libre de bloques y de aliados (`Pyromancy.canHit`), se para, lo mira,
 * carga [CHARGE_TICKS] como el Ghast y suelta. Entre sueltas espera lo que diga la ficha: de 3 a 4 s, contando la
 * carga (la misma cuenta que el arco, `ArcherTiming`: la carga del Ghast dura lo mismo que tensar un arco).
 *
 * Perder el tiro o cambiar de blanco a mitad de carga la cancela, pero no adelanta la siguiente suelta: la espera
 * desde la última sigue corriendo.
 * No persigue: sin tiro, hacen su trabajo las otras tareas (volver al puesto).
 */
class PyromancerFireballGoal(private val caster: SiegeUnit) : Goal() {
	/** La ficha de disparo, leída al usarla (el juego crea las tareas antes de que la criatura tenga su ficha). */
	private val ranged: Ranged get() = caster.unit.ranged ?: error("${caster.unit.id} no tiene ficha de disparo")

	/**
	 * Tick (de la criatura) desde el que puede empezar a cargar: la última suelta más el intervalo menos la carga. Se
	 * cuenta con el reloj y no con un contador de la tarea, para que la espera siga corriendo aunque se quede sin tiro.
	 */
	private var readyAt = 0

	/** Tick en que empezó a cargar; -1, sin cargar. */
	private var chargeStart = -1

	/** A quién va la carga: si el director le da otro blanco, empieza otra vez. */
	private var chargeTarget: LivingEntity? = null

	/** Sueltas, para las pruebas y el registro. */
	var shots = 0
		private set

	/** Último cálculo de la línea de la bola: a quién, en qué tick y si llegaba. */
	private var checkedTarget: LivingEntity? = null
	private var checkedAt = 0
	private var clear = false

	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	/** Alcance de ahora: el de la ficha, o el de tras la brecha si la batalla ya la tiene. */
	private fun radius(): Double = ranged.radius(caster.battle?.breached == true)

	private fun inRange(target: LivingEntity) = caster.distanceToSqr(target) <= radius().let { it * it }

	/** Tiene a quién disparar. La línea se mira como mucho cada [ArcherBowGoal.RECHECK_TICKS] con el mismo blanco. */
	fun hasShot(): Boolean {
		val target = caster.target ?: return false
		if (!target.isAlive || !inRange(target)) return false
		if (target !== checkedTarget || caster.tickCount - checkedAt >= ArcherBowGoal.RECHECK_TICKS) {
			checkedTarget = target
			checkedAt = caster.tickCount
			clear = Pyromancy.canHit(caster, target)
		}
		return clear
	}

	override fun canUse(): Boolean = hasShot()

	override fun canContinueToUse(): Boolean = hasShot()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		caster.navigation.stop()
	}

	/** Sin tiro se cancela la carga; la espera desde la última suelta sigue corriendo (`readyAt`). */
	override fun stop() {
		chargeStart = -1
		chargeTarget = null
		caster.isAggressive = false
	}

	override fun tick() {
		val target = caster.target ?: return
		caster.navigation.stop()
		caster.lookControl.setLookAt(target, 30f, 30f)
		val now = caster.tickCount
		if (chargeStart >= 0 && target !== chargeTarget) chargeStart = -1
		if (chargeStart < 0) {
			if (now < readyAt) return
			chargeStart = now
			chargeTarget = target
			caster.isAggressive = true
		}
		if (now - chargeStart < CHARGE_TICKS) return
		chargeStart = -1
		chargeTarget = null
		caster.isAggressive = false
		// Al soltar se mira otra vez, sin la caché: alguien puede haberse cruzado en los últimos ticks.
		if (!target.isAlive || !inRange(target) || !Pyromancy.canHit(caster, target)) {
			clear = false
			checkedAt = caster.tickCount
			return
		}
		Pyromancy.shoot(caster, target) ?: return
		shots++
		readyAt = now + ArcherTiming.drawDelay(ArcherTiming.intervalTicks(ranged, caster.random.nextDouble()))
	}

	companion object {
		/** Carga antes de soltar, la del Ghast (`Ghast.GhastShootFireballGoal`: suelta a los 20 ticks). */
		const val CHARGE_TICKS = ArcherTiming.DRAW_TICKS
	}
}
