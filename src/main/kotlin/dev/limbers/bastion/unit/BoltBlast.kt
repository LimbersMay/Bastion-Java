package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.AreaDamage
import dev.limbers.bastion.world.Debris
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.Mth
import net.minecraft.world.Difficulty
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Explosion
import net.minecraft.world.level.ExplosionDamageCalculator
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.Optional
import kotlin.math.sqrt

/**
 * La explosión de los proyectiles de los lanzadores (docs/planes/dano-en-area.md): la del juego, con su daño y su
 * empuje, pero
 *
 * - **sin romper bloques ni prender fuego** (solo los enemigos destruyen, y lo hacen con el mordisco del muro);
 * - hiriendo solo a las criaturas que diga `hurts` (las del otro bando);
 * - con el daño **repartido** entre los que alcanza (`AreaDamage.share`, decisión de Limbers del 2026-12-08);
 * - sin volver a empujar los escombros que acaba de arrancar (`Debris`);
 * - si `pushesObjects` es falso (la bola aliada), sin empujar lo que no es una criatura ni los soportes de armadura:
 *   un cuadro o un marco empujados se caen, y los aliados no rompen ni descolocan nada.
 */
class BoltBlast private constructor(
	private val hurts: (LivingEntity) -> Boolean,
	private val pushesObjects: Boolean,
	private val source: DamageSource,
) : ExplosionDamageCalculator() {
	/** Las víctimas, contadas la primera vez que el juego pide un daño; -1 mientras no se han contado. */
	private var victims = -1

	override fun shouldBlockExplode(explosion: Explosion, level: BlockGetter, pos: BlockPos, state: BlockState, power: Float): Boolean = false

	/**
	 * El juego lanza siempre sus 1.352 rayos para buscar qué bloques romper, aunque la explosión no rompa ninguno
	 * (`ServerExplosion.calculateExplodedPositions`): con resistencia infinita, cada rayo acaba en su primer paso. El
	 * daño y el empuje no usan estos rayos (`getSeenPercent`).
	 */
	override fun getBlockExplosionResistance(explosion: Explosion, level: BlockGetter, pos: BlockPos, state: BlockState, fluid: FluidState): Optional<Float> = SOLID

	override fun shouldDamageEntity(explosion: Explosion, entity: Entity): Boolean = entity is LivingEntity && hurts(entity)

	override fun getEntityDamageAmount(explosion: Explosion, entity: Entity, seenPercent: Float): Float {
		if (victims < 0) victims = count(explosion)
		return AreaDamage.share(super.getEntityDamageAmount(explosion, entity, seenPercent), victims)
	}

	override fun getKnockbackMultiplier(entity: Entity): Float =
		if (Debris.isDebris(entity) || (!pushesObjects && (entity !is LivingEntity || entity is ArmorStand))) 0f
		else super.getKnockbackMultiplier(entity)

	/**
	 * Cuántos va a herir esta explosión, con el filtro de `ServerExplosion.hurtEntities`: las entidades (sin
	 * espectadores) de la caja del centro ± (diámetro + 1), salvo el proyectil, que no ignoran la explosión y están a
	 * un diámetro como mucho (de sus pies), y a las que los equipos dejan herir (`doTeamsAllowDamage`). De ellas, las que
	 * `hurts` acepta y pueden recibir el daño: vivas y no invulnerables. Un jugador en creativo (`abilities.invulnerable`)
	 * o en pacífico (la explosión escala con la dificultad) no recibe nada en `Player.hurtServer`, así que no se lleva
	 * parte del reparto. El juego no las cuenta: hiere una tras otra.
	 */
	private fun count(explosion: Explosion): Int {
		val level = explosion.level()
		val at = explosion.center()
		val diameter = 2.0 * explosion.radius()
		val reach = diameter + 1.0
		val box = AABB(
			Mth.floor(at.x - reach).toDouble(), Mth.floor(at.y - reach).toDouble(), Mth.floor(at.z - reach).toDouble(),
			Mth.floor(at.x + reach).toDouble(), Mth.floor(at.y + reach).toDouble(), Mth.floor(at.z + reach).toDouble(),
		)
		val bolt = explosion.directSourceEntity
		val peaceful = level.difficulty == Difficulty.PEACEFUL && source.scalesWithDifficulty()
		return level.getEntities(bolt, box).count {
			it is LivingEntity && !it.ignoreExplosion(explosion) && sqrt(it.distanceToSqr(at)) / diameter <= 1.0 &&
				bolt?.doTeamsAllowDamage(it) != false && hurts(it) && !it.isDeadOrDying && !it.isInvulnerableTo(level, source) &&
				!(it is Player && (it.abilities.invulnerable || peaceful))
		}
	}

	companion object {
		/** Resistencia que corta cada rayo de la explosión en su primer paso. */
		private val SOLID: Optional<Float> = Optional.of(Float.MAX_VALUE)

		/**
		 * Hace explotar `bolt` en `at` con potencia `power`: hiere a las criaturas que `hurts` acepta, repartiendo el
		 * daño, empuja como el juego (a los objetos, solo si `pushesObjects`) y marca el área con un anillo de color
		 * `color` (`BlastRing`).
		 */
		fun explode(bolt: Bolt, level: ServerLevel, at: Vec3, power: Float, color: Int, pushesObjects: Boolean, hurts: (LivingEntity) -> Boolean) {
			val source = bolt.damageSources().explosion(bolt, bolt.owner)
			level.explode(bolt, source, BoltBlast(hurts, pushesObjects, source), at.x, at.y, at.z, power, false, Level.ExplosionInteraction.NONE)
			BlastRing.send(level, BlastRing(at, 2f * power, color))
		}
	}
}
