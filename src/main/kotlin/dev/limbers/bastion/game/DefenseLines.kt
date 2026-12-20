package dev.limbers.bastion.game

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.BaseZone
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Place
import dev.limbers.bastion.core.map.SpawnCells
import dev.limbers.bastion.core.morale.Fighter
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.morale.MoraleLogic
import dev.limbers.bastion.core.morale.MoraleOptions
import dev.limbers.bastion.core.morale.MoraleTracker
import dev.limbers.bastion.core.morale.Station
import dev.limbers.bastion.core.place.Places
import dev.limbers.bastion.core.place.SiteState
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.squad.Squad
import dev.limbers.bastion.core.squad.SquadUnit
import dev.limbers.bastion.core.squad.Squads
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.ai.FallBackGoal
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel

/**
 * Las capas de la defensa de una partida (docs/planes/moral.md): la moral de los soldados aliados y su repliegue de la
 * puerta al patio y del patio a la torre, como `directSquads` y `AllyOrders.fallBack` de Bedrock. La cuenta es de `core`
 * (`Squads`, `MoraleTracker`); aquí se le dan las unidades y se aplica lo que decide.
 *
 * Con varios lugares en el mapa (docs/planes/lugares.md), cada uno tiene su línea, y quien es superado en la última capa
 * del suyo se retira andando a otro (`Places.refuge`). Aquí se lleva también qué lugares han caído en esta oleada.
 */
