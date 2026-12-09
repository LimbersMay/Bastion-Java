package dev.limbers.bastion.unit

import dev.limbers.bastion.world.GateWalls
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/**
 * El disparo del mago invasor (`ArcaneBolt`): sale como todo proyectil recto (`BoltShot`). Contra una unidad apunta al
 * centro del cuerpo; contra el muro, al punto de mira que le da la partida (`GateWalls.aim`).
 *
 * No espera a tener la línea libre de compañeros, como en Bedrock: con los soldados delante no dispararía nunca, y a
 * ellos su proyectil no les hace nada.
 */
object ArcaneMagic {
	/** Si un proyectil soltado ahora hacia `target` le llegaría: el primer bloque de la línea está más allá de él. */
	fun canHit(caster: SiegeUnit, target: LivingEntity): Boolean = BoltShot.canHit(caster, target, ArcaneBolt.SPEED, blocks = null)

	/**
	 * Si un proyectil soltado ahora hacia `spot` (un punto de mira delante del muro) daría en el muro: la línea llega
	 * al punto sin chocar, o choca antes con un bloque del propio muro. Con terreno en medio (la cuesta, una jamba), no.
	 */
	fun canHitWall(caster: SiegeUnit, spot: Vec3, walls: GateWalls): Boolean {
		val from = BoltShot.origin(caster)
		val hit = caster.level().clip(ClipContext(from, spot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
		if (hit.type == HitResult.Type.MISS) return true
		val p: BlockPos = hit.blockPos
		return walls.contains(p.x, p.y, p.z)
	}

	/** Suelta un proyectil hacia `target`. Devuelve el proyectil, o nulo si no se pudo. */
	fun shoot(caster: SiegeUnit, target: LivingEntity): ArcaneBolt? = launch(caster, BoltShot.aim(target).subtract(BoltShot.origin(caster)))

	/** Suelta un proyectil hacia el punto `spot` (el muro). */
	fun shootAt(caster: SiegeUnit, spot: Vec3): ArcaneBolt? = launch(caster, spot.subtract(BoltShot.origin(caster)))

	/**
	 * Suelta un proyectil en la dirección `direction`, con el sonido del conjuro del evocador. Muerde los muros de la
	 * batalla de quien lo lanza. El mago bate el bastón (su animación de soltar).
	 */
	fun launch(caster: SiegeUnit, direction: Vec3): ArcaneBolt? =
		BoltShot.launch(caster, BastionEntities.ARCANE_BOLT, direction, ArcaneBolt.SPEED, SoundEvents.EVOKER_CAST_SPELL)?.also {
			it.walls = caster.battle?.walls
			(caster as? InvaderMage)?.triggerAnim(InvaderMage.CAST_CONTROLLER, InvaderMage.RELEASE)
		}
}
