package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.Moves
import dev.limbers.bastion.unit.Invader
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.gameevent.GameEvent
import java.util.EnumSet
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cruzar el agua en barco (docs/planes/barcos.md), cuando el campo de flujo de su batalla lo pide (`Moves` con
 * `boats`): el invasor lo hace todo él mismo, como un jugador. Los arqueros y magos no llevan barco: van de pasajeros
 * (docs/planes/pasajeros.md), esperan en la orilla y suben al barco de un soldado que los espera.
 *
 * - **Embarcar:** en la orilla, con el barco en la mano, lo pone en el agua y sube. Si al lado hay un barco con una plaza
 *   libre que aún no ha zarpado, sube a ese y se guarda el suyo.
 * - **Remar:** quien va delante (el primer pasajero, como en el juego) lleva el barco hacia la casilla siguiente del
 *   campo con los mandos del barco del juego: 1° de giro por tick y 0,04 de empuje (0,005 si solo gira), con las palas
 *   moviéndose. El barco del juego solo hace caso a un jugador; a una criatura la lleva el servidor, que es donde corre
 *   esta tarea, así que no hace falta ningún Mixin.
 * - **Desembarcar:** cuando el barco toca la orilla, bajan todos mirando hacia ella y siguen a pie. El juego los baja
 *   junto al barco, del lado al que miran (`AbstractBoat.getDismountLocationForPassenger`); por eso el campo solo
 *   desembarca en orillas a la altura del agua (`Moves`). El barco se queda en la orilla.
 *
 * Antes de zarpar espera un poco (hasta 3 s) a un compañero que viene a embarcar a la misma orilla, para no cruzar medio
 * vacío: ese sube al barco que espera y se guarda el suyo.
 */
