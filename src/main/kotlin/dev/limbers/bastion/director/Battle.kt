package dev.limbers.bastion.director

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.AllyArcher
import dev.limbers.bastion.unit.AllyPyromancer
import dev.limbers.bastion.unit.ArcaneMagic
import dev.limbers.bastion.unit.Archery
import dev.limbers.bastion.unit.Pyromancy
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.InvaderArcher
import dev.limbers.bastion.unit.InvaderMage
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.world.GateWalls
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.flow.SpatialGrid
import dev.limbers.bastion.core.game.GuardSortie
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.orders.Rescue
import dev.limbers.bastion.core.unit.ArcherAdvance
import dev.limbers.bastion.core.unit.Role
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Una batalla: sus unidades, el campo de flujo que siguen los invasores hacia su meta, y las rejillas de cada bando
 * para elegir enemigo. Las unidades de una batalla no buscan enemigo por su cuenta (`NearestAttackableTargetGoal` del
 * juego mira a todas las entidades cercanas): se lo asigna `BattleDirector`, por turnos.
 */
class Battle(val level: ServerLevel, flow: FlowField) {
	/**
	 * El campo de flujo de andar: el de quien no pica ni trepa (arqueros, magos). La partida lo cambia cuando cambia el
	 * terreno (por ejemplo, al abrirse una brecha).
	 */
	var flow: FlowField = flow

	/**
	 * Los campos de asalto de la partida (`core.flow.FlowGraph`, docs/planes/escaleras-y-flujo.md), que cuentan picar y
	 * trepar como costes: el de los soldados y el de los que llevan escaleras de mano. Nulos: la batalla no los tiene
	 * (las escenas de prueba) y todos siguen el de andar.
	 */
	var assaultFlow: FlowField? = null
	var ladderFlow: FlowField? = null

	/**
	 * El campo de los que llevan barco (docs/planes/barcos.md): el de asalto, contando además embarcar, remar y
	 * desembarcar (`Moves` con `boats`). Nulo: nadie lleva barco.
	 */
	var boatFlow: FlowField? = null

	/**
	 * El de los pasajeros (docs/planes/pasajeros.md): andar y cruzar en barco, sin picar ni escaleras, que no saben hacer.
	 * Lo siguen los arqueros y magos que cruzan en barco, si llega a donde están. Nulo: ninguno cruza.
	 */
	var passengerFlow: FlowField? = null

	/** Los barcos que han puesto los invasores en el agua: se quitan al acabar la partida. */
	val boats = ArrayList<AbstractBoat>()

	/** Barcos con alguien a bordo que esperan a un compañero antes de zarpar (`BoatGoal`). */
	private val waiting = HashSet<AbstractBoat>()

	fun addBoat(boat: AbstractBoat) {
		boats.removeIf { !it.isAlive }
		boats.add(boat)
	}

	fun markWaiting(boat: AbstractBoat, wait: Boolean) {
		if (wait) waiting.add(boat) else waiting.remove(boat)
	}

	/** El barco espera a un compañero: aún se puede subir. */
	fun boatWaiting(boat: AbstractBoat): Boolean = boat in waiting

	/**
	 * El campo de acercamiento de la partida: andando, hasta delante de cada puerta (`Gate.outside`). Lo siguen los
	 * invasores que no pican ni trepan (arqueros y magos) mientras la puerta está cerrada y el campo de andar no llega
	 * hasta ellos. Sin él suben con el buscador de rutas del juego (`ApproachGateGoal`), que con varios a la vez y a 40
	 * bloques de la puerta daba ticks de más de 50 ms. Nulo: la batalla no lo tiene.
	 */
	var approachFlow: FlowField? = null

	/**
	 * El interior del castillo (docs/planes/replegados-defienden-el-castillo.md): el campo de andar calculado con la puerta
	 * cerrada, que no llega a ningún punto de salida de los invasores. Lo pone la partida y no cambia con la brecha. Nulo:
	 * el mapa no tiene muro de puerta, o aún no se ha calculado.
	 */
	var castle: FlowField? = null

	/**
	 * La unidad está dentro del castillo: su interior llega hasta ella, y el campo de andar de ahora también. Lo segundo
	 * deja fuera las cornisas y lo que queda fuera de la caja del campo: quien persigue hasta allí ya no sabe volver
	 * (`WalkTo` necesita el campo), y en Stonehill dos soldados se quedaron en una cornisa sin reparar la puerta. Sin
	 * interior conocido, nunca.
	 */
	fun inCastle(unit: SiegeUnit): Boolean = castle?.let { reaches(it, unit) } == true && reaches(siteFlows.getOrNull(0) ?: flow, unit)

	/**
	 * En un mapa con varios lugares (docs/planes/lugares.md), el campo de andar hasta cada uno, en el orden de
	 * `MapDef.sites`: por él van los aliados de un lugar a otro. Los invasores siguen `flow`, que lleva al lugar en pie más
	 * cercano. Vacío: un solo lugar, y `flow` sirve para todos. Los pone la partida; nulo, el que aún no está calculado.
	 */
	var siteFlows: Array<FlowField?> = emptyArray()

	val severalSites: Boolean get() = siteFlows.size > 1

	/** El campo de andar por el que se mueve un aliado: el de su lugar o, con un solo lugar, el de todos. */
	fun flowOf(unit: SiegeUnit): FlowField = (unit as? Defender)?.let { siteFlows.getOrNull(it.site) } ?: flow

