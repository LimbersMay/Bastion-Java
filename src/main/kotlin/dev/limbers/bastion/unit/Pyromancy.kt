package dev.limbers.bastion.unit

import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/**
 * El disparo del pirómano aliado (`AllyBolt`): sale a la altura de los ojos menos [EYE_OFFSET] (el desplazamiento de
 * Bedrock, adaptado) hacia el centro del cuerpo del blanco, y vuela recto.
 *
 * El juego mueve la bola por la línea que traza su posición (`ProjectileUtil.getHitResultOnMoveVector`): choca con el
 * primer bloque sólido de esa línea o con la primera criatura cuya caja, ensanchada según lo que lleva en vuelo
 * ([marginAt]), la corta. Por eso
 * el tiro limpio se comprueba con esa misma línea, desde el mismo punto de salida: una almena por debajo de los ojos o
 * un compañero en medio tapan el tiro. El Ghast hace nacer su bola 4 bloques por delante; aquí no, porque desde una
 * muralla se saltaría el parapeto.
 */
object Pyromancy {
	/** Por debajo de los ojos sale la bola. */
	const val EYE_OFFSET = 0.2

	/**
	 * Cuánto ensancha el juego la caja de las criaturas para la bola cuando ha recorrido `distance` bloques: nada en los
	 * primeros 2 ticks de vuelo y luego 0,05 por tick, hasta 0,3 (`ProjectileUtil.computeMargin`).
	 */
	private fun marginAt(distance: Double): Double = ((distance / AllyBolt.SPEED - 2.0) / 20.0).coerceIn(0.0, 0.3)

	/** Punto de salida de la bola (su posición: el centro de la base de su caja). */
	fun origin(caster: LivingEntity): Vec3 = Vec3(caster.x, caster.eyeY - EYE_OFFSET, caster.z)

	/** Adónde apunta: al centro del cuerpo. */
	fun aim(target: LivingEntity): Vec3 = Vec3(target.x, target.getY(0.5), target.z)

	/**
	 * Si una bola soltada ahora hacia `target` le llegaría: el primer bloque de la línea está más allá de él y la
	 * primera criatura que la corta es él (o, en todo caso, un enemigo: no un aliado ni un jugador).
	 */
	fun canHit(caster: SiegeUnit, target: LivingEntity): Boolean {
		val from = origin(caster)
		val to = aim(target)
		val level = caster.level()
		val block = level.clip(ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
		val end = if (block.type == HitResult.Type.MISS) to else block.location
		val reach = from.distanceToSqr(end)
		val box = target.boundingBox.inflate(marginAt(from.distanceTo(target.position())))
		val hitTarget = box.clip(from, end).map { from.distanceToSqr(it) }.orElse(null) ?: return false
		if (hitTarget > reach) return false
		// ¿Se cruza alguien antes? Solo cuentan los aliados: si es otro enemigo, la bola le da a él y no pasa nada.
		val search = caster.boundingBox.expandTowards(end.subtract(from)).inflate(1.0)
		return level.getEntities(caster, search) { it is LivingEntity && it !== target && it.isAlive && !it.isSpectator && AllyBolt.isFriend(it) }
			.none { other -> other.boundingBox.inflate(marginAt(from.distanceTo(other.position()))).clip(from, end).map { from.distanceToSqr(it) < hitTarget }.orElse(false) }
	}

	/** Suelta una bola hacia `target`. Devuelve la bola, o nula si no se pudo. */
	fun shoot(caster: SiegeUnit, target: LivingEntity): AllyBolt? = launch(caster, aim(target).subtract(origin(caster)))

	/** Suelta una bola en la dirección `direction` (para las pruebas, también contra un bloque). */
	fun launch(caster: SiegeUnit, direction: Vec3): AllyBolt? {
		val level = caster.level() as? ServerLevel ?: return null
		val bolt = BastionEntities.ALLY_BOLT.create(level, EntitySpawnReason.TRIGGERED) ?: return null
		val from = origin(caster)
		bolt.setPos(from.x, from.y, from.z)
		bolt.owner = caster
		bolt.setDeltaMovement(direction.normalize().scale(AllyBolt.SPEED))
		if (!level.addFreshEntity(bolt)) return null
		caster.swingForAttack(InteractionHand.MAIN_HAND)
		caster.playSound(SoundEvents.BLAZE_SHOOT, 1.0f, 1.0f / (caster.random.nextFloat() * 0.4f + 0.8f))
		return bolt
	}

	/** Para las pruebas: las bolas de un pirómano siguen siendo suyas aunque haya otras en el mundo. */
	fun ownedBy(bolt: Entity, caster: SiegeUnit): Boolean = bolt is AllyBolt && bolt.owner === caster
}
