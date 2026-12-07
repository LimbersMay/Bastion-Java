package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.ArcherBowGoal
import dev.limbers.bastion.unit.ai.ReturnToPostGoal
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level

/**
 * Arquero aliado: guarda su puesto en lo alto (la muralla, la torre) y dispara desde allí a los invasores que ve a su
 * alcance, aunque estén justo debajo. No baja a pelear ni persigue por las escaleras; si un golpe lo aparta, vuelve
 * andando a su puesto antes de seguir disparando.
 */
class AllyArcher(type: EntityType<out AllyArcher>, level: Level, unit: UnitDef) : Defender(type, level, unit) {
	/** Su arco. `lateinit` sin valor inicial: `registerGoals` se llama desde el constructor del juego. */
	lateinit var bow: ArcherBowGoal
		private set

	override fun registerGoals() {
		bow = ArcherBowGoal(this)
		goalSelector.addGoal(0, FloatGoal(this))
		goalSelector.addGoal(1, ReturnToPostGoal(this) { post })
		goalSelector.addGoal(2, bow)
		goalSelector.addGoal(7, LookAtPlayerGoal(this, Player::class.java, 8f))
		goalSelector.addGoal(8, RandomLookAroundGoal(this))
		targetSelector.addGoal(1, HurtByTargetGoal(this))
		// En una batalla el enemigo lo asigna el director; fuera de ella, busca al invasor que ve.
		targetSelector.addGoal(2, object : NearestAttackableTargetGoal<Invader>(this, Invader::class.java, true) {
			override fun canUse() = battle == null && super.canUse()
		})
	}

	companion object {
		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = (unit.ranged?.radius ?: 24.0) + 8.0)
	}
}
