package dev.limbers.bastion.core.place

import dev.limbers.bastion.core.map.BaseZone
import dev.limbers.bastion.core.morale.MoraleOptions
import kotlin.math.hypot

/**
 * Cómo está un lugar (docs/planes/lugares.md): la vida de los suyos, la de los invasores que tienen encima y si ha caído
 * en esta oleada.
 */
data class SiteState(
	val own: Double,
	val threat: Double,
	val fallen: Boolean = false,
	/** Aliados vivos de este lugar y con cuántos empezó el mapa. */
	val alive: Int = 0,
	val garrison: Int = 0,
)

/** Las decisiones entre lugares: adónde se retira un aliado superado y adónde va un refuerzo. */
object Places {
	/** La base principal, el último sitio al que retirarse: siempre el primero (`MapDef.sites`). */
	const val BASE = 0

	/**
	 * «Aún tiene tropas» (Limbers, 2026-12-20): por fuerza, con la cifra de la moral. Los suyos no están superados por los
	 * invasores que tienen encima.
	 */
	fun holds(s: SiteState, o: MoraleOptions = MoraleOptions()): Boolean = !s.fallen && s.own > 0 && s.own >= o.breakRatio * s.threat

	/**
	 * Adónde se retira quien es superado en la última capa de `from`: al lugar más cercano que resista; si no hay, a la
	 * base. `distance` da los pasos andando hasta cada lugar, o -1 si no se llega. Nulo: no hay adónde ir, resiste ahí. De
	 * la base no se va nadie.
	 */
	fun refuge(from: Int, sites: List<SiteState>, distance: (Int) -> Int): Int? {
		if (from == BASE) return null
		val friendly = sites.indices.filter { it != from && holds(sites[it]) && distance(it) >= 0 }.minByOrNull { distance(it) }
		return friendly ?: BASE.takeIf { distance(BASE) >= 0 }
	}

	/**
	 * El lugar que más necesita un refuerzo: de los atacados, el de menos fuerza frente a lo que tiene encima; sin ninguno
	 * atacado, el que conserva menos de su guarnición (en empate, el primero: la base). Ni los caídos ni los que no se
	 * alcanzan andando; si no queda ninguno, la base.
	 */
	fun neediest(sites: List<SiteState>, reachable: (Int) -> Boolean): Int {
		val open = sites.indices.filter { !sites[it].fallen && reachable(it) }
		open.filter { sites[it].threat > 0 }.minByOrNull { sites[it].own / sites[it].threat }?.let { return it }
		return open.minByOrNull { i -> sites[i].let { if (it.garrison <= 0) 1.0 else it.alive / it.garrison.toDouble() } } ?: BASE
	}

	/** En qué lugar está un punto; si está en la zona de varios, en el que le pille más al centro. Nulo: en ninguno. */
	fun siteAt(zones: List<BaseZone?>, x: Double, y: Double, z: Double): Int? = zones.indices
		.filter { zones[it]?.inside(x, y, z) == true }
		.minByOrNull { i -> zones[i]!!.let { hypot(x - it.centerX, z - it.centerZ) / it.radius } }
}
