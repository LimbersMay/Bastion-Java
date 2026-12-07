package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.Side
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult

/**
 * La bola de fuego del pirómano aliado (`ally_bolt` de Bedrock, docs/planes/piromano.md): con el aspecto de la del
 * Ghast, pero **sin explosión ni fuego**. Los aliados no rompen el castillo (Limbers, 2026-12-06): la bola del Ghast
 * (`LargeFireball`) explota siempre, aunque `mobGriefing` esté desactivado.
 *
 * - Vuela recta a [SPEED] bloques por tick, sin gravedad ni frenado, como en Bedrock.
 * - Quita [DAMAGE] (daño de proyectil, antes de armadura) a la primera criatura que toca y desaparece al primer
 *   choque. A lo que no es una criatura (cristales del End, cuadros, barcas) no le hace nada.
 * - No está encendida: no prende la TNT ni las fogatas, y no hace nada a los bloques en que choca.
 * - Fuego amigo: si da a un aliado (tropas o jugador), choca y desaparece sin herirle; protege a quien estuviera
 *   detrás, como las flechas.
 */
class AllyBolt(type: EntityType<out AllyBolt>, level: Level) : Fireball(type, level) {
	init {
		// Sin la aceleración de las bolas del juego: va siempre a la velocidad con que sale.
		accelerationPower = 0.0
	}

	override fun getInertia(): Float = 1.0f

	override fun getLiquidInertia(): Float = 1.0f

	/** No arde: una bola encendida prende la TNT y las fogatas al chocar. */
	override fun shouldBurn(): Boolean = false

	override fun onHitEntity(hitResult: EntityHitResult) {
		super.onHitEntity(hitResult)
		val level = level() as? ServerLevel ?: return
		// Solo hiere a criaturas enemigas. Un cristal del End herido explota y rompe bloques, y un cuadro, un marco o un
		// soporte de armadura se romperían: la bola choca con ellos y no les hace nada.
		val victim = hitResult.entity as? LivingEntity ?: return
		if (victim is ArmorStand || isFriend(victim)) return
		victim.hurtServer(level, damageSources().mobProjectile(this, owner as? LivingEntity), DAMAGE)
	}

	/** Al chocar con un bloque no le hace nada (ni campanas, ni dianas, ni macetas rotas): solo se apaga. */
	override fun onHitBlock(hitResult: BlockHitResult) {}

	override fun onHit(hitResult: HitResult) {
		super.onHit(hitResult)
		if (!level().isClientSide) discard()
	}

	companion object {
		/** Daño del `ally_bolt` de Bedrock. */
		const val DAMAGE = 6.0f

		/** Velocidad del `ally_bolt` de Bedrock, en bloques por tick. */
		const val SPEED = 1.6

		/** Del bando aliado: tropas aliadas y jugadores. */
		fun isFriend(entity: Entity): Boolean = entity is Player || (entity is SiegeUnit && entity.unit.side == Side.ALLY)
	}
}
