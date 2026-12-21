package dev.limbers.bastion.core.orders

import kotlin.math.sqrt

/*
 * El cuerno de rescate (docs/planes/ordenes-y-cuerno.md), de Bedrock (`../Bastion/scripts/systems/rescueLogic.ts`). Dos
 * formas de pedir ayuda:
 * - Automática: si rodean a un jugador, suena un cuerno y acuden unos aliados; cuando ya no tiene invasores encima (o
 *   pasado un tiempo), vuelven a lo suyo.
 * - En la mano (elegido por Limbers, 2026-11-07): acude una escolta de 4 que se queda con el jugador hasta el fin de la
 *   oleada. Tocarlo otra vez la completa si ha perdido a alguien.
 * Quien acude va hacia el jugador; ya a su lado, le guarda las espaldas.
 */

/** Un punto del mundo. */
data class Point(val x: Double, val y: Double, val z: Double) {
	fun distance(o: Point): Double {
		val dx = x - o.x
		val dy = y - o.y
		val dz = z - o.z
		return sqrt(dx * dx + dy * dy + dz * dz)
	}
}

data class RescueOptions(
	/** Invasores a esta distancia del jugador cuentan como encima. */
	val radius: Double,
	/** Con tantos encima, está rodeado. */
	val surrounded: Int,
	/** Solo acuden los aliados a esta distancia. */
	val reach: Double,
	/** Aliados que acuden, como mucho. */
	val count: Int,
	/** Revisiones (segundos) que dura un rescate como mucho. */
	val duration: Int,
	/** Revisiones (segundos) entre dos cuernos del mismo jugador. */
	val cooldown: Int,
	/** Sin invasores a esta distancia del jugador, el rescate termina. */
	val clear: Double,
)

/** Un aliado que puede acudir: su identificador, dónde está y su preferencia (0 = antes). */
data class RescueCandidate(val id: Int, val at: Point, val tier: Int = 1)

/** Cómo está un escolta: yendo hacia el jugador o vigilando a su lado. */
enum class EscortMode { ESCORT, GUARD }

object Rescue {
	val DEFAULTS = RescueOptions(radius = 5.0, surrounded = 3, reach = 40.0, count = 6, duration = 30, cooldown = 30, clear = 8.0)

	/**
	 * El cuerno en la mano: una escolta de 4 (elegido por Limbers, 2026-11-07), de donde estén. No caduca: se queda hasta
	 * el fin de la oleada. Se puede tocar una vez por minuto.
	 */
	val HORN = DEFAULTS.copy(reach = Double.POSITIVE_INFINITY, count = 4, duration = Int.MAX_VALUE, cooldown = 60)

	/** Quien tiene un invasor a esta distancia está peleando: no se le saca de su pelea. */
	const val ENGAGED = 6.0

	/** Más lejos que esto del jugador, el escolta deja de vigilar y va hacia él. */
	const val ESCORT_LEASH = 10.0

	/** A esta distancia del jugador, el escolta ya ha llegado y pasa a vigilar. */
	const val ESCORT_ARRIVED = 4.0

	/** El escolta que vigila pelea con los invasores a esta distancia de su jugador (Bedrock, `GUARD_RANGE`). */
	const val GUARD_RANGE = 10.0

	/** Cuántos invasores tiene a `radius`. */
	fun foesAround(player: Point, invaders: List<Point>, radius: Double): Int = invaders.count { it.distance(player) <= radius }

	fun isSurrounded(player: Point, invaders: List<Point>, o: RescueOptions = DEFAULTS): Boolean =
		foesAround(player, invaders, o.radius) >= o.surrounded

	/** Los que acuden: los `count` de mejor preferencia y, a igual preferencia, los más cercanos, a `reach` como mucho. */
	fun pickRescuers(player: Point, allies: List<RescueCandidate>, o: RescueOptions = DEFAULTS): List<Int> = allies
		.map { Triple(it.id, it.tier, it.at.distance(player)) }
		.filter { it.third <= o.reach }
		.sortedWith(compareBy({ it.second }, { it.third }))
		.take(maxOf(0, o.count))
		.map { it.first }

	/** ¿Termina el rescate? Pasado `duration`, o cuando el jugador ya no tiene invasores a `clear`. */
	fun rescueOver(player: Point, invaders: List<Point>, elapsed: Int, o: RescueOptions = DEFAULTS): Boolean =
		elapsed >= o.duration || foesAround(player, invaders, o.clear) == 0

	/**
	 * El modo que le toca a un escolta a `d` bloques del jugador. Con margen entre llegar y alejarse, para que no cambie de
	 * modo a cada paso.
	 */
	fun escortStep(d: Double, mode: EscortMode): EscortMode = when (mode) {
		EscortMode.GUARD -> if (d > ESCORT_LEASH) EscortMode.ESCORT else EscortMode.GUARD
		EscortMode.ESCORT -> if (d <= ESCORT_ARRIVED) EscortMode.GUARD else EscortMode.ESCORT
	}
}
