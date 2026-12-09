package dev.limbers.bastion.world

import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.FallingBlockEntity
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.Vec3

/**
 * Escombros (docs/planes/identidad-mago.md): un bloque arrancado del muro sale volando como bloque que cae
 * (`FallingBlockEntity` del juego) hacia fuera del cráter, del lado por el que llegó el golpe (detrás está el resto
 * del muro), y se deshace al tocar el suelo: no se coloca en ningún sitio ni suelta su objeto. Es solo lo que se ve: no
 * hiere ni empuja a nadie, y el bloque deja el muro igual que antes.
 *
 * Llevan la etiqueta [TAG]: los proyectiles de los lanzadores los atraviesan (`Bolt`) y la explosión del mago no los
 * vuelve a empujar (`ArcaneBolt`). Las flechas del juego sí pueden chocar con ellos mientras vuelan.
 */
object Debris {
	/** Etiqueta de entidad de los escombros (se guarda con el mundo, como `CancelDrop`). */
	const val TAG = "bastion_debris"

	/** Velocidad de salida hacia fuera del cráter, en bloques por tick. Solo visual: no hay cifra del juego para esto. */
	private const val PUSH = 0.35

	/** Velocidad hacia arriba al salir, en bloques por tick, entre [LIFT_MIN] y [LIFT_MAX]. */
	private const val LIFT_MIN = 0.2
	private const val LIFT_MAX = 0.45

	/** Dispersión a los lados, en bloques por tick, hasta ± este valor. */
	private const val SPREAD = 0.15

	/**
	 * Arranca el bloque de `pos` y lo lanza como escombro, con el sonido y las partículas de rotura del juego (los de
	 * `destroyBlock`). `by` es lo que golpeó (el proyectil): los escombros salen hacia donde vino; sin él, hacia arriba.
	 * Devuelve `false` si no había bloque.
	 */
	fun blast(level: ServerLevel, pos: BlockPos, by: Entity?): Boolean {
		val state = level.getBlockState(pos)
		if (state.isAir) return false
		level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, pos, Block.getId(state))
		// La vibración que emitía `destroyBlock` (la oyen los sensores de sculk).
		level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(by, state))
		val debris = FallingBlockEntity.fall(level, pos, state)
		debris.disableDrop()
		debris.dropItem = false
		debris.addTag(TAG)
		val push = by?.deltaMovement?.let { Vec3(it.x, 0.0, it.z) }?.takeIf { it.lengthSqr() > 1.0e-6 }?.normalize()?.scale(-PUSH) ?: Vec3.ZERO
		val r = level.random
		debris.deltaMovement = Vec3(
			push.x + (r.nextDouble() * 2 - 1) * SPREAD,
			LIFT_MIN + r.nextDouble() * (LIFT_MAX - LIFT_MIN),
			push.z + (r.nextDouble() * 2 - 1) * SPREAD,
		)
		// `fall` ya ha mandado la entidad a los clientes, quieta: que reciban también su velocidad.
		debris.syncVelocity = true
		return true
	}

	/** Si `entity` es un escombro de Bastion (no un bloque que cae por otra razón, como la arena). */
	fun isDebris(entity: Entity): Boolean = entity is FallingBlockEntity && TAG in entity.entityTags()
}
