package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.ArcherAdvance
import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.ApproachGateGoal
import dev.limbers.bastion.unit.ai.ArcherBowGoal
import dev.limbers.bastion.unit.ai.FlowFieldGoal
import dev.limbers.bastion.unit.ai.ShoreEscapeGoal
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3

/**
 * Arquero invasor: avanza con la oleada mientras no tiene tiro (siguiendo el campo de flujo o, con la puerta cerrada,
 * andando hasta delante de ella) y, en cuanto ve un enemigo a su alcance, se para y dispara. Si lo pierde, sigue
 * avanzando. No pica ni pone escaleras. Sin escolta y con fuego ineficaz deja el arco y entra andando; dentro pelea
 * cuerpo a cuerpo con el golpe de su ficha (`ArcherAdvance`, lo lleva el director).
 */
class InvaderArcher(type: EntityType<out InvaderArcher>, level: Level, unit: UnitDef) : Invader(type, level, unit) {
	/** Su arco. `lateinit` sin valor inicial: `registerGoals` se llama desde el constructor del juego. */
	lateinit var bow: ArcherBowGoal
		private set

	/** Su salida del agua (`lateinit` por lo mismo que `bow`). */
	lateinit var shore: ShoreEscapeGoal
		private set

	/** Atrapado: atascado en el agua y ya ha probado todas las orillas a su alcance. */
	override val trapped: Boolean get() = water.stuck && shore.outOfExits

	/** Si apoya desde fuera, entra andando o pelea dentro. */
	val advance = ArcherAdvance()

	/** La puerta por la que entra: el punto de fuera y el de dentro (lo pone la partida). Nula: no hay puerta. */
	var gate: Pair<Vec3, Vec3>? = null

	private val inside: Boolean get() = advance.state == ArcherAdvance.State.INSIDE

	/**
	 * Ha pasado la puerta: va más allá del punto de dentro, medido en la dirección de fuera a dentro (vale también si
	 * cruza por un lado del arco). Sin puerta, ya está dentro.
	 */
	fun pastGate(): Boolean {
		val (outside, inner) = gate ?: return true
		val dir = inner.subtract(outside)
		return position().subtract(outside).dot(dir) >= dir.lengthSqr()
	}

	/** Ocupado peleando: dentro, con un enemigo a la vista; fuera, con tiro. */
	private fun engaged(): Boolean = if (inside) target?.let { it.isAlive && sensing.hasLineOfSight(it) } == true else bow.hasShot()

	override fun registerGoals() {
		bow = ArcherBowGoal(this) { advance.state == ArcherAdvance.State.SUPPORT }
		goalSelector.addGoal(0, FloatGoal(this))
		addBoatGoals()
		// Atascado en el agua, lo primero es salir: antes que disparar o avanzar.
		shore = ShoreEscapeGoal(this)
		goalSelector.addGoal(1, shore)
		goalSelector.addGoal(2, bow)
		goalSelector.addGoal(3, object : MeleeAttackGoal(this, 1.0, true) {
			override fun canUse() = inside && super.canUse()
			override fun canContinueToUse() = inside && super.canContinueToUse()
		})
		goalSelector.addGoal(4, FlowFieldGoal(this) { engaged() })
		goalSelector.addGoal(5, ApproachGateGoal(this) { engaged() })
		goalSelector.addGoal(8, RandomLookAroundGoal(this))
		targetSelector.addGoal(1, HurtByTargetGoal(this))
		// En una batalla el enemigo lo asigna el director; fuera de ella, busca al defensor que ve.
		targetSelector.addGoal(2, object : NearestAttackableTargetGoal<Defender>(this, Defender::class.java, true) {
			override fun canUse() = battle == null && super.canUse()
		})
	}

	companion object {
		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = 48.0)
	}
}