	/**
	 * En el hueco de un tramo del muro de la puerta (la brecha) y al alcance del campo de andar. El interior del castillo
	 * se calculó con el muro en pie, así que el hueco no cuenta como dentro: quien persigue a uno de dentro no lo suelta
	 * ahí (si no, con cada golpe que lo devolvía al hueco, el replegado se daba la vuelta y recibía sin responder).
	 */
	fun inBreach(unit: SiegeUnit): Boolean =
		walls?.contains(floor(unit.x).toInt(), floor(unit.y + 0.01).toInt(), floor(unit.z).toInt()) == true && reaches(flow, unit)

	/** Quién se entera de que ha cambiado un bloque (la partida, para poner al día sus campos por zonas). */
	var onBlockChanged: ((BlockPos) -> Unit)? = null

	/** A quién pedirle que el campo de asalto llegue hasta una casilla donde hay un invasor y aún no llega. */
	var onUnreached: ((Int, Int, Int) -> Unit)? = null

	/** Último tick en que un atascado pidió revisar su zona: como mucho una vez cada [STUCK_REVISIT_TICKS]. */
	private var lastRevisit = -STUCK_REVISIT_TICKS

	/** El campo que sigue esa unidad: el de asalto si pica y trepa (con escaleras, si las lleva); si no, el de andar. */
	fun flowFor(unit: SiegeUnit): FlowField = when {
		unit !is Invader -> flow
		// A bordo, o con barco en la mano: el de los barcos, que también le lleva a pie desde la otra orilla. Sin barco
		// (lo perdió al bajar al agua), el de siempre: el de barcos le mandaría a embarcar sin nada que poner. Y si el de
		// barcos le pide más escaleras de las que lleva (`ladderFieldFailed`), también: sube por las que han puesto otros.
		// El arquero o el mago, el de los pasajeros, si le llega (con la puerta cerrada no llega: entonces, lo de siempre).
		unit.isPassenger && unit.hasAssault && boatFlow != null -> boatFlow!!
		unit.boat && unit.hasAssault && boatFlow != null && !unit.ladderFieldFailed -> boatFlow!!
		(unit.boat || unit.rowed) && !unit.hasAssault && passengerFlow?.let { reaches(it, unit) } == true -> passengerFlow!!
		// Quien no pica ni trepa: el de andar si llega hasta él (puerta abierta); si no, el de acercarse a la puerta.
		// Con otra puerta abierta (o un lugar en pie al otro lado), el de andar le haría rodear el castillo: sigue con la
		// suya mientras apoya desde fuera.
		!unit.hasAssault -> approachFlow?.takeUnless { reaches(flow, unit) && !keepsToGate(unit) } ?: flow
		unit.ladders > 0 && !unit.ladderFieldFailed -> ladderFlow ?: assaultFlow ?: flow
		else -> assaultFlow ?: flow
	}

	/** El arquero o el mago se queda en su puerta cerrada, aunque el campo de andar le llegue dando un rodeo. */
	private fun keepsToGate(unit: Invader): Boolean =
		shutOut(unit) && !nearerSite(unit) && (unit !is InvaderArcher || unit.advance.state == ArcherAdvance.State.SUPPORT)

	/** Si ese campo llega a donde está la unidad (en el aire mira también la casilla de arriba y la de abajo). */
	fun reaches(field: FlowField, unit: LivingEntity): Boolean = steps(field, unit) >= 0

	/** Los pasos que hay por ese campo desde donde está la unidad hasta su meta, o -1 si no llega. */
	fun steps(field: FlowField, unit: LivingEntity): Int {
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		for (dy in HERE) field.distance(x, y + dy, z).let { if (it >= 0) return it }
		return -1
	}

	/** Una unidad ha roto o puesto el bloque de `pos` (ha picado, ha colocado un tramo de escalera, un proyectil ha mordido el muro). */
	fun blockChanged(pos: BlockPos) {
		onBlockChanged?.invoke(pos)
	}

	/**
	 * Una unidad que sigue el campo lleva un rato sin avanzar, o el campo le pide un paso que el mundo ya no permite:
	 * puede que haya cambiado un bloque sin avisar (un jugador que construye). Se vuelve a leer lo que rodea a la unidad
	 * (2 casillas a cada lado, del suelo que pisa a por encima de la cabeza), que es lo que decide sus próximos pasos.
	 * Como mucho una vez cada [STUCK_REVISIT_TICKS] en toda la batalla (en un atasco de gente no avanzar es lo normal):
	 * devuelve si se ha hecho, para que quien no tuvo turno lo pida otra vez enseguida.
	 */
	fun revisit(around: BlockPos): Boolean {
		if (onBlockChanged == null) return true
		if (ticks - lastRevisit < STUCK_REVISIT_TICKS) return false
		lastRevisit = ticks
		for (dx in -2..2) for (dz in -2..2) for (dy in -1..2) blockChanged(around.offset(dx, dy, dz))
		return true
	}

	val invaders = ArrayList<Invader>()
	val defenders = ArrayList<Defender>()

