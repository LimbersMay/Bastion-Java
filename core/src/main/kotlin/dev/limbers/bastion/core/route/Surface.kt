package dev.limbers.bastion.core.route

/**
 * La altura real del suelo donde se está de pie, para no dar un paso que pida un salto imposible (docs/planes/ice-castle.md).
 * Las casillas son de bloque entero, pero el suelo no: una losa deja el pie medio bloque más abajo de su casilla, y la
 * nieve o una alfombra, un poco más arriba. En el camino de Ice Castle, de una alfombra a 4 capas de nieve un bloque más
 * arriba hay 1,31 de subida, y los invasores se quedaban allí saltando.
 */
object Surface {
	/**
	 * Lo más que sube un salto: el del juego (`LivingEntity.getJumpPower`, 0,42 hacia arriba, con la gravedad de 0,08 y el
	 * roce de 0,98 por tick) llega a 1,2522 bloques.
	 */
	const val MAX_RISE = 1.25

	/**
	 * Lo más alta que puede ser una capa fina con solo dos casillas libres encima: las unidades miden 1,8
	 * (`BastionEntities`, `sized(0.6f, 1.8f)`), así que sobre más de 0,2 bloques la cabeza pide la tercera casilla. La nieve
	 * de 3 o 4 capas (0,25 y 0,375) bajo un techo de dos bloques no deja pasar (revisión de cierre de la Fase 7).
	 */
	const val HEADROOM = 0.2

	/** Cabe de pie en una casilla con esta capa fina (`feet`): si es gruesa, solo con la tercera casilla libre (`overHeadFree`). */
	inline fun fits(feet: RouteCell, overHeadFree: () -> Boolean): Boolean = feet.ground || feet.top <= HEADROOM || overHeadFree()

	/**
	 * La altura del suelo para quien está de pie en (x, y, z): la de la capa fina de su casilla si la tiene, o lo alto del
	 * bloque de debajo. Nula si no se sabe (en una escalera de mano, en el aire).
	 */
	fun of(cellAt: CellAt, x: Int, y: Int, z: Int): Double? {
		val here = cellAt.at(x, y, z)
		if (!here.ground && here.top > 0.0) return y + here.top
		val below = cellAt.at(x, y - 1, z)
		return if (below.ground && !below.climb) y - 1 + below.top else null
	}

	/** De (fx, fy, fz) a (tx, ty, tz) se sube como mucho lo que da un salto. Si alguno no se sabe, se da por bueno. */
	fun climbable(cellAt: CellAt, fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int): Boolean {
		val from = of(cellAt, fx, fy, fz) ?: return true
		val to = of(cellAt, tx, ty, tz) ?: return true
		return to - from <= MAX_RISE
	}
}
