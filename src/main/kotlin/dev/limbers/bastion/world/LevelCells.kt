package dev.limbers.bastion.world

import dev.limbers.bastion.core.route.CellAt
import dev.limbers.bastion.core.route.RouteCell
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.CarpetBlock
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.FenceBlock
import net.minecraft.world.level.block.FenceGateBlock
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.ScaffoldingBlock
import net.minecraft.world.level.block.SnowLayerBlock
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.WallBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.pathfinder.PathComputationType
import kotlin.math.ceil

/**
 * Lee el mundo para el buscador de rutas (`CellAt`). En Bedrock se clasificaba por el nombre del bloque con
 * expresiones regulares (y «grass» confundía la hierba con el bloque de césped); aquí se usan las propiedades
 * reales del bloque: su forma de colisión, su dureza y si tiene inventario.
 *
 * El coste de romper sale del tiempo real de picar con la herramienta que lleva la unidad (`Digging`).
 */
class LevelCells(
	private val level: Level,
	private val tool: ItemStack,
	/** Dónde se puede picar; nulo, en cualquier sitio. Fuera de ahí los bloques son macizos (en una partida, solo la puerta y las zonas de asedio). */
	private val canDig: ((Int, Int, Int) -> Boolean)? = null,
) : CellAt {
	private val pos = BlockPos.MutableBlockPos()

	override fun at(x: Int, y: Int, z: Int): RouteCell {
		pos.set(x, y, z)
		val state = level.getBlockState(pos)
		if (state.isAir) return RouteCell.FREE
		if (!state.fluidState.isEmpty) {
			// El agua suelta (con hierbas o algas, que no estorban) es navegable en barco; la lava y lo anegado, no. Una capa
			// de agua corriente encima de más agua también cuenta como agua: un barco que pasa por debajo se hunde («bajo
			// agua corriente», `AbstractBoat.floatBoat`), y el campo de barcos la rodea (world/WaterSettling.kt).
			return if (state.fluidState.`is`(FluidTags.WATER) && state.getCollisionShape(level, pos).isEmpty) RouteCell.WATER else RouteCell.HAZARD
		}
		val block = state.block
		if (block is LadderBlock || block is ScaffoldingBlock) return RouteCell.CLIMB
		// Las puertas de madera, abiertas o cerradas, son paso: la unidad las abre ella misma (`SiegeUnit.openDoorAhead`).
		if (block is DoorBlock && DoorBlock.isWoodenDoor(state)) return RouteCell.FREE
		val shape = state.getCollisionShape(level, pos)
		if (shape.isEmpty) return RouteCell.FREE
		if (isCover(state)) return RouteCell.FREE.copy(top = shape.max(Direction.Axis.Y))

		val partial = !state.isCollisionShapeFullBlock(level, pos)
		val top = shape.max(Direction.Axis.Y).coerceAtMost(1.0)
		val flammable = state.ignitedByLava()
		val noStep = block is FenceBlock || block is WallBlock || block is FenceGateBlock || block is TrapDoorBlock || shape.max(Direction.Axis.Y) > 1.0
		if (!Digging.canBreak(level, pos, state) || canDig?.invoke(x, y, z) == false) {
			return RouteCell.SOLID.copy(partial = partial, flammable = flammable, noStep = noStep, top = top)
		}
		val cost = ceil(Digging.ticksToBreak(level, pos, state, tool) / TICKS_PER_STEP).coerceAtLeast(1.0)
		return RouteCell(cost = cost, ground = true, noStep = noStep, partial = partial, flammable = flammable, top = top)
	}

	/**
	 * Una capa fina sobre el suelo: se anda por dentro de su casilla, no por encima. La nieve, mientras el juego la deje
	 * pasar (hasta 4 capas, `SnowLayerBlock.isPathfindable`), y las alfombras. Contarlas como un bloque que se pisa ponía
	 * el suelo un bloque más arriba de lo que está: en las laderas nevadas de Ice Castle los invasores se atascaban en
	 * cada escalón (docs/planes/ice-castle.md).
	 */
	private fun isCover(state: BlockState): Boolean =
		state.block is CarpetBlock || (state.block is SnowLayerBlock && state.isPathfindable(PathComputationType.LAND))

	fun at(p: BlockPos): RouteCell = at(p.x, p.y, p.z)

	companion object {
		/** Ticks que tarda una unidad en andar un bloque (velocidad ~0,28): el coste de picar se cuenta en pasos. */
		const val TICKS_PER_STEP = 5.0
	}
}
