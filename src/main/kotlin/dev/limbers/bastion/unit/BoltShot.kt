package dev.limbers.bastion.unit

import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/**
 * El disparo de un proyectil recto (`Bolt`), común al pirómano aliado (`Pyromancy`) y al mago invasor (`ArcaneMagic`):
 * sale a la altura de los ojos menos [EYE_OFFSET] (el desplazamiento de Bedrock, adaptado) y vuela recto.
 *
 * El juego mueve el proyectil por la línea que traza su posición (`ProjectileUtil.getHitResultOnMoveVector`): choca
 * con el primer bloque sólido de esa línea o con la primera criatura cuya caja, ensanchada según lo que lleva en vuelo
 * ([marginAt]), la corta. Por eso el tiro limpio se comprueba con esa misma línea, desde el mismo punto de salida: una
 * almena por debajo de los ojos tapa el tiro. El Ghast hace nacer su bola 4 bloques por delante; aquí no, porque desde
 * una muralla se saltaría el parapeto.
 */
object BoltShot {
	/** Por debajo de los ojos sale el proyectil. */
	const val EYE_OFFSET = 0.2

	/**
	 * Cuánto ensancha el juego la caja de las criaturas para el proyectil cuando ha recorrido `distance` bloques a
	 * `speed` bloques por tick: nada en los primeros 2 ticks de vuelo y luego 0,05 por tick, hasta 0,3
	 * (`ProjectileUtil.computeMargin`).
	 */
	fun marginAt(distance: Double, speed: Double): Double = ((distance / speed - 2.0) / 20.0).coerceIn(0.0, 0.3)

	/** Punto de salida del proyectil (su posición: el centro de la base de su caja). */
	fun origin(caster: LivingEntity): Vec3 = Vec3(caster.x, caster.eyeY - EYE_OFFSET, caster.z)

	/** Adónde apunta: al centro del cuerpo. */
	fun aim(target: LivingEntity): Vec3 = Vec3(target.x, target.getY(0.5), target.z)

	/** Hasta dónde llega la línea de `from` a `to` antes de chocar con un bloque (`to` si no choca). */
	fun reach(caster: Entity, from: Vec3, to: Vec3): Vec3 {
		val block = caster.level().clip(ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
		return if (block.type == HitResult.Type.MISS) to else block.location
	}

	/**
	 * Si un proyectil soltado ahora hacia `target` le llegaría: el primer bloque de la línea está más allá de él y
	 * ninguna criatura de las que `blocks` señala la corta antes. Las demás no cuentan: si es otro enemigo, el
	 * proyectil le da a él y no pasa nada. Con `blocks` nulo nadie tapa el tiro y no se buscan criaturas.
	 */
	fun canHit(caster: SiegeUnit, target: LivingEntity, speed: Double, blocks: ((Entity) -> Boolean)?): Boolean {
		val from = origin(caster)
		val end = reach(caster, from, aim(target))
		val box = target.boundingBox.inflate(marginAt(from.distanceTo(target.position()), speed))
		val hitTarget = box.clip(from, end).map { from.distanceToSqr(it) }.orElse(null) ?: return false
		if (hitTarget > from.distanceToSqr(end)) return false
		if (blocks == null) return true
		val search = caster.boundingBox.expandTowards(end.subtract(from)).inflate(1.0)
		return caster.level().getEntities(caster, search) { it is LivingEntity && it !== target && it.isAlive && !it.isSpectator && blocks(it) }
			.none { other -> other.boundingBox.inflate(marginAt(from.distanceTo(other.position()), speed)).clip(from, end).map { from.distanceToSqr(it) < hitTarget }.orElse(false) }
	}

	/** Suelta un proyectil de ese tipo en la dirección `direction`, con el gesto y el sonido del disparo. Nulo si no se pudo. */
	fun <T : Bolt> launch(caster: SiegeUnit, type: EntityType<T>, direction: Vec3, speed: Double, sound: SoundEvent): T? {
		val level = caster.level() as? ServerLevel ?: return null
		val bolt = type.create(level, EntitySpawnReason.TRIGGERED) ?: return null
		val from = origin(caster)
		bolt.setPos(from.x, from.y, from.z)
		bolt.owner = caster
		bolt.setDeltaMovement(direction.normalize().scale(speed))
		if (!level.addFreshEntity(bolt)) return null
		caster.swingForAttack(InteractionHand.MAIN_HAND)
		caster.playSound(sound, 1.0f, 1.0f / (caster.random.nextFloat() * 0.4f + 0.8f))
		return bolt
	}
}
