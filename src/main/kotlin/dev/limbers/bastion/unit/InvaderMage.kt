package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.ApproachGateGoal
import dev.limbers.bastion.unit.ai.FlowFieldGoal
import dev.limbers.bastion.unit.ai.MageBoltGoal
import dev.limbers.bastion.unit.ai.ShoreEscapeGoal
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.level.Level

/**
 * Mago invasor (docs/planes/muro-y-magos.md): con la puerta cerrada se acerca a ella y le lanza su proyectil arcano
 * (`ArcaneBolt`) hasta abrir brecha; con la puerta abierta avanza con la oleada y dispara a los defensores que tiene a
 * tiro. No pica ni pone escaleras, y no pelea cuerpo a cuerpo: sigue disparando aunque lo tenga encima (su explosión
 * no le hiere), como en Bedrock.
 */
class InvaderMage(type: EntityType<out InvaderMage>, level: Level, unit: UnitDef) : Invader(type, level, unit) {
	/** Su proyectil. `lateinit` sin valor inicial: `registerGoals` se llama desde el constructor del juego. */
	lateinit var bolt: MageBoltGoal
		private set

	/** Su salida del agua (`lateinit` por lo mismo que `bolt`). */
	lateinit var shore: ShoreEscapeGoal
		private set

	/** Atrapado: atascado en el agua y ya ha probado todas las orillas a su alcance. */
	override val trapped: Boolean get() = water.stuck && shore.outOfExits

	override fun registerGoals() {
		bolt = MageBoltGoal(this)
		goalSelector.addGoal(0, FloatGoal(this))
		// Anda con la navegación del juego, como el arquero: si cae al agua y se atasca, lo primero es salir.
		shore = ShoreEscapeGoal(this)
		goalSelector.addGoal(1, shore)
		goalSelector.addGoal(2, bolt)
		goalSelector.addGoal(3, FlowFieldGoal(this) { bolt.hasShot() })
		goalSelector.addGoal(4, ApproachGateGoal(this) { bolt.hasShot() })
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