	/**
	 * Los monstruos del juego que los aliados deben ir a buscar (docs/planes/intrusos.md): los de dentro del castillo y los
	 * que han herido a un jugador. Los pone la partida (`game.Intruders`) una vez por segundo; siempre después de los
	 * invasores. Al cambiar la lista se olvida a qué intrusos se llegaba andando: se vuelve a mirar cada segundo.
	 */
	var intruders: List<Mob> = emptyList()
		set(value) {
			field = value
			intruderWalks.clear()
		}

	/**
	 * Si el aliado llega andando al intruso, por par (aliado, intruso), hasta que cambie la lista. Un monstruo al otro lado
	 * del muro está en la zona del castillo pero no se llega a él: sin esto, el soldado dejaba su puesto y se quedaba
	 * pegado al muro (revisión del bloque C).
	 */
	private val intruderWalks = HashMap<Long, Boolean>()

	/** El aliado llega andando hasta el intruso: una ruta completa del buscador del juego, como la salida de la guardia. */
	internal fun walksTo(u: Defender, intruder: Mob): Boolean =
		intruderWalks.getOrPut((u.id.toLong() shl 32) or (intruder.id.toLong() and 0xffffffffL)) {
			u.navigation.createPath(intruder, 0)?.canReach() == true
		}

	internal val invaderGrid = SpatialGrid<Invader>(GRID_CELL)
	internal val defenderGrid = SpatialGrid<Defender>(GRID_CELL)
	internal var cursor = 0
	internal var ticks = 0L

	/** Invasores cuerpo a cuerpo que aún no han salido (lo pone la partida). */
	var pendingMelee = 0

	/** Quedan invasores cuerpo a cuerpo, vivos o por salir: los arqueros invasores los cubren desde fuera. */
	var escorted = false
		internal set

	/** La salida de la guardia contra un tirador al que no alcanzan desde sus puestos. */
	val sortie = GuardSortie()

	/**
	 * Alguna puerta está abierta (lo pone la partida al abrirse la brecha, o al empezar si ya lo estaba). Con ella, el
	 * pirómano dispara más lejos (`Ranged.breachRadius`), como en Bedrock al pasar de patrulla a combate.
	 */
	val breached: Boolean get() = openGates.isNotEmpty()

	/** Las puertas abiertas (`Gate.id`). Cada una va por su cuenta (docs/planes/ice-castle.md). */
	var openGates: Set<String> = emptySet()

	/**
	 * Hay brecha, pero no en su puerta (la más cercana): `e` está fuera, delante de una que sigue cerrada. Para él el
	 * asedio sigue; entrar por la otra sería rodear el castillo. Con una sola puerta, nunca.
	 */
	fun atClosedGate(e: LivingEntity): Boolean {
		val w = walls ?: return false
		if (!breached || w.gates.size < 2) return false
		val gate = w.nearest(e.position()) ?: return false
		return (gate.id !in openGates || !crossable(gate)) && castle?.let { reaches(it, e) } != true
	}

	/**
	 * Por esa puerta abierta se pasa andando: el campo de andar la cruza, en vez de llegar a ella rodeando el castillo por
	 * otra. Con un hueco en alto en la del este y la del oeste abierta a ras de suelo, el mago del este se iba a rodear
	 * el castillo en vez de seguir con su muro (revisión de cierre de la Fase 7). Se da por cruzada si desde fuera hay
	 * como mucho el doble de pasos que de fuera a dentro en línea recta, más un margen, de lo que hay desde dentro.
	 */
	private fun crossable(gate: dev.limbers.bastion.core.map.Gate): Boolean {
		val out = stepsAt(flow, gate.outside)
		val ins = stepsAt(flow, gate.inside)
		// Sin el punto de dentro en el campo no se sabe: como antes, abierta. Sin el de fuera, desde fuera no se llega a nada.
		if (ins < 0) return true
		if (out < 0) return false
		val span = abs(gate.outside.x - gate.inside.x) + abs(gate.outside.y - gate.inside.y) + abs(gate.outside.z - gate.inside.z)
		return out - ins <= 2 * span + CROSSING_SLACK
	}

	private fun stepsAt(field: FlowField, p: dev.limbers.bastion.core.map.Pos): Int {
		for (dy in HERE) field.distance(p.blockX, p.blockY + dy, p.blockZ).let { if (it >= 0) return it }
		return -1
	}

	/** Los muros de las puertas de la partida, si los tiene: los magos invasores los atacan hasta la brecha. */
	var walls: GateWalls? = null

	/** Los invasores aún tienen la puerta cerrada: los magos atacan el muro y no a las unidades. */
	val sieging: Boolean get() = !breached && walls != null

	/**
	 * Ese mago ataca el muro de su puerta, que sigue cerrada. Si antes de llegar a ella hay otro lugar en pie (una aldea
	 * fuera del muro, docs/planes/lugares.md), no: pelea allí, y al muro va cuando caiga.
	 */
	fun siegesWall(mage: SiegeUnit): Boolean = shutOut(mage) && !nearerSite(mage)

	/**
	 * Hay muro y la puerta de `e` sigue cerrada; o se ha abierto, pero el campo de andar aún no llega hasta él: el hueco
	 * está en alto y no se cruza a pie. El mago sigue mordiendo el muro hasta que se pueda pasar (en Ice Castle se quedaban
	 * delante, sin nada a lo que tirar, y la oleada no se acababa).
	 */
	private fun shutOut(e: LivingEntity): Boolean = walls != null && (!breached || atClosedGate(e) || !reaches(flow, e))

