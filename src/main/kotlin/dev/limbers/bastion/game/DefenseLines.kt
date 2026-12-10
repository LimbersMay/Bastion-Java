package dev.limbers.bastion.game

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.SpawnCells
import dev.limbers.bastion.core.morale.Fighter
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.morale.MoraleLogic
import dev.limbers.bastion.core.morale.MoraleTracker
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.squad.Squad
import dev.limbers.bastion.core.squad.SquadUnit
import dev.limbers.bastion.core.squad.Squads
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel

/**
 * Las capas de la defensa de una partida (docs/planes/moral.md): la moral de los soldados aliados y su repliegue de la
 * puerta al patio y del patio a la torre, como `directSquads` y `AllyOrders.fallBack` de Bedrock. La cuenta es de `core`
 * (`Squads`, `MoraleTracker`); aquí se le dan las unidades y se aplica lo que decide.
 */
class DefenseLines(
	private val level: ServerLevel,
	private val map: MapDef,
	private val battle: Battle,
	/** Hasta dónde de su puesto sale a pelear un aliado en la puerta (el radio de la partida); vuelve a él en el descanso. */
	private val postRadius: Double,
	/** Si en esa casilla cabe alguien de pie (seca, con suelo y sitio para el cuerpo). */
	private val standable: (BlockPos) -> Boolean,
) {
	private val tracker = MoraleTracker()
	private var squads: List<Squad> = emptyList()
	private val hasCourtyard = map.rallyPoints.isNotEmpty()
	private val hasKeep = map.keep != null

	/** La última capa del mapa: quien ya está en ella resiste allí. */
	private val last = MoraleLogic.lastLayer(hasCourtyard, hasKeep)

	/**
	 * La línea: la capa más honda a la que se ha replegado alguien en esta oleada. Los refuerzos se suman a ella, y si es
	 * la torre, los invasores van a por ella (`onLineChanged`). Vuelve a la puerta en el descanso.
	 */
	var line = Layer.FIELD
		private set

	/** Quién se entera de que la línea ha cambiado (la partida, para cambiar la meta de los campos de flujo). */
	var onLineChanged: ((Layer) -> Unit)? = null

	/** Aliados replegados en toda la partida (para las pruebas y el registro). */
	var routed = 0
		private set

	/** Las casillas ya dadas en cada capa: cada replegado, la suya. */
	private val spots = HashMap<Layer, SpawnCells>()
	private var spotCursor = 0

	/** Una vez por segundo de oleada: agrupa a los soldados aliados, mira su moral y aplica los repliegues. */
	fun tick(now: Long) {
		if (last == Layer.FIELD) return
		val members = battle.defenders.filter { canFallBack(it) }
		val byId = members.associateBy { it.id }
		squads = Squads.regroup(squads, members.map { SquadUnit(it.id, Side.ALLY, it.x, it.y, it.z) })
		val states = squads.map { s ->
			MoraleTracker.SquadState(s.slot, s.members.mapNotNull { byId[it] }.map {
				MoraleTracker.Member(it.id, it.x, it.z, it.health.toDouble(), it.maxHealth.toDouble(), it.layer)
			})
		}
		val enemies = battle.invaders.filter { threatens(it) }.map { Fighter(it.x, it.z, it.health.toDouble()) }
		for (rout in tracker.check(now, states, enemies, hasCourtyard, hasKeep)) {
			val who = rout.members.mapNotNull { byId[it] }
			for (d in who) fallBack(d, rout.to)
			routed += who.size
			val where = if (rout.to == Layer.KEEP) "a la torre" else "al patio"
			Bastion.LOGGER.info("[bastion] Moral: ${who.size} aliados se repliegan $where (vida ${rout.own.toInt()} de ${rout.peak.toInt()}, " +
				"amenaza ${rout.threat.toInt()}): ${who.joinToString { "${it.id} en ${it.blockPosition().toShortString()} → ${it.fallBackTo?.toShortString()}" }}")
			val text = Component.literal("§6" + (if (who.size == 1) "Un aliado superado se repliega" else "${who.size} aliados superados se repliegan") + " $where.")
			for (player in level.players()) player.sendSystemMessage(text)
			if (rout.to.ordinal > line.ordinal) {
				line = rout.to
				onLineChanged?.invoke(line)
			}
		}
	}

	/**
	 * Puede replegarse: soldado (cuerpo a cuerpo), vivo, sin salida de la guardia ni reparación en curso, sin estar ya
	 * corriendo, sin estar en la última capa (ahí resiste) y sin escoltar a un jugador (va con él, como en Bedrock).
	 */
	private fun canFallBack(d: Defender): Boolean =
		d.isAlive && d.unit.ranged == null && d.sortieTarget == null && d.repair == null && d.fallBackTo == null && d.layer != last && d.escort == null

	/**
	 * Cuenta como amenaza: vivo y, con la puerta cerrada, ya dentro (el campo de andar, que no cruza el muro, llega hasta
	 * él). Si no, los de la puerta se replegarían por la horda del otro lado del muro antes de la brecha.
	 */
	private fun threatens(e: Invader): Boolean = e.isAlive && battle.inside(e)

	/** El aliado corre a su casilla de la capa `to` (`FallBackGoal`) y la defiende al llegar. */
	private fun fallBack(d: Defender, to: Layer) {
		if (d.homePost == null) d.homePost = d.post
		val spot = spotIn(to)
		// Quien cazaba con la orden de ataque deja de hacerlo: se repliega y defiende su casilla.
		d.hunting = false
		d.huntSpot = null
		d.layer = to
		d.post = spot
		d.postRadius = RALLY_RADIUS
		d.fallBackTo = spot
		d.fallBackStart = d.tickCount
		d.target = null
	}

	/**
	 * Una casilla libre para un aliado en la capa: en el patio, repartidos entre sus puntos del mapa; en la torre, junto a
	 * su punto. La de cada uno, en el 5x5 alrededor del punto (`SpawnCells`): si no, todos querrían el mismo bloque.
	 */
	private fun spotIn(layer: Layer): BlockPos {
		val points = if (layer == Layer.KEEP) listOfNotNull(map.keep) else map.rallyPoints
		val point = points[spotCursor++ % points.size]
		val center = Cell(point.blockX, point.blockY, point.blockZ)
		val cell = spots.getOrPut(layer) { SpawnCells() }.choose(center) { standable(BlockPos(it.x, it.y, it.z)) } ?: center
		return BlockPos(cell.x, cell.y, cell.z)
	}

	/**
	 * Un refuerzo nuevo se suma a la línea: a `post` (su puesto de siempre) si la línea sigue en la puerta; si no, a una
	 * casilla de la capa de la línea, como si se hubiera replegado (en el descanso, a `post`).
	 */
	fun join(d: Defender, post: BlockPos) {
		if (line == Layer.FIELD) {
			d.post = post
			return
		}
		// El puesto de antes ya guardado (una retirada que no llegó, un escolta que vuelve) no se pisa.
		if (d.homePost == null) d.homePost = post
		d.layer = line
		d.post = spotIn(line)
		d.postRadius = RALLY_RADIUS
	}

	/**
	 * El descanso: cada replegado vuelve andando a su puesto de antes, y la moral y la línea empiezan de cero. Devuelve
	 * cuántos vuelven.
	 */
	fun recall(): Int {
		var count = 0
		for (d in battle.defenders) {
			if (d.layer == Layer.FIELD && d.fallBackTo == null && d.homePost == null) continue
			d.homePost?.let { d.post = it }
			d.homePost = null
			d.postRadius = postRadius
			d.layer = Layer.FIELD
			d.fallBackTo = null
			count++
		}
		tracker.clear()
		squads = emptyList()
		spots.clear()
		val was = line
		line = Layer.FIELD
		if (count > 0) Bastion.LOGGER.info("[bastion] Moral: descanso; $count aliados replegados vuelven a su puesto")
		if (was != Layer.FIELD) onLineChanged?.invoke(line)
		return count
	}

	companion object {
		/**
		 * En el patio y en la torre, el replegado pelea con quien esté a 16 bloques de su casilla: la «Defensa» de Bedrock
		 * (`orders.ts`, alcanzables a 16 del punto de reunión). Con los 6 de los puestos de la puerta, en Stonehill los
		 * arqueros y magos invasores que ya habían entrado tiraban desde 10 bloques sin que nadie fuera a por ellos.
		 */
		const val RALLY_RADIUS = 16.0
	}
}
