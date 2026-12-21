package dev.limbers.bastion.core.morale

import kotlin.math.hypot

/*
 * La moral de los aliados (docs/planes/moral.md), de Bedrock (`../Bastion/scripts/systems/moraleLogic.ts` y
 * `morale.ts`). Un grupo de aliados que ha perdido buena parte de su fuerza y tiene delante bastante más enemigo del que
 * puede aguantar se repliega a la capa siguiente del castillo: de donde esté (la puerta, la muralla, el campo) al patio
 * y, de ahí, a la torre. No vuelve hasta el descanso.
 */

/** Dónde aguanta un aliado: `FIELD` es cualquier sitio por delante del patio (su puesto). */
enum class Layer { FIELD, COURTYARD, KEEP }

/** Un sitio donde aguantar: una capa de un lugar del mapa (docs/planes/lugares.md). */
data class Station(val site: Int, val layer: Layer)

data class MoraleOptions(
	/** Enemigos a esta distancia (en horizontal) de algún miembro cuentan como amenaza. */
	val radius: Double = 12.0,
	/** Se rompe si su vida es menor que esta parte de la vida de la amenaza... */
	val breakRatio: Double = 0.5,
	/** ...y además le queda menos de esta parte de la fuerza que llegó a tener. */
	val woundedBelow: Double = 0.6,
	/** Tras replegarse, un aliado no vuelve a romperse en este tiempo (ticks): primero tiene que llegar. */
	val cooldownTicks: Long = 600,
)

/** Alguien que pelea: dónde está (en horizontal) y la vida que le queda. */
data class Fighter(val x: Double, val z: Double, val health: Double)

data class Strength(
	/** Vida que le queda al grupo. */
	val own: Double,
	/** La mayor vida (sumando la máxima de cada miembro) que tuvo el grupo: así cuentan también los caídos. */
	val peak: Double,
	/** Vida de los enemigos cercanos. */
	val threat: Double,
)

object MoraleLogic {
	/** Vida de los enemigos que están a `radius` o menos de algún miembro. */
	fun threatAround(members: List<Fighter>, enemies: List<Fighter>, radius: Double): Double =
		enemies.filter { e -> members.any { m -> hypot(m.x - e.x, m.z - e.z) <= radius } }.sumOf { it.health }

	/** ¿Se rompe el grupo? Superado (poca vida frente a la amenaza) y castigado (lejos de su mejor momento). */
	fun isBroken(s: Strength, o: MoraleOptions = MoraleOptions()): Boolean {
		if (s.peak <= 0 || s.threat <= 0) return false
		return s.own < o.breakRatio * s.threat && s.own / s.peak < o.woundedBelow
	}

	/** La capa a la que se repliega quien está en `layer`; nula si no hay a dónde: resiste ahí. */
	fun nextLayer(layer: Layer, hasCourtyard: Boolean, hasKeep: Boolean): Layer? = when (layer) {
		Layer.FIELD -> if (hasCourtyard) Layer.COURTYARD else if (hasKeep) Layer.KEEP else null
		Layer.COURTYARD -> if (hasKeep) Layer.KEEP else null
		Layer.KEEP -> null
	}

	/** La última capa del mapa: quien está en ella no tiene a dónde replegarse. FIELD si no hay ni patio ni torre. */
	fun lastLayer(hasCourtyard: Boolean, hasKeep: Boolean): Layer =
		if (hasKeep) Layer.KEEP else if (hasCourtyard) Layer.COURTYARD else Layer.FIELD
}

/**
 * La cuenta de la moral de los grupos aliados, una por partida: la mayor vida de cada grupo y cuándo se replegó cada
 * aliado. `check` se llama una vez por segundo de oleada con los grupos de `core.squad.Squads`.
 */
class MoraleTracker(private val options: MoraleOptions = MoraleOptions()) {
	data class Member(val id: Int, val x: Double, val z: Double, val health: Double, val maxHealth: Double, val layer: Layer, val site: Int = 0)

