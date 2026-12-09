package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.Side
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult

/**
 * La bola de fuego del pirómano aliado (`ally_bolt` de Bedrock, docs/planes/piromano.md): con el aspecto de la del
 * Ghast, pero **sin romper bloques ni prender fuego**. Los aliados no rompen el castillo (Limbers, 2026-12-06): la bola
 * del Ghast (`LargeFireball`) rompe bloques y prende fuego si `mobGriefing` está activado, como viene por defecto.
 *
 * - Vuela recta a [SPEED] bloques por tick, sin gravedad ni frenado, como en Bedrock (`Bolt`).
 * - Quita [DAMAGE] (daño de proyectil, antes de armadura) a la primera criatura que toca y desaparece al primer
 *   choque. A lo que no es una criatura (cristales del End, cuadros, barcas) no le hace nada.
 * - No está encendida: no prende la TNT ni las fogatas, y no hace nada a los bloques en que choca.
 * - Fuego amigo: si da a un aliado (tropas o jugador), choca y desaparece sin herirle; protege a quien estuviera
 *   detrás, como las flechas.
 * - **Daño en área** (Limbers, 2026-12-08, docs/planes/dano-en-area.md): al chocar explota como la del mago (potencia
 *   [POWER], `BoltBlast`), con el daño repartido entre los invasores que alcanza. Solo hiere a invasores (ni aliados,
 *   ni jugadores, ni aldeanos o animales); el empuje del juego llega a todas las criaturas, pero no a los objetos (un
 *   cuadro o un marco empujados se caen). El anillo naranja marca el área.
 */
class AllyBolt(type: EntityType<out AllyBolt>, level: Level) : Bolt(type, level) {
	override fun onHitEntity(hitResult: EntityHitResult) {
		super.onHitEntity(hitResult)
		val level = level() as? ServerLevel ?: return
		// Solo hiere a criaturas enemigas. Un cristal del End herido explota y rompe bloques, y un cuadro, un marco o un
		// soporte de armadura se romperían: la bola choca con ellos y no les hace nada.
		val victim = hitResult.entity as? LivingEntity ?: return
		if (victim is ArmorStand || isFriend(victim)) return
		victim.hurtServer(level, damageSources().mobProjectile(this, getOwner() as? LivingEntity), DAMAGE)
	}

	override fun impact(level: ServerLevel, hitResult: HitResult) {
		// Solo a los invasores (ni aldeanos, ni animales, ni soportes), y sin empujar objetos: un cuadro o un marco
		// empujados se caen.
		BoltBlast.explode(this, level, hitResult.location, POWER, COLOR, pushesObjects = false) { ArcaneBolt.isInvader(it) }
	}

	companion object {
		/** Daño del `ally_bolt` de Bedrock. */
		const val DAMAGE = 6.0f

		/** Velocidad del `ally_bolt` de Bedrock, en bloques por tick. */
		const val SPEED = 1.6

		/** Potencia de la explosión: la del proyectil del mago y la bola del Ghast (en Bedrock no explotaba). */
		const val POWER = ArcaneBolt.POWER

		/** El naranja del fuego, para el anillo del área. */
		private const val COLOR = 0xFF8A1E

		/** Del bando aliado: tropas aliadas y jugadores. */
		fun isFriend(entity: Entity): Boolean = entity is Player || (entity is SiegeUnit && entity.unit.side == Side.ALLY)
	}
}
