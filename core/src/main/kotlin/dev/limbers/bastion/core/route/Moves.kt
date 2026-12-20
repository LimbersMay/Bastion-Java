package dev.limbers.bastion.core.route

/**
 * Los movimientos que una unidad de 2 de alto puede hacer desde una casilla, con su coste (en pasos de camino), los
 * bloques que tiene que quitar y la escalera de mano que tiene que poner. Es lo que antes vivía dentro de
 * `RoutePlanner` (traducido de `routeLogic.ts` de Bedrock): se saca aquí para que las rutas individuales
 * (`RoutePlanner`) y el campo de flujo de asalto (`flow.FlowGraph`) usen **las mismas reglas y los mismos costes**.
 *
 * - Andar a la casilla de al lado, cayendo hasta `maxFall` si no hay suelo; quitando lo que estorbe si se puede picar.
 * - Subir un escalón.
 * - Poner una escalera de mano (si `ladderMax` > 0): hacia abajo, donde la caída es demasiado alta; hacia arriba, por
 *   una pared de 2 o más. Solo en casillas libres y apoyada en un bloque macizo.
 * - Trepar o bajar por una escalera de mano que ya está puesta, o abrir el suelo que pisa.
 * - En barco (si `boats`; docs/planes/barcos.md): **embarcar** desde la orilla a la casilla de agua de al lado
 *   (colocando su barco o subiendo a uno), **remar** de una casilla de agua a otra y **desembarcar** en una orilla a la
 *   altura del agua. Una casilla «a flote» es la de encima de un bloque de agua, libre y con sitio para ir sentado.
 */
class Moves(private val cellAt: CellAt, private val maxFall: Int = 3, private val ladderMax: Int = 0, private val boats: Boolean = false) {
	/** Recibe cada movimiento posible: la casilla a la que lleva, su coste, lo que rompe y la escalera que pone. */
	fun interface Sink {
		fun offer(x: Int, y: Int, z: Int, cost: Double, breaks: List<Cell>, ladder: LadderMove?)
	}

	/** Altura a la que aterriza quien queda en (x, y, z) sin suelo. `null` si caería demasiado o en agua. */
	fun landing(x: Int, y: Int, z: Int): Int? {
		for (drop in 0..maxFall) {
			val below = cellAt.at(x, y - drop - 1, z)
			if (below.ground) return y - drop
			if (below.cost != 0.0) return null
		}
		return null
	}

	/** Casilla donde cabe una escalera: libre del todo, sin romper nada. */
	private fun fits(c: RouteCell) = c.cost == 0.0 && !c.ground

	/** La pared para la casilla: primero la de detrás (bx, bz), si no cualquier otra; antes una que no arda. */
	private fun wallFor(x: Int, y: Int, z: Int, bx: Int, bz: Int): IntArray? {
		var fallback: IntArray? = null
		for (k in -1 until DIRECTIONS.size) {
			val w = if (k < 0) intArrayOf(bx, bz) else DIRECTIONS[k]
			if (k >= 0 && w[0] == bx && w[1] == bz) continue
			val c = cellAt.at(x + w[0], y, z + w[1])
			if (!holdsLadder(c)) continue
			if (!c.flammable) return w
			if (fallback == null) fallback = w
		}
		return fallback
	}

	private fun burnCost(cells: List<LadderCell>): Double =
		LADDER_FLAMMABLE_COST * cells.count { cellAt.at(it.x - it.dx, it.y, it.z - it.dz).flammable }

	/**
	 * Bajar por una escalera puesta en la columna (cx, cz), desde quien está en el borde a la altura `y`. Cada casilla
	 * se apoya en la pared que tenga. `null` si no llega al suelo, termina en agua o le falta pared.
	 */
	private fun ladderDown(cx: Int, y: Int, cz: Int, dx: Int, dz: Int): Pair<Int, LadderMove>? {
		val cells = ArrayList<LadderCell>()
		for (yy in y - 1 downTo y - ladderMax) {
			if (!fits(cellAt.at(cx, yy, cz))) return null
			val wall = wallFor(cx, yy, cz, -dx, -dz) ?: return null
			cells.add(LadderCell(cx, yy, cz, -wall[0], -wall[1]))
			val below = cellAt.at(cx, yy - 1, cz)
			if (below.ground) return yy to LadderMove(up = false, cells = cells.reversed())
			if (below.cost != 0.0) return null
		}
		return null
	}

