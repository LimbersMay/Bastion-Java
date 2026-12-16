package dev.limbers.bastion.core.flow

import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.CellAt
import dev.limbers.bastion.core.route.Moves
import dev.limbers.bastion.core.route.RouteCell
import java.util.BitSet
import java.util.PriorityQueue
import kotlin.math.roundToInt

/**
 * El campo de flujo **de asalto**: como `FlowField`, la distancia de cada casilla a la meta y la flecha hacia ella,
 * pero contando como costes lo que un invasor puede hacer además de andar: **picar** lo que le dejan picar, **poner
 * una escalera de mano** y **trepar** por las que ya hay (docs/planes/escaleras-y-flujo.md). Los movimientos y sus
 * costes son los de las rutas individuales (`route.Moves`), así que el campo y `RoutePlanner` eligen igual.
 *
 * Se calcula en dos partes, las dos repartidas entre ticks ([step]):
 *
 * 1. **Explorar hacia delante** desde las fuentes ([addSource]: los puntos de salida de los invasores). De cada
 *    casilla salen sus movimientos, que se guardan como aristas. Solo se explora adonde un invasor puede llegar.
 * 2. **Resolver hacia atrás** desde la meta (Dijkstra sobre las aristas guardadas, sin leer el mundo). El resultado se
 *    publica entero en [field]; mientras tanto vale el anterior.
 *
 * **Por zonas:** cuando cambia un bloque ([invalidate]) no se empieza de cero. Se olvida esa casilla y se vuelven a
 * explorar solo las casillas cuyos movimientos podían leerla; después se resuelve otra vez, que es lo barato. Los
 * cambios que llegan a mitad de un cálculo se acumulan para el siguiente. Una puesta al día cuesta según las casillas
 * exploradas y sus pasos, no según el tamaño de la zona: no reserva ni recorre nada del tamaño de la caja.
 *
 * **El campo publicado ([field]) solo vale hasta la siguiente publicación:** hay dos, que se alternan, y el que deja de
 * estar publicado se reescribe en el cálculo siguiente. Quien lo usa lo pide cada vez; no se guarda de un tick a otro.
 *
 * Los costes se guardan en **medios pasos** (enteros): andar 2, subir un escalón 3.
 *
 * @param ladders altura máxima de las escaleras que se pueden poner; 0, ninguna (solo se trepa por las ya puestas).
 * @param boats si se cruza el agua en barco (embarcar, remar, desembarcar: `Moves`). Esos pasos no son especiales:
 *   los da `BoatGoal`, que reconoce las casillas a flote por el agua de debajo.
 */
