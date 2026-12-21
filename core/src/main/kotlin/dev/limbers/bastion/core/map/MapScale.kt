package dev.limbers.bastion.core.map

/**
 * Un mapa con las oleadas multiplicadas, para buscar el techo de unidades (Fase 7, bloque A, docs/planes/fase-7.md):
 * `/bastion partida empezar <id> <veces>`. Es una herramienta de medida, no una dificultad: no toca el archivo del
 * mapa, y los mapas se juegan con sus cifras.
 *
 * Se multiplica cada grupo de cada oleada (y su presupuesto, si lo tiene) y de cada tropa de brecha, y los refuerzos aliados (el mínimo en el campo, la
 * reserva y la tanda), para que los dos bandos crezcan a la vez. Los aliados del principio no: son los del mapa, cada uno
 * en su sitio.
 */
object MapScale {
	fun scaled(map: MapDef, times: Int): MapDef {
		require(times >= 1) { "MapScale: veces debe ser 1 o más, no $times" }
		if (times == 1) return map
		fun List<UnitCount>.times() = map { it.copy(count = it.count * times) }
		return map.copy(
			waves = map.waves.map { it.copy(groups = it.groups.times(), batchSize = it.batchSize * times, budget = it.budget?.times(times)) },
			gates = map.gates.map { it.copy(breachTroops = it.breachTroops.times()) },
			reinforcements = map.reinforcements?.let {
				it.copy(minField = it.minField * times, reservePerWave = it.reservePerWave * times, batch = it.batch * times)
			},
		)
	}
}