	/**
	 * Subir por una escalera puesta en la propia casilla (x, z), apoyada en la pared de delante (dx, dz), hasta salir
	 * por encima. Solo para paredes de 2 o más: un bloque se sube de un salto.
	 */
	private fun ladderUp(x: Int, y: Int, z: Int, dx: Int, dz: Int): Pair<Cell, LadderMove>? {
		val cells = ArrayList<LadderCell>()
		for (top in y until y + ladderMax) {
			if (!holdsLadder(cellAt.at(x + dx, top, z + dz)) || !fits(cellAt.at(x, top, z)) || !fits(cellAt.at(x, top + 1, z))) return null
			cells.add(LadderCell(x, top, z, -dx, -dz))
			if (fits(cellAt.at(x + dx, top + 1, z + dz)) && fits(cellAt.at(x + dx, top + 2, z + dz))) {
				if (top == y || !fits(cellAt.at(x, top + 2, z))) return null
				return Cell(x + dx, top + 1, z + dz) to LadderMove(up = true, cells = cells)
			}
		}
		return null
	}

	/** Libre del todo: ni bloque ni agua. */
	private fun clear(c: RouteCell) = c.cost == 0.0 && !c.ground && !c.water

	/**
	 * (x, y, z) está a flote: encima de agua, libre y con sitio para ir sentado en el barco. Y sin agua más alta a 2
	 * casillas o menos: si el barco roza un bloque de agua que sobresale del lago (un manantial suelto, agua corriente
	 * encima) se hunde, que para el juego va «bajo el agua» (`AbstractBoat.floatBoat`). Mide casi bloque y medio y no
	 * va por el centro exacto de cada casilla: con una casilla de margen lo rozaba en Old Fallen Castle.
	 */
	fun afloat(x: Int, y: Int, z: Int): Boolean {
		if (!cellAt.at(x, y - 1, z).water || !clear(cellAt.at(x, y, z)) || !clear(cellAt.at(x, y + 1, z))) return false
		// Y que quepa el barco, que mide 1,375 de ancho: no entre dos orillas a 1 bloque (un canal estrecho, un hueco
		// entre pilares). Pegado a una sola orilla sí cabe: se aparta hacia el agua dentro de su casilla.
		if (shut(x - 1, y, z) && shut(x + 1, y, z)) return false
		if (shut(x, y, z - 1) && shut(x, y, z + 1)) return false
		for (dx in -RAISED_WATER_MARGIN..RAISED_WATER_MARGIN) for (dz in -RAISED_WATER_MARGIN..RAISED_WATER_MARGIN) {
			if ((dx != 0 || dz != 0) && cellAt.at(x + dx, y, z + dz).water) return false
		}
		return true
	}

	/** En (x, y, z) no cabe el casco de un barco: no hay agua debajo, o algo ocupa la casilla. */
	private fun shut(x: Int, y: Int, z: Int): Boolean = !cellAt.at(x, y - 1, z).water || !clear(cellAt.at(x, y, z))

	/**
	 * Lo que hay que picar sobre la cabeza para caber de pie en (x, y, z) con su capa fina (`Surface.fits`): nada, el bloque
	 * de la tercera casilla, o nulo si no se puede quitar (revisión de cierre de la Fase 7: la nieve gruesa bajo un techo).
	 */
	private fun overHead(x: Int, y: Int, z: Int): List<Cell>? {
		val feet = cellAt.at(x, y, z)
		if (Surface.fits(feet) { clear(cellAt.at(x, y + 2, z)) }) return emptyList()
		val over = cellAt.at(x, y + 2, z)
		return if (over.cost.isFinite() && over.cost > 0) listOf(Cell(x, y + 2, z)) else null
	}

