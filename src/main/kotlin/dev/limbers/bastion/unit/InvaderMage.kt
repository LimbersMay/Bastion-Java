package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.ApproachGateGoal
import dev.limbers.bastion.unit.ai.FlowFieldGoal
import dev.limbers.bastion.unit.ai.MageBoltGoal
import dev.limbers.bastion.unit.ai.ShoreEscapeGoal
import com.geckolib.animatable.GeoEntity
import com.geckolib.animatable.instance.AnimatableInstanceCache
import com.geckolib.animatable.manager.AnimatableManager
import com.geckolib.animation.AnimationController
import com.geckolib.animation.RawAnimation
import com.geckolib.animation.`object`.PlayState
import com.geckolib.util.GeckoLibUtil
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
 *
 * Tiene modelo y animaciones propios (GeckoLib, docs/planes/identidad-mago.md): anda o reposa, alza el bastón mientras
 * carga (`isAggressive`, que el juego ya manda al cliente) y lo bate al soltar (`release`, que dispara `ArcaneMagic`).
 */
class InvaderMage(type: EntityType<out InvaderMage>, level: Level, unit: UnitDef) : Invader(type, level, unit), GeoEntity {
	private val animations: AnimatableInstanceCache = GeckoLibUtil.createInstanceCache(this)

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

	override fun getAnimatableInstanceCache(): AnimatableInstanceCache = animations

	override fun registerControllers(controllers: AnimatableManager.ControllerRegistrar) {
		controllers.add(AnimationController<InvaderMage>("base") { it.setAndContinue(if (it.isMoving) WALK else IDLE) })
		controllers.add(AnimationController<InvaderMage>("crystal") { it.setAndContinue(CRYSTAL) })
		// El último: lo que anima (brazos, bastón) pisa a lo de `base` mientras carga o suelta.
		controllers.add(AnimationController<InvaderMage>(CAST_CONTROLLER) { if (it.animatable().isAggressive) it.setAndContinue(CHARGE) else PlayState.STOP }
			.triggerableAnim(RELEASE, CAST))
	}

	companion object {
		/** El controlador de la carga y el nombre de la animación de soltar, para `triggerAnim`. */
		const val CAST_CONTROLLER = "cast"
		const val RELEASE = "release"

		private val IDLE = RawAnimation.begin().thenLoop("misc.idle")
		private val WALK = RawAnimation.begin().thenLoop("move.walk")
		private val CRYSTAL = RawAnimation.begin().thenLoop("misc.crystal")
		private val CHARGE = RawAnimation.begin().thenPlayAndHold("attack.charge")
		private val CAST = RawAnimation.begin().thenPlay("attack.cast")

		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = 48.0)
	}
}
