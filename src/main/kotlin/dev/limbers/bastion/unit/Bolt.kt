package dev.limbers.bastion.unit

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import dev.limbers.bastion.world.Debris
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.projectile.hurtingprojectile.Fireball
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

/**
 * Lo común de los proyectiles de los lanzadores (la bola del pirómano aliado, `AllyBolt`, y el proyectil del mago
 * invasor, `ArcaneBolt`), como los de Bedrock (`ally_bolt.json`, `arcane_bolt.json`):
 *
 * - Vuela recto a la velocidad con que sale, sin gravedad ni frenado.
 * - No está encendido: no prende la TNT ni las fogatas.
 * - Al chocar con un bloque, el juego no le hace nada (ni campanas, ni dianas, ni macetas rotas).
 * - Desaparece al primer choque, después de [impact].
 * - Atraviesa los escombros del muro en el aire (`Debris`): el juego deja golpear a los bloques que caen, y si no, la
 *   siguiente suelta contra el muro chocaría con los escombros de la anterior.
 */
abstract class Bolt(type: EntityType<out Bolt>, level: Level) : Fireball(type, level) {
	init {
		// Sin la aceleración de las bolas del juego: va siempre a la velocidad con que sale.
		accelerationPower = 0.0
	}

	override fun getInertia(): Float = 1.0f

	override fun getLiquidInertia(): Float = 1.0f

	/** No arde: una bola encendida prende la TNT y las fogatas al chocar. */
	override fun shouldBurn(): Boolean = false

	override fun onHitBlock(hitResult: BlockHitResult) {}

	override fun canHitEntity(entity: Entity): Boolean = !Debris.isDebris(entity) && super.canHitEntity(entity)

	/** Lo que hace al chocar además del daño al que toca (`onHitEntity`), justo antes de desaparecer. */
	protected open fun impact(level: ServerLevel, hitResult: HitResult) {}

	override fun onHit(hitResult: HitResult) {
		super.onHit(hitResult)
		val level = level() as? ServerLevel ?: return
		impact(level, hitResult)
		discard()
	}
}
