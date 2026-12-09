package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.PyromancerFireballGoal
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
 * Pirómano aliado (docs/planes/piromano.md): guarda su puesto y lanza desde allí su bola de fuego (`AllyBolt`) a los
 * invasores que ve, sin romper ni quemar el castillo. Como el arquero aliado, no baja a pelear ni sale con la guardia;
 * si un golpe lo aparta, vuelve andando a su puesto antes de seguir disparando. En el agua no se hunde (`FloatGoal`,
 * como el `behavior.float` de Bedrock).
 */
class AllyPyromancer(type: EntityType<out AllyPyromancer>, level: Level, unit: UnitDef) : Defender(type, level, unit) {
	/** Su bola de fuego. `lateinit`: `registerGoals` se llama desde el constructor del juego. */
	lateinit var fireball: PyromancerFireballGoal
		private set

	init {
		sallies = false
	}

	/** Carga su bola (`BoltCharge`): alza la vara y la llama le crece en la mano. */
	override val chargesShots: Boolean get() = true

	override fun registerGoals() {
		fireball = PyromancerFireballGoal(this)
		goalSelector.addGoal(0, FloatGoal(this))
		goalSelector.addGoal(1, ReturnToPostGoal(this) { post })
		goalSelector.addGoal(2, fireball)
		goalSelector.addGoal(7, LookAtPlayerGoal(this, Player::class.java, 8f))
		goalSelector.addGoal(8, RandomLookAroundGoal(this))
		// Si le pega un jugador no le responde: su bola no hiere a los aliados y gastaría las sueltas en él.
		targetSelector.addGoal(1, HurtByTargetGoal(this, Player::class.java))
		// En una batalla el enemigo lo asigna el director; fuera de ella, busca al invasor que ve.
		targetSelector.addGoal(2, object : NearestAttackableTargetGoal<Invader>(this, Invader::class.java, true) {
			override fun canUse() = battle == null && super.canUse()
		})
	}

	companion object {
		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = (unit.ranged?.breachRadius ?: 32.0) + 8.0)
	}
}