	/**
	 * El campo de andar le lleva a algún sitio más cerca que su puerta: un lugar en pie de fuera del muro. Más lejos no
	 * cuenta: sería rodear el castillo hasta otra puerta abierta, o hasta una aldea del otro lado.
	 */
	private fun nearerSite(unit: SiegeUnit): Boolean {
		val toSite = steps(flow, unit)
		val toGate = approachFlow?.let { steps(it, unit) } ?: -1
		return toSite >= 0 && (toGate < 0 || toSite < toGate)
	}

	/**
	 * Un arquero ha soltado la flecha `arrowId` hacia `target`. Cuenta para saber si el fuego del arquero invasor sirve
	 * (`ArcherAdvance`) y, si iba a un soldado en su puesto que no le alcanza desde allí, para la salida de la guardia.
	 */
	fun archerShot(archer: SiegeUnit, target: LivingEntity, arrowId: Int) {
		if (archer !is InvaderArcher) return
		archer.advance.shot(arrowId, ticks, escorted)
		if (target is Defender && target.unit.ranged == null && atPost(target) && !nearPost(target, archer)) sortie.shotAt(archer.id, ticks)
	}

	/**
	 * El invasor está a este lado del muro: sin muro, con la puerta abierta, o el campo de andar (que no cruza el muro)
	 * llega hasta él. Los del otro lado del muro cerrado no amenazan a nadie de dentro (la moral, el cuerno).
	 */
	fun inside(e: LivingEntity): Boolean = when {
		walls == null -> true
		breached -> !atClosedGate(e)
		// Con otro lugar fuera del muro, el campo de andar también llega a los de fuera: cuenta el interior del castillo.
		severalSites -> castle?.let { reaches(it, e) } ?: true
		else -> e is SiegeUnit && reaches(flow, e)
	}

	/** `e` amenaza a `to`: está a este lado del muro, o los dos están fuera (docs/planes/lugares.md). */
	fun threatens(e: LivingEntity, to: LivingEntity): Boolean = inside(e) || (severalSites && !inside(to))

	/** El defensor está en su puesto (a su radio o menos). */
	internal fun atPost(d: Defender): Boolean = d.post != null && nearPost(d, d)

	/** `e` está al radio del puesto de `d` o más cerca (desde su puesto, `d` puede pelear con él). */
	internal fun nearPost(d: Defender, e: LivingEntity): Boolean {
		val p = d.post ?: return true
		return e.distanceToSqr(p.x + 0.5, p.y.toDouble(), p.z + 0.5) <= d.postRadius * d.postRadius
	}

	fun add(unit: SiegeUnit) {
		unit.battle = this
		when (unit) {
			is Invader -> invaders.add(unit)
			is Defender -> defenders.add(unit)
		}
	}

	/**
	 * Si el campo de flujo llega a donde está la unidad (en el aire mira también la casilla de arriba y la de abajo).
	 * Si no llega (por ejemplo, fuera del castillo con la puerta cerrada), el invasor planea su propia ruta.
	 */
	fun flowReaches(unit: SiegeUnit): Boolean {
		// Para quien no pica ni trepa cuenta el campo de andar: el de acercamiento solo le lleva hasta delante de la puerta.
		val flow = if (unit is Invader && unit.hasAssault) flowFor(unit) else this.flow
		if (reaches(flow, unit)) return true
		// Un campo de asalto solo explora desde donde nacen los invasores: si uno ha acabado fuera, se explora desde ahí.
		if (flow !== this.flow && unit.onGround()) onUnreached?.invoke(floor(unit.x).toInt(), floor(unit.y + 0.01).toInt(), floor(unit.z).toInt())
		return false
	}

	val alive: Boolean get() = invaders.isNotEmpty() || defenders.isNotEmpty()

	/**
	 * Una batalla de partida (`game.SiegeGame`) no termina sola cuando se queda sin unidades (entre oleadas puede no
	 * haber invasores): la termina la partida con `BattleDirector.stop`.
	 */
	var persistent: Boolean = false

	companion object {
		/** Lado de las casillas de la rejilla, en bloques. */
		const val GRID_CELL = 8

		/** Las alturas donde se mira si un campo llega a una unidad: a sus pies y, en el aire, debajo y encima. */
		private val HERE = intArrayOf(0, -1, 1)

		/**
		 * Tan cerca de la meta de su campo, el arquero que entraba ha llegado: pelea allí. En un lugar de fuera del muro (una
		 * aldea) no hay puerta que cruzar, y se quedaba en el centro sin blanco (revisión de cierre de la Fase 7).
		 */
		const val ARRIVED_STEPS = 6

		/** Pasos de margen para dar una puerta por cruzada (`crossable`): rodeos cortos dentro del hueco y el patio. */
		private const val CROSSING_SLACK = 8

		/** Cada cuánto, como mucho, un atascado hace releer su zona. */
		const val STUCK_REVISIT_TICKS = 40L
	}
}

/**
 * El director de las batallas: cada tick rellena las rejillas y asigna enemigo a una décima parte de las unidades.
 * Así cada unidad revisa su objetivo cada 10 ticks (medio segundo) y el coste se reparte entre ticks.
 */
object BattleDirector {
	private val battles = ArrayList<Battle>()

	/** Las batallas en marcha. */
	val active: List<Battle> get() = battles

	/** A esta distancia o menos (en horizontal) se elige enemigo. */
	const val ENGAGE_RADIUS = 16.0

