package dev.limbers.bastion.unit

import com.geckolib.animatable.GeoEntity
import com.geckolib.animatable.instance.AnimatableInstanceCache
import com.geckolib.animatable.manager.AnimatableManager
import com.geckolib.animation.AnimationController
import com.geckolib.animation.RawAnimation
import com.geckolib.util.GeckoLibUtil
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.world.Debris
import dev.limbers.bastion.world.GateWalls
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Explosion
import net.minecraft.world.level.ExplosionDamageCalculator
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import java.util.Optional

/**
 * El proyectil arcano del mago invasor (`arcane_bolt` de Bedrock, docs/planes/muro-y-magos.md). Vuela recto a [SPEED]
 * bloques por tick (`Bolt`) y, al chocar:
 *
 * 1. Quita [DAMAGE] (daño de proyectil, antes de armadura) a la criatura que toca, si no es un invasor.
 * 2. **Muerde el muro de la puerta** (`GateWalls.bite`): el bloque tocado y sus 6 vecinos, solo los del muro. También
 *    si chocó con alguien pegado al muro, como en Bedrock.
 * 3. **Explota** con potencia [POWER], la de la bola del Ghast: hiere y empuja a los aliados y jugadores cercanos, pero
 *    **no rompe bloques ni prende fuego** (Limbers, 2026-12-06: en Bedrock rompía madera del castillo, y en Java el
 *    fuego se extiende por la madera). A los invasores no les hace daño, como en Bedrock, pero los empuja como a
 *    cualquiera: es lo que hace una explosión del juego.
 *
 * Se ve como un orbe arcano con esquirlas que giran (modelo propio de GeckoLib, docs/planes/identidad-mago.md) y deja
 * una estela morada: así se distingue de la bola aliada.
 */
class ArcaneBolt(type: EntityType<out ArcaneBolt>, level: Level) : Bolt(type, level), GeoEntity {
	private val animations: AnimatableInstanceCache = GeckoLibUtil.createInstanceCache(this)

	/**
	 * Los muros que muerde: los de la batalla de quien lo lanzó. No se guarda con el mundo: un proyectil que sobreviva
	 * a una recarga explota sin morder.
	 */
	var walls: GateWalls? = null

	override fun getAnimatableInstanceCache(): AnimatableInstanceCache = animations

	override fun registerControllers(controllers: AnimatableManager.ControllerRegistrar) {
		controllers.add(AnimationController<ArcaneBolt>("spin") { it.setAndContinue(SPIN) })
	}

	/** La estela: polvo morado en vez del humo de las bolas del juego. */
	override fun getTrailParticle(): ParticleOptions = TRAIL

	override fun onHitEntity(hitResult: EntityHitResult) {
		super.onHitEntity(hitResult)
		val level = level() as? ServerLevel ?: return
		// Como la bola aliada: solo hiere a criaturas del otro bando (ni cristales del End, ni cuadros, ni soportes).
		val victim = hitResult.entity as? LivingEntity ?: return
		if (victim is ArmorStand || isInvader(victim)) return
		victim.hurtServer(level, damageSources().mobProjectile(this, getOwner() as? LivingEntity), DAMAGE)
	}

	override fun impact(level: ServerLevel, hitResult: HitResult) {
		val at = hitResult.location
		val block = if (hitResult is BlockHitResult) hitResult.blockPos else BlockPos.containing(at)
		walls?.bite(block, this)
		level.explode(this, damageSources().explosion(this, getOwner()), Blast, at.x, at.y, at.z, POWER, false, Level.ExplosionInteraction.NONE)
	}

	/**
	 * La explosión: sin bloques rotos, y sin herir a los invasores ni a lo que no es una criatura. El empuje es el del
	 * juego para todos, también para los invasores (una explosión empuja aunque no hiera), salvo para los escombros.
	 */
	private object Blast : ExplosionDamageCalculator() {
		/** Resistencia que corta cada rayo de la explosión en su primer paso. */
		private val SOLID: Optional<Float> = Optional.of(Float.MAX_VALUE)

		override fun shouldBlockExplode(explosion: Explosion, level: BlockGetter, pos: BlockPos, state: BlockState, power: Float): Boolean = false

		/**
		 * El juego lanza siempre sus 1.352 rayos para buscar qué bloques romper, aunque la explosión no rompa ninguno
		 * (`ServerExplosion.calculateExplodedPositions`): con resistencia infinita, cada rayo acaba en su primer paso. El
		 * daño y el empuje no usan estos rayos (`getSeenPercent`).
		 */
		override fun getBlockExplosionResistance(explosion: Explosion, level: BlockGetter, pos: BlockPos, state: BlockState, fluid: FluidState): Optional<Float> = SOLID

		override fun shouldDamageEntity(explosion: Explosion, entity: Entity): Boolean = entity is LivingEntity && entity !is ArmorStand && !isInvader(entity)

		/** A los escombros que acaba de arrancar no los empuja otra vez: ya salen con su velocidad (`Debris`). */
		override fun getKnockbackMultiplier(entity: Entity): Float = if (Debris.isDebris(entity)) 0f else super.getKnockbackMultiplier(entity)
	}

	companion object {
		private val SPIN = RawAnimation.begin().thenLoop("misc.idle")

		/** El color del cristal del bastón, algo más grande que el polvo de redstone. */
		private val TRAIL = DustParticleOptions(0xB04CFF, 1.4f)

		/** Daño al que toca, el del `arcane_bolt` de Bedrock. */
		const val DAMAGE = 6.0f

		/** Velocidad del `arcane_bolt` de Bedrock, en bloques por tick. */
		const val SPEED = 1.6

		/** Potencia de la explosión, la del `arcane_bolt` de Bedrock y la de la bola del Ghast. */
		const val POWER = 1.0f

		/** Del bando invasor: a ellos no les hace nada. */
		fun isInvader(entity: Entity): Boolean = entity is SiegeUnit && entity.unit.side == Side.INVADER
	}
}
