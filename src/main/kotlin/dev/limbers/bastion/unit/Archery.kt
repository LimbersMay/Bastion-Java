package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.core.unit.Ranged
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.core.unit.Variation
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.entity.projectile.ProjectileUtil
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.sqrt

/**
 * Los arqueros: una flecha de verdad del juego, lanzada como la lanza el esqueleto (`AbstractSkeleton.performRangedAttack`):
 * misma trayectoria, misma velocidad (1,6) y misma dispersión según la dificultad. La flecha choca con bloques y con
 * quien se cruce en su camino.
 */
object Archery {
	/** Flechas paradas por fuego amigo desde que arrancó el servidor, para las pruebas. */
	var friendlyStops = 0L
		private set

	/**
	 * Suelta una flecha hacia `target` con la potencia del arco tensado `power` (0 a 1). El daño es el de la ficha ±10 %
	 * (como los golpes), calibrado para que el impacto haga esos puntos: el juego multiplica el daño base por la
	 * velocidad de la flecha.
	 */
	fun shoot(archer: SiegeUnit, ranged: Ranged, target: LivingEntity, power: Float): AbstractArrow? {
		val level = archer.level() as? ServerLevel ?: return null
		val bow = archer.mainHandItem
		val projectile = ItemStack(Items.ARROW)
		val arrow = ProjectileUtil.getMobArrow(archer, projectile, power, bow)
		// El bando va en la flecha: si el arquero desaparece con ella en el aire, el fuego amigo sigue sabiendo de quién es.
		arrow.addTag(SIDE_TAG + archer.unit.side.name)
		arrow.setBaseDamage(ArcherTiming.arrowBaseDamage(Variation.roll(ranged.damage, archer.random.nextDouble())))
		val dx = target.x - archer.x
		val dy = target.getY(1.0 / 3.0) - arrow.y
		val dz = target.z - archer.z
		val horizontal = sqrt(dx * dx + dz * dz)
		val uncertainty = (14 - level.difficulty.id * 4).toFloat()
		Projectile.spawnProjectileUsingShoot(arrow, level, projectile, dx, dy + horizontal * 0.2, dz, SPEED.toFloat(), uncertainty)
		archer.playSound(SoundEvents.SKELETON_SHOOT, 1.0f, 1.0f / (archer.random.nextFloat() * 0.4f + 0.8f))
		return arrow
	}

	/**
	 * Si una flecha soltada ahora hacia `target` le llegaría: a la vista y sin bloques en la curva. Se sigue la flecha
	 * paso a paso como la mueve el juego (`AbstractArrow.tick`: avanza, choca con lo sólido, frena ×0,99 y cae 0,05 por
	 * tick), sin la dispersión. Ver a alguien por una aspillera no basta: la flecha sube y puede dar en el dintel.
	 */
	fun canHit(archer: SiegeUnit, target: LivingEntity): Boolean {
		if (!archer.sensing.hasLineOfSight(target)) return false
		val level = archer.level()
		var pos = Vec3(archer.x, archer.eyeY - 0.1, archer.z)
		val dx = target.x - pos.x
		val dz = target.z - pos.z
		val dy = target.getY(1.0 / 3.0) - pos.y
		var velocity = Vec3(dx, dy + sqrt(dx * dx + dz * dz) * 0.2, dz).normalize().scale(SPEED)
		// El juego da a una criatura si la flecha pasa a 0,3 o menos de su caja (`ProjectileUtil.getEntityHitResult`).
		val box = target.boundingBox.inflate(0.3)
		repeat(MAX_FLIGHT_TICKS) {
			val next = pos.add(velocity)
			val hit = level.clip(ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, archer))
			val end = if (hit.type == HitResult.Type.MISS) next else hit.location
			if (box.contains(pos) || box.clip(pos, end).isPresent) return true
			if (hit.type != HitResult.Type.MISS) return false
			pos = next
			velocity = velocity.scale(0.99).add(0.0, -0.05, 0.0)
		}
		return false
	}

	/** Velocidad de la flecha al salir, la del esqueleto. */
	private const val SPEED = 1.6

	/** Ticks de vuelo que se siguen: de sobra para 24 bloques (unos 16). */
	private const val MAX_FLIGHT_TICKS = 40

	/** Vida (con absorción) de quien recibe una flecha de arquero, de ALLOW_DAMAGE a AFTER_DAMAGE del mismo impacto. */
	private val healthBefore = HashMap<Int, Float>()

	/** Prefijo de la etiqueta con el bando del arquero en sus flechas (`Entity.addTag`). */
	private const val SIDE_TAG = "bastion.side."

	/** El bando de una flecha de arquero de Bastion; nulo si es de otro (un jugador, un esqueleto). */
	private fun sideOfArrow(arrow: AbstractArrow): Side? =
		arrow.entityTags().firstOrNull { it.startsWith(SIDE_TAG) }?.let { tag -> Side.entries.firstOrNull { it.name == tag.removePrefix(SIDE_TAG) } }

	/** El bando de una criatura para el fuego amigo: los jugadores van con los aliados. */
	private fun sideOf(entity: LivingEntity): Side? = when (entity) {
		is SiegeUnit -> entity.unit.side
		is Player -> Side.ALLY
		else -> null
	}

	/**
	 * Fuego amigo (decisión de Limbers, 2026-12-06): la flecha de un arquero que da a alguien de su bando (tropas o, si
	 * es aliado, el jugador) se para sin herir. La flecha choca de verdad y protege a quien estuviera detrás; solo se
	 * le quita el daño. Es una pequeña trampa aceptada: evita perder vidas por cruzarse delante del propio arquero.
	 */
	fun register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register { victim, source, _ ->
			val arrow = source.directEntity as? AbstractArrow ?: return@register true
			val side = sideOfArrow(arrow) ?: return@register true
			if (sideOf(victim) != side) {
				// Vida antes del impacto: lo que quita de verdad (tras armadura y encantamientos) se mira en AFTER_DAMAGE.
				healthBefore[victim.id] = victim.health + victim.absorptionAmount
				return@register true
			}
			// Sin daño, el juego haría rebotar la flecha: se retira en el choque.
			arrow.discard()
			friendlyStops++
			false
		}
		// Lo que hace cada flecha del arquero invasor, para saber si su fuego sirve (`ArcherAdvance`). El impacto mortal
		// no pasa por AFTER_DAMAGE: va por AFTER_DEATH.
		ServerLivingEntityEvents.AFTER_DAMAGE.register { victim, source, _, _, _ ->
			val arrow = source.directEntity as? AbstractArrow ?: return@register
			val before = healthBefore.remove(victim.id) ?: return@register
			val lost = (before - victim.health - victim.absorptionAmount).toDouble()
			if (lost > 0) (source.entity as? InvaderArcher)?.advance?.hit(arrow.id, lost)
		}
		ServerLivingEntityEvents.AFTER_DEATH.register { _, source ->
			val arrow = source.directEntity as? AbstractArrow ?: return@register
			(source.entity as? InvaderArcher)?.advance?.killed(arrow.id)
		}
	}
}
