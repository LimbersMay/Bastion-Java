package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.wall.WallRepair
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.world.GateWalls
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.EnumSet
import kotlin.math.abs

/**
 * La reparación del muro en un descanso (docs/planes/reparar-muro.md), compartida por los soldados que la hacen: el
 * muro, la puerta que reparan, detrás de ella (`inside`, la meta de los invasores en el mapa), los bloques a los que nadie llega en este descanso
 * y si se puede cerrar la puerta (no, con un aliado fuera).
 */
class WallRepairJob(val walls: GateWalls, val gate: Gate, val canClose: () -> Boolean) {
	val inside: BlockPos = BlockPos.containing(gate.inside.x, gate.inside.y, gate.inside.z)

	/** Los bloques que le faltan a su puerta, en el orden en que se ponen. */
	fun holes(): List<GateWalls.Hole> = walls.holes(gate)

	/** Bloques a los que no se llega desde dentro (sin sitio desde el que ponerlos, o sin camino) en este descanso. */
	val unreachable = HashSet<BlockPos>()

	/**
	 * Casillas de pie a las que alguien no ha llegado andando (un saliente o un rincón sin camino): nadie las vuelve a
	 * buscar en este descanso, y el bloque se pone desde otra si la hay. En Stonehill cuatro soldados perdían 5 s cada
	 * uno con la misma.
	 */
	val badSpots = HashSet<BlockPos>()

	/** Bloques que se han puesto, para el registro y las pruebas. */
	var placed = 0
}

/**
 * El soldado aliado repara el muro de la puerta con los bloques de su montón (`Defender.planks`), como lo haría un
 * jugador: desde dentro del castillo y fuera de la caja del muro, con el bloque a 4,5 de los ojos o menos y a la vista,
 * pegado a un vecino sólido y uno cada 4 ticks (cifras del juego). Coge un bloque cada vez (`repairClaim`) para no
 * amontonarse con los demás. Lo que no alcanza lo deja: no hay andamios ni bloques puestos por el juego.
 */
class RepairWallGoal(private val guard: Defender) : Goal() {
	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	private var target: GateWalls.Hole? = null
	private var spot: BlockPos? = null
	private var cooldown = 0

	/** Para saber si se acerca: la mejor distancia a la casilla y el tick en que mejoró. */
	private var bestDistance = Double.MAX_VALUE
	private var improvedAt = 0

	/** Hasta este tick no vuelve a buscar trabajo (no había nada que pudiera hacer). */
	private var restUntil = 0

	/** La reparación en la que ya ha comprobado que llega andando a detrás del muro. */
	private var checked: WallRepairJob? = null

	private val job: WallRepairJob? get() = guard.repair?.takeIf { guard.planks > 0 && guard.sortieTarget == null }

	override fun canUse(): Boolean {
		val job = job ?: run {
			// Sin reparación (acabó el descanso): no se guarda la vieja, que lleva la partida dentro.
			checked = null
			return false
		}
		if (guard.tickCount < restUntil) return false
		if (checked !== job) {
			// La partida lo eligió sin saberlo (estaba en el aire, saltando entre escombros): lo mira al pisar suelo.
			when (walksTo(guard, job.inside)) {
				null -> {
					// No se sabe aún (en el aire, lejos o de camino a su puesto): vuelve a mirar dentro de un rato.
					restUntil = guard.tickCount + IDLE_TICKS
					return false
				}
				false -> {
					Bastion.LOGGER.info("[bastion] Reparar: ${guard.id} no tiene camino hasta detrás del muro; no repara en este descanso")
					guard.repair = null
					guard.planks = 0
					return false
				}
				true -> checked = job
			}
		}
		if (pick()) return true
		restUntil = guard.tickCount + IDLE_TICKS
		return false
	}

	override fun canContinueToUse(): Boolean = job != null && target != null

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun stop() {
		release()
		guard.navigation.stop()
	}

