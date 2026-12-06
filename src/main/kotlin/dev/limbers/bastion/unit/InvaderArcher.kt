package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.ApproachGateGoal
import dev.limbers.bastion.unit.ai.ArcherBowGoal
import dev.limbers.bastion.unit.ai.FlowFieldGoal
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.level.Level

/**
 * Arquero invasor: avanza con la oleada mientras no tiene tiro (siguiendo el campo de flujo o, con la puerta cerrada,
 * andando hasta delante de ella) y, en cuanto ve un enemigo a su alcance, se para y dispara. Si lo pierde, sigue
 * avanzando. No pica ni pone escaleras.
 */
class InvaderArcher(type: EntityType<out InvaderArcher>, level: Level, unit: UnitDef) : Invader(type, level, unit) {
	/** Su arco. `lateinit` sin valor inicial: `registerGoals` se llama desde el constructor del juego. */
	lateinit var bow: ArcherBowGoal
		private set

	override fun registerGoals() {
		bow = ArcherBowGoal(this)
		goalSelector.addGoal(0, FloatGoal(this))
		goalSelector.addGoal(1, bow)
		goalSelector.addGoal(3, FlowFieldGoal(this) { bow.hasShot() })
		goalSelector.addGoal(4, ApproachGateGoal(this) { bow.hasShot() })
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