	/** Diferencia de altura máxima con un enemigo para ir a por él cuerpo a cuerpo (bloques). */
	const val MELEE_HEIGHT = 4.0

	/**
	 * Hasta dónde busca enemigo quien sale a la caza (en horizontal). Bedrock, 256; la zona de Stonehill no pasa de 128
	 * desde la puerta.
	 */
	const val HUNT_RADIUS = 128.0

	/** Cada unidad revisa su objetivo una vez cada tantos ticks. */
	const val RETARGET_TICKS = 10

	/** Intrusos más cercanos a los que se busca ruta por aliado y segundo, como mucho: cada ruta cuesta. */
	const val INTRUDER_PATH_CHECKS = 2

	/** Con estos invasores o menos, el registro de la batalla dice dónde está cada uno. */
	const val LOG_FEW_INVADERS = 8

	fun start(battle: Battle) {
		battles.add(battle)
		Bastion.LOGGER.info("[bastion] Batalla: empieza con ${battle.invaders.size} invasores y ${battle.defenders.size} defensores")
	}

	/** Invasores y defensores en pie, sumando todas las batallas. */
	fun counts(): Pair<Int, Int> = battles.sumOf { it.invaders.size } to battles.sumOf { it.defenders.size }

	/** Termina una batalla: sus unidades se quedan, ya sin director (buscan enemigo por su cuenta). */
	fun stop(battle: Battle) {
		release(battle)
		battles.remove(battle)
	}

	/** Termina todas las batallas (las unidades se quedan, ya sin director). */
	fun stopAll() {
		for (b in battles) release(b)
		battles.clear()
	}

	/**
	 * Suelta las unidades de una batalla: sin director, sin salida en marcha (los guardias vuelven a su puesto) y los
	 * arqueros invasores otra vez con su arco, buscando enemigo por su cuenta.
	 */
	private fun release(battle: Battle) {
		for (u in battle.invaders) {
			u.battle = null
			if (u is InvaderArcher) u.advance.reset()
		}
		for (u in battle.defenders) {
			u.battle = null
			u.sortieTarget = null
		}
	}

	fun register() {
		ServerTickEvents.END_LEVEL_TICK.register { level ->
			val iterator = battles.iterator()
			while (iterator.hasNext()) {
				val battle = iterator.next()
				if (battle.level !== level) continue
				tick(battle)
				if (!battle.alive && !battle.persistent) {
					Bastion.LOGGER.info("[bastion] Batalla: terminada")
					iterator.remove()
				}
			}
		}
	}

	/**
	 * Sin defensores cerca, el invasor va a por el jugador más cercano (en supervivencia o aventura): si no, cuando cae
	 * la guarnición los invasores se quedarían al lado de los jugadores sin hacerles nada.
	 */
	private fun nearestPlayer(b: Battle, u: Invader): Player? = nearestPlayer(b.level.players(), u.x, u.z) { reachable(u, it) }

	/**
	 * Al alcance de un golpe, en altura: el que pelea cuerpo a cuerpo no se fija en un enemigo muy por encima o por
	 * debajo (un arquero en lo alto de una torre). Si no, se quedaría al pie de la torre mirando hacia arriba en vez de
	 * seguir el campo de flujo hasta los que sí puede alcanzar.
	 */
	private fun reachable(u: SiegeUnit, enemy: LivingEntity): Boolean = abs(enemy.y - u.y) <= MELEE_HEIGHT

	/**
	 * El jugador más cercano en horizontal a (x, z), a `radius` o menos, vivo, ni en creativo ni espectador, y que
	 * cumpla `accept`.
	 */
	fun nearestPlayer(players: Collection<Player>, x: Double, z: Double, radius: Double = ENGAGE_RADIUS, accept: (Player) -> Boolean = { true }): Player? = players
		.filter { it.isAlive && !it.isSpectator && !it.isCreative && hypot(it.x - x, it.z - z) <= radius }
		.sortedBy { hypot(it.x - x, it.z - z) }
		.firstOrNull(accept)

	/**
	 * Tiro limpio: vivo, a su alcance (distancia 3D) y con el camino del proyectil libre. Cada arma mira el suyo: la
	 * flecha, su curva (`Archery.canHit`); la bola del pirómano, su línea recta, sin aliados en medio (`Pyromancy.canHit`);
	 * el proyectil del mago, su línea recta (`ArcaneMagic.canHit`).
	 */
	private fun clearShot(u: SiegeUnit, target: LivingEntity, radius: Double): Boolean =
		target.isAlive && u.distanceToSqr(target) <= radius * radius && when (u) {
			is AllyPyromancer -> Pyromancy.canHit(u, target)
			is InvaderMage -> ArcaneMagic.canHit(u, target)
			else -> Archery.canHit(u, target)
		}