	private fun overCost(over: List<Cell>): Double = over.sumOf { cellAt.at(it.x, it.y, it.z).cost }

	/** Se puede estar de pie en (x, y, z) sin quitar nada: suelo debajo y sitio para el cuerpo. */
	private fun standable(x: Int, y: Int, z: Int): Boolean =
		cellAt.at(x, y - 1, z).ground && clear(cellAt.at(x, y, z)) && clear(cellAt.at(x, y + 1, z)) &&
			Surface.fits(cellAt.at(x, y, z)) { clear(cellAt.at(x, y + 2, z)) }

	/**
	 * Desde una casilla a flote: remar a la de al lado, o desembarcar en la orilla de al lado si está a su altura (el
	 * suelo de la orilla, al nivel del agua). Es donde el juego sabe bajar al pasajero junto al barco
	 * (`AbstractBoat.getDismountLocationForPassenger`); en una orilla un bloque más alta lo deja encima del barco, y saltar
	 * desde ahí acababa a menudo en el agua (docs/planes/barcos.md).
	 */
	private fun expandAfloat(x: Int, y: Int, z: Int, sink: Sink) {
		for (d in DIRECTIONS) {
			val nx = x + d[0]
			val nz = z + d[1]
			if (afloat(nx, y, nz)) sink.offer(nx, y, nz, ROW_COST, emptyList(), null)
			else if (standable(nx, y, nz)) sink.offer(nx, y, nz, LANDING_COST, emptyList(), null)
		}
	}

	/** Ofrece a `sink` cada movimiento posible desde (x, y, z), en un orden fijo. */
	fun expand(x: Int, y: Int, z: Int, sink: Sink) {
		if (boats && cellAt.at(x, y - 1, z).water) {
			if (afloat(x, y, z)) expandAfloat(x, y, z, sink)
			return
		}
		val headroom = cellAt.at(x, y + 2, z)

		for (d in DIRECTIONS) {
			val dx = d[0]
			val dz = d[1]
			val nx = x + dx
			val nz = z + dz
			val feet = cellAt.at(nx, y, nz)
			val head = cellAt.at(nx, y + 1, nz)

			// Al mismo nivel, o cayendo si no hay suelo.
			if (feet.cost.isFinite() && head.cost.isFinite()) {
				val land = landing(nx, y, nz)
				val over = land?.let { overHead(nx, it, nz) }
				if (land != null && over != null) {
					var breaks: List<Cell> = emptyList()
					if (head.cost > 0 || feet.cost > 0 || over.isNotEmpty()) {
						breaks = ArrayList<Cell>(3).also {
							if (head.cost > 0) it.add(Cell(nx, y + 1, nz))
							if (feet.cost > 0) it.add(Cell(nx, y, nz))
							it.addAll(over)
						}
					}
					// Sin picar nada, el paso tiene que poder darse de un salto (`Surface`); picando, el suelo cambia.
					if (breaks.isNotEmpty() || Surface.climbable(cellAt, x, y, z, nx, land, nz)) sink.offer(nx, land, nz, 1 + feet.cost + head.cost + overCost(over) + (y - land), breaks, null)
				}
			}

			// Un escalón: lo de delante se queda para pisarlo.
			if (feet.ground && !feet.climb && !feet.noStep && headroom.cost.isFinite()) {
				val upperFeet = head
				val upperHead = cellAt.at(nx, y + 2, nz)
				val over = overHead(nx, y + 1, nz)
				if (upperFeet.cost.isFinite() && upperHead.cost.isFinite() && over != null) {
					var breaks: List<Cell> = emptyList()
					if (headroom.cost > 0 || upperHead.cost > 0 || upperFeet.cost > 0 || over.isNotEmpty()) {
						breaks = ArrayList<Cell>(4).also {
							if (headroom.cost > 0) it.add(Cell(x, y + 2, z))
							if (upperHead.cost > 0) it.add(Cell(nx, y + 2, nz))
							if (upperFeet.cost > 0) it.add(Cell(nx, y + 1, nz))
							it.addAll(over)
						}
					}
					if (breaks.isNotEmpty() || Surface.climbable(cellAt, x, y, z, nx, y + 1, nz)) sink.offer(nx, y + 1, nz, STEP_UP_COST + headroom.cost + upperHead.cost + upperFeet.cost + overCost(over), breaks, null)
				}
			}

			// Embarcar: la casilla de al lado está a flote, a su nivel o un bloque más abajo (la orilla sobre el agua).
			if (boats) {
				for (ny in y downTo y - 1) {
					if (afloat(nx, ny, nz)) {
						sink.offer(nx, ny, nz, BOARD_COST, emptyList(), null)
						break
					}
					if (!clear(cellAt.at(nx, ny, nz))) break
				}
			}

			if (ladderMax > 0) {
				// Por una escalera puesta: hacia abajo, donde la caída es demasiado alta; hacia arriba, por una pared.
				if (fits(feet) && fits(head) && landing(nx, y, nz) == null) {
					ladderDown(nx, y, nz, dx, dz)?.let { (land, move) ->
						sink.offer(nx, land, nz, LADDER_COST + LADDER_COST_PER_BLOCK * (y - land) + burnCost(move.cells), emptyList(), move)
					}
				}
				if (holdsLadder(feet) && !fits(head)) {
					ladderUp(x, y, z, dx, dz)?.let { (exit, move) ->
						sink.offer(exit.x, exit.y, exit.z, LADDER_COST + LADDER_COST_PER_BLOCK * (exit.y - y) + burnCost(move.cells), emptyList(), move)
					}
				}
			}
		}

		// Por la escalera de mano, hacia arriba.
		if ((cellAt.at(x, y, z).climb || cellAt.at(x, y + 1, z).climb) && headroom.cost.isFinite()) {
			sink.offer(x, y + 1, z, 1 + headroom.cost, if (headroom.cost > 0) listOf(Cell(x, y + 2, z)) else emptyList(), null)
		}

		// Hacia abajo: por la escalera de mano, o abriendo el suelo que pisa.
		val floorCell = cellAt.at(x, y - 1, z)
		if (floorCell.climb) {
			sink.offer(x, y - 1, z, 1.0, emptyList(), null)
		} else if (floorCell.ground && floorCell.cost.isFinite()) {
			val land = landing(x, y - 1, z)
			if (land != null) sink.offer(x, land, z, 1 + floorCell.cost + (y - 1 - land), listOf(Cell(x, y - 1, z)), null)
		}
	}

