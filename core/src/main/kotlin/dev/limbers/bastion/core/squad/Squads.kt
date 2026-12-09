package dev.limbers.bastion.core.squad

import dev.limbers.bastion.core.unit.Side
import kotlin.math.hypot

/**
 * Una unidad para agrupar: su número, su bando, dónde está y si entra en grupos. Los jugadores y los que disparan no
 * se agrupan.
 */
data class SquadUnit(val id: Int, val side: Side, val x: Double, val y: Double, val z: Double, val groupable: Boolean = true)

/** Un grupo: su número (`slot`, se conserva mientras el grupo siga), su bando y sus miembros. */
class Squad(val slot: Int, val side: Side, val members: MutableList<Int>)

data class SquadOptions(
	/** Unidades por grupo, como mucho. */
	val size: Int = 8,
	/** A esta distancia del centro de un grupo, una unidad suelta se suma a él. */
	val join: Double = 12.0,
	/** Quien se aleja más que esto del centro de su grupo lo deja. */
	val leave: Double = 28.0,
	/** Grupos a la vez, entre los dos bandos. */
	val slots: Int = 16,
)

/**
 * Los grupos de Bedrock (`../Bastion/scripts/systems/squadLogic.ts`, `regroup`, docs/planes/moral.md): las unidades
 * cuerpo a cuerpo de cada bando se juntan en grupos pequeños por cercanía. La moral va por grupos. Solo se porta el
 * agrupar: el reparto de objetivos y la reserva (contra la «bolita») esperan a que la medida diga que hacen falta
 * (docs/planes/fase-5.md, bloque D). Las distancias son en horizontal, como en Bedrock.
 */
object Squads {
	/**
	 * Pone al día los grupos: quita a los muertos y a los que se alejaron, junta grupos pequeños cercanos, suma a las
	 * unidades sueltas al grupo cercano con sitio y forma grupos nuevos con las que quedan, si hay hueco. Devuelve la
	 * lista nueva, ordenada por número; los grupos que siguen conservan el suyo.
	 */
	fun regroup(previous: List<Squad>, units: List<SquadUnit>, o: SquadOptions = SquadOptions()): List<Squad> {
		val byId = units.associateBy { it.id }
		val squads = ArrayList<Squad>()
		for (old in previous) {
			val present = old.members.filter { id -> byId[id]?.let { it.groupable && it.side == old.side } == true }
			val (cx, cz) = center(present.map { byId.getValue(it) })
			val members = present.filter { flat(byId.getValue(it), cx, cz) <= o.leave }
			if (members.isNotEmpty()) squads.add(Squad(old.slot, old.side, members.toMutableList()))
		}

		// Dos grupos cercanos que caben en uno se juntan en el mayor: si no, quedan restos de 1 o 2 por todas partes.
		squads.sortByDescending { it.members.size }
		for (i in squads.indices.reversed()) {
			val small = squads[i]
			val (sx, sz) = centerOf(small, byId)
			val host = (0 until i).map { squads[it] }.firstOrNull { s ->
				s.side == small.side && s.members.size + small.members.size <= o.size &&
					centerOf(s, byId).let { (hx, hz) -> hypot(hx - sx, hz - sz) } <= o.join
			} ?: continue
			host.members.addAll(small.members)
			squads.removeAt(i)
		}

		val grouped = squads.flatMapTo(HashSet()) { it.members }
		val loose = units.filter { it.groupable && it.id !in grouped }
		val stillLoose = ArrayList<SquadUnit>()
		// Centros de antes de sumar a nadie: basta para decidir a qué grupo se acerca cada una.
		val centers = squads.associateWith { centerOf(it, byId) }
		for (unit in loose) {
			var best: Squad? = null
			var bestD = o.join
			for (s in squads) {
				if (s.side != unit.side || s.members.size >= o.size) continue
				val (cx, cz) = centers.getValue(s)
				val d = flat(unit, cx, cz)
				if (d <= bestD) {
					best = s
					bestD = d
				}
			}
			if (best != null) best.members.add(unit.id) else stillLoose.add(unit)
		}

		// Grupos nuevos: cada suelta reúne a las sueltas de su bando más cercanas, hasta llenar el grupo.
		val used = squads.mapTo(HashSet()) { it.slot }
		val pending = stillLoose.mapTo(HashSet()) { it.id }
		for (seed in stillLoose) {
			if (seed.id !in pending) continue
			var slot = 0
			while (slot in used) slot++
			if (slot >= o.slots) break
			val mates = stillLoose
				.filter { it.id != seed.id && it.id in pending && it.side == seed.side && flat(it, seed.x, seed.z) <= o.join }
				.sortedBy { flat(it, seed.x, seed.z) }
				.take(o.size - 1)
			val members = (listOf(seed) + mates).map { it.id }
			pending.removeAll(members.toSet())
			used.add(slot)
			squads.add(Squad(slot, seed.side, members.toMutableList()))
		}
		return squads.sortedBy { it.slot }
	}

	/** Centro (x, z) de un grupo según dónde están ahora sus miembros. */
	private fun centerOf(squad: Squad, byId: Map<Int, SquadUnit>): Pair<Double, Double> = center(squad.members.mapNotNull { byId[it] })

	private fun center(units: List<SquadUnit>): Pair<Double, Double> {
		val n = units.size.coerceAtLeast(1)
		return units.sumOf { it.x } / n to units.sumOf { it.z } / n
	}

	private fun flat(u: SquadUnit, x: Double, z: Double) = hypot(u.x - x, u.z - z)
}
