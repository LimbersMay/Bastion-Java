package dev.limbers.bastion.core.wave

import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.Wave
import dev.limbers.bastion.core.unit.Units
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * El presupuesto de una oleada (Fase 7, bloque B, docs/planes/fase-7.md): puntos que se gastan en unidades según su
 * coste (`UnitDef.cost`; Limbers, 2026-12-15: soldado 1, arquero y mago 2).
 *
 * Los grupos de la oleada en el mapa dan **la mezcla**: qué parte del presupuesto va a cada uno. Sin ajuste, el
 * presupuesto es lo que cuestan sus grupos y sale la oleada del mapa tal cual. Con ajuste (`factor`), el presupuesto
 * crece o mengua, y lo que sobra al redondear se gasta en las unidades que aún se pueden pagar.
 */
object WaveBudget {
	/** Lo más que se aparta el presupuesto del del mapa (Limbers, 2026-12-15: «como mucho un 20 %»). */
	const val MAX_ADJUST = 0.20

	/** Cuánto pesa cada jugador de más, y cada vez la guarnición entera de más o de menos, en el ajuste. */
	const val PER_PLAYER = 0.10
	const val PER_GARRISON = 0.10

	/** Coste de una unidad; 1 si no está en la ficha (el validador del mapa ya avisa de las desconocidas). */
	fun cost(unit: String): Int = Units.byId(unit)?.cost ?: 1

	/** Lo que cuestan unos grupos. */
	fun points(groups: List<UnitCount>): Int = groups.sumOf { cost(it.unit) * it.count }

	/** El presupuesto de la oleada sin ajustar: el del mapa, o lo que cuestan sus grupos. */
	fun base(wave: Wave): Int = wave.budget ?: points(wave.groups)

	/**
	 * Cuánto se multiplica el presupuesto, de 0,8 a 1,2. Cada jugador de más suma un 10 % (sin jugadores, o con uno,
	 * nada). Los aliados vivos frente a la guarnición del mapa: con la guarnición entera, nada; con la mitad, un 5 %
	 * menos; con el doble, un 10 % más. Así quien va bien recibe algo más, y quien va mal, algo menos, sin saltos.
	 */
	fun factor(players: Int, alliesAlive: Int, garrison: Int): Double {
		val playerTerm = PER_PLAYER * (players.coerceAtLeast(1) - 1)
		val allyTerm = if (garrison <= 0) 0.0 else PER_GARRISON * ((alliesAlive.toDouble() / garrison).coerceAtMost(2.0) - 1)
		return (1 + playerTerm + allyTerm).coerceIn(1 - MAX_ADJUST, 1 + MAX_ADJUST)
	}

	/** El presupuesto ajustado, en puntos enteros. */
	fun adjusted(wave: Wave, factor: Double): Int = (base(wave) * factor).roundToInt().coerceAtLeast(1)

	/**
	 * Gasta `budget` en los grupos de la oleada con su mezcla: a cada grupo le toca la parte del presupuesto que tiene en
	 * el mapa, y compra las unidades enteras que le alcancen. Lo que sobra va, de una en una, a los grupos que se
	 * quedaron más cerca de otra unidad y que aún pueden pagarla. Con el presupuesto del mapa, los grupos del mapa.
	 */
	fun spend(groups: List<UnitCount>, budget: Int): List<UnitCount> {
		val total = points(groups)
		if (total <= 0 || budget == total) return groups
		// Unidades que le tocan a cada grupo: su parte de los puntos (coste por número) entre su coste.
		val shares = groups.map { g -> budget.toDouble() * g.count / total }
		val counts = shares.map { floor(it).toInt() }.toMutableList()
		var left = budget - groups.indices.sumOf { counts[it] * cost(groups[it].unit) }
		// Por la parte que les faltó, de más a menos (en empate, el orden del mapa), una unidad a cada uno por vuelta.
		val order = groups.indices.sortedByDescending { shares[it] - counts[it] }
		var bought = true
		while (left > 0 && bought) {
			bought = false
			for (i in order) {
				val c = cost(groups[i].unit)
				if (c > left) continue
				counts[i]++
				left -= c
				bought = true
			}
		}
		return groups.mapIndexed { i, g -> g.copy(count = counts[i]) }.filter { it.count > 0 }
	}
}
