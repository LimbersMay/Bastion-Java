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
 * carga como el Ghast y suelta. Entre sueltas espera lo que diga la ficha: de 3 a 4 s, contando la carga
 * (`BoltCharge`).
 *
 * Perder el tiro o cambiar de blanco a mitad de carga la cancela, pero no adelanta la siguiente suelta: la espera
 * desde la última sigue corriendo.
 * No persigue: sin tiro, hacen su trabajo las otras tareas (volver al puesto).
 */
class PyromancerFireballGoal(private val caster: SiegeUnit) : Goal() {
	/** La ficha de disparo, leída al usarla (el juego crea las tareas antes de que la criatura tenga su ficha). */
	private val ranged: Ranged get() = caster.unit.ranged ?: error("${caster.unit.id} no tiene ficha de disparo")

	private val charge = BoltCharge(caster)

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

	/** Sin tiro se cancela la carga; la espera desde la última suelta sigue corriendo. */
	override fun stop() = charge.cancel()

	override fun tick() {
		val target = caster.target ?: return
		caster.navigation.stop()
		caster.lookControl.setLookAt(target, 30f, 30f)
		if (!charge.tick(target)) return
		// Al soltar se mira otra vez, sin la caché: alguien puede haberse cruzado en los últimos ticks.
		if (!target.isAlive || !inRange(target) || !Pyromancy.canHit(caster, target)) {
			clear = false
			checkedAt = caster.tickCount
			return
		}
		Pyromancy.shoot(caster, target) ?: return
		shots++
		charge.released(ArcherTiming.intervalTicks(ranged, caster.random.nextDouble()))
	}

	companion object {
		/** Carga antes de soltar, la del Ghast. */
		const val CHARGE_TICKS = BoltCharge.CHARGE_TICKS
	}
}