	companion object {
		const val STEP_UP_COST = 1.5

		/** Poner una escalera cuesta como unos pasos de rodeo, más un poco por bloque: se prefiere andar si se puede. */
		const val LADDER_COST = 6.0
		const val LADDER_COST_PER_BLOCK = 1.5

		/** De más por cada escalón apoyado en algo que arde: antes una cara de piedra, pero la madera vale. */
		const val LADDER_FLAMMABLE_COST = 3.0

		/**
		 * Remar una casilla. Del barco del juego: 0,04 de empuje por tick y un roce en el agua de 0,9 dejan la velocidad
		 * en 0,36 bloques por tick (7,2 por segundo); andando, un invasor va a unos 4 (`LevelCells.TICKS_PER_STEP`).
		 * Remar cuesta lo que andar 0,55 casillas.
		 */
		const val ROW_COST = 0.55

		/** Casillas de margen entre el barco y el agua que sobresale del lago (`afloat`). */
		const val RAISED_WATER_MARGIN = 2

		/** Embarcar: sacar el barco, ponerlo en el agua y subir (o subir al de otro). Como unos pasos de rodeo. */
		const val BOARD_COST = 4.0

		/** Desembarcar: bajar del barco a la orilla. */
		const val LANDING_COST = 2.0

		private val DIRECTIONS = arrayOf(intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(0, 1), intArrayOf(0, -1))

		/** ¿Sostiene una escalera de mano? Un bloque entero que se pisa, que no es otra escalera ni una valla. */
		fun holdsLadder(c: RouteCell): Boolean = c.ground && c.cost != 0.0 && !c.climb && !c.noStep && !c.partial
	}
}
