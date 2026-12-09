package dev.limbers.bastion.world

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.wall.WallCell
import dev.limbers.bastion.core.wall.WallLogic
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.BaseFireBlock
import net.minecraft.world.level.block.Block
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
class GateWalls(private val level: ServerLevel, gates: List<Gate>) {
	/** `replaceBox`: dónde se sustituyen además los bloques de `replaced` (el campo `replace` del tramo). */
	private class Section(val gate: Gate, val box: BlockBox, val block: Block, val replaceBox: BlockBox?, val replaced: Set<Block>)

	private val sections: List<Section> = gates.flatMap { gate ->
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

	private val boxes: List<BlockBox> = sections.map { it.box }
	private val pos = BlockPos.MutableBlockPos()

	/** Bloques de muro con que empezó la partida (lo pone [place]). */
	var total = 0
		private set

	/** Un proyectil ha roto algún bloque desde la última vez que se preguntó ([takeChange]). */
	private var changed = false

	/** Quién se entera de cada bloque de muro que rompe un proyectil (la batalla, para sus campos de flujo). */
	var onBreak: ((BlockPos) -> Unit)? = null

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

	/** El hueco por el que cabe un soldado (`WallLogic.findOpening`) en algún tramo, o nulo si siguen cerrados. */
	fun opening(): Opening? {
		for (s in sections) {
			val p = WallLogic.findOpening(s.box, ::isSolid) ?: continue
			return Opening(s.gate, BlockPos(p.blockX, p.blockY, p.blockZ))
		}
		return null
	}

	/**
	 * El punto de mira de los magos que están en `from`: delante de lo que queda del muro de la puerta más cercana,
	 * compartido por todos y saltando de sitio cada [AIM_TICKS] (el marcador `bastion:aim` de Bedrock). Compartirlo
	 * concentra el fuego: los proyectiles siguen rectos y ahondan el mismo agujero. Nulo si desde fuera ya no se ve
	 * ningún bloque del muro. `tick` es el reloj de la batalla.
	 */
	fun aim(from: Vec3, tick: Long): Vec3? {
		val gate = sections.map { it.gate }.distinct().minByOrNull { from.distanceToSqr(it.outside.x, it.outside.y, it.outside.z) } ?: return null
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
			onBreak?.invoke(at)
		}
		if (broken > 0) changed = true
		return broken
	}

	/** Si algún proyectil ha roto muro desde la última pregunta: la partida mira entonces si ya hay brecha. */
	fun takeChange(): Boolean = changed.also { changed = false }

	companion object {
		/** Cada cuánto salta el punto de mira: `AIM_MOVE_EVERY` (3) pulsos de un segundo en Bedrock. */
		const val AIM_TICKS = 60L
	}
}
