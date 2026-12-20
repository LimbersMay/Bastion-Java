package dev.limbers.bastion.game

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.BaseZone
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.phys.AABB

/**
 * Los monstruos del juego en el castillo (docs/planes/intrusos.md), como `Intruders` de Bedrock
 * (`../Bastion/scripts/systems/intruders.ts`). Son intrusos los monstruos dentro de la zona de un lugar (`BaseZone`) y
 * los que han herido a un jugador hace menos de 30 s, estén donde estén. La lista va a la batalla (`Battle.intruders`) y
 * el director se los da a los aliados que no tienen ningún invasor al que atacar.
 */
class Intruders(private val level: ServerLevel, map: MapDef, private val battle: Battle) {
	/** La zona de cada lugar del mapa (docs/planes/lugares.md): una sola en los mapas de un castillo. */
	private val zones = BaseZone.ofSites(map).filterNotNull()

	/** La caja que envuelve cada zona, para buscar en ella. */
	private val boxes = zones.map { AABB(it.centerX - it.radius, it.minY, it.centerZ - it.radius, it.centerX + it.radius, it.maxY, it.centerZ + it.radius) }

	/** Monstruos que han herido a un jugador, y hasta qué tick de la partida siguen siendo intrusos. */
	private val threats = HashMap<Mob, Long>()

	/** Intrusos vistos en toda la partida (para las pruebas y el registro). */
	val seen = HashSet<Int>()

	/** Un monstruo ha herido a un jugador: es intruso durante 30 s. */
	fun hurtPlayer(mob: Mob, now: Long) {
		threats[mob] = now + BaseZone.THREAT_SECONDS * 20L
	}

	/** Una vez por segundo: la lista de intrusos de la batalla. */
	fun tick(now: Long) {
		val found = LinkedHashSet<Mob>()
		for ((zone, box) in zones.zip(boxes)) {
			for (mob in level.getEntitiesOfClass(Mob::class.java, box) { isMonster(it) }) if (zone.inside(mob.x, mob.y, mob.z)) found.add(mob)
		}
		threats.entries.removeIf { (mob, until) -> !mob.isAlive || mob.isRemoved || now > until }
		found.addAll(threats.keys)
		val fresh = found.filter { seen.add(it.id) }
		if (fresh.isNotEmpty()) Bastion.LOGGER.info("[bastion] Intrusos: ${fresh.joinToString { "${it.type.toShortString()} ${it.id} en ${it.blockPosition().toShortString()}" }}")
		battle.intruders = found.toList()
	}

	fun clear() {
		threats.clear()
		battle.intruders = emptyList()
	}

	companion object {
		/** Un monstruo del juego: lo que el juego marca como enemigo, vivo, salvo nuestras unidades. */
		fun isMonster(e: Any): Boolean = e is Mob && e is Enemy && e !is SiegeUnit && e.isAlive
	}
}
