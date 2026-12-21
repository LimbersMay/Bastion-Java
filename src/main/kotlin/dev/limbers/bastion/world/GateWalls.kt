package dev.limbers.bastion.world

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.wall.WallCell
import dev.limbers.bastion.core.wall.WallLogic
import dev.limbers.bastion.core.wall.WallRepair
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.BaseFireBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.Vec3

/**
 * Los muros de las puertas de una partida sobre el mundo (docs/planes/muro-y-magos.md): la partida los levanta al
 * empezar, los proyectiles de los magos se llevan bloques y, cuando queda un hueco por el que cabe un soldado, hay
 * brecha. Lo que no depende del juego está en `core.wall.WallLogic`; esto es lo que en Bedrock era
 * `scripts/systems/wall.ts`.
 *
 * Un bloque cuenta como muro si está en la caja de un tramo **y** es de su material: el terreno que la caja envuelve
 * (las jambas, el suelo) no es muro y nadie lo muerde.
 */
class GateWalls(private val level: ServerLevel, mapGates: List<Gate>) {
	/** `replaceBox`: dónde se sustituyen además los bloques de `replaced` (el campo `replace` del tramo). */
	private class Section(val gate: Gate, val box: BlockBox, val block: Block, val replaceBox: BlockBox?, val replaced: Set<Block>)