	override fun tick() {
		val job = job ?: return release()
		val hole = target ?: return
		if (!job.walls.stillMissing(hole)) {
			// Alguien (otro soldado, un jugador) lo ha tapado ya: al siguiente.
			release()
			if (!pick()) restUntil = guard.tickCount + IDLE_TICKS
			return
		}
		val at = hole.at
		guard.lookControl.setLookAt(Vec3.atCenterOf(at))
		if (cooldown > 0) cooldown--
		if (onInsideSide(hole) && placeable(guard.eyePosition, at)) {
			guard.navigation.stop()
			if (cooldown > 0) return
			// Hay alguien en la casilla, o cerraría la puerta con un aliado fuera o en el hueco: pone otro mientras, y si no
			// hay otro, espera aquí (sin volver a su puesto para regresar enseguida).
			if (occupied(at) || (job.walls.wouldClose(at) && !job.canClose())) {
				if (guard.tickCount % WAIT_CHECK_TICKS == 0) choose(job, except = at, skipClosing = !job.canClose())
				return
			}
			// El de fuera puede haber ganado apoyo (o salido de los inalcanzables) desde que se eligió este: otro bloque.
			if (outerPending(job, hole, claimedByOthers())) {
				release()
				if (!pick(except = at)) restUntil = guard.tickCount + IDLE_TICKS
				return
			}
			if (!job.walls.mend(at, guard)) return
			// El bloque nuevo es una cara más a la que pegar sus vecinos: los que no se veían, se vuelven a mirar.
			for (d in Direction.entries) job.unreachable.remove(at.relative(d))
			guard.swingForAttack(InteractionHand.MAIN_HAND)
			guard.planks--
			job.placed++
			cooldown = PLACE_TICKS
			release()
			if (guard.planks > 0 && !pick()) restUntil = guard.tickCount + IDLE_TICKS
			return
		}
		walkTo(job)
	}

	/**
	 * Va andando a la casilla elegida; si en [GIVE_UP_TICKS] no se acerca, a esa casilla no se llega (`badSpots`) y busca
	 * otra, para ese bloque si la hay o para el siguiente. Los
	 * últimos pasos, derecho al centro de la casilla: el camino del juego da por llegado a casi un bloque, y desde ahí la
	 * cara a la que apuntaba puede quedar tapada. Si en el centro tampoco lo ve o no lo alcanza, al siguiente.
	 */
	private fun walkTo(job: WallRepairJob) {
		val s = spot ?: return
		val dx = guard.x - (s.x + 0.5)
		val dz = guard.z - (s.z + 0.5)
		val flat = dx * dx + dz * dz
		if (flat < ARRIVED * ARRIVED && abs(guard.y - s.y) < 0.5) {
			Bastion.LOGGER.info("[bastion] Reparar: ${guard.id} en ${s.toShortString()} no ve o no alcanza ${target?.at?.toShortString()}; al siguiente")
			target?.let { job.unreachable.add(it.at) }
			release()
			if (!pick()) restUntil = guard.tickCount + IDLE_TICKS
			return
		}
		val d = guard.position().distanceToSqr(s.x + 0.5, s.y.toDouble(), s.z + 0.5)
		// El camino del juego se ha acabado sin llegar, y no por lejos (su alcance de seguir es de 32): a esa casilla no se
		// sube (encima de la hoja de la puerta, un saliente). Sin esperar los 5 s.
		val path = guard.navigation.path
		if (guard.navigation.isDone && path != null && !path.canReach() && path.target == s && d < NEAR_SPOT * NEAR_SPOT) {
			Bastion.LOGGER.info("[bastion] Reparar: ${guard.id} no tiene camino a ${s.toShortString()} para poner ${target?.at?.toShortString()}; busca otra casilla")
			job.badSpots.add(s)
			release()
			if (!pick()) restUntil = guard.tickCount + IDLE_TICKS
			return
		}
		if (d < bestDistance - 0.25) {
			bestDistance = d
			improvedAt = guard.tickCount
		}
		if (guard.tickCount - improvedAt > GIVE_UP_TICKS) {
			val at = target?.at
			val path = guard.navigation.path
			val p = guard.position()
			Bastion.LOGGER.info("[bastion] Reparar: ${guard.id} no llega a ${s.toShortString()} para poner ${at?.toShortString()}; busca otra casilla " +
				"(está en %.1f, %.1f, %.1f; camino %s; dentro %s, lo pone %s)".format(p.x, p.y, p.z,
					path?.let { "${it.nodeCount} nodos hasta ${it.target.toShortString()}, llega ${it.canReach()}" } ?: "ninguno",
					target?.let { onInsideSide(it) }, at?.let { placeable(guard.eyePosition, it) }))
			job.badSpots.add(s)
			release()
			if (!pick()) restUntil = guard.tickCount + IDLE_TICKS
			return
		}
		if (flat < CLOSE * CLOSE && abs(guard.y - s.y) < 0.5) {
			guard.navigation.stop()
			guard.moveControl.setWantedPosition(s.x + 0.5, s.y.toDouble(), s.z + 0.5, 1.0)
		} else if (guard.navigation.isDone || guard.tickCount % REPATH_TICKS == 0) {
			guard.navigation.moveTo(s.x + 0.5, s.y.toDouble(), s.z + 0.5, 1.0)
		}
	}