class DefenseLines(
	private val level: ServerLevel,
	map: MapDef,
	private val battle: Battle,
	/** Hasta dónde de su puesto sale a pelear un aliado en la puerta (el radio de la partida); vuelve a él en el descanso. */
	private val postRadius: Double,
	/** Si en esa casilla cabe alguien de pie (seca, con suelo y sitio para el cuerpo). */
	private val standable: (BlockPos) -> Boolean,
) {
	private val tracker = MoraleTracker()

	/** Los lugares del mapa: el primero, la base principal. */
	private val sites: List<Place> = map.sites
	private val zones = BaseZone.ofSites(map)

	/**
	 * Los grupos de cada lugar, por separado: dos vecinos con el muro en medio, uno de la aldea y otro de la base, no son
	 * del mismo grupo, y el susto de uno no es del otro.
	 */
	private val squads = Array<List<Squad>>(sites.size) { emptyList() }

	private val Place.hasCourtyard get() = rallyPoints.isNotEmpty()
	private val Place.hasKeep get() = keep.isNotEmpty()

	/** La última capa de cada lugar: quien ya está en ella resiste allí, o se va a otro lugar. */
	private val last = sites.map { MoraleLogic.lastLayer(it.hasCourtyard, it.hasKeep) }

	/**
	 * La línea de cada lugar: la capa más honda a la que se ha replegado alguien en esta oleada. Los refuerzos se suman a
	 * ella, y si es la torre, los invasores van a por ella (`onLineChanged`). Vuelve a la puerta en el descanso.
	 */
	private val lines = Array(sites.size) { Layer.FIELD }

	/** La línea de la base principal. */
	val line: Layer get() = lines[Places.BASE]

	/** Quién se entera de que la línea de un lugar ha cambiado (la partida, para cambiar la meta de los campos de flujo). */
	var onLineChanged: ((site: Int, layer: Layer) -> Unit)? = null

	/** Los lugares que han caído en esta oleada: no se recuperan hasta el descanso (Limbers, 2026-12-20). */
	private val fallen = BooleanArray(sites.size)

	/** De qué lugares se ha retirado alguien a otro en esta oleada: con el último, el lugar cae. */
	private val left = BooleanArray(sites.size)

	/** Quién se entera de que un lugar ha caído o de que, en el descanso, ya no hay ninguno caído. */
	var onFallenChanged: (() -> Unit)? = null

	/**
	 * Ese lugar está dentro del muro (la base, y los patios a los que se llega desde ella sin cruzar una puerta): para que
	 * caiga, el invasor tiene que haber pasado el muro. Si no, uno delante de la puerta cerrada, dentro del radio del
	 * patio, lo daba por caído (revisión de cierre de la Fase 7). Lo pone la partida.
	 */
	var walled: (Int) -> Boolean = { it == Places.BASE }

	fun fallen(site: Int): Boolean = fallen[site]

	/** Aliados que se han retirado a otro lugar en toda la partida (para las pruebas y el registro). */
	var moved = 0
		private set

	/** Aliados replegados en toda la partida (para las pruebas y el registro). */
	var routed = 0
		private set

	/** A qué punto de la capa (piso de la torre, punto del patio) va el siguiente: por turnos. */
	private var spotCursor = 0

	/** Una vez por segundo de oleada: agrupa a los soldados aliados, mira su moral y aplica los repliegues. */
	fun tick(now: Long) {
		if (sites.size == 1 && last[0] == Layer.FIELD) return
		checkFallen()
		val members = battle.defenders.filter { canFallBack(it) }
		val byId = members.associateBy { it.id }
		for (i in sites.indices) squads[i] = Squads.regroup(squads[i], members.filter { it.site == i }.map { SquadUnit(it.id, Side.ALLY, it.x, it.y, it.z) })
		val states = squads.flatMapIndexed { i, list -> list.map { i to it } }.map { (i, s) ->
			MoraleTracker.SquadState(i * SLOTS_PER_SITE + s.slot, s.members.mapNotNull { byId[it] }.map {
				MoraleTracker.Member(it.id, it.x, it.z, it.health.toDouble(), it.maxHealth.toDouble(), it.layer, it.site)
			})
		}
		val invaders = battle.invaders.filter { it.isAlive }
		// Con un solo lugar, la amenaza es la misma para todos; con varios, depende de si el grupo está dentro o fuera.
		val inside = fighters(invaders.filter { battle.inside(it) })
		val everyone = if (battle.severalSites) fighters(invaders) else inside
		fun threats(s: MoraleTracker.SquadState): List<Fighter> =
			if (everyone !== inside && s.members.any { m -> byId[m.id]?.let { !battle.inside(it) } == true }) everyone else inside
		// Cómo está cada lugar: solo se cuenta si algún grupo se rompe.
		val places by lazy { siteStates(invaders) }
		for (rout in tracker.check(now, states, ::threats) { m -> byId[m.id]?.let { next(it) { places } } }) {
			val who = rout.members.mapNotNull { byId[it] }
			val stays = who.filter { it.site == rout.site }
			val goes = who - stays.toSet()
			for (d in stays) fallBack(d, rout.to)
			for (d in goes) moveTo(d, rout.site, rout.to)
			routed += who.size
			moved += goes.size
			val place = sites[rout.site]
			// Con un solo lugar, como siempre: al patio o a la torre. Con varios, con el nombre del lugar.
			val where = when {
				stays.isEmpty() -> place.toName
				sites.size == 1 -> if (rout.to == Layer.KEEP) "a la torre" else "al patio"
				else -> (if (rout.to == Layer.KEEP) "al último reducto " else "al centro ") + place.ofName
			}
			Bastion.LOGGER.info("[bastion] Moral: ${who.size} aliados se repliegan $where (vida ${rout.own.toInt()} de ${rout.peak.toInt()}, " +
				"amenaza ${rout.threat.toInt()}): ${who.joinToString { "${it.id} en ${it.blockPosition().toShortString()} → ${it.fallBackTo?.toShortString()}" }}")
			val text = Component.literal("§6" + (if (who.size == 1) "Un aliado superado se repliega" else "${who.size} aliados superados se repliegan") + " $where.")
			for (player in level.players()) player.sendSystemMessage(text)
			// Quien llega de otro lugar se suma a la línea del nuevo, no la mueve.
			if (stays.isNotEmpty()) deepen(rout.site, rout.to)
		}
	}

	private fun deepen(site: Int, to: Layer) {
		if (to.ordinal <= lines[site].ordinal) return
		lines[site] = to
		onLineChanged?.invoke(site, to)
	}

	private fun fighters(units: List<Invader>) = units.map { Fighter(it.x, it.z, it.health.toDouble()) }

	/**
	 * Adónde se repliega un aliado superado: a la capa siguiente de su lugar y, desde la última, a otro lugar; nulo si no
	 * hay adónde ir andando (resiste ahí). Al llegar a otro se suma a su línea.
	 */
	private fun next(d: Defender, states: () -> List<SiteState>): Station? {
		val here = sites[d.site]
		MoraleLogic.nextLayer(d.layer, here.hasCourtyard, here.hasKeep)?.let { return Station(d.site, it) }
		if (d.site == Places.BASE) return null
		val to = Places.refuge(d.site, states()) { stepsTo(it, d) } ?: return null
		return Station(to, maxOf(lines[to], Layer.COURTYARD))
	}

	/** Pasos andando desde donde está `d` hasta el centro de un lugar; -1 si no se llega (o aún no se sabe). */
	private fun stepsTo(site: Int, d: Defender): Int = battle.siteFlows.getOrNull(site)?.let { battle.steps(it, d) } ?: -1

	/**
	 * Cómo está cada lugar: la vida de los suyos y la de los invasores a 12 bloques de alguno de ellos, como la moral. Los
	 * que aún van de camino cuentan con lo que tengan encima.
	 */
	private fun siteStates(invaders: List<Invader>, except: Defender? = null): List<SiteState> = sites.indices.map { i ->
		val own = battle.defenders.filter { it.isAlive && it.site == i && it !== except }
		val threats = invaders.filter { e -> own.any { battle.threatens(e, it) } }
		val threat = MoraleLogic.threatAround(own.map { Fighter(it.x, it.z, it.health.toDouble()) }, fighters(threats), MoraleOptions().radius)
		SiteState(own.sumOf { it.health.toDouble() }, threat, fallen[i], own.size, sites[i].allies.size)
	}

	/** El lugar que más necesita a este refuerzo, de los que alcanza andando (`Places.neediest`). */
	fun neediest(d: Defender): Int =
		// Sin contarle a él: ya está en la batalla, con el lugar de partida (revisión de cierre de la Fase 7).
		if (sites.size == 1) Places.BASE else Places.neediest(siteStates(battle.invaders.filter { it.isAlive }, except = d)) { stepsTo(it, d) >= 0 }

	/**
	 * Los lugares que caen: sin soldados suyos en pie (los escoltas están con su jugador, y un arquero en lo alto no sostiene
	 * el sitio), cuando los últimos se han retirado a otro o cuando entran invasores. Solo con varios lugares.
	 */
	private fun checkFallen() {
		if (sites.size == 1) return
		for (i in sites.indices) {
			if (fallen[i] || battle.defenders.any { it.isAlive && it.unit.ranged == null && it.site == i && it.escort == null }) continue
			if (!left[i] && battle.invaders.none { it.isAlive && zones[i]?.inside(it.x, it.y, it.z) == true && (!walled(i) || battle.inside(it)) }) continue
			fallen[i] = true
			Bastion.LOGGER.info("[bastion] Lugares: cae ${sites[i].name}; siguen en pie ${sites.indices.filter { !fallen[it] }.joinToString { sites[it].name }.ifEmpty { "ninguno" }}")
			val text = Component.literal("§cHa caído ${sites[i].name}.")
			for (player in level.players()) player.sendSystemMessage(text)
			onFallenChanged?.invoke()
		}
	}

	/**
	 * Puede replegarse: soldado (cuerpo a cuerpo), vivo, sin salida de la guardia ni reparación en curso, sin estar ya
	 * corriendo, sin estar en la última capa de la base (ahí resiste; de la de otro lugar se va a otro) y sin escoltar a un
	 * jugador (va con él, como en Bedrock).
	 */
	private fun canFallBack(d: Defender): Boolean =
		d.isAlive && d.unit.ranged == null && d.sortieTarget == null && d.repair == null && d.fallBackTo == null &&
			(d.layer != last[d.site] || d.site != Places.BASE) && d.escort == null

	/**
	 * Atajo de pruebas (`/bastion partida repliegue patio|torre`): todos los que pueden replegarse corren a la capa `to`,
	 * sin esperar a que la moral se rompa. Devuelve cuántos. No es del juego: ahorra esperar dos repliegues en Stonehill.
	 */
	fun forceFallBack(to: Layer): Int {
		fun has(p: Place) = if (to == Layer.KEEP) p.hasKeep else p.hasCourtyard
		val who = battle.defenders.filter { canFallBack(it) && it.layer.ordinal < to.ordinal && has(sites[it.site]) }
		for (d in who) fallBack(d, to)
		routed += who.size
		Bastion.LOGGER.info("[bastion] Moral: atajo de pruebas, ${who.size} aliados se repliegan ${if (to == Layer.KEEP) "a la torre" else "al patio"}: " +
			who.joinToString { "${it.id} → ${it.fallBackTo?.toShortString()}" })
		for (site in who.map { it.site }.distinct()) deepen(site, to)
		return who.size
	}

	/** El aliado corre a su casilla de la capa `to` (`FallBackGoal`) y la defiende al llegar. */
	private fun fallBack(d: Defender, to: Layer) {
		if (d.homePost == null) d.homePost = d.post
		val spot = spotIn(to, d)
		// Quien cazaba con la orden de ataque deja de hacerlo: se repliega y defiende su casilla.
		d.via = null
		d.hunting = false
		d.huntSpot = null
		d.layer = to
		d.post = spot
		d.postRadius = RALLY_RADIUS
		d.fallBackTo = spot
		d.fallBackStart = d.tickCount
		d.fallBackLimit = FallBackGoal.MAX_TICKS
		d.target = null
	}

	/** El aliado se retira a otro lugar, andando él, y desde ahora es de los suyos; en el descanso vuelve (`recall`). */
	private fun moveTo(d: Defender, site: Int, to: Layer) {
		val steps = stepsTo(site, d)
		if (d.homeSite == null) d.homeSite = d.site
		left[d.site] = true
		d.site = site
		fallBack(d, to)
		d.fallBackLimit = maxOf(FallBackGoal.MAX_TICKS, steps * TICKS_PER_STEP)
	}

	/**
	 * Una casilla libre para `who` en la capa, repartidos entre los puntos del mapa: en el patio, sus puntos; en la torre,
	 * sus pisos (uno a cada piso por turnos; si el suyo está lleno, otro). La de cada uno, alrededor del punto
	 * (`SpawnCells`): si no, todos querrían el mismo bloque. En la torre, en un 9x9 y sin nadie pegado: en la sala de
	 * Stonehill, amontonados en un 5x5, se empujaban y daban vueltas sin parar (Limbers, 2026-12-10).
	 *
	 * Ocupadas, solo las de los vivos que siguen en la capa: las de los caídos se vuelven a dar. Si no queda ninguna
	 * separada, una pegada a otra; y si ni eso, el punto del piso (docs/planes/torre-por-pisos.md).
	 */
	private fun spotIn(layer: Layer, who: Defender): BlockPos {
		val points = sites[who.site].let { if (layer == Layer.KEEP) it.keep else it.rallyPoints }
		val first = spotCursor++
		val taken = battle.defenders.filter { it !== who && it.isAlive && it.site == who.site && it.layer == layer }.mapNotNull { it.post }.map { Cell(it.x, it.y, it.z) }
		val radius = if (layer == Layer.KEEP) KEEP_RADIUS else SpawnCells.RADIUS
		val spacing = if (layer == Layer.KEEP) KEEP_SPACING else 1
		fun choose(point: Cell, spacing: Int) =
			SpawnCells(radius, spacing).also { cells -> taken.forEach(cells::reserve) }.choose(point) { standable(BlockPos(it.x, it.y, it.z)) }
		val centers = points.indices.map { i -> points[(first + i) % points.size].let { Cell(it.blockX, it.blockY, it.blockZ) } }
		val cell = centers.firstNotNullOfOrNull { choose(it, spacing) }
			?: (if (spacing > 1) centers.firstNotNullOfOrNull { choose(it, 1) } else null)
			?: centers.first()
		return BlockPos(cell.x, cell.y, cell.z)
	}

	/** El punto del patio de su lugar más cercano a `d`; nulo si no tiene patio. */
	private fun nearestRally(d: Defender): BlockPos? =
		sites[d.site].rallyPoints.minByOrNull { d.distanceToSqr(it.x, it.y, it.z) }?.let { BlockPos(it.blockX, it.blockY, it.blockZ) }

	/**
	 * Un refuerzo nuevo se suma a la línea: a `post` (su puesto de siempre) si la línea sigue en la puerta; si no, a una
	 * casilla de la capa de la línea, como si se hubiera replegado (en el descanso, a `post`).
	 */
	fun join(d: Defender, post: BlockPos) {
		val line = lines[d.site]
		if (line == Layer.FIELD) {
			d.post = post
			return
		}
		// El puesto de antes ya guardado (una retirada que no llegó, un escolta que vuelve) no se pisa.
		if (d.homePost == null) d.homePost = post
		d.layer = line
		d.post = spotIn(line, d)
		d.postRadius = RALLY_RADIUS
	}

	/**
	 * El descanso: cada replegado vuelve andando a su puesto de antes (y a su lugar, si se retiró a otro), y la moral, las
	 * líneas y los lugares caídos empiezan de cero. Devuelve cuántos vuelven.
	 */
	fun recall(): Int {
		var count = 0
		for (d in battle.defenders) {
			if (d.layer == Layer.FIELD && d.fallBackTo == null && d.homePost == null) continue
			// De la torre se baja primero al patio, y de ahí a la puerta: los dos tramos, cortos, los hace bien el buscador
			// del juego; de un tirón, desde los pisos de Stonehill, acababa en el camino de ronda sin salida.
			d.via = if (d.layer == Layer.KEEP) nearestRally(d) else null
			val home = d.homeSite
			if (home != null && battle.siteFlows.getOrNull(home)?.let { battle.reaches(it, d) } == false) {
				// Ya no se llega a su lugar (la puerta se cerró con él dentro): se queda a defender este.
				Bastion.LOGGER.info("[bastion] Lugares: el aliado ${d.id} no puede volver a ${sites[home].name}; se queda en ${sites[d.site].name}")
			} else {
				if (home != null) d.site = home
				d.homePost?.let { d.post = it }
			}
			d.homeSite = null
			d.homePost = null
			d.postRadius = postRadius
			d.layer = Layer.FIELD
			d.fallBackTo = null
			count++
		}
		tracker.clear()
		squads.fill(emptyList())
		val was = lines.copyOf()
		lines.fill(Layer.FIELD)
		left.fill(false)
		if (count > 0) Bastion.LOGGER.info("[bastion] Moral: descanso; $count aliados replegados vuelven a su puesto")
		for (i in was.indices) if (was[i] != Layer.FIELD) onLineChanged?.invoke(i, Layer.FIELD)
		if (fallen.any { it }) {
			fallen.fill(false)
			onFallenChanged?.invoke()
		}
		return count
	}

	companion object {
		/** En la torre, cada replegado espera en el 9x9 alrededor del punto de su piso (hasta 25 por piso)... */
		const val KEEP_RADIUS = 4

		/** ...y sin nadie en las casillas de al lado. */
		const val KEEP_SPACING = 2

		/**
		 * En el patio y en la torre, el replegado pelea con quien esté a 16 bloques de su casilla: la «Defensa» de Bedrock
		 * (`orders.ts`, alcanzables a 16 del punto de reunión). Con los 6 de los puestos de la puerta, en Stonehill los
		 * arqueros y magos invasores que ya habían entrado tiraban desde 10 bloques sin que nadie fuera a por ellos.
		 */
		const val RALLY_RADIUS = 16.0

		/**
		 * Plazo por paso para llegar a otro lugar (2 bloques por segundo: la mitad de lo que anda un jugador, con margen para
		 * cuestas y apelotonamientos); nunca menos que el del repliegue de siempre.
		 */
		const val TICKS_PER_STEP = 10

		/** Números de grupo que se reservan a cada lugar en la cuenta de la moral: de sobra para los de `SquadOptions`. */
		private const val SLOTS_PER_SITE = 1000
	}
}