class BoatGoal(private val unit: Invader) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP))
	}

	private val level get() = unit.level() as ServerLevel

	private val boat: AbstractBoat? get() = unit.vehicle as? AbstractBoat

	/** Va a embarcar: los barcos que esperan cuentan con él. */
	var boarding = false
		private set

	/** Ticks sacando el barco antes de ponerlo en el agua (con él en la mano). */
	private var placing = 0

	/** Giro que lleva el barco (grados por tick), como el `deltaRotation` del barco del juego. */
	private var spin = 0f

	/** Ticks que lleva esperando a un compañero antes de zarpar. */
	private var waited = 0

	/** Donde ha elegido desembarcar, al acercarse a la orilla (`chooseLanding`); los demás barcos lo evitan. */
	var landing: Cell? = null
		private set

	/** Espera al pairo a que quede sitio en la orilla, y cuántos ticks lleva así. */
	private var holding = false
	private var held = 0

	/** Ticks que lleva esperando a que el campo llegue al barco, que se ha desviado de su camino. */
	private var lost = 0

	/** Ticks que lleva parado junto a la orilla sin llegar a tocarla. */
	private var pressing = 0

	/** Para ver si el barco avanza: la menor distancia del campo y el tick en que la alcanzó. */
	private var best = Int.MAX_VALUE
	private var bestAt = 0

	/**
	 * A bordo: remar o ir sentado. Va aparte y sin reclamar el movimiento porque el juego, a una criatura subida en un
	 * barco, le apaga las tareas que mueven y saltan (`Mob.updateControlFlags`); esta mueve el barco, no a la criatura.
	 */
	val aboard: Goal = object : Goal() {
		override fun canUse(): Boolean = unit.battle != null && boat != null
		override fun canContinueToUse(): Boolean = canUse()
		override fun requiresUpdateEveryTick(): Boolean = true
		override fun start() {
			waited = 0
			pressing = 0
			best = Int.MAX_VALUE
			bestAt = unit.tickCount
		}
		override fun tick() {
			val b = boat ?: return
			if (b.firstPassenger === unit) row(b) else ride(b)
		}
	}

	override fun canUse(): Boolean {
		if (unit.battle == null || boat != null) return false
		// Solo desde tierra firme: quien nada no saca el barco (sale a la orilla siguiendo el campo).
		if (unit.isInWater || !unit.onGround()) return false
		// Con un enemigo a la vista y cerca, pelea antes de embarcar.
		if (unit.canFight() && unit.target!!.distanceToSqr(unit) < ENGAGE_SQR) return false
		return boardingStep() != null
	}

	override fun canContinueToUse(): Boolean = canUse()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		unit.navigation.stop()
		placing = 0
	}

	override fun stop() {
		boarding = false
		if (placing > 0) unit.holdWeapon()
		placing = 0
	}

	override fun tick() = embark()

	// --- Embarcar ---

	/** La casilla donde está, en el campo que sigue (en el aire mira también la de arriba y la de abajo). */
	private fun cellIn(flow: FlowField, x: Double, y: Double, z: Double): Cell? {
		val bx = floor(x).toInt()
		val bz = floor(z).toInt()
		val by = floor(y + 0.01).toInt()
		for (cy in intArrayOf(by, by - 1, by + 1)) if (flow.distance(bx, cy, bz) >= 0) return Cell(bx, cy, bz)
		return null
	}

	/** El paso de embarcar que pide el campo desde donde está: la casilla a flote de al lado, si tiene en qué subir. */
	private fun boardingStep(): Pair<Cell, Cell>? {
		val flow = unit.battle?.flowFor(unit) ?: return null
		val here = cellIn(flow, unit.x, unit.y, unit.z) ?: return null
		val next = flow.next(here.x, here.y, here.z) ?: return null
		if (!afloat(level, next)) return null
		// Quien no lleva barco ni va de pasajero solo embarca si tiene al lado un barco que espera.
		if (!unit.boat && seatNear(next) == null) return null
		return here to next
	}

	/** Lleva un barco que poner: los cuerpo a cuerpo. Los arqueros y magos con `boat` van de pasajeros. */
	private val carrier: Boolean get() = unit.boat && unit.hasAssault

	/** La casilla de tierra del campo al lado de esa más cercana a él. */
	private fun landBeside(c: Cell): Cell? {
		val flow = unit.battle?.flowFor(unit) ?: return null
		return SIDES.flatMap { (dx, dz) -> (0..1).map { dy -> Cell(c.x + dx, c.y + dy, c.z + dz) } }
			.filter { flow.distance(it.x, it.y, it.z) >= 0 && !afloat(level, it) }
			.minByOrNull { unit.distanceToSqr(it.x + 0.5, it.y.toDouble(), it.z + 0.5) }
	}

	/** Un barco de su batalla junto a esa casilla, con plaza libre y que aún no ha zarpado. */
	private fun seatNear(cell: Cell): AbstractBoat? {
		val battle = unit.battle ?: return null
		// Quien tiene su barco solo mira al lado de su casilla; el pasajero, toda la orilla cercana.
		val range = if (carrier) SEAT_NEAR_SQR else PASSENGER_RANGE_SQR
		return battle.boats.filter {
			it.isAlive && it.passengers.size in 1 until SEATS && it.distanceToSqr(cell.x + 0.5, it.y, cell.z + 0.5) < range && battle.boatWaiting(it)
		}.minByOrNull { it.distanceToSqr(unit) }
	}

	/** La casilla de orilla del campo más cercana a un barco, para acercarse a él sin meterse en el agua. */
	private fun shoreNear(b: AbstractBoat, flow: FlowField): Cell? {
		val bx = floor(b.x).toInt()
		val bz = floor(b.z).toInt()
		val by = floor(unit.y + 0.01).toInt()
		var best: Cell? = null
		var bestD = Double.MAX_VALUE
		for (dx in -2..2) for (dz in -2..2) for (dy in -1..1) {
			val c = Cell(bx + dx, by + dy, bz + dz)
			if (flow.distance(c.x, c.y, c.z) < 0 || afloat(level, c)) continue
			val d = b.distanceToSqr(c.x + 0.5, b.y, c.z + 0.5)
			if (d < bestD) {
				best = c
				bestD = d
			}
		}
		return best
	}

	private fun embark() {
		val (cell, next) = boardingStep() ?: return
		boarding = true
		// Empujado hasta el mismo borde, cuenta ya como en el agua: primero, un paso atrás a la orilla.
		val here = if (afloat(level, cell)) landBeside(cell) ?: return else cell
		val cx = here.x + 0.5
		val cz = here.z + 0.5
		// Primero, a la orilla: al centro de su casilla, sin meterse en el agua.
		val seat = seatNear(next)
		if (seat != null) {
			if (placing > 0) unit.holdWeapon()
			placing = 0
			if (unit.distanceToSqr(seat) < BOARD_REACH_SQR) {
				board(seat)
				return
			}
			// Por la orilla hasta el barco: a la casilla de tierra más cercana a él.
			val flow = unit.battle?.flowFor(unit)
			val toward = flow?.let { shoreNear(seat, it) } ?: here
			unit.moveControl.setWantedPosition(toward.x + 0.5, toward.y.toDouble(), toward.z + 0.5, 1.0)
			unit.lookControl.setLookAt(seat)
			return
		}
		if (hypot(unit.x - cx, unit.z - cz) > AT_SHORE) {
			unit.moveControl.setWantedPosition(cx, here.y.toDouble(), cz, 1.0)
			return
		}
		if (!carrier) {
			// De pasajero: espera en la orilla, mirando al agua, a que un barco con sitio le espere.
			unit.lookControl.setLookAt(next.x + 0.5, next.y.toDouble(), next.z + 0.5)
			return
		}
		// Saca el barco y lo pone en el agua, como el jugador que lo usa sobre ella.
		val water = BlockPos(next.x, next.y - 1, next.z)
		unit.lookControl.setLookAt(next.x + 0.5, next.y - 0.2, next.z + 0.5)
		if (placing++ == 0) unit.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.OAK_BOAT))
		if (placing < PLACE_TICKS) return
		val created = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.SPAWN_ITEM_USE) ?: return
		val surface = water.y + level.getFluidState(water).getHeight(level, water).toDouble()
		created.yRot = yawTo(here.x + 0.5, here.z + 0.5, next.x + 0.5, next.z + 0.5)
		// El barco es más ancho que una casilla: en el centro de la primera casilla de agua tocaría la orilla. Como el
		// jugador que apunta un poco más lejos, se aparta hacia el agua hasta que cabe.
		val dx = (next.x - here.x).toDouble()
		val dz = (next.z - here.z).toDouble()
		val fits = PLACE_OFFSETS.any { off ->
			created.setInitialPos(next.x + 0.5 + dx * off, surface, next.z + 0.5 + dz * off)
			level.noCollision(created, created.boundingBox)
		}
		if (!fits) {
			if (placing == PLACE_TICKS) log("No cabe el barco en ${next.x}, ${next.y}, ${next.z}")
			// Si en 5 s no cabe (otro barco o alguien en el agua delante) ni le espera un barco con sitio, deja el barco y
			// sigue a pie, por el campo de siempre: si no, se quedaba en la orilla con el barco en la mano.
			if (placing >= PLACE_TICKS + PLACE_GIVE_UP_TICKS) {
				log("Sigue a pie: no cabe el barco")
				unit.boat = false
				unit.holdWeapon()
				placing = 0
				boarding = false
			}
			return
		}
		created.addTag(BOAT_TAG)
		level.addFreshEntity(created)
		level.gameEvent(unit, GameEvent.ENTITY_PLACE, created.position())
		unit.swingForAttack(InteractionHand.MAIN_HAND)
		unit.boat = false
		unit.boatsPlaced++
		unit.battle?.addBoat(created)
		unit.holdWeapon()
		placing = 0
		board(created)
	}

	private fun board(b: AbstractBoat) {
		if (b.passengers.size >= SEATS || !unit.startRiding(b, true, true)) return
		boarding = false
		unit.rowed = true
		waited = 0
		lost = 0
		landing = null
		holding = false
		held = 0
		best = Int.MAX_VALUE
		bestAt = unit.tickCount
		log("Embarca en ${b.blockPosition().toShortString()} (${b.passengers.size} a bordo)")
	}

	// --- Remar ---

	/** La casilla a flote en la que está el barco (el barco va hundido en el agua: su casilla es la de encima). */
	private fun boatCell(flow: FlowField, b: AbstractBoat): Cell? {
		val x = floor(b.x).toInt()
		val z = floor(b.z).toInt()
		val y = floor(b.y).toInt()
		for (cy in intArrayOf(y + 1, y, y + 2)) if (flow.distance(x, cy, z) >= 0) return Cell(x, cy, z)
		return null
	}

	private fun row(b: AbstractBoat) {
		val flow = unit.battle?.flowFor(unit)
		val at = flow?.let { boatCell(it, b) }
		if (flow == null || at == null) {
			// El campo de barcos solo explora lo que hace falta desde donde se embarca: si el barco se ha desviado, se le
			// pide que explore desde aquí y se espera, al pairo, a que llegue (unos ticks). Si no llega, baja donde esté
			// (nadará o saldrá por la orilla él solo, `ShoreEscapeGoal`).
			if (flow != null && lost < LOST_TICKS) {
				if (lost == 0) unit.battle?.onUnreached?.invoke(floor(b.x).toInt(), floor(b.y).toInt() + 1, floor(b.z).toInt())
				lost++
				// Mientras, rema de vuelta al agua del campo más cercana, si la tiene a mano.
				val back = nearestAfloat(flow, b)
				if (back != null) steer(b, back.x + 0.5, back.z + 0.5, thrust = true) else b.setPaddleState(false, false)
				return
			}
			log("El campo no llega al barco en ${b.blockPosition().toShortString()}: baja")
			leave(b, null)
			return
		}
		lost = 0
		val ahead = flow.next(at.x, at.y, at.z)
		if (ahead == null) {
			leave(b, null)
			return
		}
		// Si el campo le hace costear la orilla hasta el mejor punto, pero bajar aquí apenas alarga el camino, baja aquí:
		// todos los barcos irían al mismo punto y se estorbarían.
		val here = flow.distance(at.x, at.y, at.z)
		// Cerca de la orilla, cada barco busca su sitio para desembarcar: el campo los llevaría a todos al mismo, y se
		// estorbarían (en Old Fallen Castle se atascaban los cuatro contra el mismo bloque de la playa).
		if (landing?.let { flow.distance(it.x, it.y, it.z) < 0 } == true) landing = null
		// Al pairo, se vuelve a mirar si hay sitio cada medio segundo.
		if (holding && landing == null && unit.tickCount % HOLD_CHECK_TICKS != 0) {
			held++
			b.setPaddleState(false, false)
			bestAt = unit.tickCount
			return
		}
		val shore = if (landing == null) shoreAhead(flow, at) else null
		if (shore != null) {
			// Al pairo hasta 10 s: luego, a la orilla del campo aunque esté cogida (los barcos vacíos de las tripulaciones
			// muertas no se van, y la espera no tendría fin; empujando, el barco se hace sitio o baja donde roce).
			landing = chooseLanding(flow, shore, b) ?: shore.takeIf { held >= HOLD_MAX_TICKS }
			if (landing == null) {
				held++
				// Todos los sitios de la orilla están cogidos: espera al pairo a que quede uno libre.
				if (!holding) log("Espera a que quede sitio en la orilla (cerca de ${shore.x}, ${shore.y}, ${shore.z})")
				holding = true
				b.setPaddleState(false, false)
				bestAt = unit.tickCount
				return
			}
			log("Va a desembarcar en ${landing!!.x}, ${landing!!.y}, ${landing!!.z}${if (landing == shore) "" else " (el campo, en ${shore.x}, ${shore.y}, ${shore.z})"}")
		}
		holding = false
		val next: Cell = landing ?: if (!afloat(level, ahead)) ahead
		else shoreBeside(flow, at, high = false)?.takeIf { LANDING_HALF_STEPS + flow.distance(it.x, it.y, it.z) <= here + LANDING_SLACK } ?: ahead
		if (!afloat(level, next)) {
			// La siguiente es la orilla: a desembarcar en cuanto está al lado, o si se ha quedado parado rozándola (contra
			// otro barco o de lado), ahí o en la orilla del campo que tenga más a mano (en una playa estrecha, los que ya
			// han bajado le cierran el paso: los barcos chocan con las criaturas).
			val gap = gapTo(b.x, b.z, next)
			val near = if (gap < NEAR_SHORE) next else nearestShore(flow, b, at, here + SPREAD_SLACK)
			pressing = if (near != null && b.deltaMovement.horizontalDistanceSqr() < STOPPED_SQR) pressing + 1 else 0
			if (gap <= LANDING_REACH || (near != null && pressing >= PRESS_TICKS)) {
				leave(b, if (gap <= LANDING_REACH) next else near)
				return
			}
			steer(b, next.x + 0.5, next.z + 0.5, thrust = true)
			watch(b, flow, at)
			return
		}
		// Espera un poco a un compañero que viene a embarcar a esta orilla.
		if (b.passengers.size < SEATS && waited < WAIT_TICKS && b.deltaMovement.horizontalDistanceSqr() < 0.01 && comingAboard(b)) {
			waited++
			b.setPaddleState(false, false)
			unit.battle?.markWaiting(b, true)
			return
		}
		unit.battle?.markWaiting(b, false)
		// Rumbo: a la casilla del camino más lejana que se ve en línea recta por agua del campo, para ir recto y no en
		// zigzag de casilla en casilla. En línea recta, y no por cada esquina del camino: el barco gira despacio, y en una
		// esquina se pasaba de largo dos casillas, hasta rozar el agua que sobresale del lago (y hundirse).
		var target: Cell = next
		var probe: Cell = next
		for (i in 0 until SIGHT) {
			probe = flow.next(probe.x, probe.y, probe.z) ?: break
			if (!afloat(level, probe)) break
			if (inSight(flow, b, probe)) target = probe
		}
		steer(b, target.x + 0.5, target.z + 0.5, thrust = true)
		watch(b, flow, at)
	}

	/** Si de `b` a `c` en línea recta todo es agua del campo (a flote y con margen, `Moves.afloat`), a la altura de `c`. */
	private fun inSight(flow: FlowField, b: AbstractBoat, c: Cell): Boolean {
		val dx = c.x + 0.5 - b.x
		val dz = c.z + 0.5 - b.z
		val steps = (sqrt(dx * dx + dz * dz) * 2).toInt() + 1
		for (i in 1..steps) {
			val t = i.toDouble() / steps
			if (flow.distance(floor(b.x + dx * t).toInt(), c.y, floor(b.z + dz * t).toInt()) < 0) return false
		}
		return true
	}

	/** La primera casilla de tierra del camino del campo, si está a [APPROACH_STEPS] pasos o menos. */
	private fun shoreAhead(flow: FlowField, at: Cell): Cell? {
		var c = at
		for (i in 0 until APPROACH_STEPS) {
			c = flow.next(c.x, c.y, c.z) ?: return null
			if (!afloat(level, c)) return c
		}
		return null
	}

	/**
	 * Dónde desembarcar: de la orilla cerca de `shore` (la del campo), una casilla de tierra del campo con agua del campo
	 * al lado, que no alargue el camino más de [SPREAD_SLACK] medios pasos, que no haya elegido otro barco y sin un barco
	 * vacío delante (los que ya han desembarcado se quedan en la orilla). De esas, la más cercana al barco; nula si
	 * están todas cogidas.
	 */
	private fun chooseLanding(flow: FlowField, shore: Cell, b: AbstractBoat): Cell? {
		val limit = flow.distance(shore.x, shore.y, shore.z) + SPREAD_SLACK
		val battle = unit.battle
		val taken = battle?.invaders?.filter { it !== unit && it.isPassenger }?.mapNotNull { it.rowing.landing }?.toSet().orEmpty()
		val empty = battle?.boats?.filter { it.isAlive && it !== b && it.passengers.isEmpty() }.orEmpty()
		var best: Cell? = null
		var bestD = Double.MAX_VALUE
		for (dx in -LANDING_SPREAD..LANDING_SPREAD) for (dz in -LANDING_SPREAD..LANDING_SPREAD) for (dy in -1..1) {
			val c = Cell(shore.x + dx, shore.y + dy, shore.z + dz)
			if (c in taken) continue
			if (empty.any { it.distanceToSqr(c.x + 0.5, it.y, c.z + 0.5) < EMPTY_BOAT_SQR }) continue
			val d = flow.distance(c.x, c.y, c.z)
			if (d < 0 || d > limit || afloat(level, c)) continue
			if (SIDES.none { (sx, sz) -> Cell(c.x + sx, c.y, c.z + sz).let { n -> afloat(level, n) && flow.distance(n.x, n.y, n.z) >= 0 } }) continue
			val gap = b.distanceToSqr(c.x + 0.5, b.y, c.z + 0.5)
			if (gap < bestD) {
				best = c
				bestD = gap
			}
		}
		return best
	}

	/** Si algún compañero de su batalla va a embarcar cerca y no tiene barco propio que poner antes. */
	private fun comingAboard(b: AbstractBoat): Boolean =
		unit.battle?.invaders?.any { it !== unit && it.isAlive && !it.isPassenger && it.boarding && it.distanceToSqr(b) < WAIT_RANGE_SQR } == true

	/**
	 * Los mandos del barco del juego (`AbstractBoat.controlBoat`): girar suma 1° por tick al giro y empuja 0,005;
	 * avanzar empuja 0,04 en la dirección de la proa. El roce del agua lo pone el barco (`floatBoat`). Para no pasarse de
	 * largo, deja de girar (o gira al otro lado) cuando lo que ya lleva de giro bastaría para llegar al rumbo.
	 */
	private fun steer(b: AbstractBoat, tx: Double, tz: Double, thrust: Boolean) {
		val diff = Mth.wrapDegrees(yawTo(b.x, b.z, tx, tz) - b.yRot)
		val coast = spin * COAST_FACTOR
		val right = diff - coast > TURN_SLACK
		val left = diff - coast < -TURN_SLACK
		if (left) spin -= 1f
		if (right) spin += 1f
		spin *= WATER_SPIN_FRICTION
		var force = 0f
		if (left != right) force += TURN_PUSH
		val forward = thrust && abs(diff) < FORWARD_ARC
		if (forward) force += ROW_PUSH
		b.yRot += spin
		val rad = b.yRot * Mth.DEG_TO_RAD
		b.deltaMovement = b.deltaMovement.add((sin(-rad) * force).toDouble(), 0.0, (cos(rad) * force).toDouble())
		b.setPaddleState(right && !left || forward, left && !right || forward)
		for (p in b.passengers) face(p, b.yRot)
	}

	/** Si el barco no se acerca a la orilla en un rato, se ha encallado: baja a la orilla que tenga al lado, o al agua. */
	private fun watch(b: AbstractBoat, flow: FlowField, at: Cell) {
		val d = flow.distance(at.x, at.y, at.z)
		if (d < best) {
			best = d
			bestAt = unit.tickCount
			return
		}
		val still = unit.tickCount - bestAt
		if (still == STALL_TICKS) {
			unit.battle?.revisit(b.blockPosition())
			shoreBeside(flow, at)?.let {
				log("Encallado en ${b.blockPosition().toShortString()} (${"%.2f".format(b.x - floor(b.x))}, ${"%.2f".format(b.z - floor(b.z))}; rumbo ${b.yRot.toInt()}°, velocidad ${"%.3f".format(b.deltaMovement.horizontalDistance())}; casilla ${at.x}, ${at.y}, ${at.z} → ${flow.next(at.x, at.y, at.z)}): baja a la orilla de al lado")
				leave(b, it)
			}
		} else if (still >= GIVE_UP_TICKS) {
			log("Encallado en ${b.blockPosition().toShortString()} desde hace ${still / 20} s: baja al agua")
			leave(b, null)
		}
	}

	/** La casilla de tierra del campo al lado de la del barco más cerca de la meta, para bajar a ella. */
	private fun shoreBeside(flow: FlowField, at: Cell, high: Boolean = true): Cell? {
		var best: Cell? = null
		var bestD = Int.MAX_VALUE
		for ((dx, dz) in SIDES) for (dy in 0..(if (high) 1 else 0)) {
			val c = Cell(at.x + dx, at.y + dy, at.z + dz)
			val d = flow.distance(c.x, c.y, c.z)
			if (d >= 0 && d < bestD && !afloat(level, c)) {
				best = c
				bestD = d
			}
		}
		return best
	}

	/** La casilla a flote del campo más cerca del barco, a 3 o menos en horizontal. */
	private fun nearestAfloat(flow: FlowField, b: AbstractBoat): Cell? {
		val x = floor(b.x).toInt()
		val z = floor(b.z).toInt()
		val y = floor(b.y).toInt()
		var best: Cell? = null
		var bestD = Double.MAX_VALUE
		for (dx in -3..3) for (dz in -3..3) for (cy in y..y + 2) {
			if (flow.distance(x + dx, cy, z + dz) < 0 || !afloat(level, Cell(x + dx, cy, z + dz))) continue
			val d = b.distanceToSqr(x + dx + 0.5, b.y, z + dz + 0.5)
			if (d < bestD) {
				best = Cell(x + dx, cy, z + dz)
				bestD = d
			}
		}
		return best
	}

	/** La casilla de tierra del campo más cerca del barco, a menos de [NEAR_SHORE] y a `limit` o menos de la meta. */
	private fun nearestShore(flow: FlowField, b: AbstractBoat, at: Cell, limit: Int): Cell? {
		var best: Cell? = null
		var bestGap = NEAR_SHORE
		// Solo orillas a la altura del agua: en una más alta, el juego deja a los que bajan de pie encima del barco.
		for (dx in -2..2) for (dz in -2..2) {
			val c = Cell(at.x + dx, at.y, at.z + dz)
			val d = flow.distance(c.x, c.y, c.z)
			if (d < 0 || d > limit || afloat(level, c)) continue
			val gap = gapTo(b.x, b.z, c)
			if (gap < bestGap) {
				best = c
				bestGap = gap
			}
		}
		return best
	}

	/** Bajan todos: mirando a la orilla, si la hay (el juego baja a cada uno hacia donde mira). */
	private fun leave(b: AbstractBoat, shore: Cell?) {
		landing = null
		b.setPaddleState(false, false)
		unit.battle?.markWaiting(b, false)
		spin = 0f
		val riders = b.passengers.toList()
		for (p in riders) {
			if (shore != null) face(p, yawTo(p.x, p.z, shore.x + 0.5, shore.z + 0.5))
			p.stopRiding()
		}
		if (shore == null) return
		log("Desembarca en ${shore.x}, ${shore.y}, ${shore.z} con ${riders.size - 1} más")
		// Y recoge el barco, como un jugador (un golpe lo rompe y lo coge): vacío en la orilla tapaba el paso a los que
		// venían detrás. Lo lleva otra vez, por si tiene que volver a cruzar.
		if (unit in riders && unit.distanceToSqr(b) < PICK_UP_SQR) {
			unit.swingForAttack(InteractionHand.MAIN_HAND)
			b.discard()
			unit.battle?.boats?.remove(b)
			unit.boat = true
		}
	}

	/** Distancia en horizontal de un punto a la casilla (0 si está encima). */
	private fun gapTo(x: Double, z: Double, c: Cell): Double =
		hypot(x - x.coerceIn(c.x.toDouble(), c.x + 1.0), z - z.coerceIn(c.z.toDouble(), c.z + 1.0))

	/** De pasajero: va sentado, mirando adonde mira el barco. Si el que rema cae, pasa a remar él (`tick`). */
	private fun ride(b: AbstractBoat) {
		face(unit, b.yRot)
	}

	private fun face(e: net.minecraft.world.entity.Entity, yaw: Float) {
		e.yRot = yaw
		if (e is LivingEntity) {
			e.yBodyRot = yaw
			e.yHeadRot = yaw
		}
	}

	private fun log(message: String) = Bastion.LOGGER.info("[bastion] Invasor ${unit.id}: $message")

	companion object {
		/** Plazas del barco del juego. */
		const val SEATS = 2

		/** A esta distancia de la orilla (centro de su casilla) ya puede poner el barco. */
		const val AT_SHORE = 0.6

		/** Ticks con el barco en la mano antes de ponerlo en el agua. */
		const val PLACE_TICKS = 10

		/**
		 * Lo que insiste en poner un barco que no cabe antes de seguir a pie: 5 s. En Old Fallen Castle, al segundo de
		 * cada pareja le esperaba el barco del primero a los 3 s.
		 */
		const val PLACE_GIVE_UP_TICKS = 100

		/** La marca de los barcos de los invasores: la partida retira los que se queden de una anterior. */
		const val BOAT_TAG = "bastion_boat"

		/** Cuánto se aparta el barco de la orilla, en bloques, hasta que cabe (al alcance de la mano: hasta 1 bloque). */
		private val PLACE_OFFSETS = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)

		/** A esta distancia del barco, sube (la del jugador que lo usa es de unos 3 bloques). */
		const val BOARD_REACH_SQR = 2.5 * 2.5

		/** Un barco a esta distancia de su casilla de embarcar le sirve. */
		const val SEAT_NEAR_SQR = 3.0 * 3.0

		/** El pasajero sube a un barco que espera a esta distancia de su casilla de embarcar. */
		const val PASSENGER_RANGE_SQR = 6.0 * 6.0

		/**
		 * Desembarca cuando el barco toca la orilla: su centro, a esta distancia de la casilla de tierra (medio barco, 0,69,
		 * y un poco de margen).
		 */
		const val LANDING_REACH = 0.75

		/** Parado (menos de 0,05 bloques por tick) a menos de 1,3 de la orilla durante medio segundo: desembarca ahí. */
		const val NEAR_SHORE = 1.3
		const val STOPPED_SQR = 0.05 * 0.05
		const val PRESS_TICKS = 10

		/** Lo que espera a que el campo llegue a un barco desviado: 2 s (el campo tarda unos ticks en ponerse al día). */
		const val LOST_TICKS = 40


		/** Desembarcar, en los medios pasos del campo (`FlowGraph`). */
		val LANDING_HALF_STEPS = (Moves.LANDING_COST * 2).roundToInt()

		/** Bajar en la orilla de al lado si alarga el camino como mucho un paso y medio. */
		const val LANDING_SLACK = 3


		/** A cuántos pasos de la orilla elige dónde desembarcar, y en qué radio de la del campo busca. */
		const val APPROACH_STEPS = 8
		const val LANDING_SPREAD = 4

		/**
		 * Lo que puede alargar el camino desembarcar en otro sitio: 12 pasos (en medios pasos del campo). Al pie de una
		 * roca, cada sitio de la playa tiene su propia pared que subir, y unas cuestan bastante más que otras.
		 */
		const val SPREAD_SLACK = 24

		const val HOLD_CHECK_TICKS = 10
		const val HOLD_MAX_TICKS = 200

		/** Recoge el barco al desembarcar si lo tiene a su alcance (3 bloques, el de un jugador). */
		const val PICK_UP_SQR = 3.0 * 3.0

		/** Un barco vacío a menos de 1,5 bloques de un sitio de la orilla lo tapa. */
		const val EMPTY_BOAT_SQR = 1.5 * 1.5

		/** Casillas del camino que mira por delante para el rumbo. */
		const val SIGHT = 12

		/** Espera a un compañero hasta 3 s, si está a menos de 6 bloques. */
		const val WAIT_TICKS = 60
		const val WAIT_RANGE_SQR = 6.0 * 6.0

		/** Con un enemigo a menos de 6 bloques, pelea en vez de embarcar. */
		const val ENGAGE_SQR = 6.0 * 6.0

		/** Mandos del barco del juego (`AbstractBoat.controlBoat`). */
		const val ROW_PUSH = 0.04f
		const val TURN_PUSH = 0.005f

		/** El roce del giro en el agua (`AbstractBoat.floatBoat`: el del agua, 0,9). */
		const val WATER_SPIN_FRICTION = 0.9f

		/** Lo que gira todavía un barco que deja de girar: 0,9 + 0,81 + ... = 9 veces su giro. */
		const val COAST_FACTOR = 9f

		/** Margen de rumbo sin corregir, en grados. */
		const val TURN_SLACK = 3f

		/** Solo empuja hacia delante si la proa apunta a menos de 60° del rumbo: si no, primero gira. */
		const val FORWARD_ARC = 60f

		/** Sin acercarse en 5 s, se mira si hay orilla al lado; a los 15 s baja donde esté. */
		const val STALL_TICKS = 100
		const val GIVE_UP_TICKS = 300

		private val SIDES = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

		/** Rumbo de Minecraft (0 = sur, 90 = oeste) de un punto a otro. */
		fun yawTo(fx: Double, fz: Double, tx: Double, tz: Double): Float =
			(atan2(-(tx - fx), tz - fz) * Mth.RAD_TO_DEG).toFloat()

		/** La casilla está a flote: encima de agua suelta, como la cuenta el campo (`Moves.afloat`). */
		fun afloat(level: Level, c: Cell): Boolean {
			val below = BlockPos(c.x, c.y - 1, c.z)
			return level.getFluidState(below).`is`(FluidTags.WATER) && level.getBlockState(below).getCollisionShape(level, below).isEmpty
		}
	}
}
