package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.world.Floor
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.FieldSteps
import dev.limbers.bastion.core.route.LadderCell
import dev.limbers.bastion.core.route.LadderMove
import dev.limbers.bastion.core.route.Moves
import dev.limbers.bastion.core.route.Route
import dev.limbers.bastion.core.route.RouteOptions
import dev.limbers.bastion.core.route.RoutePlanner
import dev.limbers.bastion.core.route.RouteStep
import dev.limbers.bastion.world.Digging
import dev.limbers.bastion.world.LevelCells
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.Vec3
import java.util.EnumSet
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * El asalto: el invasor planea su ruta (`RoutePlanner`) y la ejecuta él mismo, paso a paso.
 *
 * - **Caminar:** con la navegación del juego, por tramos.
 * - **Picar:** golpes visibles, grieta por fases, partículas y sonido; el tiempo sale de la dureza del bloque y de
 *   su herramienta (`Digging`). Como el zombi que rompe puertas (`BreakDoorGoal`).
 * - **Escalera hacia arriba:** se pone al pie de la pared con las escaleras en la mano, coloca el primer tramo, sube
 *   empujando contra la pared (así trepa el juego) y coloca el siguiente por encima de la cabeza hasta arriba.
 * - **Escalera hacia abajo:** desde el borde coloca los tramos de arriba, se mete en la columna y baja colocando.
 *
 * Nada de teletransportes ni bloques puestos por el juego: si se queda sin escaleras o algo falla, vuelve a planear.
 * Cuando su objetivo está a su alcance, deja paso a `MeleeAttackGoal`.
 *
 * **En una batalla con campo de asalto** (docs/planes/escaleras-y-flujo.md) no planea la ruta entera: anda siguiendo
 * el campo (`FlowFieldGoal`) y esta tarea solo actúa donde el siguiente paso del campo es especial (picar, poner una
 * escalera, trepar). Entonces planea una ruta corta hasta la primera casilla del campo que queda al otro lado del
 * obstáculo y la ejecuta igual. Donde el campo no llega, planea su ruta entera, como fuera de una batalla.
 */