class FlowGraph(
	val box: Box,
	goals: Collection<Cell>,
	private val cellAt: CellAt,
	private val maxFall: Int = 3,
	private val ladders: Int = 0,
	boats: Boolean = false,
) {
	private val size = box.sizeX * box.sizeY * box.sizeZ

	private fun index(x: Int, y: Int, z: Int) = ((x - box.minX) * box.sizeY + (y - box.minY)) * box.sizeZ + (z - box.minZ)

	/** Lectura del mundo, con caché: cada casilla se pregunta muchas veces. La caché dura hasta que la casilla cambia. */
	private val cache = arrayOfNulls<RouteCell>(size)
	private val cached = CellAt { x, y, z ->
		if (!box.contains(x, y, z)) cellAt.at(x, y, z)
		else {
			val i = index(x, y, z)
			cache[i] ?: cellAt.at(x, y, z).also { cache[i] = it }
		}
	}
	private val moves = Moves(cached, maxFall, ladders, boats)

	/** Aristas de cada casilla explorada: pares (casilla de destino, coste en medios pasos × 2 + 1 si es especial). */
	private val edges = arrayOfNulls<IntArray>(size)

	/** Casillas conocidas (exploradas o en cola), en el orden en que se conocieron: su posición aquí es su número. */
	private var nodes = IntArray(1024)
	private var nodeCount = 0

	/** El número de cada casilla conocida; -1, desconocida. */
	private val idOf = IntArray(size) { -1 }

	/** Casillas por explorar (una pila: el orden no cambia el resultado). */
	private var pending = IntArray(1024)
	private var pendingCount = 0

	/** Hay aristas nuevas o cambiadas que el campo publicado no recoge. */
	private var dirty = false
	private var solver: Solver? = null
	private val buffer = ArrayList<Int>(16)

	/** Un campo con sus tablas, para poder reescribirlo. */
	private class Buffer(box: Box, size: Int) {
		val dist = IntArray(size) { -1 }
		val next = IntArray(size) { -1 }
		val special = BitSet(size)
		val field = FlowField(box, dist, next, special)
	}

	/** El campo publicado y el de reserva, que se reescribe en el siguiente cálculo y entonces se alternan. */
	private var front = Buffer(box, size)
	private var back: Buffer? = null

	/** El último campo terminado. Vacío hasta que acaba el primer cálculo. Solo vale hasta la siguiente publicación. */
	val field: FlowField get() = front.field

	/** Cuántos campos se han publicado: sube cada vez que [field] cambia. */
	var version = 0
		private set

	/** Casillas exploradas y aristas guardadas, para medir. */
	val explored: Int get() = (0 until nodeCount).count { edges[nodes[it]] != null }
	val edgeCount: Int get() = (0 until nodeCount).sumOf { (edges[nodes[it]]?.size ?: 0) / 2 }

	/** No queda nada por explorar ni por resolver: [field] está al día. */
	val idle: Boolean get() = pendingCount == 0 && solver == null && !dirty

	/** Las metas, como números de casilla. Siempre son casillas conocidas: desde ellas también se explora. */
	private val goals: IntArray = goals.filter { box.contains(it.x, it.y, it.z) }.map { index(it.x, it.y, it.z) }.distinct().toIntArray().also { for (g in it) learn(g) }

	private fun push(i: Int) {
		if (pendingCount == pending.size) pending = pending.copyOf(pending.size * 2)
		pending[pendingCount++] = i
	}

	private fun learn(i: Int) {
		if (idOf[i] >= 0) return
		if (nodeCount == nodes.size) nodes = nodes.copyOf(nodes.size * 2)
		idOf[i] = nodeCount
		nodes[nodeCount++] = i
		push(i)
	}

	/**
	 * Una casilla desde la que hay que saber llegar a la meta (donde nace o está un invasor). Fuera de la zona no hace
	 * nada. Si ya se conocía, tampoco.
	 */
	fun addSource(x: Int, y: Int, z: Int) {
		if (box.contains(x, y, z)) learn(index(x, y, z))
	}

	/**
	 * Ha cambiado el bloque de (x, y, z) (roto, puesto, una escalera): se vuelve a leer, con sus 6 vecinos, y se vuelven
	 * a explorar las casillas cuyos movimientos podían mirarlos.
	 *
	 * Los vecinos también, porque en el juego un bloque que cambia arrastra a los que dependen de él: al romper el
	 * bloque en que se apoya una escalera de mano, sus tramos caen en ese mismo tick.
	 *
	 * Un movimiento mira como mucho a 2 casillas en horizontal (la pared en que se apoya la escalera de la columna de al
	 * lado) y, en vertical, lo que alcanza una escalera o una caída; con el vecino, una más en cada sentido.
	 */
	fun invalidate(x: Int, y: Int, z: Int) {
		forget(x, y, z)
		forget(x + 1, y, z); forget(x - 1, y, z)
		forget(x, y + 1, z); forget(x, y - 1, z)
		forget(x, y, z + 1); forget(x, y, z - 1)
		val below = ladders + 3
		val above = maxOf(ladders, maxFall) + 3
		for (dx in -3..3) for (dz in -3..3) {
			if (kotlin.math.abs(dx) + kotlin.math.abs(dz) > 3) continue
			val cx = x + dx
			val cz = z + dz
			if (cx < box.minX || cx > box.maxX || cz < box.minZ || cz > box.maxZ) continue
			for (cy in maxOf(y - below, box.minY)..minOf(y + above, box.maxY)) {
				val i = index(cx, cy, cz)
				if (edges[i] == null) continue
				edges[i] = null
				push(i)
				dirty = true
			}
		}
	}

	private fun forget(x: Int, y: Int, z: Int) {
		if (box.contains(x, y, z)) cache[index(x, y, z)] = null
	}

	private fun expand(i: Int) {
		if (edges[i] != null) return
		val z = i % box.sizeZ + box.minZ
		val rest = i / box.sizeZ
		val y = rest % box.sizeY + box.minY
		val x = rest / box.sizeY + box.minX
		buffer.clear()
		moves.expand(x, y, z) sink@{ tx, ty, tz, cost, breaks, ladder ->
			if (!box.contains(tx, ty, tz)) return@sink
			val to = index(tx, ty, tz)
			val special = breaks.isNotEmpty() || ladder != null || (tx == x && tz == z)
			val halfSteps = (cost * 2).roundToInt().coerceIn(1, MAX_COST)
			buffer.add(to)
			buffer.add(halfSteps * 2 + if (special) 1 else 0)
			learn(to)
		}
		edges[i] = buffer.toIntArray()
		dirty = true
	}

	/**
	 * Avanza el cálculo: como mucho `budget` casillas (exploradas o resueltas). Devuelve si [field] está al día.
	 */
	fun step(budget: Int): Boolean {
		var left = budget
		// Un cálculo empezado se termina antes de explorar más: si no, con cambios continuos no se publicaría nunca.
		solver?.let { s ->
			left = s.step(left)
			if (!s.done) return false
			publish(s)
			solver = null
		}
		while (left > 0 && pendingCount > 0) {
			expand(pending[--pendingCount])
			left--
		}
		if (pendingCount > 0) return false
		if (!dirty) return true
		dirty = false
		solver = Solver()
		return false
	}

	/** Vuelca el resultado en el campo de reserva y lo publica; el que estaba publicado pasa a ser el de reserva. */
	private fun publish(s: Solver) {
		val target = back ?: Buffer(box, size)
		for (id in 0 until s.count) {
			val cell = nodes[id]
			target.dist[cell] = s.dist[id]
			target.next[cell] = if (s.next[id] >= 0) nodes[s.next[id]] else -1
			target.special.set(cell, s.special[id])
		}
		// Las casillas conocidas después de empezar el cálculo no tienen distancia aún: quedan como estaban en este
		// campo, y nunca se han escrito en ninguno de los dos (se conocieron después), así que valen -1.
		back = front
		front = target
		version++
	}

	/**
	 * Dijkstra hacia atrás desde la meta sobre una copia de las aristas (inversas) de ese momento. Todas sus tablas van
	 * por número de casilla conocida, no por posición en la caja: cuesta según lo explorado, no según la zona.
	 */
	private inner class Solver {
		/** Casillas conocidas al empezar: las que se conozcan después entran en el cálculo siguiente. */
		val count = nodeCount
		val dist = IntArray(count) { -1 }
		val next = IntArray(count) { -1 }
		val special = BooleanArray(count)

		/** Aristas inversas en formato compacto: las que llegan a la casilla `b` están en start[b] until start[b + 1]. */
		private val start = IntArray(count + 1)
		private val from: IntArray
		private val weight: IntArray

		/** Cola con (distancia << 32 | número). */
		private val open = PriorityQueue<Long>()

		val done: Boolean get() = open.isEmpty()

		init {
			var total = 0
			for (a in 0 until count) {
				val e = edges[nodes[a]] ?: continue
				var j = 0
				while (j < e.size) {
					start[idOf[e[j]] + 1]++
					j += 2
				}
				total += e.size / 2
			}
			for (b in 0 until count) start[b + 1] += start[b]
			from = IntArray(total)
			weight = IntArray(total)
			val cursor = start.copyOf(count)
			for (a in 0 until count) {
				val e = edges[nodes[a]] ?: continue
				var j = 0
				while (j < e.size) {
					val slot = cursor[idOf[e[j]]]++
					from[slot] = a
					weight[slot] = e[j + 1]
					j += 2
				}
			}
			for (g in goals) {
				val id = idOf[g]
				dist[id] = 0
				open.add(id.toLong())
			}
		}

		/** Resuelve hasta gastar `budget` extracciones de la cola (también las ya superadas); devuelve lo que sobra. */
		fun step(budget: Int): Int {
			var left = budget
			while (left > 0 && open.isNotEmpty()) {
				left--
				val item = open.poll()
				val b = (item and 0xFFFFFFFFL).toInt()
				val d = (item ushr 32).toInt()
				if (d != dist[b]) continue // versión antigua en la cola
				for (slot in start[b] until start[b + 1]) {
					val a = from[slot]
					val w = weight[slot]
					val sum = d.toLong() + (w ushr 1)
					// Más lejos de lo que cabe en la tabla: como si no se llegara.
					if (sum > MAX_DISTANCE) continue
					val nd = sum.toInt()
					if (dist[a] in 0..nd) continue
					dist[a] = nd
					next[a] = b
					special[a] = w and 1 == 1
					open.add((sum shl 32) or a.toLong())
				}
			}
			return left
		}
	}

	companion object {
		/** Tope del coste de un movimiento, en medios pasos: evita desbordes con bloques durísimos. */
		const val MAX_COST = 1_000_000

		/** Tope de la distancia a la meta, en medios pasos: por encima, la casilla cuenta como sin camino. */
		const val MAX_DISTANCE = 1_000_000_000L

		/** Calcula el campo de una vez (para las pruebas y las escenas). */
		fun compute(box: Box, goals: Collection<Cell>, sources: Collection<Cell>, cellAt: CellAt, maxFall: Int = 3, ladders: Int = 0): FlowField =
			FlowGraph(box, goals, cellAt, maxFall, ladders).also { g ->
				for (s in sources) g.addSource(s.x, s.y, s.z)
				while (!g.step(Int.MAX_VALUE)) { /* hasta terminar */ }
			}.field
	}
}
