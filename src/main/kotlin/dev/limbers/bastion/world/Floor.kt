package dev.limbers.bastion.world

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.Level

/**
 * La altura real del suelo de una casilla de pie (como `core.route.Surface`, pero leyendo el mundo): la de la capa fina
 * de la casilla (nieve, alfombra) o lo alto del bloque de debajo (media altura en una losa). Es el destino que se le da
 * al control de movimiento del juego: con la altura entera de la casilla, de una losa a 3 capas de nieve (0,75 más
 * arriba) creía que le bastaba un paso, no saltaba y se quedaba contra el borde (docs/planes/ice-castle.md).
 */
object Floor {
	fun height(level: Level, x: Int, y: Int, z: Int): Double {
		val here = BlockPos(x, y, z)
		val shape = level.getBlockState(here).getCollisionShape(level, here)
		if (!shape.isEmpty) {
			val top = shape.max(Direction.Axis.Y)
			return if (top <= COVER) y + top else y.toDouble()
		}
		val below = here.below()
		val under = level.getBlockState(below).getCollisionShape(level, below)
		return if (under.isEmpty) y.toDouble() else y - 1 + under.max(Direction.Axis.Y).coerceAtMost(1.0)
	}

	/** Hasta esta altura, lo que hay en la casilla es una capa que se pisa (4 capas de nieve son 0,375). */
	private const val COVER = 0.5
}
