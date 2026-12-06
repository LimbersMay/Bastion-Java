package dev.limbers.bastion.game

import dev.limbers.bastion.core.unit.Role
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.game.Phase
import dev.limbers.bastion.core.game.Siege
import dev.limbers.bastion.core.game.SiegeConfig
import dev.limbers.bastion.core.game.SiegeEffect
import dev.limbers.bastion.core.game.SiegeEvent
import dev.limbers.bastion.core.game.SiegeState
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.map.PostAssignment
import dev.limbers.bastion.core.map.Wall
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.wave.SpawnOrder
import dev.limbers.bastion.core.wave.WavePlan
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.map.BastionMaps.toBlockPos
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.InvaderArcher
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.world.LevelCells
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.BossEvent
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.UUID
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
class SiegeGame(val level: ServerLevel, val map: MapDef) {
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

	/** Ticks desde que empezó la partida. */
	var ticks = 0L
		private set

	/** Apariciones de la oleada en curso que aún no han salido, con el tick de la partida en que les toca. */
	private val pending = ArrayList<Pair<Long, SpawnOrder>>()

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

	/** Donde los invasores pueden picar: los muros de la puerta y las zonas de asedio del mapa. */
	private val digBoxes = gateWalls.map { it.box } + map.digZones

	/**
	 * Si se vigila la puerta. Los muros de puerta del mapa los pondrá la partida al empezar (fase 4); hasta entonces, en
	 * el mundo tal cual la puerta suele estar abierta, y una puerta abierta desde el principio no es una brecha.
	 */
	private var watchGate = false
	private val bar = ServerBossEvent(UUID.randomUUID(), Component.literal(map.name), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS)
	private var waveTotal = 0

	/** La partida terminó (victoria, derrota o parada): `SiegeGames` la quita. */
	var finished = false
		private set

	val active: Boolean get() = !finished && Siege.isActive(state.phase)

