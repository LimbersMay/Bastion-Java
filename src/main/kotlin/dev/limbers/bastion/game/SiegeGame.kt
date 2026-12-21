package dev.limbers.bastion.game

import dev.limbers.bastion.unit.ai.BoatGoal
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import dev.limbers.bastion.map.BastionMaps
import dev.limbers.bastion.core.unit.Role
import dev.limbers.bastion.core.unit.Units
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.flow.FlowFieldBuilder
import dev.limbers.bastion.core.flow.FlowGraph
import dev.limbers.bastion.core.game.Phase
import dev.limbers.bastion.core.game.Siege
import dev.limbers.bastion.core.game.SiegeConfig
import dev.limbers.bastion.core.game.SiegeEffect
import dev.limbers.bastion.core.game.SiegeEvent
import dev.limbers.bastion.core.game.SiegeState
import dev.limbers.bastion.core.game.WaveStall
import dev.limbers.bastion.core.map.BaseZone
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.map.SpawnCells
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Place
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.map.PostAssignment
import dev.limbers.bastion.core.map.UnitSpawn
import dev.limbers.bastion.core.map.Wall
import dev.limbers.bastion.core.map.Wave
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.place.Places
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.wave.FieldCap
import dev.limbers.bastion.core.wave.SpawnOrder
import dev.limbers.bastion.core.wave.WaveBudget
import dev.limbers.bastion.core.wave.WavePlan
import dev.limbers.bastion.core.wave.WaveRelease
import dev.limbers.bastion.core.wave.WaveStage
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.map.BastionMaps.toBlockPos
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.InvaderArcher
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.unit.ai.AssaultGoal
import dev.limbers.bastion.unit.ai.RepairWallGoal
import dev.limbers.bastion.unit.ai.WallRepairJob
import dev.limbers.bastion.world.GateWalls
import dev.limbers.bastion.world.WaterSettling
import dev.limbers.bastion.world.LevelCells
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.BossEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Una partida sobre un mapa: el pegamento entre la máquina de estados del asedio (`core.game.Siege`), el plan de
 * oleadas (`core.wave.WavePlan`) y el juego. Aplica los efectos de `Siege` (sacar una oleada, la brecha, el final) y
 * le pasa lo que ocurre en el mundo (el tiempo, la puerta abierta, la oleada vencida, un jugador muerto).
 *
 * Todo lo que hacen las unidades lo hacen ellas: los invasores salen de sus puntos (`invaderSpawns`) y van andando;
 * con la puerta cerrada planean su ruta y la pican (`AssaultGoal`), y dentro siguen el campo de flujo hasta el patio.
 * Los refuerzos aliados salen del patio y van a pie a su puesto.
 *
 * Solo nacen las unidades cuyo rol ya existe (`BastionEntities.byId`); las demás se saltan y se cuentan en `skipped`.
 */