	/**
	 * Elige el siguiente bloque: el primero en el orden de la reparación (de abajo arriba y de fuera hacia dentro) que
	 * nadie tenga cogido, con un vecino sólido al que pegarlo y una casilla desde la que se ponga, sin contar `except`.
	 * Si la puerta no se puede cerrar ahora (un aliado fuera), antes los que no la cierran; el que la cerraría, solo si no
	 * queda otro (para esperar junto a él). Si no encuentra ninguno, no cambia lo que tenía.
	 */
	private fun pick(except: BlockPos? = null): Boolean {
		val job = job ?: return false
		val closingBlocked = !job.canClose()
		return choose(job, except, skipClosing = closingBlocked) || (closingBlocked && choose(job, except, skipClosing = false))
	}

	private fun choose(job: WallRepairJob, except: BlockPos?, skipClosing: Boolean): Boolean {
		val taken = claimedByOthers()
		for (hole in job.holes()) {
			val at = hole.at
			if (at == except || at in job.unreachable || at in taken || !supported(at)) continue
			if (skipClosing && job.walls.wouldClose(at)) continue
			if (outerPending(job, hole, taken)) continue
			val feet = standFor(hole, job.badSpots)
			if (feet == null) {
				job.unreachable.add(at)
				continue
			}
			target = hole
			spot = feet
			guard.repairClaim = at
			// Ya ha llegado al muro: el rodeo por el patio de quien bajaba de la torre (`Defender.via`) sobra, y si se
			// quedara, al acabar volvería al patio a buscarlo.
			guard.via = null
			bestDistance = Double.MAX_VALUE
			improvedAt = guard.tickCount
			guard.navigation.moveTo(feet.x + 0.5, feet.y.toDouble(), feet.z + 0.5, 1.0)
			return true
		}
		return false
	}

	/**
	 * De fuera hacia dentro también entre soldados: el bloque de fuera de la columna de `hole` (`WallRepair.behind`)
	 * falta aún y alguien podrá ponerlo, así que poner `hole` ahora lo emparedaría. Podrá ponerlo si tiene a qué pegarse
	 * o lo tendrá (un vecino que otro ya tiene cogido), y no consta como inalcanzable. Si nunca podrá, no se espera por
	 * él: la puerta se quedaría abierta.
	 */
	private fun outerPending(job: WallRepairJob, hole: GateWalls.Hole, taken: Set<BlockPos>): Boolean {
		val back = WallRepair.behind(Cell(hole.at.x, hole.at.y, hole.at.z), hole.box, WallRepair.insideHigh(hole.box, hole.gate.outside))
			?.let { BlockPos(it.x, it.y, it.z) } ?: return false
		if (back in job.unreachable || !job.walls.stillMissing(GateWalls.Hole(hole.gate, hole.box, back))) return false
		return supported(back) || Direction.entries.any { back.relative(it) in taken }
	}

