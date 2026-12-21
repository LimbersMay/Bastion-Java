package dev.limbers.bastion.core.map

import kotlin.math.hypot

/**
 * La zona del castillo (docs/planes/intrusos.md), de Bedrock (`../Bastion/scripts/systems/intruderLogic.ts`): un cilindro
 * alrededor de lo que defienden los aliados. Un monstruo del juego dentro de ella es un intruso y los aliados van a por él.
 */
data class BaseZone(val centerX: Double, val centerY: Double, val centerZ: Double, val radius: Double, val minY: Double, val maxY: Double) {
	fun inside(x: Double, y: Double, z: Double): Boolean = y in minY..maxY && hypot(x - centerX, z - centerZ) <= radius

	companion object {
		/** Holgura alrededor de los puntos del castillo: el monstruo pegado a la muralla también cuenta. */
		const val MARGIN = 8.0

		/** Lo que se cuenta por encima del punto más alto (torres) y por debajo del más bajo. */
		const val ABOVE = 12.0
		const val BELOW = 8.0

		/** Durante cuánto un monstruo que ha herido a un jugador sigue siendo intruso, en segundos. */
		const val THREAT_SECONDS = 30

		/**
		 * Los puntos del castillo: los aliados del mapa, sus puestos, el patio, la salida, la torre y cada puerta por dentro
		 * (en Bedrock, la meta de la puerta).
		 */
		fun points(map: MapDef): List<Pos> = map.sites.first().points() + map.gates.map { it.inside }

		/** La zona de la base principal del mapa; nula si no tiene ningún punto de castillo. */
		fun of(map: MapDef): BaseZone? = around(points(map))

		/** La zona de cada lugar del mapa, en el orden de `MapDef.sites` (docs/planes/lugares.md). */
		fun ofSites(map: MapDef): List<BaseZone?> = listOf(of(map)) + map.places.map { around(it.points()) }

		private fun around(points: List<Pos>): BaseZone? {
			if (points.isEmpty()) return null
			val cx = points.sumOf { it.x } / points.size
			val cy = points.sumOf { it.y } / points.size
			val cz = points.sumOf { it.z } / points.size
			val radius = points.maxOf { hypot(it.x - cx, it.z - cz) } + MARGIN
			return BaseZone(cx, cy, cz, radius, points.minOf { it.y } - BELOW, points.maxOf { it.y } + ABOVE)
		}
	}
}