class SiegeGame(
	val level: ServerLevel,
	val map: MapDef,
	/**
	 * A quién contarle cómo ha ido el arranque (la orden `partida empezar`): con él, al cargar los chunks se comprueba
	 * que el mundo sea el del mapa y se avisa del resultado. Nulo (las pruebas): sin comprobar.
	 */
	private val report: ((ok: Boolean, message: String) -> Unit)? = null,
) {
	val config = SiegeConfig(
		totalWaves = map.waves.size,
		countdownTicks = ticks(map.countdownSeconds),
		intermissionTicks = ticks(map.intermissionSeconds),
		lives = map.lives,
	)

	var state: SiegeState = Siege.initial(config)
		private set

	/** La batalla de la partida: dura toda la partida, aunque entre oleadas no quede ningún invasor. */
	lateinit var battle: Battle
		private set

	/** Las capas de la defensa: la moral y el repliegue de los soldados aliados (docs/planes/moral.md). */
	lateinit var lines: DefenseLines
		private set

	/** Las órdenes del jugador a los aliados (docs/planes/ordenes-y-cuerno.md). */
	lateinit var orders: AllyOrders
		private set

	/** El cuerno de rescate y las escoltas (docs/planes/ordenes-y-cuerno.md). */
	lateinit var horns: HornEscorts
		private set

	/** Los monstruos del juego en el castillo (docs/planes/intrusos.md). */
	lateinit var intruders: Intruders
		private set

	/** Los lugares del mapa (docs/planes/lugares.md): el primero, la base principal. */
	private val sites: List<Place> = map.sites
	private val zones = BaseZone.ofSites(map)

	/** En qué lugares los campos de flujo llevan a la torre: su línea ha caído hasta ella en esta oleada. */
	private val flowToKeep = BooleanArray(sites.size)

	/** Ticks desde que empezó la partida. */
	var ticks = 0L
		private set

	/**
	 * Apariciones de la tropa de brecha que aún no han salido, con el tick de la partida en que les toca. Las de la oleada
	 * las lleva `release`.
	 */
	private val pending = ArrayList<Pair<Long, SpawnOrder>>()

	/** Cuándo sale cada invasor de la oleada en curso: etapas, tandas y tope (docs/planes/fase-7.md, bloque B). */
	private var release: WaveRelease? = null

	/** Tope de unidades de cada bando en el campo (`FieldCap`). */
	val fieldCap: Int = map.fieldCap ?: FieldCap.DEFAULT

	/** Invasores de la oleada y de la tropa de brecha que aún no han salido. */
	val waiting: Int get() = pending.size + (release?.pending ?: 0)

	/** La etapa de la oleada en curso (para las pruebas y la barra); nula fuera de una oleada. */
	val stage: WaveStage? get() = release?.stage

	/** La última etapa apuntada en el registro. */
	private var loggedStage: WaveStage? = null

	/** Para las pruebas y el registro: tick de la partida en que nació cada invasor, y unidades saltadas por id. */
	val invaderSpawnTicks = ArrayList<Long>()
	val skipped = LinkedHashMap<String, Int>()

	/** Refuerzos aliados que quedan en esta oleada, y cuándo toca mirar si hacen falta. */
	var reserve = 0
		private set
	private var nextReinforcement = 0L
	private var reinforcementCursor = 0
	private val reinforcementUnits = map.reinforcements?.units.orEmpty().filter { BastionEntities.byId(it) != null }

	private val gateWalls: List<Wall> = map.gates.flatMap { it.walls }

	/** Los muros de las puertas sobre el mundo: la partida los levanta al empezar (`finishStart`). Nulo: mapa sin muros. */
	val walls: GateWalls? = GateWalls(level, map.gates).takeUnless { it.isEmpty }

	/** Donde los invasores pueden picar: los muros de la puerta y las zonas de asedio del mapa. */
	private val digBoxes = gateWalls.map { it.box } + map.digZones

	private fun canDig(x: Int, y: Int, z: Int): Boolean = digBoxes.any { it.contains(x, y, z) }

	/** Los tramos de escalera de mano del invasor que más lleva en este mapa (0: nadie lleva). */
	private val ladderKit: Int = (map.waves.flatMap { it.groups } + map.gates.flatMap { it.breachTroops }).maxOfOrNull { it.ladders } ?: 0

	/** Si algún cuerpo a cuerpo del mapa lleva barco: entonces hay campo de los barcos (`Battle.boatFlow`). */
	private val boatKit: Boolean = (map.waves.flatMap { it.groups } + map.gates.flatMap { it.breachTroops }).any { it.boat && Units.byId(it.unit)?.role == Role.MELEE }

	/** Si algún arquero o mago cruza de pasajero: entonces hay campo de los pasajeros (`Battle.passengerFlow`). */
	private val passengerKit: Boolean = (map.waves.flatMap { it.groups } + map.gates.flatMap { it.breachTroops }).any { it.boat && Units.byId(it.unit)?.role != Role.MELEE }

	/**
	 * Un campo de asalto de la partida (`FlowGraph`) y lo que lleva gastado su cálculo. `publish` lo entrega a la
	 * batalla cada vez que termina uno nuevo.
	 */
	private class AssaultField(val name: String, val graph: FlowGraph, val afloat: Boolean = false, val publish: (FlowField) -> Unit) {
		var seen = 0
		var nanos = 0L
		var ticks = 0
	}

	/** Ticks que faltan para que el agua corriente revisada al empezar se haya asentado (`WaterSettling`). */
	private var waterSettleTicks = 0

	/** Los campos de asalto: el de los soldados y, si alguien lleva escaleras, el de los que las llevan. */
	private val assaultFields = ArrayList<AssaultField>()

	/**
	 * Las puertas que se vigilan (`Gate.id`): tienen muro y, con él levantado, quedan cerradas. Si aun con el muro hay paso
	 * (un mapa mal medido), esa puerta está abierta desde el principio y eso no es una brecha.
	 */
	private var watched: Set<String> = emptySet()

	/** La tropa de brecha ya ha sido llamada (sale una vez por partida), o espera a que empiece la oleada. */
	private val breachTroopsCalled = HashSet<String>()
	private val breachTroopsWaiting = LinkedHashSet<Gate>()

	/** Dónde nació cada invasor de la tropa de brecha, para las pruebas. */
	val breachTroopSpawns = ArrayList<Pos>()

	/** Dónde nace cada invasor de la tanda: así no salen unos encima de otros (`SpawnCells`). */
	private val spawnCells = SpawnCells()

	/** La red de seguridad de la oleada (`WaveStall`) y lo último que se vio de la batalla, para notar si pasa algo. */
	private val stall = WaveStall()
	private var lastBattleState: Any? = null

	/** Los bloques de muro en pie en la última cuenta de cada segundo (`tick`). */
	private var lastRemaining = Int.MAX_VALUE

	/** Invasores retirados por la red de seguridad (para las pruebas y el registro). */
	var stranded = 0
		private set
	private val bar = ServerBossEvent(UUID.randomUUID(), Component.literal(map.name), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS)
	private var waveTotal = 0

	/** La partida terminó (victoria, derrota o parada): `SiegeGames` la quita. */
	var finished = false
		private set

	val active: Boolean get() = !finished && Siege.isActive(state.phase)

	/**
	 * Monta la partida: pide los chunks de la zona y, cuando el juego los ha cargado (`finishStart`, desde `tick`),
	 * los aliados del mapa, el campo de flujo y la cuenta atrás. Leer bloques de chunks sin cargar los carga de golpe
	 * en el hilo del servidor: en Stonehill, en frío, era un tick de 443 ms (docs/planes/pico-180ms.md).
	 */
	fun start() {
		val box = flowBox()
		battle = Battle(level, FlowField.empty(box)).also {
			it.persistent = true
			if (sites.size > 1) it.siteFlows = arrayOfNulls(sites.size)
		}
		lines = DefenseLines(level, map, battle, POST_RADIUS, ::goodSpawn).also {
			it.onLineChanged = ::lineChanged
			it.onFallenChanged = ::goalsChanged
			it.walled = ::walled
		}
		orders = AllyOrders(map, battle, ::goodSpawn)
		horns = HornEscorts(level, map, battle, orders, lines)
		intruders = Intruders(level, map, battle)
		keepLoaded(box)
		preparing = true
	}

	/** Esperando a que carguen los chunks de la zona; y cuántos ticks lleva. */
	private var preparing = false
	private var preparingTicks = 0

	/** Los chunks de la partida ya están cargados (o se ha esperado demasiado). */
	private fun chunksReady(): Boolean =
		preparingTicks >= MAX_PREPARING_TICKS || (toLoad.isEmpty() && loaded.all { level.chunkSource.hasChunk(it.x, it.z) })

	private fun finishStart() {
		val started = System.nanoTime()
		preparing = false
		// Si se ha esperado demasiado, se piden de una vez los que falten.
		while (toLoad.isNotEmpty()) requestChunks()
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: ${loaded.size} chunks listos en $preparingTicks ticks" +
			if (preparingTicks >= MAX_PREPARING_TICKS) " (no todos: se empieza igual)" else "")
		report?.let { tell ->
			// La partida usa las coordenadas del mapa: si el mundo no es el suyo, las unidades saldrían dentro de la roca.
			val problems = BastionMaps.check(level, map)
			if (problems.isNotEmpty()) {
				tell(false, "El mundo no es el de ${map.name}: ${problems.size} puntos mal (mira /bastion mapa ${map.id} comprobar).")
				stop(discard = true)
				return
			}
		}
		val tCheck = System.nanoTime()
		// El agua corriente suelta que dejó la conversión del mundo se seca con las reglas del juego en unos segundos,
		// antes de que lleguen los barcos (world/WaterSettling.kt).
		if (boatKit || passengerKit) WaterSettling.settle(level, map.area).let {
			if (it == 0) return@let
			waterSettleTicks = WATER_SETTLE_TICKS
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: $it bloques de agua corriente a revisar")
		}
		// El muro, antes que el campo de flujo: con él puesto, el campo ya no llega de fuera al patio.
		walls?.let { Bastion.LOGGER.info("[bastion] Partida en ${map.id}: muro de la puerta levantado, ${it.place()} bloques") }
		battle.walls = walls
		startFlow()
		siteQueue.addAll(siteIndices())
		startApproachFlow()
		startAssaultFlow()
		val tFlow = System.nanoTime()
		clearLeftovers()
		val tClear = System.nanoTime()
		// Los aliados nacen de dos en dos, en los primeros ticks de la cuenta atrás (`spawnAllies`): todos a la vez eran
		// 36 ms en un tick en Stonehill.
		sites.forEachIndexed { i, s -> s.allies.forEach { allyQueue.add(i to it) } }
		BattleDirector.start(battle)
		val openings = walls?.openings().orEmpty()
		watched = walls?.gates.orEmpty().map { it.id }.toSet() - openings.map { it.gate.id }.toSet()
		// Con la puerta ya abierta, la batalla empieza como tras una brecha (el pirómano, a su alcance de combate).
		battle.openGates = openings.map { it.gate.id }.toSet()
		for (opening in openings) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: la puerta ${opening.gate.id} ya está abierta (hueco en ${opening.at.toShortString()}); no se vigila")
		apply(Siege.step(state, SiegeEvent.Start, config))
		updateBar()
		fun ms(a: Long, b: Long) = (b - a) / 1_000_000
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: montada en ${ms(started, System.nanoTime())} ms (comprobar ${ms(started, tCheck)}, " +
			"campo ${ms(tCheck, tFlow)}, retirar ${ms(tFlow, tClear)})")
		spawnAllies()
		// Los objetos de las órdenes, a todos los del mundo que no los lleven: el que empieza la partida desde fuera del mapa
		// también los quiere a mano (Limbers, 2026-12-11). Al reaparecer o al entrar se dan otra vez (`SiegeGames`).
		for (player in level.players()) OrderItems.give(player, level)
	}

	/** Aliados del mapa que faltan por nacer, con su lugar. */
	private val allyQueue = ArrayDeque<Pair<Int, UnitSpawn>>()

	/** Hace nacer a los siguientes aliados del mapa en su puesto; con el último, avisa de que la partida está lista. */
	private fun spawnAllies() {
		if (allyQueue.isEmpty()) return
		repeat(ALLIES_PER_TICK) {
			val (site, ally) = allyQueue.removeFirstOrNull() ?: return@repeat
			val defender = spawn(ally.unit, ally.at) as? Defender ?: return@repeat
			defender.site = site
			defender.post = ally.at.toBlockPos()
			defender.postRadius = POST_RADIUS
		}
		if (allyQueue.isNotEmpty()) return
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: ${battle.defenders.size} aliados en sus puestos, ${map.waves.size} oleadas, " +
			"cuenta atrás de ${config.countdownTicks / 20.0} s" + skippedText())
		report?.invoke(true, "Partida en ${map.name}: ${summary()}")
	}

	/** Un tick de la partida (lo llama `SiegeGames` al final de cada tick del nivel). */
	fun tick() {
		if (finished) return
		if (preparing) {
			requestChunks()
			if (!chunksReady()) {
				preparingTicks++
				return
			}
			finishStart()
			if (finished) return
		}
		ticks++
		if (waterSettleTicks > 0) waterSettleTicks--
		spawnAllies()
		advanceFlow()
		// Los monstruos no esperan a la oleada: se miran una vez por segundo en toda la partida.
		if (ticks % 20 == 0L) intruders.tick(ticks)
		apply(Siege.step(state, SiegeEvent.Tick(1), config))
		if (state.phase == Phase.WAVE) {
			spawnDue()
			reinforce()
			watchStall()
			// La moral y el cuerno, una vez por segundo (como en Bedrock).
			if (ticks % 20 == 0L) {
				lines.tick(ticks)
				horns.tick()
			}
			orders.report(ticks)
			// Sin tropas ni refuerzos por salir, la guerra está perdida (Limbers, 2026-12-15).
			if (routed()) {
				Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${state.wave + 1}, sin aliados en pie ni refuerzos: derrota")
				apply(Siege.step(state, SiegeEvent.AlliesLost, config))
				if (finished) return
			}
			if (waiting == 0 && battle.invaders.isEmpty()) {
				Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${state.wave + 1} vencida")
				apply(Siege.step(state, SiegeEvent.WaveCleared, config))
			}
		}
		// La brecha se mira cada segundo (los soldados pican) y en cuanto un proyectil ha roto muro.
		val w = walls
		val bitten = w?.takeChange() == true
		if (bitten && battle.breached) flowStale = true
		// Lo que pican los soldados no avisa (`takeChange` es de los proyectiles): cada segundo se cuenta el muro, y si falta
		// algo tras la brecha el campo de andar se rehace. Un hueco en alto que un soldado baja hasta el suelo se puede cruzar.
		if (w != null && ticks % 20 == 0L) {
			val remaining = w.remaining()
			if (remaining < lastRemaining && battle.breached) flowStale = true
			lastRemaining = remaining
		}
		if (w != null && watched.isNotEmpty() && (bitten || ticks % 20 == 0L)) {
			val open = w.openings().filter { it.gate.id in watched }
			val before = battle.openGates
			for (opening in open) if (opening.gate.id !in before) {
				Bastion.LOGGER.info("[bastion] Partida en ${map.id}: hueco en la puerta ${opening.gate.id} en ${opening.at.toShortString()}; quedaba el ${w.integrity} % del muro")
				changedGate = opening.gate
				// La cuenta de la partida solo sabe si hay brecha: la segunda puerta que se abre se atiende directamente.
				if (state.breached) breach() else apply(Siege.step(state, SiegeEvent.GateDestroyed, config))
			}
			for (gate in w.gates) if (gate.id in before && gate.id in watched && open.none { it.gate.id == gate.id }) {
				changedGate = gate
				if (open.isEmpty() && state.breached) apply(Siege.step(state, SiegeEvent.GateRepaired, config)) else gateClosed()
			}
		}
		if (ticks % 10 == 0L) updateBar()
	}

	/** Ha muerto un jugador de este nivel: si estaba dentro del mapa (en la partida), se pierde una vida. */
	fun playerDied(at: BlockPos) {
		if (!map.area.contains(Pos(at.x.toDouble(), at.y.toDouble(), at.z.toDouble()))) return
		apply(Siege.step(state, SiegeEvent.PlayerDied, config))
		updateBar()
	}

	/**
	 * Termina la partida. Con `discard` quita del mundo a todas sus unidades (la orden `parar`); si no, se quedan
	 * (al ganar o perder), ya sin director.
	 */
	fun stop(discard: Boolean) {
		if (finished) return
		finished = true
		pending.clear()
		release = null
		flowBuilder = null
		siteQueue.clear()
		siteBuilder = null
		approachBuilder = null
		assaultFields.clear()
		battle.onBlockChanged = null
		battle.onUnreached = null
		walls?.onChange = null
		endRepairs()
		// Sin escoltas ni cazadores: las unidades que se quedan en el mundo vuelven a lo suyo.
		horns.dismissAll(tell = false)
		orders.endWave()
		intruders.clear()
		val units: List<SiegeUnit> = battle.invaders + battle.defenders
		BattleDirector.stop(battle)
		if (discard) units.forEach { it.discard() }
		// Los barcos de la partida se quitan siempre al acabar (con quien quede a bordo, en el sitio): si no, se quedaban
		// en el lago de una partida a otra y tapaban la orilla de embarque.
		for (b in battle.boats) {
			b.ejectPassengers()
			b.discard()
		}
		battle.boats.clear()
		for (chunk in loaded) level.chunkSource.removeTicketWithRadius(SiegeGames.TICKET, chunk, TICKET_RADIUS)
		loaded.clear()
		bar.removeAllPlayers()
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: terminada (${state.phase}${if (discard) ", unidades retiradas" else ""})")
	}

	// --- Efectos de Siege ---

	private fun apply(result: dev.limbers.bastion.core.game.StepResult) {
		val before = state.phase
		state = result.state
		for (effect in result.effects) when (effect) {
			is SiegeEffect.SpawnWave -> startWave(effect.wave)
			SiegeEffect.Breach -> breach()
			SiegeEffect.GateClosed -> gateClosed()
			SiegeEffect.Victory -> end("¡Victoria!", "El castillo resiste")
			SiegeEffect.Defeat -> end("Derrota", "Sin vidas")
			SiegeEffect.Routed -> end("Derrota", "Sin tropas")
		}
		// El descanso es el tiempo de reparar el muro: empieza al vencer la oleada y se acaba con la siguiente.
		if (before != state.phase) {
			// Los escoltas, los que cazaban y los replegados vuelven a su puesto antes de elegir a los reparadores.
			// Primero la línea vuelve al campo: si no, el escolta que se libera (`join`) quedaría apuntado en la torre, sin
			// haber estado en ella, y bajaría al patio dando un rodeo.
			if (state.phase == Phase.INTERMISSION) {
				lines.recall()
				horns.dismissAll()
				if (orders.endWave()) tellAll("§7No queda ningún invasor: los aliados vuelven al castillo.")
				healAllies()
				startRepairs()
			} else if (before == Phase.INTERMISSION) endRepairs()
		}
	}

	/**
	 * Al empezar el descanso, los aliados vivos se curan del todo: el `restoreAllies` de Bedrock (`siegeManager.ts`,
	 * `healAlly` pone la vida al máximo). Los caídos no se reponen aquí, como sí hacía Bedrock: en Java ya los cubren
	 * los refuerzos (`reinforce`). Sin esto, los heridos de una oleada empezaban la siguiente cerca de replegarse.
	 */
	private fun healAllies(): Int {
		var healed = 0
		for (d in battle.defenders) {
			if (!d.isAlive || d.health >= d.maxHealth) continue
			d.health = d.maxHealth
			healed++
		}
		if (healed > 0) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: descanso; se curan $healed aliados")
		return healed
	}

	private fun startWave(index: Int) {
		// Los invasores necesitan el campo: si aún no está (cuenta atrás muy corta), se termina ahora de una vez.
		// Los de lugar no: son de los aliados (adónde retirarse), y los cuatro de Ice Castle de golpe pesaban en un solo tick.
		if (flowBuilder != null || approachBuilder != null || assaultFields.any { it.graph.version == 0 }) {
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: la oleada empieza antes de terminar el campo de flujo; se termina ahora")
			advanceFlow(Long.MAX_VALUE)
		}
		val wave = map.waves[index]
		pending.clear()
		// El presupuesto de la oleada, ajustado por los jugadores y los aliados vivos, y gastado con la mezcla del mapa.
		val players = level.players().count { !it.isSpectator && !it.isCreative }
		val factor = if (map.adjustBudget) WaveBudget.factor(players, battle.defenders.size, map.garrison) else 1.0
		val budget = WaveBudget.adjusted(wave, factor)
		val bought = WaveBudget.spend(wave.groups, budget)
		// Las unidades sin rol se cuentan como saltadas ya: si no, la oleada esperaría a su turno sin nadie que sacar.
		val groups = bought.filter { g -> (BastionEntities.byId(g.unit) != null).also { if (!it) skipped.merge(g.unit, g.count, Int::plus) } }
		val breather = WaveRelease.BREATHER_MIN_TICKS + level.random.nextInt(WaveRelease.BREATHER_MAX_TICKS - WaveRelease.BREATHER_MIN_TICKS + 1)
		val next = WaveRelease(groups, map.pacing, wave.batchSize, wave.batchIntervalTicks, map.invaderSpawns.size, breather)
		release = next
		loggedStage = null
		waveTotal = next.pending
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${index + 1}, presupuesto $budget puntos (${WaveBudget.base(wave)} del mapa por " +
			"${"%.2f".format(factor)}: $players jugadores, ${battle.defenders.size} aliados de ${map.garrison}), ${map.pacing.name.lowercase()}" +
			if (map.pacing == dev.limbers.bastion.core.map.Pacing.STAGES) ", respiro de ${breather / 20} s" else "")
		// Si la puerta se abrió fuera de una oleada, la tropa de brecha sale con esta.
		for (gate in breachTroopsWaiting.toList()) callBreachTroops(gate)
		battle.pendingMelee = meleePending()
		reserve = map.reinforcements?.reservePerWave ?: 0
		nextReinforcement = ticks + ticks(map.reinforcements?.everySeconds ?: 0.0)
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${index + 1} (${wave.name}), ${next.pending} invasores en tandas de ${wave.batchSize}, tope $fieldCap")
		title("Oleada ${index + 1}", wave.name)
	}

	private fun breach() {
		val gate = changedGate ?: return
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: brecha en ${gate.name}; se recalcula el campo de flujo")
		battle.openGates += gate.id
		// El campo nuevo se calcula en varios ticks; mientras, siguen con el anterior.
		startFlow()
		siteQueue.addAll(siteIndices())
		title("", "¡Han abierto ${gate.name}!")
		if (state.phase == Phase.WAVE) callBreachTroops(gate) else breachTroopsWaiting.add(gate)
	}

	/**
	 * Los aliados han tapado el hueco (docs/planes/reparar-muro.md): la puerta vuelve a estar cerrada. Los magos vuelven
	 * al muro, el pirómano a su alcance de patrulla y el campo de andar se recalcula sin el paso. La tropa de brecha no
	 * vuelve a salir: es una por partida.
	 */
	private fun gateClosed() {
		val gate = changedGate ?: return
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: los aliados han cerrado ${gate.name}; se recalcula el campo de flujo")
		battle.openGates -= gate.id
		startFlow()
		siteQueue.addAll(siteIndices())
		title("", if (map.gates.size > 1) "¡Cerrada ${gate.name}!" else "¡Puerta cerrada!")
	}

	// --- La reparación del muro en el descanso (docs/planes/reparar-muro.md) ---

	/** Las reparaciones del descanso en curso: una por puerta a la que le faltan bloques. */
	private val repairJobs = ArrayList<WallRepairJob>()

	/** Bloques puestos por los aliados en toda la partida (para las pruebas y el registro). */
	var mended = 0
		private set

	/**
	 * Al empezar el descanso, si al muro le faltan bloques: hasta [REPAIR_CREW] soldados aliados (`ally_soldier`), vivos y
	 * sin salida en curso, los más cercanos al hueco, con [REPAIR_BLOCKS] bloques cada uno (Limbers, 2026-12-07).
	 */
	private fun startRepairs() {
		val w = walls ?: return
		for (gate in w.gates) startRepairs(WallRepairJob(w, gate) { !alliesOutside() })
	}

	private fun startRepairs(job: WallRepairJob) {
		val holes = job.holes()
		if (holes.isEmpty()) return
		val inside = job.inside
		val first = Vec3.atCenterOf(holes.first().at)
		// Sin los que no tienen camino hasta detrás del muro: en Stonehill uno tiene el puesto en el huerto vallado del
		// pasaje, cerca del hueco pero sin salida, y se quedaba todo el descanso sin poner un bloque. Al que está en el aire
		// no se le sabe: entra, y lo mira él al pisar suelo (`RepairWallGoal`).
		val soldiers = battle.defenders.filter { it.isAlive && it.unit.id == Units.ALLY_SOLDIER.id && it.sortieTarget == null && it.repair == null && walled(it.site) &&
			// Con su puesto cerca de esa puerta: desde el salón no van a una puerta lejana en un descanso (docs/planes/ice-castle.md).
			(it.post ?: it.blockPosition()).distSqr(inside) <= REPAIR_REACH * REPAIR_REACH }
			.sortedBy { it.distanceToSqr(first) }
		// Del más cercano al más lejano, hasta tener el equipo: no se busca camino a todos.
		val left = ArrayList<Defender>()
		val crew = ArrayList<Defender>()
		for (d in soldiers) {
			if (crew.size == REPAIR_CREW) break
			if (RepairWallGoal.walksTo(d, inside) == false) left.add(d) else crew.add(d)
		}
		for (d in crew) {
			d.repair = job
			d.planks = REPAIR_BLOCKS
		}
		repairJobs.add(job)
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: descanso; faltan ${holes.size} bloques en ${job.gate.name} y reparan ${crew.size} soldados con $REPAIR_BLOCKS cada uno" +
			(if (left.isEmpty()) "" else "; sin camino a ${inside.toShortString()}: ${left.joinToString { "${it.id} en ${it.blockPosition().toShortString()}" }}"))
	}

	/** Al empezar la oleada (o al terminar la partida): vuelven a su puesto aunque quede hueco. */
	private fun endRepairs() {
		for (job in repairJobs) endRepairs(job)
		repairJobs.clear()
	}

	private fun endRepairs(job: WallRepairJob) {
		mended += job.placed
		for (d in battle.defenders) if (d.repair === job) {
			d.repair = null
			d.planks = 0
			d.repairClaim = null
		}
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: fin de la reparación: ${job.placed} bloques puestos en ${job.gate.name}, faltan ${job.holes().size}" +
			(if (job.unreachable.isEmpty()) "" else ", ${job.unreachable.size} fuera de alcance desde dentro"))
	}

	/**
	 * Algún aliado está fuera o cruzando: el campo de acercamiento (andando hasta delante de la puerta, calculado con el
	 * muro en pie) llega a donde está, o está en la caja del muro (en el hueco). Entonces no se pone el bloque que
	 * cerraría la puerta: no se queda nadie fuera ni emparedado.
	 */
	private fun alliesOutside(): Boolean {
		val w = walls
		val field = battle.approachFlow
		return battle.defenders.any { d ->
			// El de un lugar de fuera del muro (docs/planes/lugares.md) no espera a entrar: con él, al revés, no se cierra
			// mientras siga dentro.
			val wrongSide = if (walled(d.site)) field != null && battle.reaches(field, d) else battle.castle?.let { battle.reaches(it, d) } == true
			d.isAlive && (wrongSide || w?.contains(d.blockPosition().x, d.blockPosition().y, d.blockPosition().z) == true)
		}
	}

	/** La puerta que se acaba de abrir o cerrar (lo apunta `tick` al verlo, para `breach` y `gateClosed`). */
	private var changedGate: Gate? = null

	/**
	 * La tropa de brecha de esa puerta (`Gate.breachTroops`): una vez por partida, sale por los puntos de aparición de su
	 * lado en tandas como las de la oleada en curso y sube andando, como el resto (Limbers, 2026-12-06; en Bedrock
	 * aparecía dentro, detrás del muro). Cuenta para la oleada: no está vencida hasta que caiga también.
	 */
	private fun callBreachTroops(gate: Gate) {
		breachTroopsWaiting.remove(gate)
		if (!breachTroopsCalled.add(gate.id)) return
		val current = map.waves.getOrNull(state.wave) ?: return
		if (gate.breachTroops.isEmpty() || map.invaderSpawns.isEmpty()) return
		val troop = Wave("Tropa de brecha", gate.breachTroops, current.batchSize, current.batchIntervalTicks)
		var called = 0
		// Sale por los puntos de su lado: los que tienen esa puerta más cerca. Si no hay ninguno, por todos.
		val points = map.invaderSpawns.indices.filter { gateNear(map.invaderSpawns[it]) === gate }.ifEmpty { map.invaderSpawns.indices.toList() }
		for (planned in WavePlan.plan(troop, points.size)) {
			val order = planned.copy(pointIndex = points[planned.pointIndex])
			if (BastionEntities.byId(order.unit) == null) skipped.merge(order.unit, 1, Int::plus)
			else {
				pending.add(ticks + order.delayTicks to order)
				breachOrders.add(order)
				called++
			}
		}
		waveTotal += called
		battle.pendingMelee = meleePending()
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: tropa de brecha, $called invasores más salen del valle")
	}

	/** La puerta más cercana a ese punto del mapa: la del invasor que nace en él. */
	private fun gateNear(p: Pos): Gate? = map.gates.minByOrNull { Vec3(p.x, p.y, p.z).distanceToSqr(it.outside.x, it.outside.y, it.outside.z) }

	/** Las órdenes de aparición que son de la tropa de brecha (por identidad), para apuntar dónde nacen. */
	private val breachOrders = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<SpawnOrder, Boolean>())

	private fun end(title: String, subtitle: String) {
		title(title, subtitle)
		stop(discard = false)
	}

	// --- Oleadas y refuerzos ---

	private fun spawnDue() {
		// La tropa de brecha, a su hora y mientras quepa en el campo; luego, lo que toque de la oleada.
		var room = fieldCap - battle.invaders.size
		val due = pending.filter { it.first <= ticks }.take(room.coerceAtLeast(0))
		// Por identidad: dos órdenes iguales del mismo tick son dos soldados, y quizá solo uno cabe.
		pending.removeAll { p -> due.any { it === p } }
		room -= due.size
		val released = release?.due(ticks, fieldCap - room, fieldCap).orEmpty()
		release?.stage?.let { s ->
			if (s == loggedStage) return@let
			loggedStage = s
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${state.wave + 1}, etapa ${s.name.lowercase()} " +
				"(${battle.invaders.size} invasores en pie, ${waiting} por salir)")
		}
		if (due.isEmpty() && released.isEmpty()) return
		battle.pendingMelee = meleePending()
		spawnCells.clear()
		for (order in due.map { it.second } + released) {
			// Los que cruzan en barco salen en la orilla, si el mapa la tiene.
			val points = if (order.boat && map.boatSpawns.isNotEmpty()) map.boatSpawns else map.invaderSpawns
			val at = spawnPoint(points[order.pointIndex % points.size])
			val invader = spawn(order.unit, at) as? Invader ?: continue
			val gate = gateNear(at)
			if (breachOrders.remove(order)) breachTroopSpawns.add(at)
			if (!invader.hasAssault) {
				// El arquero y el mago no pican: con la puerta cerrada se acercan hasta delante de ella y disparan desde
				// fuera (el arquero, a quien ve; el mago, al muro).
				invader.destination = gate?.outside?.let { Vec3(it.x, it.y, it.z) }
				if (invader is InvaderArcher) invader.gate = gate?.let { Vec3(it.outside.x, it.outside.y, it.outside.z) to Vec3(it.inside.x, it.inside.y, it.inside.z) }
			} else {
				// Con la puerta cerrada no hay campo de flujo hasta él: planea su ruta hasta dentro de la puerta y la pica.
				invader.destination = gate?.inside?.let { Vec3(it.x, it.y, it.z) }
				invader.digArea = ::canDig
				invader.ladders = order.ladders
			}
			invader.boat = order.boat
			invaderSpawnTicks.add(ticks)
		}
	}

	/**
	 * La casilla donde nace un invasor de la tanda (`SpawnCells`): el punto del mapa si está seco, con suelo y nadie lo
	 * ha cogido en esta tanda; si no, la casilla buena más cercana del 5x5. Sin ninguna, el punto del mapa.
	 */
	private fun spawnPoint(point: Pos): Pos {
		val p = point.toBlockPos()
		val cell = spawnCells.choose(Cell(p.x, p.y, p.z)) { goodSpawn(BlockPos(it.x, it.y, it.z)) }
		if (cell == null) {
			Bastion.LOGGER.warn("[bastion] Partida en ${map.id}: sin casilla seca y libre junto a la salida ${p.toShortString()}; nace en el punto del mapa")
			return point
		}
		if (cell.x == p.x && cell.y == p.y && cell.z == p.z) return point
		return Pos(cell.x + 0.5, cell.y.toDouble(), cell.z + 0.5)
	}

	/**
	 * Seca (ni los pies ni la cabeza en un líquido), con sitio para el cuerpo y suelo (o una losa a los pies, como `spawn`).
	 * El aire sobre una losa no vale: sería la misma plaza que la losa y dos invasores nacerían uno dentro de otro.
	 */
	private fun goodSpawn(feet: BlockPos): Boolean {
		val state = level.getBlockState(feet)
		val head = feet.above()
		val headState = level.getBlockState(head)
		if (!state.fluidState.isEmpty || !headState.fluidState.isEmpty || !headState.getCollisionShape(level, head).isEmpty) return false
		val shape = state.getCollisionShape(level, feet)
		if (!shape.isEmpty) return shape.max(Direction.Axis.Y) <= 0.5
		val below = feet.below()
		val belowState = level.getBlockState(below)
		val ground = belowState.getCollisionShape(level, below)
		return belowState.fluidState.isEmpty && !ground.isEmpty && ground.max(Direction.Axis.Y) > 0.5
	}

	/**
	 * Red de seguridad de la oleada (`WaveStall`, decisiones de Limbers del 2026-12-06 y el 2026-12-08). Es una trampa de
	 * último recurso: si todas las tandas han salido y los invasores que quedan llevan 45 s atrapados en el agua o 60 s
	 * atascados en tierra (sin acercarse por su campo ni picar, poner escaleras o golpear), y en 45 s no ha pasado nada en
	 * la batalla, se retiran (sin botín ni baja) y se registra. Cualquier baja, daño, brecha o bloque del muro roto vuelve
	 * a empezar la espera.
	 */
	private fun watchStall() {
		// Una vez por segundo: basta para una espera de 45 s. El daño llega aparte, al momento (`combat`).
		if (ticks % 20 != 0L) return
		val now = listOf(battle.invaders.size, battle.defenders.size, state.breached, walls?.remaining())
		if (now != lastBattleState) {
			lastBattleState = now
			stall.progress(ticks)
		}
		val left = battle.invaders.filter { it.isAlive && !it.isRemoved }
		advances.keys.retainAll(left.mapTo(HashSet()) { it.id })
		val stuck = left.associateWith { u ->
			val work = u.blocksBroken.toLong() + u.laddersPlaced + u.lastHurtMobTimestamp
			advances.getOrPut(u.id) { WaveStall.Advance() }.update(ticks, fieldDistance(u), work)
		}
		if (!stall.stranded(ticks, nothingComing(), left.map { WaveStall.Swimmer(it.water.waterTicks, it.trapped, stuck[it] ?: 0) })) return
		for (u in left) {
			val where = if (u.trapped && u.water.waterTicks >= WaveStall.LIMIT) "atrapado en el agua desde hace ${u.water.waterTicks / 20} s"
				else "atascado sin acercarse ni hacer nada desde hace ${(stuck[u] ?: 0) / 20} s"
			Bastion.LOGGER.warn("[bastion] Partida en ${map.id}: oleada ${state.wave + 1}, invasor ${u.id} (${u.unit.id}) $where en " +
				"${u.blockPosition().toShortString()}, y sin combate: se retira (trampa de último recurso)")
			u.discard()
			stranded++
		}
	}

	/**
	 * No sale nadie más mientras los que hay sigan en pie: no queda nadie por salir, o lo que queda no cabe bajo el tope.
	 * Si no, un invasor atascado con el campo lleno impedía a la vez que saliera la tanda y que se le retirase (revisión de
	 * cierre de la Fase 7).
	 */
	private fun nothingComing(): Boolean {
		val alive = battle.invaders.size
		val fromQueue = pending.isNotEmpty() && alive < fieldCap
		val fromRelease = release?.let { it.pending > 0 && !it.blocked(alive, fieldCap) } == true
		return !fromQueue && !fromRelease
	}

	/** Cuánto avanza cada invasor (por su id), para la red de seguridad. */
	private val advances = HashMap<Int, WaveStall.Advance>()

	/** La distancia a la meta del campo que sigue el invasor, en su casilla (o la de arriba o abajo); -1 si no llega. */
	private fun fieldDistance(u: Invader): Int {
		val flow = battle.flowFor(u)
		val x = floor(u.x).toInt()
		val z = floor(u.z).toInt()
		val y = floor(u.y + 0.01).toInt()
		return listOf(y, y - 1, y + 1).map { flow.distance(x, it, z) }.firstOrNull { it >= 0 } ?: -1
	}

	// --- Las órdenes del jugador (docs/planes/ordenes-y-cuerno.md) ---

	/**
	 * Un jugador (o la consola, `by` nulo) da una orden con su objeto: la retirada o el ataque. Solo durante una oleada, y
	 * una cada medio segundo como mucho. Se avisa a todos y suena el cuerno de la incursión. Devuelve si se ha dado.
	 */
	fun order(kind: OrderItems.Kind, by: Player?): Boolean {
		if (state.phase != Phase.WAVE) {
			by?.sendSystemMessage(Component.literal("§7Las órdenes solo funcionan durante una oleada."))
			return false
		}
		if (!orders.ready(ticks)) return false
		// A los del lugar donde está el jugador; fuera de todos, a todo el mapa (Limbers, 2026-12-20). Con un solo lugar, a todos.
		val site = if (sites.size == 1 || by == null) null else Places.siteAt(zones, by.x, by.y, by.z)
		val where = site?.let { " en ${sites[it].name}" } ?: ""
		val text = when (kind) {
			OrderItems.Kind.RETREAT -> orders.retreat(site).let { n -> "§e¡Retirada! $n ${if (n == 1) "aliado corre a su puesto" else "aliados corren a sus puestos"}$where." }
			OrderItems.Kind.SORTIE -> orders.sortie(site).let { n -> "§c¡Al ataque! $n ${if (n == 1) "aliado sale" else "aliados salen"} a buscar al enemigo$where." }
			OrderItems.Kind.HORN -> return false
		}
		tellAll(text)
		for (player in level.players()) level.playSound(null, player.x, player.y, player.z, SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 1f, 1f)
		return true
	}

	/** Un jugador toca el cuerno de rescate de la mano: solo durante una oleada. */
	fun horn(player: Player) {
		if (state.phase != Phase.WAVE) {
			player.sendSystemMessage(Component.literal("§7El cuerno solo sirve durante una oleada."))
			return
		}
		horns.call(player)
	}

	private fun tellAll(text: String) {
		val message = Component.literal(text)
		for (player in level.players()) player.sendSystemMessage(message)
	}

	// --- Atajos de pruebas (`/bastion partida brecha|descanso|invasor`): no son del juego, ahorran esperar la oleada ---

	/** Abre un paso en el muro de la puerta (`GateWalls.forceOpening`); la partida ve la brecha en el tick siguiente. */
	fun forceBreach(): Int = walls?.forceOpening() ?: 0

	/** Da por vencida la oleada en curso: retira a sus invasores y las tandas que faltan. -1 si no hay oleada. */
	fun skipWave(): Int {
		if (state.phase != Phase.WAVE) return -1
		pending.clear()
		release = null
		val left = battle.invaders.filter { it.isAlive && !it.isRemoved }
		left.forEach { it.discard() }
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: atajo de pruebas, oleada ${state.wave + 1} dada por vencida (${left.size} invasores retirados)")
		return left.size
	}

	/** Hace nacer una unidad de la partida en `at` (un invasor donde se quiere ver un atasco, por ejemplo). */
	fun spawnAt(unitId: String, at: Vec3): SiegeUnit? = spawn(unitId, Pos(at.x, at.y, at.z))

	/** Daño de verdad en la batalla (a una unidad o a un jugador, `SiegeGames`): la red de seguridad vuelve a esperar. */
	fun combat() = stall.progress(ticks)

	/** Invasores cuerpo a cuerpo que faltan por salir en esta oleada: la escolta de los arqueros (`ArcherAdvance`). */
	private fun meleePending(): Int = pending.count { BastionEntities.byId(it.second.unit)?.unit?.role == Role.MELEE } +
		(release?.pendingCount { BastionEntities.byId(it.unit)?.unit?.role == Role.MELEE } ?: 0)

	/**
	 * Sin aliados en pie ni refuerzos por salir en la oleada (Limbers, 2026-12-15). Solo en los mapas con tropas (aliados
	 * al empezar o refuerzos): una partida de prueba sin ninguno no se pierde por eso.
	 */
	private fun routed(): Boolean =
		(map.garrison > 0 || map.reinforcements != null) && allyQueue.isEmpty() && battle.defenders.isEmpty() &&
			(reserve <= 0 || reinforcementUnits.isEmpty() || map.reinforcements.let { it == null || it.spawns.isEmpty() || it.minField <= 0 })

	private fun reinforce() {
		val r = map.reinforcements ?: return
		if (ticks < nextReinforcement) return
		nextReinforcement = ticks + ticks(r.everySeconds)
		if (reinforcementUnits.isEmpty() || r.spawns.isEmpty()) return
		val count = WavePlan.reinforcementsDue(battle.defenders.size, r.minField, reserve, r.batch, fieldCap)
		repeat(count) {
			val i = reinforcementCursor++
			val defender = spawn(reinforcementUnits[i % reinforcementUnits.size], r.spawns[i % r.spawns.size]) as? Defender ?: return@repeat
			reserve--
			// Sale del patio y va andando a un puesto con sitio (ReturnToPostGoal): los arqueros, al alto más cercano; los
			// demás, a la puerta. Sin sitio, espera en el patio. Si los soldados se han replegado, se suma a ellos (al patio
			// o a la torre) y va a ese puesto en el descanso.
			defender.postRadius = POST_RADIUS
			// Con varios lugares, al que más lo necesite (docs/planes/lugares.md).
			defender.site = lines.neediest(defender)
			val rally = sites[defender.site].rallyPoints
			lines.join(defender, postFor(defender) ?: rally.getOrNull(i % rally.size.coerceAtLeast(1))?.toBlockPos() ?: defender.blockPosition())
			// Con la orden de ataque, sale también.
			orders.deploy(defender)
		}
		if (count > 0) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: $count refuerzos (quedan $reserve)")
	}

	/** Puesto de su lugar con plaza para un aliado nuevo (`PostAssignment`), contando a los aliados que ya lo tienen; nulo si no hay. */
	private fun postFor(defender: Defender): BlockPos? {
		val posts = sites[defender.site].defensePosts
		// Cada uno cuenta en el puesto al que vuelve: el replegado (y el refuerzo que se sumó a la línea), en el suyo de antes.
		val occupied = posts.map { p -> p.at.toBlockPos().let { pos -> battle.defenders.count { it !== defender && (it.homePost ?: it.post) == pos } } }
		val from = defender.position().let { Pos(it.x, it.y, it.z) }
		return PostAssignment.choose(posts, occupied, defender.unit.ranged != null, from)?.let { posts[it].at.toBlockPos() }
	}

	/**
	 * Hace nacer una unidad en un punto del mapa y la mete en la batalla; nula si su rol aún no existe. Si a los pies hay
	 * una losa o un escalón (lo que `BastionMaps.check` admite), nace encima.
	 */
	private fun spawn(unitId: String, at: Pos): SiegeUnit? {
		val registered = BastionEntities.byId(unitId)
		if (registered == null) {
			skipped.merge(unitId, 1, Int::plus)
			return null
		}
		val unit = registered.type.create(level, EntitySpawnReason.EVENT) ?: return null
		val feet = at.toBlockPos()
		val shape = level.getBlockState(feet).getCollisionShape(level, feet)
		val y = feet.y + if (shape.isEmpty) 0.0 else shape.max(Direction.Axis.Y)
		unit.snapTo(at.x, y, at.z, level.random.nextFloat() * 360f, 0f)
		if (!level.addFreshEntity(unit)) return null
		battle.add(unit)
		return unit
	}

	// --- El mundo ---

	/** Chunks que la partida mantiene cargados. */
	private val loaded = ArrayList<ChunkPos>()

	/**
	 * Mantiene cargada la zona de la batalla mientras dura la partida: sin un jugador cerca el juego descarga los chunks
	 * y con ellos las unidades, que se quedarían quietas y fuera de la batalla. Cubre la caja del campo de flujo y los
	 * puntos de los aliados y de los refuerzos. Usa un ticket propio que no se guarda con el mundo (`/forceload` sí se
	 * guarda): si el servidor se cae, no quedan chunks cargados para siempre.
	 */
	private fun keepLoaded(box: Box) {
		val chunks = LinkedHashSet<Long>()
		for (cx in (box.minX shr 4)..(box.maxX shr 4)) for (cz in (box.minZ shr 4)..(box.maxZ shr 4)) chunks.add(ChunkPos.pack(cx, cz))
		val points = sites.flatMap { s -> s.allies.map { it.at } } + map.reinforcements?.spawns.orEmpty()
		for (p in points) chunks.add(ChunkPos.pack(p.blockX shr 4, p.blockZ shr 4))
		for (key in chunks) toLoad.add(ChunkPos.unpack(key))
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: ${toLoad.size} chunks por cargar mientras dure")
	}

	/** Chunks que faltan por pedir: se piden unos pocos por tick para no cargarlos todos en el mismo. */
	private val toLoad = ArrayDeque<ChunkPos>()

	/** Pide los siguientes chunks de la partida (`CHUNKS_PER_TICK`). */
	private fun requestChunks() {
		repeat(CHUNKS_PER_TICK) {
			val pos = toLoad.removeFirstOrNull() ?: return
			level.chunkSource.addTicketWithRadius(SiegeGames.TICKET, pos, TICKET_RADIUS)
			loaded.add(pos)
		}
	}

	/**
	 * Retira las unidades sueltas que queden en el mapa de una partida anterior (las que sobreviven al ganar o perder se
	 * quedan en el mundo, ya sin batalla): si no, atacarían a la guarnición nueva sin contar en ninguna oleada.
	 */
	private fun clearLeftovers() {
		val a = map.area
		val box = AABB(a.minX.toDouble(), a.minY.toDouble(), a.minZ.toDouble(), a.maxX + 1.0, a.maxY + 1.0, a.maxZ + 1.0)
		val leftovers = level.getEntitiesOfClass(SiegeUnit::class.java, box) { it.battle == null }
		leftovers.forEach { it.discard() }
		if (leftovers.isNotEmpty()) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: retiradas ${leftovers.size} unidades de una partida anterior")
		// Y los barcos de los invasores que se quedaran (el servidor se cerró a media partida): llevan su marca.
		val boats = level.getEntitiesOfClass(AbstractBoat::class.java, box) { BoatGoal.BOAT_TAG in it.entityTags() }
		boats.forEach { it.discard() }
		if (boats.isNotEmpty()) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: retirados ${boats.size} barcos de una partida anterior")
	}

	/**
	 * El campo de flujo de los invasores: hacia el patio (`rallyPoints`), en la caja que envuelve los puntos de
	 * aparición, las puertas, el patio y los puestos, con margen, dentro del área del mapa.
	 */
	/**
	 * Tras la brecha, el muro ha cambiado (un mago ha agrandado el hueco, un aliado lo ha tapado en parte) y el campo de
	 * andar puede no contarlo: el hueco por el que cabe un soldado puede quedar en alto, sin paso a pie desde fuera, hasta
	 * que se rompe lo de debajo (Ice Castle, docs/planes/ice-castle.md).
	 */
	private var flowStale = false

	/** El campo de flujo que se está calculando por tandas (`FlowFieldBuilder`), o nulo. */
	private var flowBuilder: FlowFieldBuilder? = null

	/** Lo que lleva gastado el cálculo en curso (ns) y en cuántos ticks. */
	private var flowNanos = 0L
	private var flowTicks = 0

	/**
	 * Avanza el cálculo del campo de flujo hasta gastar `budgetNanos` en este tick. Al terminar, la batalla pasa a
	 * usarlo. Repartido así, una brecha no para el servidor 200 ms en un tick (docs/planes/pico-180ms.md).
	 */
	private fun advanceFlow(budgetNanos: Long = FLOW_BUDGET_NANOS) {
		val start = System.nanoTime()
		// El muro ha cambiado tras la brecha: se recalcula el campo de andar, pero sin empezar otra vez uno a medias (con
		// los magos mordiendo cada poco no se terminaría nunca).
		if (flowStale && flowBuilder == null) {
			flowStale = false
			startFlow()
			siteQueue.addAll(siteIndices())
		}
		advanceWalkFlow(start, budgetNanos)
		advanceSiteFlows(start, budgetNanos.coerceAtMost(FLOW_BUDGET_NANOS))
		advanceApproachFlow(start, budgetNanos)
		// Los campos de asalto, con lo que quede del presupuesto del tick.
		for (f in assaultFields) advanceAssaultFlow(f, start, budgetNanos)
	}

	/** El campo de acercamiento que se está calculando por tandas, o nulo. */
	private var approachBuilder: FlowFieldBuilder? = null

	/**
	 * El campo de acercamiento (`Battle.approachFlow`): andando, hasta delante de cada puerta. Una vez por partida: no
	 * depende de que el muro esté en pie. Solo si el mapa tiene muros de puerta.
	 */
	private fun startApproachFlow() {
		if (walls == null) return
		val goals = map.gates.map { Cell(it.outside.blockX, it.outside.blockY, it.outside.blockZ) }
		approachBuilder = FlowFieldBuilder(flowBox(), goals, LevelCells(level, ItemStack(Items.IRON_AXE)))
	}

	private fun advanceApproachFlow(start: Long, budgetNanos: Long) {
		val builder = approachBuilder ?: return
		var done = false
		while (!done && System.nanoTime() - start < budgetNanos) done = builder.step(FLOW_STEP)
		if (!done) return
		approachBuilder = null
		val flow = builder.result()
		battle.approachFlow = flow
		val reached = map.invaderSpawns.count { flow.distance(it.blockX, it.blockY, it.blockZ) >= 0 }
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: campo de acercamiento a la puerta de ${flow.reachable} casillas; llega a $reached de ${map.invaderSpawns.size} puntos de salida")
	}

	/**
	 * Los campos de asalto (docs/planes/escaleras-y-flujo.md): cuentan picar (donde la partida deja) y trepar como
	 * costes, y se ponen al día por zonas cuando alguien rompe o pone un bloque. Solo si en el mapa hay algo que picar
	 * o alguien lleva escaleras: si no, serían iguales que el de andar.
	 */
	private fun startAssaultFlow() {
		if (digBoxes.isEmpty() && ladderKit == 0 && !boatKit && !passengerKit) return
		val box = flowBox()
		val goals = flowGoals()
		fun graph(ladders: Int, boats: Boolean = false) = FlowGraph(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE), ::canDig), ladders = ladders, boats = boats).also { g ->
			for (p in map.invaderSpawns + map.flankSpawns + map.boatSpawns) g.addSource(p.blockX, p.blockY, p.blockZ)
		}
		assaultFields.add(AssaultField("de asalto", graph(0)) { battle.assaultFlow = it })
		// El campo de escaleras cuenta con media carga por escalera: así subir una muralla y bajar por el otro lado caben
		// en lo que lleva uno, y no se queda arriba sin tramos para bajar.
		val ladderHeight = (ladderKit / 2).coerceAtMost(AssaultGoal.MAX_LADDER)
		if (ladderHeight >= 2) assaultFields.add(AssaultField("de escaleras", graph(ladderHeight)) { battle.ladderFlow = it })
		// El de los barcos cuenta también las escaleras, si las hay: quien desembarca al pie de una muralla puede subirla.
		if (boatKit) assaultFields.add(AssaultField("de barcos", graph(if (ladderHeight >= 2) ladderHeight else 0, boats = true), afloat = true) { battle.boatFlow = it })
		// El de los pasajeros: sin picar en ningún sitio ni poner escaleras.
		if (passengerKit) assaultFields.add(AssaultField("de pasajeros", FlowGraph(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE)) { _, _, _ -> false }, boats = true).also { g ->
			for (p in map.invaderSpawns + map.flankSpawns + map.boatSpawns) g.addSource(p.blockX, p.blockY, p.blockZ)
		}, afloat = true) { battle.passengerFlow = it })
		battle.onBlockChanged = { pos -> for (f in assaultFields) f.graph.invalidate(pos.x, pos.y, pos.z) }
		battle.onUnreached = { x, y, z -> for (f in assaultFields) f.graph.addSource(x, y, z) }
		walls?.onChange = battle::blockChanged
	}

	private fun advanceAssaultFlow(f: AssaultField, start: Long, budgetNanos: Long) {
		val g = f.graph
		if (g.idle) return
		// Los de los barcos esperan a que el agua se asiente (`WaterSettling`): leen el lago tal como quedará.
		if (f.afloat && waterSettleTicks > 0) return
		val began = System.nanoTime()
		var done = false
		while (!done && System.nanoTime() - start < budgetNanos) done = g.step(FLOW_STEP)
		f.nanos += System.nanoTime() - began
		f.ticks++
		if (g.version == f.seen) return
		val first = f.seen == 0
		f.seen = g.version
		f.publish(g.field)
		// El primero se cuenta entero; los de después (por zonas), solo si han pesado.
		if (first || f.nanos > SLOW_UPDATE_NANOS) {
			val reached = map.invaderSpawns.count { g.field.distance(it.blockX, it.blockY, it.blockZ) >= 0 }
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: campo ${f.name}${if (first) "" else " puesto al día"}: ${g.explored} casillas y ${g.edgeCount} pasos " +
				"en ${f.nanos / 1_000_000} ms repartidos en ${f.ticks} ticks; llega a $reached de ${map.invaderSpawns.size} puntos de salida")
		}
		if (done) {
			f.nanos = 0L
			f.ticks = 0
		}
	}

	private fun advanceWalkFlow(start: Long, budgetNanos: Long) {
		val builder = flowBuilder ?: return
		var done = false
		while (!done && System.nanoTime() - start < budgetNanos) done = builder.step(FLOW_STEP)
		flowNanos += System.nanoTime() - start
		flowTicks++
		if (!done) return
		flowBuilder = null
		val flow = builder.result()
		battle.flow = flow
		// Las distancias son a otra meta (ha caído un lugar, se ha abierto una puerta): la red de seguridad las mide de nuevo.
		// Si no, quien llegó a 0 en la aldea no podía «acercarse» ya al castillo y se le daba por atascado en plena marcha.
		advances.clear()
		val b = builder.box
		val reached = map.invaderSpawns.count { flow.distance(it.blockX, it.blockY, it.blockZ) >= 0 }
		// Con la puerta cerrada, el campo de andar es el interior del castillo: se guarda para los replegados, que van a
		// por los invasores de dentro (`Battle.castle`). El de después de la brecha llega al valle y no sirve.
		// Con varios lugares, este campo lleva también a los de fuera: el interior es el de la base (`advanceSiteFlows`).
		if (sites.size == 1 && walls != null && reached == 0 && map.invaderSpawns.isNotEmpty()) battle.castle = flow
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: campo de flujo de ${flow.reachable} casillas (caja ${b.sizeX}x${b.sizeY}x${b.sizeZ}) " +
			"en ${flowNanos / 1_000_000} ms repartidos en $flowTicks ticks; llega a $reached de ${map.invaderSpawns.size} puntos de salida")
	}

	/** Empieza a calcular el campo de flujo hacia el patio (o la torre) por tandas; lo termina `advanceFlow`. */
	private fun startFlow(): FlowFieldBuilder {
		val box = flowBox()
		val goals = flowGoals()
		flowNanos = 0L
		flowTicks = 0
		return FlowFieldBuilder(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE))).also { flowBuilder = it }
	}

	/**
	 * La meta de los campos de flujo: el patio (o la torre, si el mapa no tiene patio); la torre, si la línea de la
	 * defensa ha caído hasta ella (`lineChanged`). De la torre, su último piso: los invasores suben por los de abajo y
	 * pelean con los replegados de cada piso por el camino (docs/planes/torre-por-pisos.md).
	 *
	 * Con varios lugares (docs/planes/lugares.md), los de todos los que siguen en pie: cada invasor va al que le queda más
	 * cerca y, cuando cae, al siguiente. Sin ninguno en pie, la base.
	 */
	private fun flowGoals(): List<Cell> = sites.indices.filter { !lines.fallen(it) }.ifEmpty { listOf(Places.BASE) }.flatMap(::siteGoals)

	private fun siteGoals(site: Int): List<Cell> {
		val s = sites[site]
		val keepTop = listOfNotNull(s.keep.lastOrNull())
		return (if (flowToKeep[site]) keepTop else s.rallyPoints.ifEmpty { keepTop }).map { Cell(it.blockX, it.blockY, it.blockZ) }
	}

	/** Los lugares que tienen campo propio: todos, si hay más de uno; con uno solo basta el de andar. */
	private fun siteIndices(): IntRange = if (sites.size > 1) sites.indices else IntRange.EMPTY

	/** Los campos de lugar (`Battle.siteFlows`) por calcular, y el que se está calculando por tandas. */
	private val siteQueue = LinkedHashSet<Int>()
	private var siteBuilder: Pair<Int, FlowFieldBuilder>? = null

	private fun advanceSiteFlows(start: Long, budgetNanos: Long) {
		while (System.nanoTime() - start < budgetNanos) {
			// Si hay que volver a calcular el que está a medias, se empieza otra vez.
			siteBuilder?.let { if (it.first in siteQueue) siteBuilder = null }
			val (site, builder) = siteBuilder ?: run {
				val next = siteQueue.firstOrNull() ?: return
				siteQueue.remove(next)
				(next to FlowFieldBuilder(flowBox(), siteGoals(next), LevelCells(level, ItemStack(Items.IRON_AXE)))).also { siteBuilder = it }
			}
			if (!builder.step(FLOW_STEP)) continue
			siteBuilder = null
			val flow = builder.result()
			battle.siteFlows[site] = flow
			val reached = map.invaderSpawns.count { flow.distance(it.blockX, it.blockY, it.blockZ) >= 0 }
			// El de la base con la puerta cerrada es el interior del castillo.
			if (site == Places.BASE && walls != null && !battle.breached && reached == 0) battle.castle = flow
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: campo hasta ${sites[site].name} de ${flow.reachable} casillas; llega a $reached de ${map.invaderSpawns.size} puntos de salida")
		}
	}

	/** Ese lugar está dentro del muro de la puerta: la base siempre; otro, si el interior del castillo llega a su centro. */
	private fun walled(site: Int): Boolean = site == Places.BASE ||
		battle.castle?.let { c -> sites[site].rallyPoints.any { c.distance(it.blockX, it.blockY, it.blockZ) >= 0 } } == true

	/**
	 * La línea de la defensa ha cambiado (docs/planes/moral.md). Si ha caído a la torre, los campos de flujo (el de andar y
	 * los de asalto) pasan a llevar a la torre: si no, los invasores se quedarían en el patio, a unos 25 bloques de los
	 * aliados en Stonehill. En el descanso vuelven al patio. Se calculan por tandas, como tras la brecha; mientras, siguen
	 * con los de antes.
	 */
	private fun lineChanged(site: Int, layer: Layer) {
		val toKeep = layer == Layer.KEEP && sites[site].keep.isNotEmpty() && sites[site].rallyPoints.isNotEmpty()
		if (toKeep == flowToKeep[site]) return
		flowToKeep[site] = toKeep
		val where = if (sites.size > 1) (if (toKeep) "al último reducto " else "al centro ") + sites[site].ofName else if (toKeep) "a la torre" else "al patio"
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: los campos de flujo pasan a llevar $where")
		if (sites.size > 1) siteQueue.add(site)
		goalsChanged()
	}

	/** Han cambiado las metas de los invasores (la línea de un lugar, o ha caído uno): se recalculan sus campos por tandas. */
	private fun goalsChanged() {
		startFlow()
		if (assaultFields.isNotEmpty()) {
			assaultFields.clear()
			startAssaultFlow()
		}
	}

	/** La zona del campo de flujo: los puntos del mapa con margen, dentro del área del mapa. */
	private fun flowBox(): Box {
		val points = map.invaderSpawns + map.boatSpawns + sites.flatMap { s -> s.rallyPoints + s.defensePosts.map { it.at } + s.keep } +
			map.gates.flatMap { listOf(it.outside, it.inside) }
		val a = map.area
		val box = Box(
			(points.minOf { it.blockX } - FLOW_MARGIN).coerceAtLeast(a.minX),
			(points.minOf { it.blockY } - FLOW_MARGIN).coerceAtLeast(a.minY),
			(points.minOf { it.blockZ } - FLOW_MARGIN).coerceAtLeast(a.minZ),
			(points.maxOf { it.blockX } + FLOW_MARGIN).coerceAtMost(a.maxX),
			(points.maxOf { it.blockY } + FLOW_MARGIN).coerceAtMost(a.maxY),
			(points.maxOf { it.blockZ } + FLOW_MARGIN).coerceAtMost(a.maxZ),
		)
		val volume = box.sizeX.toLong() * box.sizeY * box.sizeZ
		check(volume <= MAX_FLOW_CELLS) { "la zona del campo de flujo (${box.sizeX}x${box.sizeY}x${box.sizeZ}) pasa de $MAX_FLOW_CELLS casillas: los puntos del mapa están demasiado separados" }
		return box
	}

	// --- Lo que ve el jugador ---

	private fun updateBar() {
		if (finished) return
		for (player in level.players()) bar.addPlayer(player)
		val s = state
		val lives = "vidas ${s.lives}"
		when (s.phase) {
			Phase.COUNTDOWN -> {
				bar.setName(Component.literal("${map.name}: la primera oleada llega en ${seconds(s.ticksLeft)} s · $lives"))
				bar.setColor(BossEvent.BossBarColor.YELLOW)
				bar.setProgress(fraction(s.ticksLeft, config.countdownTicks))
			}
			Phase.INTERMISSION -> {
				bar.setName(Component.literal("Descanso: la oleada ${s.wave + 2} llega en ${seconds(s.ticksLeft)} s · $lives"))
				bar.setColor(BossEvent.BossBarColor.GREEN)
				bar.setProgress(fraction(s.ticksLeft, config.intermissionTicks))
			}
			Phase.WAVE -> {
				val left = battle.invaders.size + waiting
				val name = map.waves[s.wave].name.ifEmpty { "Oleada" }
				val gate = if (s.breached) openText() else if (watched.isNotEmpty()) " · muro ${walls?.integrity ?: 0} %" else ""
				val pause = if (release?.stage == WaveStage.BREATHER) " · respiro" else ""
				bar.setName(Component.literal("Oleada ${s.wave + 1}/${map.waves.size} ($name): quedan $left invasores · $lives$gate$pause"))
				bar.setColor(BossEvent.BossBarColor.RED)
				bar.setProgress(fraction(left, waveTotal))
			}
			else -> {}
		}
	}

	private fun openText(): String {
		val open = battle.openGates.size
		return if (map.gates.size < 2) " · ¡puerta abierta!" else " · $open de ${map.gates.size} puertas abiertas"
	}

	private fun title(title: String, subtitle: String) {
		for (player in level.players()) {
			player.connection.send(ClientboundSetTitleTextPacket(Component.literal(title)))
			player.connection.send(ClientboundSetSubtitleTextPacket(Component.literal(subtitle)))
		}
	}

	private fun skippedText() = if (skipped.isEmpty()) "" else "; sin rol aún (no nacen): ${skipped.entries.joinToString { "${it.value} ${it.key}" }}"

	/** Resumen para `/bastion partida estado`. */
	fun summary(): String {
		val s = state
		return "${map.name}: ${s.phase}, oleada ${s.wave + 1}/${map.waves.size}, ${seconds(s.ticksLeft)} s, vidas ${s.lives}" +
			"${if (s.breached) ", puerta abierta" else ""}; ${battle.invaders.size} invasores y ${battle.defenders.size} aliados en pie, " +
			"$waiting por salir${release?.stage?.let { " (${it.name.lowercase()})" } ?: ""}, reserva $reserve, tope $fieldCap" +
			(if (sites.size > 1) sites.indices.joinToString(prefix = "; lugares: ") { i ->
				"${sites[i].name} ${if (lines.fallen(i)) "(caído)" else battle.defenders.count { it.site == i }.toString()}" } else "") + skippedText()
	}

	companion object {
		/** Soldados aliados que reparan el muro en cada descanso, y bloques que lleva cada uno (Limbers, 2026-12-07). */
		const val REPAIR_CREW = 4
		const val REPAIR_BLOCKS = 64

		/**
		 * Hasta dónde de detrás de la puerta tiene el puesto quien la repara: lo que se anda en unos 8 s, menos de la mitad
		 * del descanso. Más lejos, el que no sabe si llega vuelve a su puesto a mirarlo y nunca llegaba a ponerse.
		 */
		const val REPAIR_REACH = 32

		/** Hasta dónde de su puesto sale a pelear un aliado de la partida. */
		const val POST_RADIUS = 6.0

		/** Margen de la caja del campo de flujo alrededor de los puntos del mapa. */
		const val FLOW_MARGIN = 12

		/**
		 * Lo que se espera a que se seque el agua corriente suelta: el agua baja un nivel cada 5 ticks y tiene 7, así
		 * que una mancha se seca en unos 35 ticks; con margen, 3 s, muy por debajo de la cuenta atrás.
		 */
		const val WATER_SETTLE_TICKS = 60

		/**
		 * Tope de casillas de la caja del campo de flujo. Los campos solo ocupan lo que se pisa (`core.flow.Pages`). Stonehill
		 * usa 482.000 e Ice Castle, unos 5 millones.
		 */
		const val MAX_FLOW_CELLS = 8_000_000L

		/** Tiempo por tick para calcular el campo de flujo (4 ms de los 50 de un tick). */
		const val FLOW_BUDGET_NANOS = 4_000_000L

		/** Casillas por tanda entre consultas del reloj. */
		const val FLOW_STEP = 256

		/** Una puesta al día de un campo de asalto que gasta más que esto (5 ms) se anota en el registro. */
		const val SLOW_UPDATE_NANOS = 5_000_000L

		/** Lo más que se espera a que carguen los chunks al empezar (20 s). */
		const val MAX_PREPARING_TICKS = 400

		/** Aliados del mapa que nacen por tick al empezar. */
		const val ALLIES_PER_TICK = 2

		/** Chunks que se piden por tick al empezar. */
		const val CHUNKS_PER_TICK = 2

		/** Radio del ticket de carga: 2 deja el chunk con sus criaturas en marcha, como `/forceload`. */
		const val TICKET_RADIUS = 2

		fun ticks(seconds: Double): Int = (seconds * 20).roundToInt()

		private fun seconds(ticks: Int) = (ticks + 19) / 20

		private fun fraction(part: Int, total: Int) = if (total <= 0) 0f else (part.toFloat() / total).coerceIn(0f, 1f)
	}
}