	private fun claimedByOthers(): Set<BlockPos> =
		guard.battle?.defenders?.mapNotNullTo(HashSet()) { d -> d.repairClaim.takeIf { d !== guard } }.orEmpty()

	/** La casilla de pie desde la que se pone ese bloque (`WallRepair.standSpots`): con suelo, sitio y el bloque a la vista. */
	private fun standFor(hole: GateWalls.Hole, badSpots: Set<BlockPos>): BlockPos? {
		val inside = WallRepair.insideHigh(hole.box, hole.gate.outside)
		val cell = Cell(hole.at.x, hole.at.y, hole.at.z)
		val eye = guard.eyeHeight.toDouble()
		for (c in WallRepair.standSpots(cell, hole.box, inside, eye)) {
			val feet = BlockPos(c.x, c.y, c.z)
			if (feet in badSpots || !standable(feet)) continue
			if (placeable(Vec3(c.x + 0.5, c.y + eye, c.z + 0.5), hole.at)) return feet
		}
		return null
	}

	private fun release() {
		target = null
		spot = null
		if (guard.repairClaim != null) guard.repairClaim = null
	}

	private val level get() = guard.level()

	/** Suelo sólido bajo los pies y aire (sin colisión) para el cuerpo y la cabeza. */
	private fun standable(feet: BlockPos): Boolean {
		val below = feet.below()
		if (level.getBlockState(below).getCollisionShape(level, below).isEmpty) return false
		return clear(feet) && clear(feet.above())
	}

	private fun clear(p: BlockPos): Boolean {
		val state = level.getBlockState(p)
		return state.getCollisionShape(level, p).isEmpty && state.fluidState.isEmpty
	}

	/** Tiene al menos un vecino sólido a cuya cara pegarlo (como el jugador, que apunta a la cara de un bloque). */
	private fun supported(at: BlockPos): Boolean = Direction.entries.any { d ->
		val n = at.relative(d)
		!level.getBlockState(n).getCollisionShape(level, n).isEmpty
	}

	/**
	 * Desde `eye` se pone el bloque en `at` como lo pone el jugador, que apunta a la cara de un bloque: hay un vecino
	 * sólido cuya cara mira hacia los ojos, está a [WallRepair.REACH] o menos (su punto más cercano) y un rayo de los ojos
	 * a su centro no choca con nada antes. Un solo rayo al centro de la casilla rozaba las esquinas del muro y daba por
	 * tapado un bloque que el soldado tenía delante; medir el alcance a la casilla vacía daba por alcanzable una cara que
	 * quedaba más lejos.
	 */
	private fun placeable(eye: Vec3, at: BlockPos): Boolean {
		val centre = Vec3.atCenterOf(at)
		for (d in Direction.entries) {
			val n = at.relative(d)
			if (level.getBlockState(n).getCollisionShape(level, n).isEmpty) continue
			val step = Vec3(d.stepX.toDouble(), d.stepY.toDouble(), d.stepZ.toDouble())
			// La cara se ve solo desde el lado de la casilla vacía.
			if (eye.subtract(centre).dot(step) >= 0.5) continue
			// El punto de la cara más cercano a los ojos: los ojos llevados a la caja de la casilla y luego a la cara.
			val near = Vec3(
				if (d.stepX != 0) centre.x + 0.5 * d.stepX else eye.x.coerceIn(at.x.toDouble(), at.x + 1.0),
				if (d.stepY != 0) centre.y + 0.5 * d.stepY else eye.y.coerceIn(at.y.toDouble(), at.y + 1.0),
				if (d.stepZ != 0) centre.z + 0.5 * d.stepZ else eye.z.coerceIn(at.z.toDouble(), at.z + 1.0),
			)
			if (near.distanceToSqr(eye) > WallRepair.REACH * WallRepair.REACH) continue
			val face = centre.add(step.scale(FACE_INSET))
			val hit = level.clip(ClipContext(eye, face, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, guard))
			if (hit.type == HitResult.Type.MISS) return true
		}
		return false
	}