	/** Monta la partida: el campo de flujo, la batalla y los aliados del mapa; empieza la cuenta atrás. */
	fun start() {
		battle = Battle(level, computeFlow()).also { it.persistent = true }
		keepLoaded(battle.flow.box)
		clearLeftovers()
		for (ally in map.allies) {
			val defender = spawn(ally.unit, ally.at) as? Defender ?: continue
			defender.post = ally.at.toBlockPos()
			defender.postRadius = POST_RADIUS
		}
		BattleDirector.start(battle)
		val opening = gateOpening()
		watchGate = gateWalls.isNotEmpty() && opening == null
		if (opening != null) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: la puerta ya está abierta (hueco en ${opening.toShortString()}); no se vigila")
		val reached = map.invaderSpawns.count { battle.flow.distance(it.blockX, it.blockY, it.blockZ) >= 0 }
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: el campo de flujo llega a $reached de ${map.invaderSpawns.size} puntos de salida")
		apply(Siege.step(state, SiegeEvent.Start, config))
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: ${battle.defenders.size} aliados en sus puestos, ${map.waves.size} oleadas, " +
			"cuenta atrás de ${config.countdownTicks / 20.0} s" + skippedText())
		updateBar()
	}

	/** Un tick de la partida (lo llama `SiegeGames` al final de cada tick del nivel). */
	fun tick() {
		if (finished) return
		ticks++
		apply(Siege.step(state, SiegeEvent.Tick(1), config))
		if (state.phase == Phase.WAVE) {
			spawnDue()
			reinforce()
			if (pending.isEmpty() && battle.invaders.isEmpty()) {
				Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${state.wave + 1} vencida")
				apply(Siege.step(state, SiegeEvent.WaveCleared, config))
			}
		}
		if (watchGate && !state.breached && ticks % 20 == 0L) gateOpening()?.let {
			Bastion.LOGGER.info("[bastion] Partida en ${map.id}: hueco en la puerta en ${it.toShortString()}")
			apply(Siege.step(state, SiegeEvent.GateDestroyed, config))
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
		val units: List<SiegeUnit> = battle.invaders + battle.defenders
		BattleDirector.stop(battle)
		if (discard) units.forEach { it.discard() }
		for (chunk in loaded) level.chunkSource.removeTicketWithRadius(SiegeGames.TICKET, chunk, TICKET_RADIUS)
		loaded.clear()
		bar.removeAllPlayers()
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: terminada (${state.phase}${if (discard) ", unidades retiradas" else ""})")
	}

	// --- Efectos de Siege ---

	private fun apply(result: dev.limbers.bastion.core.game.StepResult) {
		state = result.state
		for (effect in result.effects) when (effect) {
			is SiegeEffect.SpawnWave -> startWave(effect.wave)
			SiegeEffect.Breach -> breach()
			SiegeEffect.Victory -> end("¡Victoria!", "El castillo resiste")
			SiegeEffect.Defeat -> end("Derrota", "Sin vidas")
		}
	}

	private fun startWave(index: Int) {
		val wave = map.waves[index]
		val orders = WavePlan.plan(wave, map.invaderSpawns.size)
		pending.clear()
		// Las unidades sin rol se cuentan como saltadas ya: si no, la oleada esperaría a su turno sin nadie que sacar.
		for (order in orders) {
			if (BastionEntities.byId(order.unit) == null) skipped.merge(order.unit, 1, Int::plus) else pending.add(ticks + order.delayTicks to order)
		}
		waveTotal = pending.size
		battle.pendingMelee = meleePending()
		reserve = map.reinforcements?.reservePerWave ?: 0
		nextReinforcement = ticks + ticks(map.reinforcements?.everySeconds ?: 0.0)
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: oleada ${index + 1} (${wave.name}), ${orders.size} invasores en tandas de ${wave.batchSize}")
		title("Oleada ${index + 1}", wave.name)
	}

	private fun breach() {
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: brecha en la puerta; se recalcula el campo de flujo")
		battle.flow = computeFlow()
		title("", "¡Han abierto la puerta!")
	}

	private fun end(title: String, subtitle: String) {
		title(title, subtitle)
		stop(discard = false)
	}

	// --- Oleadas y refuerzos ---

	private fun spawnDue() {
		val due = pending.filter { it.first <= ticks }
		if (due.isEmpty()) return
		pending.removeAll(due.toSet())
		battle.pendingMelee = meleePending()
		val gate = map.gates.firstOrNull()
		for ((_, order) in due) {
			val invader = spawn(order.unit, map.invaderSpawns[order.pointIndex]) as? Invader ?: continue
			if (invader is InvaderArcher) {
				// El arquero no pica: con la puerta cerrada se acerca hasta delante de ella y dispara desde fuera.
				invader.destination = gate?.outside?.let { Vec3(it.x, it.y, it.z) }
				invader.gate = gate?.let { Vec3(it.outside.x, it.outside.y, it.outside.z) to Vec3(it.inside.x, it.inside.y, it.inside.z) }
			} else {
				// Con la puerta cerrada no hay campo de flujo hasta él: planea su ruta hasta dentro de la puerta y la pica.
				invader.destination = gate?.inside?.let { Vec3(it.x, it.y, it.z) }
				invader.digArea = { x, y, z -> digBoxes.any { it.minX <= x && x <= it.maxX && it.minY <= y && y <= it.maxY && it.minZ <= z && z <= it.maxZ } }
			}
			invaderSpawnTicks.add(ticks)
		}
	}

	/** Invasores cuerpo a cuerpo que faltan por salir en esta oleada: la escolta de los arqueros (`ArcherAdvance`). */
	private fun meleePending(): Int = pending.count { BastionEntities.byId(it.second.unit)?.unit?.role == Role.MELEE }

	private fun reinforce() {
		val r = map.reinforcements ?: return
		if (ticks < nextReinforcement) return
		nextReinforcement = ticks + ticks(r.everySeconds)
		if (reinforcementUnits.isEmpty() || r.spawns.isEmpty()) return
		val count = WavePlan.reinforcementsDue(battle.defenders.size, r.minField, reserve, r.batch)
		repeat(count) {
			val i = reinforcementCursor++
			val defender = spawn(reinforcementUnits[i % reinforcementUnits.size], r.spawns[i % r.spawns.size]) as? Defender ?: return@repeat
			reserve--
			// Sale del patio y va andando a un puesto con sitio (ReturnToPostGoal): los arqueros, al alto más cercano; los
			// demás, a la puerta. Sin sitio, espera en el patio.
			defender.post = postFor(defender) ?: map.rallyPoints.getOrNull(i % map.rallyPoints.size.coerceAtLeast(1))?.toBlockPos() ?: defender.blockPosition()
			defender.postRadius = POST_RADIUS
		}
		if (count > 0) Bastion.LOGGER.info("[bastion] Partida en ${map.id}: $count refuerzos (quedan $reserve)")
	}

	/** Puesto con plaza para un aliado nuevo (`PostAssignment`), contando a los aliados que ya lo tienen; nulo si no hay. */
	private fun postFor(defender: Defender): BlockPos? {
		val posts = map.defensePosts
		val occupied = posts.map { p -> p.at.toBlockPos().let { pos -> battle.defenders.count { it !== defender && it.post == pos } } }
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
		val points = map.allies.map { it.at } + map.reinforcements?.spawns.orEmpty()
		for (p in points) chunks.add(ChunkPos.pack(p.blockX shr 4, p.blockZ shr 4))
		for (key in chunks) {
			val pos = ChunkPos.unpack(key)
			level.chunkSource.addTicketWithRadius(SiegeGames.TICKET, pos, TICKET_RADIUS)
			loaded.add(pos)
		}
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: ${loaded.size} chunks cargados mientras dure")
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
	}

	/**
	 * El campo de flujo de los invasores: hacia el patio (`rallyPoints`), en la caja que envuelve los puntos de
	 * aparición, las puertas, el patio y los puestos, con margen, dentro del área del mapa.
	 */
	private fun computeFlow(): FlowField {
		val points = map.invaderSpawns + map.rallyPoints + map.defensePosts.map { it.at } + listOfNotNull(map.keep) +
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
		val goals = map.rallyPoints.ifEmpty { listOfNotNull(map.keep) }.map { Cell(it.blockX, it.blockY, it.blockZ) }
		val start = System.nanoTime()
		val flow = FlowField.compute(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE)))
		Bastion.LOGGER.info("[bastion] Partida en ${map.id}: campo de flujo de ${flow.reachable} casillas (caja ${box.sizeX}x${box.sizeY}x${box.sizeZ}) en ${(System.nanoTime() - start) / 1_000_000} ms")
		return flow
	}

	/**
	 * El hueco por donde pasa alguien en algún muro de puerta, o nulo si están cerrados. Un hueco es una columna de 2 de
	 * alto, a ras del suelo (la fila de abajo del muro), sin nada que choque en todo el grosor del muro: un hueco en lo
	 * alto no deja pasar a pie. El grosor es el lado horizontal más corto de la caja del muro.
	 */
	private fun gateOpening(): BlockPos? {
		val pos = BlockPos.MutableBlockPos()
		fun clear(x: Int, y: Int, z: Int) = pos.set(x, y, z).let { level.getBlockState(it).getCollisionShape(level, it).isEmpty }
		for (wall in gateWalls) {
			val b = wall.box
			val alongX = (b.maxX - b.minX) >= (b.maxZ - b.minZ)
			val faces = if (alongX) b.minX..b.maxX else b.minZ..b.maxZ
			val depth = if (alongX) b.minZ..b.maxZ else b.minX..b.maxX
			val y = b.minY
			for (u in faces) {
				val open = depth.all { d ->
					val (x, z) = if (alongX) u to d else d to u
					clear(x, y, z) && clear(x, y + 1, z)
				}
				if (open) return if (alongX) BlockPos(u, y, depth.first) else BlockPos(depth.first, y, u)
			}
		}
		return null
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
				val left = battle.invaders.size + pending.count { BastionEntities.byId(it.second.unit) != null }
				val name = map.waves[s.wave].name.ifEmpty { "Oleada" }
				bar.setName(Component.literal("Oleada ${s.wave + 1}/${map.waves.size} ($name): quedan $left invasores · $lives" + if (s.breached) " · ¡puerta abierta!" else ""))
				bar.setColor(BossEvent.BossBarColor.RED)
				bar.setProgress(fraction(left, waveTotal))
			}
			else -> {}
		}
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
			"${pending.size} por salir, reserva $reserve" + skippedText()
	}

	companion object {
		/** Hasta dónde de su puesto sale a pelear un aliado de la partida. */
		const val POST_RADIUS = 6.0

		/** Margen de la caja del campo de flujo alrededor de los puntos del mapa. */
		const val FLOW_MARGIN = 12

		/** Tope de casillas de la caja del campo de flujo (unos 50 MB de memoria). Stonehill usa 482.000. */
		const val MAX_FLOW_CELLS = 4_000_000L

		/** Radio del ticket de carga: 2 deja el chunk con sus criaturas en marcha, como `/forceload`. */
		const val TICKET_RADIUS = 2

		fun ticks(seconds: Double): Int = (seconds * 20).roundToInt()

		private fun seconds(ticks: Int) = (ticks + 19) / 20

		private fun fraction(part: Int, total: Int) = if (total <= 0) 0f else (part.toFloat() / total).coerceIn(0f, 1f)
	}
}
