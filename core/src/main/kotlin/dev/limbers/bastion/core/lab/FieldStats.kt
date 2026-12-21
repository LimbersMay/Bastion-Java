package dev.limbers.bastion.core.lab

import kotlin.math.abs
import kotlin.math.hypot

/** Una unidad en una muestra de la pelea en campo abierto: su bando y dónde está. */
data class FieldUnit(val id: Int, val ally: Boolean, val x: Double, val y: Double, val z: Double)

/**
 * Las cifras de la «bolita» en campo abierto (docs/planes/bolita.md), las mismas que mide Bedrock en
 * `tools/lab/field.ts` para poder compararlas:
 * - **Vecinos**: cuántas unidades (de los dos bandos) hay a [NEIGHBOR] bloques en plano de cada una que pelea. «Pelea»
 *   quien ha recibido un golpe en los últimos [HIT_WINDOW] ticks. Una pelea en línea da 3-5; una bola, 7 u 8.
 * - **Rodeados**: de las unidades con algún enemigo a [REACH] bloques (y a 1,5 de altura), cuántas tienen 5 o más.
 * - **Golpeadores**: de media, cuántos enemigos distintos le han pegado en la ventana a cada una que pelea.
 * - **Bajo ataque**: qué parte de las unidades pelea en cada muestra.
 * Se muestrea una vez por segundo, como en Bedrock.
 */
class FieldStats {
	/** Quién ha pegado a quién y cuándo: objetivo → (atacante → tick). */
	private val hits = HashMap<Int, HashMap<Int, Long>>()

	var samples = 0
		private set
	var hitCount = 0
		private set
	private var seen = 0
	private var engaged = 0
	private var attackers = 0
	private var crowdSeen = 0
	private var crowdTotal = 0
	private var crowd5 = 0
	private var neighborSeen = 0
	private var neighborTotal = 0

	/** Un golpe cuerpo a cuerpo de `by` a `target` en el tick `tick`. */
	fun hit(target: Int, by: Int, tick: Long) {
		hitCount++
		hits.getOrPut(target) { HashMap() }[by] = tick
	}

	/** Una muestra con las unidades vivas en el tick `now`. */
	fun sample(units: List<FieldUnit>, now: Long) {
		samples++
		val fighting = ArrayList<FieldUnit>()
		for (t in units) {
			val near = units.count { it.ally != t.ally && flat(it, t) <= REACH && abs(it.y - t.y) <= 1.5 }
			if (near > 0) {
				crowdSeen++
				crowdTotal += near
				if (near >= 5) crowd5++
			}
			val n = hits[t.id]?.values?.count { now - it <= HIT_WINDOW } ?: 0
			seen++
			if (n > 0) {
				engaged++
				attackers += n
				fighting.add(t)
			}
		}
		for (t in fighting) {
			neighborSeen++
			neighborTotal += units.count { it !== t && flat(it, t) <= NEIGHBOR }
		}
	}

	/** Vecinos a [NEIGHBOR] bloques de quien pelea, de media. */
	val neighbors: Double get() = neighborTotal.toDouble() / maxOf(neighborSeen, 1)

	/** Parte (0-1) de las unidades con enemigos al alcance que tienen 5 o más. */
	val crowded: Double get() = crowd5.toDouble() / maxOf(crowdSeen, 1)

	/** Enemigos al alcance, de media, de quien tiene alguno. */
	val crowd: Double get() = crowdTotal.toDouble() / maxOf(crowdSeen, 1)

	/** Enemigos distintos que le han pegado en la ventana, de media, a quien pelea. */
	val hitters: Double get() = attackers.toDouble() / maxOf(engaged, 1)

	/** Parte (0-1) de las unidades que pelean en cada muestra. */
	val underAttack: Double get() = engaged.toDouble() / maxOf(seen, 1)

	/** La línea del informe, con los nombres de Bedrock. */
	fun summary(): String = "golpeadores por objetivo %.2f | bajo ataque %.0f%% | enemigos alrededor %.2f, 5 o más %.0f%% | vecinos a 3 bloques de quien pelea %.2f | golpes %d"
		.format(hitters, underAttack * 100, crowd, crowded * 100, neighbors, hitCount)

	companion object {
		/** Alcance del golpe cuerpo a cuerpo, el de Bedrock. */
		const val REACH = 2.4

		/** Radio para contar vecinos. */
		const val NEIGHBOR = 3.0

		/** Un golpe cuenta como pelea durante tantos ticks (3 s). */
		const val HIT_WINDOW = 60L

		private fun flat(a: FieldUnit, b: FieldUnit) = hypot(a.x - b.x, a.z - b.z)
	}
}
