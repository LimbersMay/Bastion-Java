package dev.limbers.bastion.core.map

import dev.limbers.bastion.core.unit.Role
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.core.unit.Units
import dev.limbers.bastion.core.wave.FieldCap

/**
 * Comprueba un mapa: devuelve la lista de problemas, vacía si está bien. Viene de `../Bastion/scripts/maps/validate.ts`,
 * sin lo que comprobaba de los parches de Bedrock, y con dos cosas nuevas: cada punto debe caer dentro de `area`, y
 * cada unidad debe ser del bando que toca (aliados en `allies`, invasores en las oleadas).
 */
object MapValidator {
	/** Lo más grande que se acepta para un muro, en bloques. */
	const val MAX_WALL_VOLUME = 32_768L

	/** Lo más que lleva una unidad en escaleras de mano: un montón del juego. */
	const val MAX_LADDERS = 64

	private val ID = Regex("[a-z0-9_-]+")
	private val BLOCK_ID = Regex("[a-z0-9_.-]+(:[a-z0-9_./-]+)?")

	fun validate(map: MapDef): List<String> {
		val errors = ArrayList<String>()
		fun err(msg: String) = errors.add(msg)

		if (!map.id.matches(ID)) err("id: solo minúsculas, números, _ y -")
		if (map.name.isBlank()) err("name: falta el nombre")
		if (!map.dimension.matches(BLOCK_ID)) err("dimension: id no válido «${map.dimension}»")

		fun point(label: String, p: Pos) {
			if (!listOf(p.x, p.y, p.z).all { it.isFinite() }) err("$label: coordenadas no válidas")
			else if (!map.area.contains(p)) err("$label: [${p.x}, ${p.y}, ${p.z}] queda fuera de area")
		}

		fun points(label: String, list: List<Pos>, required: Boolean = false) {
			if (required && list.isEmpty()) err("$label: hace falta al menos un punto")
			list.forEachIndexed { i, p -> point("$label[$i]", p) }
		}

		fun unit(label: String, id: String, side: Side) {
			val def = Units.byId(id)
			if (def == null) err("$label: unidad desconocida «$id»")
			else if (def.side != side) err("$label: «$id» no es del bando ${side.name.lowercase()}")
		}

		fun count(label: String, value: Int, min: Int) {
			if (value < min) err("$label: debe ser $min o más (es $value)")
		}

		/** Las escaleras de un grupo: de 0 a un montón del juego, y solo para quien las pone (los invasores cuerpo a cuerpo). */
		fun ladders(label: String, g: UnitCount) {
			if (g.ladders !in 0..MAX_LADDERS) err("$label.ladders: de 0 a $MAX_LADDERS (es ${g.ladders})")
			else if (g.ladders > 0 && Units.byId(g.unit)?.role != Role.MELEE) err("$label.ladders: «${g.unit}» no pone escaleras (solo los que pelean cuerpo a cuerpo)")
		}

		if (map.gates.isEmpty()) err("gates: hace falta al menos una puerta")
		val gateIds = HashSet<String>()
		map.gates.forEachIndexed { gi, g ->
			val label = "gates[$gi]"
			if (!g.id.matches(ID)) err("$label.id: solo minúsculas, números, _ y -")
			if (!gateIds.add(g.id)) err("$label.id: repetido «${g.id}»")
			point("$label.outside", g.outside)
			point("$label.inside", g.inside)
			if (g.walls.isEmpty()) err("$label.walls: hace falta al menos un tramo de muro")
			g.walls.forEachIndexed { i, w ->
				val wl = "$label.walls[$i]"
				point("$wl.from", w.from)
				point("$wl.to", w.to)
				if (!w.block.matches(BLOCK_ID)) err("$wl.block: bloque no válido «${w.block}» (id sin estados, como dark_oak_planks)")
				if (w.box.volume > MAX_WALL_VOLUME) err("$wl: demasiado grande (${w.box.volume} bloques; máximo $MAX_WALL_VOLUME)")
				if (w.box.maxY - w.box.minY + 1 < 2) err("$wl: el muro necesita al menos 2 bloques de alto")
				if (w.box.contains(g.inside)) err("$wl: la meta (inside) no puede quedar dentro del muro")
				if (w.box.contains(g.outside)) err("$wl: el punto de fuera (outside) no puede quedar dentro del muro")
				w.replace?.let { r ->
					val b = r.box
					if (!w.box.contains(b.minX, b.minY, b.minZ) || !w.box.contains(b.maxX, b.maxY, b.maxZ)) err("$wl.replace: la caja tiene que quedar dentro del tramo")
					if (r.blocks.isEmpty()) err("$wl.replace.blocks: hace falta al menos un bloque")
					r.blocks.filterNot { it.matches(BLOCK_ID) }.forEach { err("$wl.replace.blocks: bloque no válido «$it»") }
				}
			}
			g.breachTroops.forEachIndexed { i, t ->
				unit("$label.breachTroops[$i]", t.unit, Side.INVADER)
				count("$label.breachTroops[$i].count", t.count, 1)
				ladders("$label.breachTroops[$i]", t)
			}
		}

		points("playerSpawns", map.playerSpawns, required = true)
		points("invaderSpawns", map.invaderSpawns, required = true)
		points("flankSpawns", map.flankSpawns)
		points("boatSpawns", map.boatSpawns)
		if (map.boatSpawns.isNotEmpty() && (map.waves.flatMap { it.groups } + map.gates.flatMap { it.breachTroops }).none { it.boat })
			err("boatSpawns: ningún grupo lleva barco (boat), así que nadie sale de ahí")
		if (map.flankSpawns.isNotEmpty() && map.digZones.isEmpty()) err("flankSpawns: requiere digZones, o esas unidades no tienen por dónde abrirse paso")
		map.digZones.forEachIndexed { i, z ->
			point("digZones[$i].from", z.from)
			point("digZones[$i].to", z.to)
		}
		/** Lo que tiene cualquier lugar (docs/planes/lugares.md); `at`, el principio de la etiqueta: vacío en la base. */
		fun place(at: String, p: Place) {
			p.allies.forEachIndexed { i, a ->
				unit("${at}allies[$i].unit", a.unit, Side.ALLY)
				point("${at}allies[$i].at", a.at)
			}
			p.defensePosts.forEachIndexed { i, post ->
				point("${at}defensePosts[$i].at", post.at)
				post.capacity?.let { count("${at}defensePosts[$i].capacity", it, 1) }
			}
			points("${at}rallyPoints", p.rallyPoints)
			points("${at}keep", p.keep)
			p.sortiePoint?.let { point("${at}sortiePoint", it) }
		}
		val sites = map.sites
		place("", sites.first())
		if (map.baseName.isBlank()) err("baseName: falta el nombre")
		// Con varios lugares, la base también necesita un sitio al que retirarse.
		if (map.places.isNotEmpty() && map.rallyPoints.isEmpty()) err("rallyPoints: con places hace falta al menos un punto")
		val placeIds = hashSetOf(sites.first().id)
		map.places.forEachIndexed { i, p ->
			val label = "places[$i]"
			if (!p.id.matches(ID)) err("$label.id: solo minúsculas, números, _ y -")
			if (!placeIds.add(p.id)) err("$label.id: repetido «${p.id}»")
			if (p.name.isBlank()) err("$label.name: falta el nombre")
			if (p.rallyPoints.isEmpty()) err("$label.rallyPoints: hace falta al menos un punto")
			place("$label.", p)
		}

		map.reinforcements?.let { r ->
			points("reinforcements.spawns", r.spawns, required = true)
			if (r.units.isEmpty()) err("reinforcements.units: hace falta al menos una unidad")
			r.units.forEachIndexed { i, u -> unit("reinforcements.units[$i]", u, Side.ALLY) }
			count("reinforcements.minField", r.minField, 0)
			count("reinforcements.reservePerWave", r.reservePerWave, 0)
			count("reinforcements.batch", r.batch, 1)
			if (r.everySeconds <= 0) err("reinforcements.everySeconds: debe ser mayor que 0")
		}

		if (map.waves.isEmpty()) err("waves: hace falta al menos una oleada")
		map.waves.forEachIndexed { i, w ->
			if (w.groups.isEmpty()) err("waves[$i]: sin grupos")
			count("waves[$i].batchSize", w.batchSize, 1)
			count("waves[$i].batchIntervalTicks", w.batchIntervalTicks, 0)
			w.budget?.let { count("waves[$i].budget", it, 1) }
			w.groups.forEachIndexed { j, g ->
				unit("waves[$i].groups[$j].unit", g.unit, Side.INVADER)
				count("waves[$i].groups[$j].count", g.count, 1)
				ladders("waves[$i].groups[$j]", g)
			}
		}

		count("lives", map.lives, 1)
		map.fieldCap?.let { count("fieldCap", it, 1) }
		// Los aliados del principio salen todos: si no caben bajo el tope, el tope no se cumpliría (revisión de la Fase 7).
		val cap = map.fieldCap ?: FieldCap.DEFAULT
		if (map.garrison > cap) err("fieldCap: ${map.garrison} aliados al empezar no caben en un tope de $cap")
		if (map.countdownSeconds < 0) err("countdownSeconds: no puede ser negativo")
		if (map.intermissionSeconds < 0) err("intermissionSeconds: no puede ser negativo")
		return errors
	}
}