class AssaultGoal(private val unit: Invader) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	private sealed interface Phase
	private data object Walk : Phase
	private class Dig(val pos: BlockPos, val total: Int) : Phase {
		var ticks = 0
		var stage = -1
	}
	private class Ladder(val move: LadderMove, val exit: RouteStep, val timeout: Int) : Phase {
		var ticks = 0
		var cooldown = 0
		var climbing = false

		/** Tramos que han estado puestos (los suyos o los que ya había). Si uno desaparece, se la han roto. */
		val held = BooleanArray(move.cells.size)
	}

	/**
	 * El último bloque que dejó a medias y cuánto llevaba: si vuelve a él, sigue donde lo dejó. Los golpes ya dados no
	 * se pierden (docs/planes/puerta-reforzada.md): con la puerta reforzada, 15 s por bloque, los que se amontonan detrás
	 * lo apartaban del bloque y tenía que empezarlo otra vez.
	 */
	private var leftDig: Triple<BlockPos, Block, Int>? = null

	private var route: List<RouteStep> = emptyList()
	private var complete = false
	private var index = 0

	/** La ruta que sigue y el paso por el que va, para verla en el juego (`/bastion ver rutas`). */
	val plannedRoute: List<RouteStep> get() = route
	val routeIndex: Int get() = index
	private var phase: Phase = Walk
	private var replanIn = 0
	private var walkTarget: RouteStep? = null
	private var lastProgressPos: Vec3 = Vec3.ZERO
	private var attackCooldown = 0
	private var stillTicks = 0

	private val level get() = unit.level() as ServerLevel

	/** Hasta este tick (de la criatura) no sigue el campo: su ruta corta falló y planea la suya entera. */
	private var ownUntil = 0

	/** Rutas cortas del campo fallidas seguidas. */
	private var flowFailures = 0

	/**
	 * Para ver si se acerca a la meta siguiendo el campo: la menor distancia del campo en la que ha estado y el tick en
	 * que la alcanzó (`watchField`).
	 */
	private var fieldBest = Int.MAX_VALUE
	private var fieldBestAt = 0

	/**
	 * A quién o adónde va. Siguiendo el campo, al otro lado del paso especial que tiene delante (nulo si el paso es de
	 * andar: no es cosa suya). Si no, su objetivo si lo tiene, y si no, su destino.
	 */
	private fun goal(): Vec3? {
		if (followsFlow()) return flowWaypoint()
		val target = unit.target
		if (target != null && target.isAlive) return target.position()
		return unit.destination
	}

	/**
	 * La primera casilla del campo de su batalla que queda más allá del paso especial que tiene delante: sigue las
	 * flechas mientras el paso sea especial (el grosor de un muro, lo alto de una escalera), hasta [WAYPOINT_STEPS].
	 * Nulo si el campo no llega a donde está o si su siguiente paso es de andar.
	 */
	private fun flowWaypoint(): Vec3? {
		val flow = unit.battle?.flowFor(unit) ?: return null
		val start = flowCell(flow) ?: return null
		if (!flow.special(start.x, start.y, start.z)) return null
		var cell = start
		repeat(WAYPOINT_STEPS) {
			cell = flow.next(cell.x, cell.y, cell.z) ?: return@repeat
			if (!flow.special(cell.x, cell.y, cell.z)) return Vec3(cell.x + 0.5, cell.y.toDouble(), cell.z + 0.5)
		}
		return Vec3(cell.x + 0.5, cell.y.toDouble(), cell.z + 0.5)
	}

	/** La casilla del campo en la que está (en el aire mira también la de arriba y la de abajo), o nula si no llega. */
	private fun flowCell(flow: FlowField): Cell? {
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		val here = if (flow.distance(x, y, z) >= 0) y else if (flow.distance(x, y - 1, z) >= 0) y - 1 else if (flow.distance(x, y + 1, z) >= 0) y + 1 else return null
		return Cell(x, here, z)
	}

	/**
	 * Los pasos especiales que pide el campo desde donde está, reconstruidos sobre el mundo de ahora con las reglas con
	 * que se calculó (`FieldSteps`, docs/planes/puerta-reforzada.md): picar el grosor de un muro, poner una escalera. Nulo
	 * si alguna flecha ya no se puede dar; entonces se busca con `RoutePlanner`, como antes.
	 */
	private fun fieldSteps(cells: LevelCells, ladders: Int): List<RouteStep>? {
		val flow = unit.battle?.flowFor(unit) ?: return null
		val start = flowCell(flow) ?: return null
		val moves = Moves(cells, RouteOptions().maxFall, ladders)
		val steps = FieldSteps.follow(start, WAYPOINT_STEPS, moves, { c -> flow.next(c.x, c.y, c.z) }, { c -> flow.special(c.x, c.y, c.z) })
			?: return null
		// Si el primer bloque que tiene que picar ya lo pica otro, abre otra columna del muro al lado (Limbers,
		// 2026-12-08: que no se amontonen todos en el mismo bloque). Si no hay ninguna libre, se queda con la suya.
		val pending = firstPending(steps) ?: return steps
		if (!claimedByOther(pending)) return steps
		val side = FieldSteps.alongside(start, steps.first(), SPREAD_SIDE, WAYPOINT_STEPS, moves,
			standable = { c -> cells.at(c.x, c.y, c.z).let { it.cost == 0.0 && !it.ground } && cells.at(c.x, c.y + 1, c.z).let { it.cost == 0.0 && !it.ground } && cells.at(c.x, c.y - 1, c.z).ground },
			done = { c -> flow.distance(c.x, c.y, c.z) >= 0 && !flow.special(c.x, c.y, c.z) },
			claimed = { c -> claimedByOther(BlockPos(c.x, c.y, c.z)) },
		) ?: return steps
		spread = true
		log("Su bloque (${pending.toShortString()}) ya lo pica otro: abre otra columna en ${side.first().let { "${it.x}, ${it.y}, ${it.z}" }}")
		return side
	}

	/** El primer bloque que hay que quitar en esos pasos y que sigue en pie. */
	private fun firstPending(steps: List<RouteStep>): BlockPos? {
		for (s in steps) for (b in s.breaks) {
			val pos = BlockPos(b.x, b.y, b.z)
			if (!level.getBlockState(pos).isAir) return pos
		}
		return null
	}

	/** Otro invasor vivo de su batalla tiene ese bloque cogido (lo pica o va a picarlo el primero). */
	private fun claimedByOther(pos: BlockPos): Boolean =
		unit.battle?.invaders?.any { it !== unit && it.isAlive && it.digClaim == pos } == true

	/** La última ruta salió de [fieldSteps] por otra columna: no es la que manda el campo, y no hay que releer nada. */
	private var spread = false

	/**
	 * Abre su propia columna y la termina, aunque el campo, desde donde está, le mande andar hacia la de siempre (la
	 * dejaría a medias para volver a una cogida, y vuelta a empezar). Se suelta cuando la acaba o si ya hay brecha.
	 */
	private fun committed(): Boolean = spread && index < route.size && unit.battle?.let { it.breached && !it.atClosedGate(unit) } != true

	/** Tiene a su enemigo delante, a la vista y a distancia de pelea: no se pone a picar, pelea. */
	private fun fighting(): Boolean {
		val target = unit.target ?: return false
		return target.isAlive && arrived(target.position())
	}

	/** Ya está: con un enemigo, a distancia de pelea en su mismo piso; con un destino, encima de él. */
	private fun arrived(goal: Vec3): Boolean {
		val horizontal = hypot(goal.x - unit.x, goal.z - unit.z)
		val vertical = abs(goal.y - unit.y)
		// Con un enemigo, además hay que verlo: a dos bloques pero tras una pared no ha llegado, le falta picarla o rodearla
		// (y `Invader.canFight` tampoco le dejaría pelear).
		return if (unit.target?.isAlive == true) horizontal <= FIGHT_DISTANCE && vertical <= 1.5 && sees() else horizontal <= 1.0 && vertical <= 1.0
	}

	/** Ve a su enemigo (fuera de una batalla no se mira: pelea como cualquier criatura). */
	private fun sees(): Boolean = unit.battle == null || unit.target?.let { unit.sensing.hasLineOfSight(it) } == true

	/**
	 * En una batalla grande no planea rutas propias mientras el campo de flujo llegue a donde está: lo sigue
	 * (`FlowFieldGoal`). Donde no llega (fuera del castillo con la puerta cerrada) planea la suya: pica o escala.
	 */
	private fun followsFlow(): Boolean = unit.tickCount >= ownUntil && unit.battle?.flowReaches(unit) == true

	override fun canUse(): Boolean {
		// En barco rema `BoatGoal`.
		if (unit.isPassenger) return false
		// Siguiendo el campo, solo en los pasos especiales (hay adónde ir) y si no está peleando.
		if (followsFlow()) return flowWaypoint() != null && !fighting()
		val goal = goal() ?: return false
		return !arrived(goal)
	}

	/**
	 * En mitad de una escalera no se deja: se termina de subir o bajar, y se pelea al llegar. Si se suelta para pelear,
	 * desde la escalera no alcanza, resbala y acaba planeando desde media altura.
	 */
	override fun canContinueToUse(): Boolean {
		if (unit.isPassenger) return false
		if (phase is Ladder) return true
		if (followsFlow()) return (flowWaypoint() != null || committed()) && (phase is Dig || !fighting())
		val goal = goal() ?: return false
		return !arrived(goal)
	}

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		fieldBest = Int.MAX_VALUE
		fieldBestAt = unit.tickCount
		plan()
	}

	override fun stop() {
		(phase as? Dig)?.let { leave(it) }
		unit.digClaim = null
		phase = Walk
		route = emptyList()
		unit.navigation.stop()
		unit.holdWeapon()
	}

	override fun tick() {
		if (attackCooldown > 0) attackCooldown--
		if (DEBUG && unit.tickCount % 10 == 0) {
			log("depuración: fase ${phase::class.simpleName}, paso $index/${route.size} ${route.getOrNull(index)?.let { "${it.x},${it.y},${it.z}" }}, en ${unit.position()}, suelo ${unit.onGround()}, escalera ${unit.onClimbable()}")
		}
		if (watchField()) return
		when (val p = phase) {
			Walk -> walk()
			is Dig -> dig(p)
			is Ladder -> if (p.move.up) ladderUp(p) else ladderDown(p)
		}
	}

	/**
	 * Siguiendo el campo, si en [FIELD_STALL_TICKS] no ha bajado su distancia a la meta (sin contar lo que pasa picando),
	 * el campo le manda por donde ya no se pasa: en Stonehill, una escalera de otro invasor por el risco de la subida a la
	 * que le faltaban los tramos de arriba. Subía, caía y volvía a planear el mismo paso sin fin, y la oleada no acababa.
	 * Entonces pide releer la zona y planea su ruta entera un rato (`OWN_TICKS`), como cuando no sabe dar el paso, y deja
	 * en el registro lo que hacía (para ver la trampa). Si así tampoco sale, la red de seguridad de la oleada
	 * (`WaveStall`) lo retira. Devuelve si ha vuelto a planear.
	 */
	private fun watchField(): Boolean {
		val flow = unit.battle?.flowFor(unit)
		val cell = if (flow != null && followsFlow()) flowCell(flow) else null
		if (flow == null || cell == null || phase is Dig) {
			fieldBest = Int.MAX_VALUE
			fieldBestAt = unit.tickCount
			return false
		}
		val d = flow.distance(cell.x, cell.y, cell.z)
		if (d < fieldBest) {
			fieldBest = d
			fieldBestAt = unit.tickCount
			return false
		}
		if (unit.tickCount - fieldBestAt < FIELD_STALL_TICKS) return false
		val step = route.getOrNull(index)
		log("Sin acercarse por el campo en ${FIELD_STALL_TICKS / 20} s (distancia $d en ${cell.x}, ${cell.y}, ${cell.z}; " +
			"fase ${phase::class.simpleName}, en %.2f, %.2f, %.2f, suelo ${unit.onGround()}, escalera ${unit.onClimbable()}; ".format(unit.x, unit.y, unit.z) +
			"paso $index de ${route.size}${step?.let { ": ${it.x}, ${it.y}, ${it.z}" } ?: ""}; " +
			"siguiente del campo ${flow.next(cell.x, cell.y, cell.z)?.let { "${it.x}, ${it.y}, ${it.z}" }}): relee la zona y planea su ruta")
		(phase as? Ladder)?.let { unit.holdWeapon() }
		unit.battle?.revisit(unit.blockPosition())
		ownUntil = unit.tickCount + OWN_TICKS
		fieldBest = Int.MAX_VALUE
		fieldBestAt = unit.tickCount
		plan()
		return true
	}

	// --- Planear ---

	private fun plan() {
		val goal = goal()
		if (goal == null) {
			// Sin adónde ir (siguiendo el campo, el paso de donde está ya es de andar): se deja lo que estuviera haciendo.
			// Si no, una escalera fallida seguiría mandando para siempre (`canContinueToUse` no suelta una escalera a medias).
			route = emptyList()
			phase = Walk
			unit.holdWeapon()
			return
		}
		if (!steady()) {
			// Cayendo: se planea al aterrizar, no desde el aire.
			route = emptyList()
			phase = Walk
			replanIn = 5
			return
		}
		// Siguiendo el campo la ruta es corta (cruzar el obstáculo) y tiene que acabar en esa casilla, no cerca.
		val flow = followsFlow()
		val options = RouteOptions(
			maxNodes = if (flow) FLOW_NODES else 4000,
			// A un enemigo que no ve, hasta su casilla: quedarse a distancia de pelea al otro lado de una pared no sirve.
			reach = if (flow) 0.5 else if (unit.target != null && sees()) FIGHT_DISTANCE - 1.0 else 1.0,
			reachY = if (flow) 0 else 1,
			ladders = unit.ladders.coerceAtMost(MAX_LADDER),
		)
		val cells = LevelCells(level, unit.weapon, unit.digArea)
		spread = false
		// Siguiendo el campo, el paso ya está decidido: se reconstruye en vez de buscarlo. Buscarlo fallaba ante bloques
		// que tardan mucho (la puerta reforzada): el buscador agotaba su presupuesto probando rodeos más baratos.
		var found = (if (flow) fieldSteps(cells, options.ladders) else null)?.let { Route(it, complete = true, nodes = it.size) }
			?: RoutePlanner.plan(unit.x, unit.y, unit.z, goal.x, goal.y, goal.z, cells, options)
		var switched = false
		if (flow) {
			if (found?.complete == true) {
				flowFailures = 0
				if (!spread) checkField(found.steps)
			} else {
				// El campo pide un paso que él no sabe dar (no le alcanzan las escaleras, el mundo ha cambiado...).
				found = null
				switched = flowFailed()
			}
		}
		route = found?.steps ?: emptyList()
		complete = found?.complete ?: false
		unit.digClaim = firstPending(route)
		index = 0
		phase = Walk
		walkTarget = null
		// Si acaba de dejar el campo, planea ya con el otro (o su ruta entera), sin esperar.
		replanIn = if (switched) 1 else REPLAN_TICKS
		stillTicks = 0
		lastProgressPos = unit.position()
		unit.holdWeapon()
		// Ruta vacía y completa: ya está en la casilla de la meta, solo falta el último acercamiento (no se anota). Y si
		// siguiendo el campo no salió la ruta corta, ya lo ha dicho `flowFailed`.
		if (route.isEmpty() && (complete || flow)) return
		val breaks = route.sumOf { it.breaks.size }
		val ladders = route.mapNotNull { it.ladder }
		log("Ruta: ${route.size} pasos, ${if (complete) "completa" else "parcial"}, $breaks bloques por picar, " +
			"${ladders.size} escaleras (${ladders.sumOf { it.cells.size }} tramos; lleva ${unit.ladders}), ${found?.nodes ?: 0} nodos")
	}

	/**
	 * La ruta corta que pedía el campo no ha salido. A la segunda seguida: si lleva escaleras, es que no le alcanzan
	 * para lo que pide el campo de los que las llevan, y pasa al de los soldados; si no, planea su ruta entera durante
	 * un rato, como donde el campo no llega.
	 */
	private fun flowFailed(): Boolean {
		// Puede que el campo esté atrasado: que se relea esta zona.
		unit.battle?.revisit(unit.blockPosition())
		if (++flowFailures < 2) return false
		flowFailures = 0
		if (unit.ladders > 0 && !unit.ladderFieldFailed && unit.battle?.ladderFlow != null) {
			unit.ladderFieldOffUntil = unit.tickCount + LADDER_FIELD_OFF_TICKS
			log("No sabe dar el paso que pide el campo de escaleras (lleva ${unit.ladders}): sigue un rato el de los soldados")
		} else {
			ownUntil = unit.tickCount + OWN_TICKS
			log("No sabe dar el paso que pide el campo en ${unit.blockPosition().toShortString()}: planea su ruta")
		}
		return true
	}

	/**
	 * La ruta corta ha salido, pero no empieza por donde manda el campo: el mundo no es como el campo cree (un bloque
	 * que cambió sin avisar). Se pide releer la zona, para que el campo no le devuelva al mismo sitio.
	 */
	private fun checkField(steps: List<RouteStep>) {
		val first = steps.firstOrNull() ?: return
		val battle = unit.battle ?: return
		val flow = battle.flowFor(unit)
		val x = floor(unit.x).toInt()
		val z = floor(unit.z).toInt()
		val y = floor(unit.y + 0.01).toInt()
		val here = if (flow.distance(x, y, z) >= 0) y else if (flow.distance(x, y - 1, z) >= 0) y - 1 else if (flow.distance(x, y + 1, z) >= 0) y + 1 else return
		val next = flow.next(x, here, z) ?: return
		// Una escalera por poner lleva de golpe a lo alto: su primer paso es la salida, igual que en el campo.
		if (next.x != first.x || next.z != first.z || (first.ladder == null && next.y != first.y)) battle.revisit(unit.blockPosition())
	}

	// --- Caminar ---

	private fun walk() {
		if (route.isEmpty() || index >= route.size) {
			// Ruta acabada: si era completa, está en la casilla de la meta y se acerca del todo a pie (el buscador cuenta
			// por casillas, `arrived` por posición). Si era parcial o no hay ruta, se vuelve a planear con calma.
			val goal = goal()
			if (complete && goal != null && unit.navigation.isDone) unit.navigation.moveTo(goal.x, goal.y, goal.z, 1.0)
			// Siguiendo el campo no se espera: el siguiente obstáculo se planea ya (la ruta es corta).
			if (--replanIn <= 0 || followsFlow() && replanIn < REPLAN_TICKS - FLOW_RETRY_TICKS) plan()
			return
		}
		if (--replanIn <= 0 && !committed()) {
			plan()
			if (route.isEmpty()) return
		}

		val step = route[index]
		val pendingBreak = step.breaks.firstOrNull { !level.getBlockState(it.pos()).isAir }
		if (pendingBreak != null) {
			startDig(pendingBreak.pos())
			return
		}
		val ladder = step.ladder
		if (ladder != null) {
			startLadder(ladder, step)
			return
		}

		// Por una escalera que ya está puesta (la suya de antes, o una del mapa): sube empujando contra la pared, baja
		// dejándose caer despacio. La navegación del juego no planifica escaleras.
		if (vertical(index)) {
			climbExisting(step)
			return
		}

		// Tramo a pie: hasta el último paso sencillo seguido, como mucho 10 por delante.
		var end = index
		while (end + 1 < route.size && end - index < 10 && route[end + 1].breaks.isEmpty() && route[end + 1].ladder == null && !vertical(end + 1)) end++
		for (k in end downTo index) {
			if (near(route[k])) {
				index = k + 1
				walkTarget = null
				return
			}
		}
		val target = route[end]
		if (walkTarget != target || unit.navigation.isDone) {
			walkTarget = target
			val moving = unit.navigation.moveTo(target.x + 0.5, target.y.toDouble(), target.z + 0.5, 1.0)
			if (!moving) unit.moveControl.setWantedPosition(step.x + 0.5, Floor.height(unit.level(), step.x, step.y, step.z), step.z + 0.5, 1.0)
		}
		watchProgress()
	}

	/** El paso `k` sube o baja en la misma columna que el anterior: es por una escalera ya puesta. */
	private fun vertical(k: Int): Boolean {
		val step = route[k]
		val px = if (k == 0) floor(unit.x).toInt() else route[k - 1].x
		val pz = if (k == 0) floor(unit.z).toInt() else route[k - 1].z
		val py = if (k == 0) floor(unit.y).toInt() else route[k - 1].y
		return step.x == px && step.z == pz && step.y != py
	}

	private fun climbExisting(step: RouteStep) {
		unit.navigation.stop()
		if (near(step)) {
			index++
			return
		}
		// Hacia abajo: se mete en la columna de la escalera y se deja bajar. Desde el borde no cae en ella, y el canto de
		// arriba de la propia escalera también le sostiene: se pone un poco más allá del centro, lejos de la pared.
		if (step.y < floor(unit.y).toInt()) {
			val below = level.getBlockState(BlockPos(step.x, step.y, step.z))
			val out = if (below.block is LadderBlock) below.getValue(LadderBlock.FACING) else null
			val tx = step.x + 0.5 + (out?.stepX ?: 0) * LADDER_CLEAR
			val tz = step.z + 0.5 + (out?.stepZ ?: 0) * LADDER_CLEAR
			if (hypot(tx - unit.x, tz - unit.z) > 0.05) unit.moveControl.setWantedPosition(tx, unit.y, tz, 0.5)
		}
		val feet = unit.blockPosition()
		val ladder = listOf(feet, feet.above(), BlockPos(step.x, step.y, step.z)).map { level.getBlockState(it) }.firstOrNull { it.block is LadderBlock }
		if (step.y > floor(unit.y).toInt() && ladder != null) {
			// Al pie, primero se centra en la columna: trepar descentrado acaba saliéndose de lado.
			if (unit.onGround() && hypot(step.x + 0.5 - unit.x, step.z + 0.5 - unit.z) > CENTERED) {
				unit.moveControl.setWantedPosition(step.x + 0.5, unit.y, step.z + 0.5, 0.5)
			} else {
				val wall = ladder.getValue(LadderBlock.FACING).opposite
				pushInto(step.x, step.z, wall.stepX, wall.stepZ)
				strikeFromLadder()
			}
		}
		watchProgress()
	}

	/**
	 * Trepa empujando contra la pared de la columna (x, z), que está hacia (wx, wz). Apunta lejos, dentro del muro:
	 * así la corrección hacia el centro de la columna es suave. Si apuntara a un bloque de distancia, en el aire (casi
	 * sin rozamiento) iría de lado a lado cada vez más hasta salirse de la escalera.
	 */
	private fun pushInto(x: Int, z: Int, wx: Int, wz: Int) {
		val tx = x + 0.5 + wx * PUSH_AHEAD
		val tz = z + 0.5 + wz * PUSH_AHEAD
		unit.moveControl.setWantedPosition(tx, unit.y, tz, 1.0)
		unit.lookControl.setLookAt(tx, unit.eyeY, tz)
	}

	/**
	 * Agarrado a la escalera, golpea a su enemigo si lo tiene al alcance: no sube indefenso. Mismo ritmo que el ataque
	 * cuerpo a cuerpo del juego (un golpe por segundo).
	 */
	private fun strikeFromLadder() {
		val target = unit.target ?: return
		if (!target.isAlive || attackCooldown > 0 || !unit.onClimbable()) return
		if (!unit.isWithinMeleeAttackRange(target) || !unit.sensing.hasLineOfSight(target)) return
		unit.lookControl.setLookAt(target)
		unit.swingForAttack(InteractionHand.MAIN_HAND)
		unit.doHurtTarget(level, target)
		attackCooldown = ATTACK_COOLDOWN
	}

	private fun near(step: RouteStep): Boolean =
		hypot(step.x + 0.5 - unit.x, step.z + 0.5 - unit.z) <= 0.7 && abs(step.y - unit.y) < 1.0

	/** Si en 3 s no se ha movido, algo ha cambiado: se vuelve a planear. */
	private fun watchProgress() {
		if (unit.position().distanceToSqr(lastProgressPos) > 0.25) {
			lastProgressPos = unit.position()
			stillTicks = 0
		} else if (++stillTicks > 60) {
			log("Atasco en ${unit.blockPosition().toShortString()}: vuelve a planear")
			plan()
		}
	}

	// --- Picar ---

	private fun startDig(pos: BlockPos) {
		val state = level.getBlockState(pos)
		if (!Digging.canBreak(level, pos, state)) {
			plan()
			return
		}
		val total = Digging.ticksToBreak(level, pos, state, unit.weapon).toInt().coerceAtLeast(1)
		unit.navigation.stop()
		unit.holdWeapon()
		val dig = Dig(pos, total)
		// El mismo bloque en la misma casilla: si alguien lo ha cambiado por otro, se empieza de cero.
		leftDig?.takeIf { it.first == pos && it.second == state.block }?.let { dig.ticks = it.third.coerceAtMost(total - 1) }
		leftDig = null
		phase = dig
		unit.digClaim = pos
		log("Picar: ${state.block.name.string} en ${pos.toShortString()}, ${total} ticks" + if (dig.ticks > 0) " (sigue: llevaba ${dig.ticks})" else "")
	}

	private fun dig(p: Dig) {
		val state = level.getBlockState(p.pos)
		if (state.isAir) {
			finishDig(p)
			return
		}
		val center = Vec3.atCenterOf(p.pos)
		unit.lookControl.setLookAt(center.x, center.y, center.z)
		if (unit.eyePosition.distanceToSqr(center) > REACH * REACH) {
			// Algo lo ha apartado: vuelve a planear desde donde está (y si vuelve a este bloque, sigue donde lo dejó).
			leave(p)
			plan()
			return
		}
		if (p.ticks % SWING_TICKS == 0) {
			unit.swingForAttack(InteractionHand.MAIN_HAND)
			val sound = state.soundType
			level.playSound(null, p.pos, sound.hitSound, SoundSource.BLOCKS, (sound.volume + 1f) / 4f, sound.pitch * 0.5f)
			level.sendParticles(BlockParticleOption(ParticleTypes.BLOCK, state), center.x, center.y, center.z, 6, 0.3, 0.3, 0.3, 0.05)
		}
		p.ticks++
		val stage = (p.ticks * 10 / p.total).coerceAtMost(9)
		if (stage != p.stage) {
			level.destroyBlockProgress(unit.id, p.pos, stage)
			p.stage = stage
		}
		if (p.ticks >= p.total) {
			level.destroyBlock(p.pos, false, unit)
			unit.blocksBroken++
			unit.battle?.blockChanged(p.pos)
			finishDig(p)
		}
	}

	/** Deja el bloque a medias: se quita la grieta y se recuerda lo que llevaba. */
	private fun leave(p: Dig) {
		level.destroyBlockProgress(unit.id, p.pos, -1)
		leftDig = Triple(p.pos, level.getBlockState(p.pos).block, p.ticks)
	}

	private fun finishDig(p: Dig) {
		level.destroyBlockProgress(unit.id, p.pos, -1)
		unit.digClaim = firstPending(route.subList(index.coerceAtMost(route.size), route.size))
		phase = Walk
		walkTarget = null
		stillTicks = 0
	}

	// --- Escaleras ---

	private fun startLadder(move: LadderMove, step: RouteStep) {
		val missing = move.cells.count { !isLadder(it) }
		if (missing > unit.ladders) {
			log("Escalera: le faltan ${missing - unit.ladders} tramos; vuelve a planear sin ellos")
			plan()
			return
		}
		unit.navigation.stop()
		unit.holdLadders()
		phase = Ladder(move, step, timeout = move.cells.size * 40 + 100)
		log("Escalera: ${if (move.up) "sube" else "baja"} ${move.cells.size} tramos en ${move.cells.first().pos().toShortString()}")
	}

	private fun isLadder(c: LadderCell) = level.getBlockState(c.pos()).block is LadderBlock

	private fun ladderState(c: LadderCell) =
		Direction.getNearest(c.dx, 0, c.dz, null)?.let { Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, it) }

	/**
	 * ¿Se le metería el tramo en el cuerpo? Pasa si está pegado a la pared: la escalera quedaría dentro de él y el
	 * tramo de encima le haría de techo (se quedaba atascado a media altura). Antes de colocar, se centra.
	 */
	private fun inTheWay(c: LadderCell): Boolean {
		val state = ladderState(c) ?: return false
		val shape = state.getCollisionShape(level, c.pos())
		return !shape.isEmpty && shape.bounds().move(c.pos()).intersects(unit.boundingBox)
	}

	/** Se acerca al centro de la casilla, sin tocar su altura. */
	private fun center(c: LadderCell) = unit.moveControl.setWantedPosition(c.x + 0.5, unit.y, c.z + 0.5, 0.5)

	/** Coloca un tramo como lo haría un jugador: gesto, bloque, sonido. Gasta una escalera. `false` si no puede. */
	private fun place(c: LadderCell): Boolean {
		if (unit.ladders <= 0) return false
		val pos = c.pos()
		val state = ladderState(c) ?: return false
		if (!level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level, pos)) return false
		unit.lookControl.setLookAt(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5)
		unit.swingForAttack(InteractionHand.MAIN_HAND)
		level.setBlock(pos, state, 3)
		unit.battle?.blockChanged(pos)
		level.gameEvent(unit, GameEvent.BLOCK_PLACE, pos)
		val sound = SoundType.LADDER
		level.playSound(null, pos, sound.placeSound, SoundSource.BLOCKS, (sound.volume + 1f) / 2f, sound.pitch * 0.8f)
		unit.ladders--
		unit.laddersPlaced++
		unit.holdLadders()
		return true
	}

	/**
	 * Apunta los tramos puestos y dice si falta alguno que estuvo: se la han roto. Entonces no se repone a media caída
	 * (eso sería hacer trampa): se suelta, cae y vuelve a planear desde el suelo.
	 */
	private fun broken(p: Ladder): Boolean {
		var broken = false
		p.move.cells.forEachIndexed { i, c ->
			if (isLadder(c)) p.held[i] = true else if (p.held[i]) broken = true
		}
		return broken
	}

	/** Solo coloca con los pies en el suelo o agarrado a la escalera, nunca cayendo. */
	private fun steady() = unit.onGround() || unit.onClimbable()

	private fun ladderUp(p: Ladder) {
		val cells = p.move.cells
		val base = cells.first()
		val feet = floor(unit.y).toInt()
		if (++p.ticks > p.timeout) return failLadder("tarda demasiado")
		if (broken(p)) return failLadder("le han roto la escalera en ${unit.blockPosition().toShortString()}")

		// Se ha caído (le han roto la escalera, o le han empujado): vuelve a planear desde el suelo.
		if (p.climbing && unit.onGround() && unit.y < p.exit.y - 0.5 && !unit.onClimbable()) {
			return failLadder("se ha caído en ${unit.blockPosition().toShortString()}")
		}

		// Coloca el siguiente tramo que le quede a mano: hasta uno por encima de la cabeza.
		val next = cells.firstOrNull { !isLadder(it) }
		if (next != null && p.cooldown-- <= 0 && next.y <= feet + 2 && steady()) {
			if (unit.ladders <= 0) return failLadder("se ha quedado sin escaleras")
			if (inTheWay(next)) {
				center(next)
				return
			}
			if (!place(next)) return failLadder("no puede colocar el tramo de ${next.pos().toShortString()}")
			p.cooldown = PLACE_COOLDOWN
		}

		// Arriba del todo: ha salido por encima de la pared.
		if (unit.onGround() && feet >= p.exit.y && hypot(p.exit.x + 0.5 - unit.x, p.exit.z + 0.5 - unit.z) <= 0.6) {
			log("Escalera: arriba en ${unit.blockPosition().toShortString()}")
			unit.holdWeapon()
			index++
			phase = Walk
			walkTarget = null
			stillTicks = 0
			return
		}

		if (!p.climbing) {
			// Al pie: se coloca en el centro de la casilla de la escalera.
			if (hypot(base.x + 0.5 - unit.x, base.z + 0.5 - unit.z) > CENTERED) {
				center(base)
				return
			}
			if (!isLadder(base)) return
			p.climbing = true
		}
		// Trepa empujando contra la pared, como el juego hace subir a quien se mueve contra una escalera. Si el tramo
		// de encima de la cabeza aún no está, espera agarrado.
		// Con todos los tramos puestos, vuelve a empuñar el hacha para lo que le espere arriba.
		if (next == null && unit.mainHandItem !== unit.weapon) unit.holdWeapon()
		strikeFromLadder()
		val ready = next == null || next.y > feet + 1
		if (ready) {
			// En el último tramo: apunta al centro de la casilla de salida, sobre el muro, y no más allá (si siguiera
			// empujando hacia dentro, cruzaría el paso de ronda y caería al otro lado).
			if (feet >= p.exit.y - 1) unit.moveControl.setWantedPosition(p.exit.x + 0.5, unit.y, p.exit.z + 0.5, 1.0)
			else pushInto(base.x, base.z, -base.dx, -base.dz)
		}
	}

	private fun ladderDown(p: Ladder) {
		val cells = p.move.cells // de abajo arriba
		val top = cells.last()
		val feet = floor(unit.y).toInt()
		if (++p.ticks > p.timeout) return failLadder("tarda demasiado")
		if (broken(p)) return failLadder("le han roto la escalera en ${unit.blockPosition().toShortString()}")

		// Coloca de arriba abajo los tramos que le queden a mano: hasta tres por debajo de los pies.
		val next = cells.lastOrNull { !isLadder(it) }
		if (next != null && p.cooldown-- <= 0 && next.y >= feet - 3 && steady()) {
			if (unit.ladders <= 0) return failLadder("se ha quedado sin escaleras")
			if (inTheWay(next)) {
				center(next)
				return
			}
			if (!place(next)) return failLadder("no puede colocar el tramo de ${next.pos().toShortString()}")
			p.cooldown = PLACE_COOLDOWN
		}

		if (unit.onGround() && feet == p.exit.y && hypot(p.exit.x + 0.5 - unit.x, p.exit.z + 0.5 - unit.z) <= 0.6) {
			log("Escalera: abajo en ${unit.blockPosition().toShortString()}")
			unit.holdWeapon()
			index++
			phase = Walk
			walkTarget = null
			stillTicks = 0
			return
		}

		// Entra en la columna cuando ya tiene puestos los tramos de arriba; dentro, se deja bajar sin empujar.
		val placedTop = cells.takeLastWhile { isLadder(it) }.size
		if (!p.climbing) {
			if (!isLadder(top) || placedTop < minOf(3, cells.size)) return
			if (hypot(top.x + 0.5 - unit.x, top.z + 0.5 - unit.z) > CENTERED) {
				center(top)
				return
			}
			p.climbing = true
		}
		if (unit.onGround() && feet > p.exit.y) return failLadder("se ha quedado de pie a media bajada")
		val wallX = top.x - top.dx + 0.5
		val wallZ = top.z - top.dz + 0.5
		unit.lookControl.setLookAt(wallX, unit.eyeY, wallZ)
	}

	private fun failLadder(why: String) {
		log("Escalera: $why; vuelve a planear")
		unit.holdWeapon()
		plan()
	}

	private fun log(message: String) = Bastion.LOGGER.info("[bastion] Invasor ${unit.id}: $message")

	private fun Cell.pos() = BlockPos(x, y, z)
	private fun LadderCell.pos() = BlockPos(x, y, z)

	companion object {
		/** A esta distancia de su enemigo, en su mismo piso, deja paso al ataque cuerpo a cuerpo. */
		const val FIGHT_DISTANCE = 2.5

		/** Escalera más alta que planea, como en Bedrock. */
		const val MAX_LADDER = 24

		/** Cada cuánto vuelve a planear mientras camina (el objetivo se mueve, el mundo cambia). */
		const val REPLAN_TICKS = 60

		/** Alcance para picar, desde los ojos. */
		const val REACH = 4.5

		/** Un golpe cada tantos ticks mientras pica. */
		const val SWING_TICKS = 6

		/** Registro detallado cada segundo, para depurar. */
		var DEBUG = false

		/** Ticks entre golpe y golpe desde la escalera. */
		const val ATTACK_COOLDOWN = 20

		/** Al trepar, apunta a tantos bloques dentro del muro (ver `pushInto`). */
		const val PUSH_AHEAD = 8.0

		/** Distancia al centro de la casilla a la que se da por centrado para empezar a trepar. */
		const val CENTERED = 0.12

		/** Ticks entre un tramo de escalera colocado y el siguiente. */
		const val PLACE_COOLDOWN = 3

		/** Para bajar por una escalera ya puesta, cuánto más allá del centro de su columna se pone (lejos de la pared). */
		const val LADDER_CLEAR = 0.2

		/** Pasos del campo que mira por delante para saber dónde acaba un obstáculo (el grosor de un muro, una escalera). */
		const val WAYPOINT_STEPS = 12

		/** Tope de casillas de la ruta corta que cruza un obstáculo del campo. */
		const val FLOW_NODES = 800

		/** Hasta cuántas casillas a cada lado busca otra columna del muro quien encuentra su bloque cogido. */
		const val SPREAD_SIDE = 4

		/** Siguiendo el campo, ticks de espera para volver a planear cuando la ruta corta se ha acabado o no salió. */
		const val FLOW_RETRY_TICKS = 5

		/** Siguiendo el campo, sin acercarse a la meta en 15 s (sin contar picar), es que por ahí ya no se pasa. */
		const val FIELD_STALL_TICKS = 300

		/** Ticks que planea su ruta entera tras fallarle dos veces la ruta corta del campo. */
		const val OWN_TICKS = 100

		/** Ticks que deja el campo de escaleras (y sigue el de los soldados) tras fallarle dos veces. */
		const val LADDER_FIELD_OFF_TICKS = 600
	}
}