	/**
	 * Enemigo para un tirador (arquero o pirómano): se queda con el que tiene mientras siga teniendo tiro limpio (no
	 * cambia de blanco a mitad de tensar o de cargar); si no, el más cercano con tiro limpio, aunque haya otro más cerca
	 * tapado. Los invasores, después de los defensores, tiran a los jugadores (y no se quedan con un jugador si aparece un
	 * defensor con tiro). Sin tiro limpio, nadie: el invasor sigue avanzando y el aliado espera en su puesto.
	 */
	private fun <E : SiegeUnit> archerTarget(b: Battle, u: SiegeUnit, enemies: SpatialGrid<E>, players: Boolean): LivingEntity? {
		val radius = u.unit.ranged!!.radius(b.breached)
		// Solo se conserva un blanco del otro bando: la represalia (`HurtByTargetGoal`) puede haberle dado un compañero.
		val current = u.target
		if (current is SiegeUnit && current.unit.side != u.unit.side && clearShot(u, current, radius)) return current
		enemies.nearest(u.x, u.z, radius) { clearShot(u, it, radius) }?.let { return it }
		if (!players) return null
		// Al jugador, solo si no hay tropas con tiro.
		if (current is Player && clearShot(u, current, radius)) return current
		return nearestPlayer(b.level.players(), u.x, u.z, radius) { clearShot(u, it, radius) }
	}