	/** Tiene los pies pasada la cara de dentro del muro (`WallRepair.onInsideSide`): solo desde ahí repara. */
	private fun onInsideSide(hole: GateWalls.Hole): Boolean {
		val p = guard.blockPosition()
		return WallRepair.onInsideSide(Cell(p.x, p.y, p.z), hole.box, WallRepair.insideHigh(hole.box, hole.gate.outside))
	}

	/** Hay alguien en la casilla: el juego no deja poner un bloque donde está una criatura. */
	private fun occupied(at: BlockPos): Boolean = level.getEntitiesOfClass(LivingEntity::class.java, AABB(at)) { it.isAlive }.isNotEmpty()

	companion object {
		/**
		 * Si `guard` llega andando hasta `inside`: el camino del juego llega, o se acaba a menos de [NEAR_INSIDE] (le corta
		 * su alcance de seguir, y al andar lo alarga). Nulo si ahora no se sabe: en el aire el juego no busca camino; el
		 * juego corta la búsqueda a su alcance de seguir contado por lo andado (el replegado a la torre de Stonehill, a unos
		 * 35 bloques: docs/planes/moral.md), y mientras va a otro sitio le devuelve ese camino guardado y no uno nuevo. En
		 * los dos casos vuelve andando a su puesto y lo mira al llegar. Uno de Stonehill tiene el puesto en el huerto vallado
		 * del pasaje, cerca del hueco pero sin salida.
		 */
		fun walksTo(guard: Defender, inside: BlockPos): Boolean? {
			if (!guard.onGround()) return null
			val path = guard.navigation.createPath(inside, 1) ?: return null
			// El camino guardado de otro destino (el de vuelta a su puesto): no dice nada de este.
			if (path.target != inside) return null
			if (path.canReach()) return true
			val end = path.endNode ?: return false
			if (end.asBlockPos().distSqr(inside) <= NEAR_INSIDE * NEAR_INSIDE) return true
			// Cortado por el alcance, no por falta de paso.
			val range = guard.getAttributeValue(Attributes.FOLLOW_RANGE)
			if (end.walkedDistance >= range - CUT_MARGIN) return null
			// Lejos (en los pisos de la torre de Stonehill), el buscador se rinde antes de su alcance: se vuelve a mirar al
			// bajar (docs/planes/torre-por-pisos.md). Cerca, un camino que no llega es que no hay paso.
			val far = guard.distanceToSqr(inside.x + 0.5, inside.y.toDouble(), inside.z + 0.5) > NEAR_SPOT * NEAR_SPOT
			return if (far) null else false
		}

		private const val NEAR_INSIDE = 4

		/** Un camino que acaba a esto o menos de su alcance de seguir (contado por lo andado) se ha cortado por el alcance. */
		private const val CUT_MARGIN = 2.0

		/** Más cerca que esto de la casilla, un camino que no llega es que no hay camino (no que la corte el alcance). */
		private const val NEAR_SPOT = 16.0

		/** Un bloque cada 4 ticks: `Minecraft.rightClickDelay`, lo que tarda un jugador entre dos bloques. */
		const val PLACE_TICKS = 4

		/** Sin acercarse en 5 s, ese bloque no se alcanza en este descanso. */
		const val GIVE_UP_TICKS = 100

		/** Cada cuánto vuelve a pedir el camino mientras anda. */
		const val REPATH_TICKS = 20

		/** Mientras espera junto a un bloque que aún no puede poner, cada cuánto mira si hay otro. */
		const val WAIT_CHECK_TICKS = 10

		/** Sin nada que pueda hacer, vuelve a mirar en 1 s. */
		const val IDLE_TICKS = 20

		/** A menos de esto (en horizontal) del centro de la casilla, ha llegado; a menos de [CLOSE], los últimos pasos. */
		private const val ARRIVED = 0.2
		private const val CLOSE = 1.5

		/** El punto al que se mira de la cara del vecino: casi en ella, del lado de la casilla vacía (que no la cuente tapada). */
		private const val FACE_INSET = 0.49
	}
}