	data class SquadState(val slot: Int, val members: List<Member>)

	/** Un repliegue: quiénes, a qué capa y de qué lugar. */
	data class Rout(val members: List<Int>, val to: Layer, val own: Double, val peak: Double, val threat: Double, val site: Int = 0)

	/** Mayor vida que llegó a tener cada grupo, por su número. */
	private val peaks = HashMap<Int, Double>()

	/** Cuándo se replegó por última vez cada aliado. */
	private val brokeAt = HashMap<Int, Long>()

	/**
	 * Los miembros de cada número de grupo en la comprobación anterior. `Squads` da a un grupo nuevo el número libre más
	 * bajo, que puede ser el de uno que acaba de replegarse (en Java quien corre sale de los grupos, en Bedrock no): si
	 * no comparte a nadie con el de antes, es otro grupo y su cuenta empieza de cero.
	 */
	private val lastMembers = HashMap<Int, Set<Int>>()

	/**
	 * Mira cada grupo y devuelve los repliegues: cada miembro, a la capa siguiente a la suya (los que ya están en la
	 * última se quedan). Tras replegarse, cada aliado tiene [MoraleOptions.cooldownTicks] para llegar; pasado ese tiempo,
	 * si sigue superado y castigado, se repliega otra vez. Al romperse, el grupo empieza de cero (`peak = own`, como en
	 * Bedrock): en la comprobación siguiente su mayor vida pasa a ser la vida máxima de los que quedan, así que los caídos
	 * dejan de contar y para romperse otra vez tiene que volver a sufrir.
	 */
	fun check(now: Long, squads: List<SquadState>, enemies: List<Fighter>, hasCourtyard: Boolean, hasKeep: Boolean): List<Rout> =
		check(now, squads, { enemies }) { m -> MoraleLogic.nextLayer(m.layer, hasCourtyard, hasKeep)?.let { Station(m.site, it) } }

	/**
	 * Lo mismo con varios lugares (docs/planes/lugares.md): `enemies` da los que amenazan a cada grupo, y `next`, adónde se
	 * repliega cada miembro (nulo: resiste donde está).
	 */
	fun check(now: Long, squads: List<SquadState>, enemies: (SquadState) -> List<Fighter>, next: (Member) -> Station?): List<Rout> {
		val live = HashSet<Int>()
		val routs = ArrayList<Rout>()
		for (squad in squads) {
			live.add(squad.slot)
			val ids = squad.members.mapTo(HashSet()) { it.id }
			if (lastMembers.put(squad.slot, ids)?.none { it in ids } == true) peaks.remove(squad.slot)
			if (squad.members.isEmpty()) continue
			val own = squad.members.sumOf { it.health }
			val full = squad.members.sumOf { it.maxHealth }
			val peak = maxOf(peaks[squad.slot] ?: 0.0, full)
			peaks[squad.slot] = peak
			if (squad.members.any { m -> brokeAt[m.id]?.let { now - it < options.cooldownTicks } == true }) continue
			val threat = MoraleLogic.threatAround(squad.members.map { Fighter(it.x, it.z, it.health) }, enemies(squad), options.radius)
			if (!MoraleLogic.isBroken(Strength(own, peak, threat), options)) continue

			peaks[squad.slot] = own
			val byStation = LinkedHashMap<Station, MutableList<Int>>()
			for (m in squad.members) {
				val to = next(m) ?: continue
				brokeAt[m.id] = now
				byStation.getOrPut(to) { ArrayList() }.add(m.id)
			}
			for ((to, ids) in byStation) routs.add(Rout(ids, to.layer, own, peak, threat, to.site))
		}
		peaks.keys.retainAll(live)
		lastMembers.keys.retainAll(live)
		brokeAt.values.removeIf { now - it >= options.cooldownTicks }
		return routs
	}

	fun clear() {
		peaks.clear()
		brokeAt.clear()
		lastMembers.clear()
	}
}