	private val sections: List<Section> = mapGates.flatMap { gate ->
		gate.walls.mapNotNull { wall ->
			val block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(wall.block)).orElse(null)
			if (block == null) Bastion.LOGGER.warn("[bastion] Muro de la puerta ${gate.id}: no existe el bloque ${wall.block}; ese tramo no se levanta")
			val replaced = wall.replace?.blocks.orEmpty().mapNotNull { id ->
				BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElse(null)
					.also { if (it == null) Bastion.LOGGER.warn("[bastion] Muro de la puerta ${gate.id}: no existe el bloque $id; no se sustituye") }
			}.toSet()
			block?.let { Section(gate, wall.box, it, wall.replace?.box, replaced) }
		}
	}

	/** Las puertas que tienen muro, en el orden del mapa. */
	val gates: List<Gate> = sections.map { it.gate }.distinct()

	private val boxes: List<BlockBox> = sections.map { it.box }
	private val pos = BlockPos.MutableBlockPos()

	/** Bloques de muro con que empezó la partida (lo pone [place]). */
	var total = 0
		private set

	/** Un proyectil ha roto algún bloque desde la última vez que se preguntó ([takeChange]). */
	private var changed = false

	/**
	 * Quién se entera de cada bloque de muro que rompe un proyectil o que pone un aliado al repararlo (la batalla, para
	 * sus campos de flujo).
	 */
	var onChange: ((BlockPos) -> Unit)? = null

	/** El punto de mira de cada puerta y el tick de la batalla en que se eligió. */
	private val aims = HashMap<String, Pair<Vec3?, Long>>()

	val isEmpty: Boolean get() = sections.isEmpty()

	/** Dentro de la caja de algún tramo (sea o no un bloque del muro). */
	fun contains(x: Int, y: Int, z: Int): Boolean = boxes.any { it.contains(x, y, z) }

	private fun isWall(section: Section, x: Int, y: Int, z: Int): Boolean = level.getBlockState(pos.set(x, y, z)).`is`(section.block)

	private fun isSolid(x: Int, y: Int, z: Int): Boolean = pos.set(x, y, z).let { !level.getBlockState(it).getCollisionShape(level, it).isEmpty }

	private inline fun each(box: BlockBox, action: (Int, Int, Int) -> Unit) {
		for (x in box.minX..box.maxX) for (y in box.minY..box.maxY) for (z in box.minZ..box.maxZ) action(x, y, z)
	}

	/**
	 * Levanta (o repone) los muros: cada tramo, solo sobre aire o fuego; el terreno se respeta, salvo los bloques que el
	 * tramo sustituye (`replace`: la hoja de madera de la puerta de Stonehill). Es el montaje del escenario al empezar la
	 * partida, como el `fill` de Bedrock. Devuelve cuántos bloques de muro hay.
	 */
	fun place(): Int {
		for (s in sections) {
			val state = s.block.defaultBlockState()
			each(s.box) { x, y, z ->
				val old = level.getBlockState(pos.set(x, y, z))
				val replace = s.replaceBox?.contains(x, y, z) == true && old.block in s.replaced
				if (old.isAir || old.block is BaseFireBlock || replace) level.setBlock(BlockPos(x, y, z), state, Block.UPDATE_ALL)
			}
		}
		total = remaining()
		return total
	}

	/** Bloques de muro que quedan en pie (solo los del material del muro, no el terreno). */
	fun remaining(): Int {
		var n = 0
		for (s in sections) each(s.box) { x, y, z -> if (isWall(s, x, y, z)) n++ }
		return n
	}

	/** Porcentaje de muro en pie, de 0 a 100. */
	val integrity: Int get() = WallLogic.integrityPercent(remaining(), total)

	/** Un hueco por el que se pasa, con la puerta a la que pertenece. */
	class Opening(val gate: Gate, val at: BlockPos)

	/** El hueco por el que cabe un soldado (`WallLogic.findOpening`) en cada puerta abierta: uno por puerta. */
	fun openings(): List<Opening> = gates.mapNotNull { gate ->
		sections.firstNotNullOfOrNull { s ->
			if (s.gate !== gate) null else WallLogic.findOpening(s.box, ::isSolid)?.let { Opening(gate, BlockPos(it.blockX, it.blockY, it.blockZ)) }
		}
	}

	/** El primer hueco de [openings], o nulo si siguen todas cerradas. */
	fun opening(): Opening? = openings().firstOrNull()

	/** La puerta que queda más cerca de `from` (por su punto de fuera). */
	fun nearest(from: Vec3): Gate? = gates.minByOrNull { from.distanceToSqr(it.outside.x, it.outside.y, it.outside.z) }

	/**
	 * El punto de mira de los magos que están en `from`: delante de lo que queda del muro de la puerta más cercana,
	 * compartido por todos y saltando de sitio cada [AIM_TICKS] (el marcador `bastion:aim` de Bedrock). Compartirlo
	 * concentra el fuego: los proyectiles siguen rectos y ahondan el mismo agujero. Nulo si desde fuera ya no se ve
	 * ningún bloque del muro. `tick` es el reloj de la batalla.
	 */
	fun aim(from: Vec3, tick: Long): Vec3? {
		val gate = nearest(from) ?: return null
		val current = aims[gate.id]
		if (current != null && tick - current.second < AIM_TICKS) return current.first
		val spots = sections.filter { it.gate === gate }.flatMap { s ->
			WallLogic.aimSpots(s.box, gate.outside) { x, y, z ->
				if (!isSolid(x, y, z)) WallCell.FREE else if (isWall(s, x, y, z)) WallCell.WALL else WallCell.TERRAIN
			}
		}
		// Al centro de la casilla libre de delante del muro.
		val spot = if (spots.isEmpty()) null else spots[level.random.nextInt(spots.size)].let { Vec3(it.x, it.y + 0.5, it.z) }
		aims[gate.id] = spot to tick
		return spot
	}

	/**
	 * Un proyectil ha chocado en `hit`: arranca los bloques de muro de su alrededor (cruz de 7, `WallLogic.bitePositions`)
	 * y salen volando como escombros (`Debris`), con el sonido y las partículas de rotura del juego y sin soltar objetos.
	 * Devuelve cuántos ha roto.
	 */
	fun bite(hit: BlockPos, by: Entity?): Int {
		var broken = 0
		for (p in WallLogic.bitePositions(Cell(hit.x, hit.y, hit.z), boxes)) {
			val section = sections.firstOrNull { it.box.contains(p.x, p.y, p.z) && isWall(it, p.x, p.y, p.z) } ?: continue
			val at = BlockPos(p.x, p.y, p.z)
			if (!Debris.blast(level, at, by)) continue
			broken++
			onChange?.invoke(at)
		}
		if (broken > 0) changed = true
		return broken
	}

	/**
	 * Atajo de pruebas (`/bastion partida brecha`): abre un paso de 1 de ancho y 2 de alto en el centro de la primera puerta
	 * que siga cerrada,
	 * de cara a cara, como lo dejaría un mago. No es del juego: sirve para probar la brecha y el descanso sin esperar la
	 * oleada. Devuelve cuántos bloques ha roto.
	 */
	fun forceOpening(): Int {
		val open = openings().map { it.gate }
		val s = sections.firstOrNull { it.gate !in open } ?: return 0
		val alongZ = WallLogic.thicknessAxis(s.box) == dev.limbers.bastion.core.wall.WallAxis.Z
		val a = if (alongZ) (s.box.minX + s.box.maxX) / 2 else (s.box.minZ + s.box.maxZ) / 2
		val through = if (alongZ) s.box.minZ..s.box.maxZ else s.box.minX..s.box.maxX
		var broken = 0
		for (t in through) for (y in s.box.minY..s.box.minY + 1) {
			val at = if (alongZ) BlockPos(a, y, t) else BlockPos(t, y, a)
			if (!isWall(s, at.x, at.y, at.z) || !Debris.blast(level, at, null)) continue
			broken++
			onChange?.invoke(at)
		}
		if (broken > 0) changed = true
		return broken
	}

	/**
	 * Si algún proyectil ha roto muro, o algún aliado lo ha reparado, desde la última pregunta: la partida mira entonces
	 * si ya hay brecha o si se ha cerrado.
	 */
	fun takeChange(): Boolean = changed.also { changed = false }

	// --- La reparación (docs/planes/reparar-muro.md) ---

	/** Un bloque que falta en un tramo: la caja del tramo y su puerta, para saber dónde es dentro. */
	class Hole(val gate: Gate, val box: BlockBox, val at: BlockPos)

	/** Falta: en la caja del tramo y vacío (aire o fuego). Al empezar, `place` llenó todo el aire de la caja. */
	private fun isMissing(x: Int, y: Int, z: Int): Boolean = level.getBlockState(pos.set(x, y, z)).let { it.isAir || it.block is BaseFireBlock }

	/** Los bloques que faltan en los muros, en el orden en que se ponen (`WallRepair.order`: de abajo arriba y de fuera hacia dentro): de una puerta o de todas. */
	fun holes(gate: Gate? = null): List<Hole> = sections.filter { gate == null || it.gate === gate }.flatMap { s ->
		val cells = ArrayList<Cell>()
		each(s.box) { x, y, z -> if (isMissing(x, y, z)) cells.add(Cell(x, y, z)) }
		WallRepair.order(cells, s.box, WallRepair.insideHigh(s.box, s.gate.outside)).map { Hole(s.gate, s.box, BlockPos(it.x, it.y, it.z)) }
	}

	/** Sigue faltando ese bloque. */
	fun stillMissing(hole: Hole): Boolean = isMissing(hole.at.x, hole.at.y, hole.at.z)

	/**
	 * Un aliado pone el bloque del muro en `at` (que debe faltar), como lo pone un jugador: con el sonido de colocar del
	 * bloque y el evento de juego. Avisa a la batalla y marca el cambio. Devuelve si lo ha puesto.
	 */
	fun mend(at: BlockPos, by: Entity): Boolean {
		val section = sections.firstOrNull { it.box.contains(at.x, at.y, at.z) } ?: return false
		if (!isMissing(at.x, at.y, at.z)) return false
		val state = section.block.defaultBlockState()
		if (!level.setBlock(at, state, Block.UPDATE_ALL)) return false
		val sound = state.soundType
		level.playSound(null, at, sound.placeSound, SoundSource.BLOCKS, (sound.volume + 1f) / 2f, sound.pitch * 0.8f)
		level.gameEvent(GameEvent.BLOCK_PLACE, at, GameEvent.Context.of(by, state))
		changed = true
		onChange?.invoke(at)
		return true
	}

	/** Poner `at` dejaría su puerta sin hueco: hoy hay uno y, con ese bloque puesto, ya no. */
	fun wouldClose(at: BlockPos): Boolean {
		val gate = sections.firstOrNull { it.box.contains(at.x, at.y, at.z) }?.gate ?: return false
		if (openings().none { it.gate === gate }) return false
		return sections.none { s -> s.gate === gate && WallLogic.findOpening(s.box) { x, y, z -> (x == at.x && y == at.y && z == at.z) || isSolid(x, y, z) } != null }
	}

	companion object {
		/** Cada cuánto salta el punto de mira: `AIM_MOVE_EVERY` (3) pulsos de un segundo en Bedrock. */
		const val AIM_TICKS = 60L
	}
}
