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
 * Las órdenes del jugador a todos los aliados (docs/planes/ordenes-y-cuerno.md), como `AllyOrders` de Bedrock
 * (`../Bastion/scripts/systems/orders.ts`):
 * - Retirada: cada uno corre a su puesto sin pararse a pelear (`FallBackGoal`) y, al llegar, lo defiende. Su puesto es
 *   el de ahora: el replegado por la moral vuelve a su casilla del patio o de la torre, no a la puerta.
 * - Al ataque: los aliados cuerpo a cuerpo salen a por el invasor más cercano al que se llegue andando, esté donde esté
 *   (`Defender.hunting`); sin ninguno, esperan junto a la puerta, por dentro. Los arqueros y los pirómanos siguen en sus
 *   puestos altos. Dura hasta la retirada o el fin de la oleada.
 * Los escoltas del cuerno no obedecen: van con su jugador y, al terminar, retoman la orden vigente (`resume`).
 */
class AllyOrders(
	private val map: MapDef,
	private val battle: Battle,
	/** Si en esa casilla cabe alguien de pie (seca, con suelo y sitio para el cuerpo). */
	private val standable: (BlockPos) -> Boolean,
) {
	var order = Order.DEFEND
		private set

	/** Tick (de la partida) de la última orden: como mucho una cada [COOLDOWN_TICKS]. */
	private var lastOrder = -COOLDOWN_TICKS

	/** Los que obedecen: cuerpo a cuerpo, vivos y sin escoltar a nadie. */
	private fun followers(): List<Defender> = battle.defenders.filter { it.isAlive && it.unit.ranged == null && it.escort == null }

	/** ¿Se puede dar otra orden ya? Si sí, cuenta esta. */
	fun ready(now: Long): Boolean {
		if (now - lastOrder < COOLDOWN_TICKS) return false
		lastOrder = now
		return true
	}

	/** La retirada: todos a su puesto, corriendo. Devuelve a cuántos llega. */
	fun retreat(): Int {
		order = Order.DEFEND
		var count = 0
		for (d in followers()) {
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
			d.fallBackStart = d.tickCount
			d.target = null
		}
		Bastion.LOGGER.info("[bastion] Orden: retirada, $count aliados a sus puestos")
		return count
	}

	/** Al ataque: salen los cuerpo a cuerpo. Devuelve a cuántos llega. */
	fun sortie(): Int {
		order = Order.SORTIE
		val all = followers()
		for (d in all) hunt(d)
		Bastion.LOGGER.info("[bastion] Orden: al ataque, salen ${all.size} aliados")
		return all.size
	}

	/** Un refuerzo nuevo: con la orden de ataque, sale también (Bedrock, `deploy`). */
	fun deploy(d: Defender) {
		if (order == Order.SORTIE && d.unit.ranged == null) hunt(d)
	}

	/** Un escolta del cuerno vuelve a la orden vigente. */
	fun resume(d: Defender) {
		if (order == Order.SORTIE && d.unit.ranged == null) hunt(d)
	}

	/** Fin de la oleada: nadie sigue a la caza; vuelven andando a su puesto. Devuelve si había orden de ataque. */
	fun endWave(): Boolean {
		val was = order == Order.SORTIE
		for (d in battle.defenders) {
			d.hunting = false
			d.huntSpot = null
		}
		order = Order.DEFEND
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
		val point = map.sortiePoint ?: return null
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
