package dev.limbers.bastion.game

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.SpawnCells
import dev.limbers.bastion.core.orders.Order
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.ai.FallBackGoal
import net.minecraft.core.BlockPos

/**
 * Las órdenes del jugador a los aliados del lugar donde está, o a todos si no está en ninguno
 * (docs/planes/ordenes-y-cuerno.md, docs/planes/lugares.md), como `AllyOrders` de Bedrock
 * (`../Bastion/scripts/systems/orders.ts`):
 * - Retirada: cada uno corre a su puesto sin pararse a pelear (`FallBackGoal`) y, al llegar, lo defiende. Su puesto es
 *   el de ahora: el replegado por la moral vuelve a su casilla del patio o de la torre, no a la puerta.
 * - Al ataque: los aliados cuerpo a cuerpo salen a por el invasor más cercano al que se llegue andando, esté donde esté
 *   (`Defender.hunting`); sin ninguno, esperan junto a la puerta, por dentro. Los arqueros y los pirómanos siguen en sus
 *   puestos altos. Dura hasta la retirada o el fin de la oleada.
 * Los escoltas del cuerno no obedecen: van con su jugador y, al terminar, retoman la orden vigente (`resume`).
 */
class AllyOrders(
	map: MapDef,
	private val battle: Battle,
	/** Si en esa casilla cabe alguien de pie (seca, con suelo y sitio para el cuerpo). */
	private val standable: (BlockPos) -> Boolean,
) {
	private val sites = map.sites

	/** La orden vigente en cada lugar (Limbers, 2026-12-20: se dan al lugar donde está el jugador). */
	private val orders = Array(sites.size) { Order.DEFEND }

	/** Si en algún lugar se ha dado la orden de ataque. */
	val order: Order get() = if (orders.any { it == Order.SORTIE }) Order.SORTIE else Order.DEFEND

	private fun give(order: Order, site: Int?) = orders.indices.filter { site == null || it == site }.forEach { orders[it] = order }

	/** Tick (de la partida) de la última orden: como mucho una cada [COOLDOWN_TICKS]. */
	private var lastOrder = -COOLDOWN_TICKS

	/** Los que obedecen: cuerpo a cuerpo, vivos y sin escoltar a nadie; los del lugar `site` o, si es nulo, todos. */
	private fun followers(site: Int?): List<Defender> =
		battle.defenders.filter { it.isAlive && it.unit.ranged == null && it.escort == null && (site == null || it.site == site) }

	/** ¿Se puede dar otra orden ya? Si sí, cuenta esta. */
	fun ready(now: Long): Boolean {
		if (now - lastOrder < COOLDOWN_TICKS) return false
		lastOrder = now
		return true
	}

	/** La retirada: todos a su puesto, corriendo. Devuelve a cuántos llega. */
	fun retreat(site: Int? = null): Int {
		give(Order.DEFEND, site)
		var count = 0
		for (d in followers(site)) {
			d.hunting = false
			d.huntSpot = null
			d.via = null
			// Quien había salido con la guardia deja la salida y vuelve con los demás (la batalla lo apunta como de vuelta).
			d.sortieTarget = null
			count++
			if (d.fallBackTo != null) continue
			val p = d.post ?: continue
			if (d.distanceToSqr(p.x + 0.5, p.y.toDouble(), p.z + 0.5) <= FallBackGoal.ARRIVED * FallBackGoal.ARRIVED) continue
			d.fallBackTo = p
			d.fallBackLimit = FallBackGoal.MAX_TICKS
			d.fallBackStart = d.tickCount
			d.target = null
		}
		Bastion.LOGGER.info("[bastion] Orden: retirada${where(site)}, $count aliados a sus puestos")
		return count
	}

	/** Al ataque: salen los cuerpo a cuerpo. Devuelve a cuántos llega. */
	fun sortie(site: Int? = null): Int {
		give(Order.SORTIE, site)
		val all = followers(site)
		for (d in all) hunt(d)
		Bastion.LOGGER.info("[bastion] Orden: al ataque${where(site)}, salen ${all.size} aliados")
		return all.size
	}

	private fun where(site: Int?): String = if (site == null) "" else " en ${sites[site].name}"

	/** Un refuerzo nuevo: con la orden de ataque, sale también (Bedrock, `deploy`). */
	fun deploy(d: Defender) {
		if (orders[d.site] == Order.SORTIE && d.unit.ranged == null) hunt(d)
	}

	/** Un escolta del cuerno vuelve a la orden vigente. */
	fun resume(d: Defender) {
		if (orders[d.site] == Order.SORTIE && d.unit.ranged == null) hunt(d)
	}

	/** Fin de la oleada: nadie sigue a la caza; vuelven andando a su puesto. Devuelve si había orden de ataque. */
	fun endWave(): Boolean {
		val was = order == Order.SORTIE
		for (d in battle.defenders) {
			d.hunting = false
			d.huntSpot = null
		}
		give(Order.DEFEND, null)
		return was
	}

	/** Una línea en el registro cada 10 s de salida: cuántos cazan, cuántos tienen enemigo y cuántos esperan en su sitio. */
	fun report(now: Long) {
		if (order != Order.SORTIE || now % REPORT_TICKS != 0L) return
		val hunters = battle.defenders.filter { it.hunting }
		val fighting = hunters.count { it.target != null }
		val waiting = hunters.count { d -> d.target == null && (d.huntSpot ?: d.post)?.let { d.distanceToSqr(it.x + 0.5, it.y.toDouble(), it.z + 0.5) <= 4.0 } == true }
		Bastion.LOGGER.info("[bastion] Orden: al ataque, ${hunters.size} cazando: $fighting con enemigo, $waiting esperando en su sitio" +
			hunters.joinToString(prefix = " (", postfix = ")") { it.blockPosition().toShortString() })
	}

	private fun hunt(d: Defender) {
		d.sortieTarget = null
		// Quien corría a replegarse o a su puesto deja de hacerlo: la orden del jugador manda (Bedrock, `give`).
		d.fallBackTo = null
		d.via = null
		d.hunting = true
		d.huntSpot = waitSpot(d)
	}

	/**
	 * Una casilla libre para `d` junto al punto de salida del mapa (`SpawnCells`): libres son las que no tiene ningún otro
	 * aliado que siga cazando, así que la de un caído o la de quien ha dejado de cazar se vuelve a dar. Sin punto, nula
	 * (espera en su puesto).
	 */
	private fun waitSpot(d: Defender): BlockPos? {
		val point = sites[d.site].sortiePoint ?: return null
		val center = Cell(point.blockX, point.blockY, point.blockZ)
		val cells = SpawnCells()
		for (other in battle.defenders) if (other !== d && other.isAlive && other.hunting) other.huntSpot?.let { cells.reserve(Cell(it.x, it.y, it.z)) }
		val cell = cells.choose(center) { standable(BlockPos(it.x, it.y, it.z)) } ?: center
		return BlockPos(cell.x, cell.y, cell.z)
	}

	companion object {
		/** Una orden cada medio segundo como mucho (Bedrock, `ORDER_COOLDOWN_TICKS`). */
		const val COOLDOWN_TICKS = 10L

		/** Cada cuánto se apunta cómo va la salida (10 s). */
		const val REPORT_TICKS = 200L
	}
}
