package dev.limbers.bastion.unit

import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3

/**
 * El disparo del pirómano aliado (`AllyBolt`): sale como todo proyectil recto (`BoltShot`) hacia el centro del cuerpo
 * del blanco. Su tiro limpio pide, además de la línea libre de bloques, que no se cruce un compañero: la bola chocaría
 * con él (sin herirle) y se perdería.
 */
object Pyromancy {
	/** Punto de salida de la bola. */
	fun origin(caster: LivingEntity): Vec3 = BoltShot.origin(caster)

	/**
	 * Si una bola soltada ahora hacia `target` le llegaría: el primer bloque de la línea está más allá de él y la
	 * primera criatura que la corta es él (o, en todo caso, un enemigo: no un aliado ni un jugador).
	 */
	fun canHit(caster: SiegeUnit, target: LivingEntity): Boolean = BoltShot.canHit(caster, target, AllyBolt.SPEED) { AllyBolt.isFriend(it) }

	/** Suelta una bola hacia `target`. Devuelve la bola, o nula si no se pudo. */
	fun shoot(caster: SiegeUnit, target: LivingEntity): AllyBolt? = launch(caster, BoltShot.aim(target).subtract(origin(caster)))

	/** Suelta una bola en la dirección `direction` (para las pruebas, también contra un bloque). */
	fun launch(caster: SiegeUnit, direction: Vec3): AllyBolt? = BoltShot.launch(caster, BastionEntities.ALLY_BOLT, direction, AllyBolt.SPEED, SoundEvents.BLAZE_SHOOT)

	/** Para las pruebas: las bolas de un pirómano siguen siendo suyas aunque haya otras en el mundo. */
	fun ownedBy(bolt: Entity, caster: SiegeUnit): Boolean = bolt is AllyBolt && bolt.owner === caster
}