	/**
	 * Enemigo de un invasor cuerpo a cuerpo: el defensor más cercano a su altura **que ve**; si no ve a ninguno, el más
	 * cercano (irá hacia él siguiendo el campo, que le lleva a picar o a rodear lo que haya en medio); sin defensores,
	 * el jugador. Si no, con uno tapado a dos bloques pasaría de largo junto a otro con el que sí puede pelear.
	 */
	private fun meleeTarget(b: Battle, u: Invader): LivingEntity? {
		val ally = b.defenderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && reachable(u, it) && u.sensing.hasLineOfSight(it) }
			?: b.defenderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && reachable(u, it) }
		val player = nearestPlayer(b, u) ?: return ally
		if (ally == null) return player
		// El más cercano de los dos, como en Bedrock (`nearest_attackable_target` con aliados y jugadores en los mismos
		// filtros). Antes el jugador solo contaba sin ningún aliado a 16 bloques, y los invasores ni lo miraban. Pero el
		// que se ve va antes que el tapado, como entre aliados: si no, un jugador tras el muro le quitaba la pelea que
		// tenía delante (revisión de cierre de la Fase 5).
		val allySeen = u.sensing.hasLineOfSight(ally)
		val playerSeen = u.sensing.hasLineOfSight(player)
		if (allySeen != playerSeen) return if (allySeen) ally else player
		return if (hypot(player.x - u.x, player.z - u.z) < hypot(ally.x - u.x, ally.z - u.z)) player else ally
	}

	/**
	 * El arquero invasor según `ArcherAdvance`: apoya desde fuera con el arco; sin escolta y con fuego ineficaz entra
	 * andando, sin blanco para no pararse a tirar; al cruzar la puerta pelea dentro cuerpo a cuerpo.
	 */
	private fun invaderArcherTarget(b: Battle, u: InvaderArcher): LivingEntity? {
		val state = u.advance.update(b.ticks, b.escorted, b.flowReaches(u))
		if (state == ArcherAdvance.State.ADVANCE && (u.pastGate() || b.steps(b.flow, u) in 0..Battle.ARRIVED_STEPS)) {
			u.advance.crossed()
			Bastion.LOGGER.info("[bastion] Batalla: el arquero ${u.id} ha entrado; pelea dentro")
		}
		return when (u.advance.state) {
			ArcherAdvance.State.SUPPORT -> archerTarget(b, u, b.defenderGrid, players = true)
			ArcherAdvance.State.ADVANCE -> null
			ArcherAdvance.State.INSIDE -> insideTarget(b, u)
		}
	}

	/**
	 * Enemigo del arquero que ya ha entrado: el más cercano a su altura y a la vista, que no esté fuera en una salida
	 * (no vuelve a salir tras él). Sin ninguno, sigue el flujo hacia el patio.
	 */
	private fun insideTarget(b: Battle, u: InvaderArcher): LivingEntity? =
		b.defenderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && it.sortieTarget == null && reachable(u, it) && u.sensing.hasLineOfSight(it) }
			?: nearestPlayer(b.level.players(), u.x, u.z) { reachable(u, it) && u.sensing.hasLineOfSight(it) }

	/**
	 * Enemigo de un aliado cuerpo a cuerpo en su puesto: el invasor más cercano a [ENGAGE_RADIUS] y a su altura. Si ese
	 * invasor está fuera del radio de su puesto (no puede pelear con él desde allí), antes el intruso al que sí llega
	 * (docs/planes/intrusos.md); si no hay ninguno, el invasor, como siempre (lo espera en su puesto).
	 */
	private fun meleeDefenderTarget(b: Battle, u: Defender): LivingEntity? {
		val invader = b.invaderGrid.nearest(u.x, u.z, ENGAGE_RADIUS) { it.isAlive && reachable(u, it) }
		if (invader != null && b.nearPost(u, invader)) return invader
		if (u.layer != Layer.FIELD && u.site == 0) castleTarget(b, u)?.let { return it }
		return intruderTarget(b, u) ?: invader
	}

	/**
	 * Enemigo del replegado (en el patio o en la torre) que no tiene a nadie en su zona: el invasor más cercano que esté
	 * dentro del castillo (`Battle.inCastle`), esté donde esté. Se llega a él andando: el interior es lo que se recorre a
	 * pie desde el patio con la puerta cerrada. Los de fuera del muro no, aunque la puerta esté abierta: de esos se
	 * encargan los tiradores. Decisión de Limbers del 2026-12-11 (docs/planes/replegados-defienden-el-castillo.md).
	 */
	private fun castleTarget(b: Battle, u: Defender): LivingEntity? {
		if (b.castle == null) return null
		return b.invaderGrid.nearest(u.x, u.z, HUNT_RADIUS) { it.isAlive && b.inCastle(it) }
	}

	/**
	 * Intruso para un aliado cuerpo a cuerpo sin invasor (docs/planes/intrusos.md): el más cercano a [ENGAGE_RADIUS], a su
	 * altura, a [Defender.intruderRadius] de lo que defiende (su puesto, o su jugador si escolta) y al que llega andando
	 * (`Battle.walksTo`; se miran los [INTRUDER_PATH_CHECKS] más cercanos). Sin ninguno, nadie.
	 */
	private fun intruderTarget(b: Battle, u: Defender): LivingEntity? {
		if (b.intruders.isEmpty()) return null
		val anchor = u.anchor()
		val r = u.intruderRadius()
		return b.intruders.asSequence()
			.filter { it.isAlive && reachable(u, it) && hypot(it.x - u.x, it.z - u.z) <= ENGAGE_RADIUS }
			.filter { anchor == null || it.distanceToSqr(anchor.x + 0.5, anchor.y.toDouble(), anchor.z + 0.5) <= r * r }
			.sortedBy { u.distanceToSqr(it) }
			.take(INTRUDER_PATH_CHECKS)
			.firstOrNull { b.walksTo(u, it) }
	}

	/** Intruso para un tirador sin invasor: el más cercano con tiro limpio a su alcance. */
	private fun intruderShot(b: Battle, u: SiegeUnit): LivingEntity? {
		if (b.intruders.isEmpty()) return null
		val radius = u.unit.ranged!!.radius(b.breached)
		return b.intruders.filter { clearShot(u, it, radius) }.minByOrNull { u.distanceToSqr(it) }
	}

	/**
	 * Enemigo del escolta del cuerno (docs/planes/ordenes-y-cuerno.md): el invasor más cercano a su jugador, a 10 bloques
	 * de él y a su altura. Sin ninguno, ninguno: el escolta sigue a su jugador.
	 */
	private fun escortTarget(b: Battle, player: Player): LivingEntity? =
		b.invaderGrid.nearest(player.x, player.z, Rescue.GUARD_RANGE) { it.isAlive && abs(it.y - player.y) <= MELEE_HEIGHT && b.threatens(it, player) }

	/**
	 * Enemigo del que sale a la caza con la orden de ataque (docs/planes/ordenes-y-cuerno.md): el invasor más cercano al que
	 * se puede llegar andando, a [HUNT_RADIUS] o menos. Andando es que el campo de andar llega hasta él: ese campo no cruza
	 * el muro, así que con la puerta cerrada no se va a por los de fuera. Sin ninguno, espera en su sitio de la salida.
	 */
	private fun huntTarget(b: Battle, u: Defender): LivingEntity? =
		b.invaderGrid.nearest(u.x, u.z, HUNT_RADIUS) { it.isAlive && b.reaches(b.flowOf(u), it) }

	/**
	 * La salida de la guardia (`GuardSortie`): la pone en marcha cuando un tirador lo merece, la termina (tirador caído,
	 * tiempo agotado, nadie guardando) y apunta quién ha vuelto a su puesto.
	 */
	private fun tickSortie(b: Battle) {
		val s = b.sortie
		val t = b.ticks
		fun defender(id: Int) = b.defenders.firstOrNull { it.id == id }
		s.active?.let { active ->
			for (id in active.guards.toList()) {
				val d = defender(id)
				if (d == null) s.back(id, t) else if (d.sortieTarget == null) s.drop(id, t)
			}
			val running = s.active ?: run {
				Bastion.LOGGER.info("[bastion] Batalla: termina la salida (sin ruta o caídos); vuelven a sus puestos")
				return@let
			}
			val shooter = b.invaders.firstOrNull { it.id == running.shooter && it.isAlive }
			val home = b.defenders.count { it.unit.ranged == null && it.sortieTarget == null && it.id !in s.returning && b.atPost(it) }
			if (shooter == null || s.expired(t) || home == 0) {
				for (id in running.guards) defender(id)?.sortieTarget = null
				s.end(t)
				Bastion.LOGGER.info("[bastion] Batalla: termina la salida (${if (shooter == null) "tirador caído" else if (home == 0) "sin guardia en los puestos" else "tiempo agotado"}); vuelven a sus puestos")
			}
		}
		for (id in s.stuck(t)) {
			Bastion.LOGGER.info("[bastion] Batalla: el soldado $id no consigue volver a su puesto; deja de contar como fuera")
			s.back(id, t)
		}
		for (id in s.returning.toList()) {
			val d = defender(id)
			val p = d?.post
			// Quien caza con la orden de ataque o escolta a un jugador ya no vuelve a su puesto (docs/planes/ordenes-y-cuerno.md):
			// si siguiera contando como de vuelta, se quedaría sin enemigo hasta 20 s y la guardia no podría volver a salir.
			if (d == null || p == null || d.hunting || d.escort != null ||
				d.distanceToSqr(p.x + 0.5, p.y.toDouble(), p.z + 0.5) <= GuardSortie.BACK_DISTANCE * GuardSortie.BACK_DISTANCE) s.back(id, t)
		}
		if (t % 10 != 0L) return
		val shooterId = s.trigger(t) { id -> b.invaders.any { it.id == id && it.isAlive } } ?: return
		val shooter = b.invaders.firstOrNull { it.id == shooterId && it.isAlive } ?: return
		// Los replegados (docs/planes/moral.md) no salen: ya no guardan la puerta.
		// Ni los que cazan con la orden de ataque ni los escoltas del cuerno (docs/planes/ordenes-y-cuerno.md): van a lo suyo.
		val available = b.defenders.filter {
			it.isAlive && it.unit.ranged == null && it.sallies && it.sortieTarget == null && it.layer == Layer.FIELD && it.fallBackTo == null &&
				!it.hunting && it.escort == null && b.atPost(it)
		}
		val ids = s.choose(available.map { GuardSortie.Guard(it.id, it.distanceTo(shooter).toDouble()) })
		if (ids.isEmpty()) return
		for (id in ids) defender(id)?.sortieTarget = shooter
		s.start(shooterId, ids, t)
		Bastion.LOGGER.info("[bastion] Batalla: salen ${ids.size} soldados a por el tirador ${shooter.id} (quedan ${available.size - ids.size} guardando)")
	}

	private fun tick(b: Battle) {
		b.ticks++
		b.invaders.removeIf { !it.isAlive || it.isRemoved }
		b.defenders.removeIf { !it.isAlive || it.isRemoved }
		b.escorted = b.pendingMelee > 0 || b.invaders.any { it.unit.role == Role.MELEE }
		tickSortie(b)

		b.invaderGrid.clear()
		b.defenderGrid.clear()
		for (u in b.invaders) b.invaderGrid.add(u.x, u.z, u)
		for (u in b.defenders) b.defenderGrid.add(u.x, u.z, u)

		// Una décima parte de las unidades por tick, por turnos.
		val all = b.invaders.size + b.defenders.size
		if (all == 0) return
		val slice = ceil(all / RETARGET_TICKS.toDouble()).toInt()
		repeat(slice) {
			val i = b.cursor++ % all
			if (i < b.invaders.size) {
				val u = b.invaders[i]
				u.target = if (u is InvaderArcher) invaderArcherTarget(b, u)
				// El mago, con la puerta cerrada, ataca el muro (`MageBoltGoal`) y no mira a nadie.
				else if (u is InvaderMage && b.siegesWall(u)) null
				else if (u.unit.ranged != null) archerTarget(b, u, b.defenderGrid, players = true)
				else meleeTarget(b, u)
			} else {
				val u = b.defenders[i - b.invaders.size]
				val chase = u.sortieTarget
				val escort = u.escort
				// El que vuelve de una salida no se para a pelear hasta llegar a su puesto, ni el que corre a replegarse.
				u.target = if (chase != null && chase.isAlive) chase
				else if (u.id in b.sortie.returning || u.fallBackTo != null) null
				else if (u.unit.ranged != null) archerTarget(b, u, b.invaderGrid, players = false) ?: intruderShot(b, u)
				else if (escort != null) escortTarget(b, escort) ?: intruderTarget(b, u)
				else if (u.hunting) huntTarget(b, u) ?: intruderTarget(b, u)
				else meleeDefenderTarget(b, u)
			}
		}

		if (b.ticks % 200 == 0L) {
			// Con pocos invasores, dónde está cada uno y si está dentro del castillo: para saber por qué una oleada no acaba o
			// por qué los aliados esperan (docs/planes/replegados-defienden-el-castillo.md).
			val where = if (b.invaders.size in 1..LOG_FEW_INVADERS) b.invaders.joinToString(prefix = ": ") {
				"${it.unit.id} ${it.id} en ${it.blockPosition().toShortString()}${if (b.castle == null) "" else if (b.inCastle(it)) " (dentro)" else " (fuera)"}"
			} else ""
			Bastion.LOGGER.info("[bastion] Batalla: ${b.invaders.size} invasores y ${b.defenders.size} defensores en pie$where")
			// Sueltas de cada arquero aliado (con su altura) y de los invasores en total: para ver si los puestos tienen tiro.
			val allies = b.defenders.filterIsInstance<AllyArcher>()
			val pyromancers = b.defenders.filterIsInstance<AllyPyromancer>()
			val invaders = b.invaders.filterIsInstance<InvaderArcher>()
			if (allies.isNotEmpty() || invaders.isNotEmpty() || pyromancers.isNotEmpty()) {
				Bastion.LOGGER.info("[bastion] Batalla: sueltas de arqueros aliados ${allies.map { "y${it.blockY}=${it.bow.shots}" }}, " +
					"de pirómanos ${pyromancers.map { "y${it.blockY}=${it.fireball.shots}" }}, de ${invaders.size} invasores ${invaders.sumOf { it.bow.shots }}")
			}
			// Sueltas de cada mago (las que fueron al muro, entre paréntesis): para ver si se quedan sin línea por la cuesta.
			val mages = b.invaders.filterIsInstance<InvaderMage>()
			if (mages.isNotEmpty()) {
				Bastion.LOGGER.info("[bastion] Batalla: sueltas de ${mages.size} magos ${mages.map { "${it.bolt.shots}(${it.bolt.wallShots})" }}" +
					(b.walls?.takeIf { b.sieging }?.let { "; muro al ${it.integrity} %" } ?: ""))
			}
		}
	}
}
