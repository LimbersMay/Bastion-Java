package dev.limbers.bastion.core.orders

import java.util.UUID

/** La orden vigente a los aliados (docs/planes/ordenes-y-cuerno.md). La retirada lleva a `DEFEND`. */
enum class Order { DEFEND, SORTIE }

/**
 * Las escoltas de los jugadores (docs/planes/ordenes-y-cuerno.md), como `Rescue` de Bedrock
 * (`../Bastion/scripts/systems/rescue.ts`), sin el mundo: quién acompaña a quién, si vino por el cuerno automático (se
 * va cuando el jugador queda libre) o por el de la mano (se queda hasta el fin de la oleada), y las pausas de cada
 * jugador. Las revisiones son de una por segundo. El pegamento (`game.HornEscorts`) aplica lo que devuelve.
 */
class Escorts(
	private val auto: RescueOptions = Rescue.DEFAULTS,
	private val horn: RescueOptions = Rescue.HORN,
) {
	/** Quienes acompañan a un jugador (por identificador; `true` si vino por el cuerno automático) y su rescate automático. */
	private class Group {
		val members = LinkedHashMap<Int, Boolean>()

		/** Segundos que lleva el rescate automático en curso; nulo, ninguno. */
		var auto: Int? = null
	}

	private val groups = HashMap<UUID, Group>()

	/** Revisiones que le faltan a cada jugador para volver a pedir ayuda, por forma. */
	private val autoCooldown = HashMap<UUID, Int>()
	private val hornCooldown = HashMap<UUID, Int>()

	/** ¿Acompaña a algún jugador? */
	fun isEscort(id: Int): Boolean = groups.values.any { id in it.members }

	/** Los que acompañan a ese jugador. */
	fun membersOf(player: UUID): Set<Int> = groups[player]?.members?.keys?.toSet().orEmpty()

	/** Lo que pasa al tocar el cuerno en la mano. */
	sealed interface Call {
		/** Agachado: se despide a la escolta. */
		data class Dismissed(val ids: List<Int>) : Call

		/** Agachado, sin escolta que despedir. */
		data object NothingToDismiss : Call

		/** Ya tiene los 4. */
		data object Full : Call

		/** Aún no puede volver a tocarlo. */
		data class Cooldown(val seconds: Int) : Call

		/** Nadie libre: no se gasta el cuerno. */
		data object Nobody : Call

		/** Acuden `ids`; `refill`, si completan una escolta que ya tenía. */
		data class Called(val ids: List<Int>, val refill: Boolean) : Call
	}

	/**
	 * El jugador toca el cuerno de la mano: llama a su escolta, la completa o, agachado, la despide. `alive` dice qué
	 * aliados siguen en pie.
	 */
	fun call(player: UUID, at: Point, sneaking: Boolean, candidates: List<RescueCandidate>, alive: (Int) -> Boolean): Call {
		groups[player]?.let { prune(player, it, alive) }
		val escort = groups[player]?.members?.filterValues { !it }?.keys?.toList().orEmpty()
		if (sneaking) {
			if (escort.isEmpty()) return Call.NothingToDismiss
			release(player, escort)
			return Call.Dismissed(escort)
		}
		val missing = horn.count - escort.size
		if (missing <= 0) return Call.Full
		hornCooldown[player]?.let { return Call.Cooldown(it) }
		val ids = enlist(player, at, candidates, horn, missing, temporary = false)
		if (ids.isEmpty()) return Call.Nobody
		hornCooldown[player] = horn.cooldown
		return Call.Called(ids, refill = escort.isNotEmpty())
	}

	/** Lo que ha pasado en una revisión. */
	data class Tick(
		/** Los que vuelven a lo suyo, por jugador: el jugador se ha ido o su rescate automático ha terminado. */
		val released: Map<UUID, List<Int>>,
		/** Los rescates automáticos que empiezan, con quién acude (vacío: nadie libre). */
		val rescues: Map<UUID, List<Int>>,
	)

	/**
	 * Revisión de cada segundo. `players`: los jugadores que pueden recibir ayuda (en supervivencia, vivos, en la
	 * partida), con dónde están. `invaders`: dónde están los invasores. `candidates`: los aliados que pueden acudir.
	 */
	fun tick(players: Map<UUID, Point>, invaders: List<Point>, candidates: List<RescueCandidate>, alive: (Int) -> Boolean): Tick {
		for (cooldown in listOf(autoCooldown, hornCooldown)) {
			val it = cooldown.entries.iterator()
			while (it.hasNext()) {
				val e = it.next()
				if (e.value <= 1) it.remove() else e.setValue(e.value - 1)
			}
		}
		val released = HashMap<UUID, List<Int>>()
		for ((player, group) in groups.entries.toList()) {
			val at = players[player]
			if (at == null) {
				// Se ha ido, ha muerto o ha pasado a creativo.
				released[player] = group.members.keys.toList()
				groups.remove(player)
				continue
			}
			prune(player, group, alive)
			val elapsed = group.auto?.plus(1)
			if (elapsed != null) {
				group.auto = elapsed
				if (Rescue.rescueOver(at, invaders, elapsed, auto)) {
					group.auto = null
					val temporary = group.members.filterValues { it }.keys.toList()
					if (temporary.isNotEmpty()) released[player] = temporary
					release(player, temporary)
				}
			}
		}
		val rescues = HashMap<UUID, List<Int>>()
		for ((player, at) in players) {
			if (groups[player]?.auto != null || player in autoCooldown) continue
			if (!Rescue.isSurrounded(at, invaders, auto)) continue
			autoCooldown[player] = auto.cooldown
			val ids = enlist(player, at, candidates, auto, auto.count, temporary = true)
			if (ids.isNotEmpty()) groups.getValue(player).auto = 0
			rescues[player] = ids
		}
		return Tick(released, rescues)
	}

	/** Fin de la oleada: todos vuelven a lo suyo. Devuelve, por jugador, quiénes y si tenía escolta del cuerno de la mano. */
	fun dismissAll(): Map<UUID, Pair<List<Int>, Boolean>> {
		val all = groups.mapValues { (_, g) -> g.members.keys.toList() to g.members.values.any { !it } }
		groups.clear()
		autoCooldown.clear()
		hornCooldown.clear()
		return all
	}

	/** Suma a la compañía del jugador hasta `count` aliados libres. Devuelve quiénes. */
	private fun enlist(player: UUID, at: Point, candidates: List<RescueCandidate>, options: RescueOptions, count: Int, temporary: Boolean): List<Int> {
		val free = candidates.filter { !isEscort(it.id) }
		val ids = Rescue.pickRescuers(at, free, options.copy(count = count))
		if (ids.isEmpty()) return ids
		val group = groups.getOrPut(player) { Group() }
		for (id in ids) group.members[id] = temporary
		return ids
	}

	/** Quita a `ids` de la compañía del jugador; sin nadie más, la compañía se deshace. */
	private fun release(player: UUID, ids: List<Int>) {
		val group = groups[player] ?: return
		for (id in ids) group.members.remove(id)
		if (group.members.isEmpty()) groups.remove(player)
	}

	/** Quita a los caídos. */
	private fun prune(player: UUID, group: Group, alive: (Int) -> Boolean) {
		group.members.keys.removeIf { !alive(it) }
		if (group.members.isEmpty()) groups.remove(player)
	}
}
