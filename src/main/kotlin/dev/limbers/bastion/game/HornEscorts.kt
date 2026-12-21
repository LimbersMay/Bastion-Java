package dev.limbers.bastion.game

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.orders.EscortMode
import dev.limbers.bastion.core.orders.Escorts
import dev.limbers.bastion.core.orders.Point
import dev.limbers.bastion.core.orders.Rescue
import dev.limbers.bastion.core.orders.RescueCandidate
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.unit.Defender
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player

/**
 * El cuerno de rescate en la partida (docs/planes/ordenes-y-cuerno.md), como `Rescue` de Bedrock
 * (`../Bastion/scripts/systems/rescue.ts`). La cuenta es de `core.orders.Escorts`; aquí se le dan los jugadores, los
 * invasores y los aliados libres, y se aplica lo que decide: marcar a los escoltas (`Defender.escort`, que siguen
 * `EscortGoal` y `GuardPostMeleeGoal`), avisar por el chat y, al terminar, devolverlos a la orden vigente.
 */
class HornEscorts(
	private val level: ServerLevel,
	private val map: MapDef,
	private val battle: Battle,
	private val orders: AllyOrders,
	private val lines: DefenseLines,
) {
	private val escorts = Escorts()

	/** Escoltas llamados en toda la partida (para las pruebas y el registro). */
	var called = 0
		private set

	private fun point(e: Entity) = Point(e.x, e.y, e.z)

	private fun defender(id: Int): Defender? = battle.defenders.firstOrNull { it.id == id }

	private fun alive(id: Int): Boolean = defender(id)?.isAlive == true

	/**
	 * Solo para las pruebas: el jugador simulado del juego en el mundo (`makeMockServerPlayerInLevel`) siempre dice estar en
	 * creativo, y así cuenta igual.
	 */
	var helpsCreative = false

	/** Puede recibir ayuda: vivo, en supervivencia o aventura (como en Bedrock), y dentro del mapa. */
	private fun eligible(p: Player): Boolean =
		p.isAlive && !p.isSpectator && (helpsCreative || !p.isCreative) && map.area.contains(Pos(p.x, p.y, p.z))

	/**
	 * Aliados que pueden acudir: cuerpo a cuerpo, vivos, sin escoltar ya a nadie, sin reparar, sin salir con la guardia,
	 * sin correr, sin replegarse por la moral (Bedrock: solo los del campo), fuera del agua y sin un invasor a 6 bloques
	 * (no se les saca de su pelea).
	 */
	private fun candidates(): List<RescueCandidate> = battle.defenders
		.filter {
			it.isAlive && it.unit.ranged == null && it.escort == null && it.repair == null && it.sortieTarget == null &&
				it.fallBackTo == null && it.layer == Layer.FIELD && !it.isInWater && battle.invaderGrid.countWithin(it.x, it.z, Rescue.ENGAGED) == 0
		}
		.map { RescueCandidate(it.id, point(it)) }

	/**
	 * Aliados que acuden al cuerno de la mano: los cuerpo a cuerpo vivos que no escoltan ya a nadie, aunque estén
	 * peleando o se hayan replegado. Es una orden del jugador y dejan lo que hacen (Limbers, 2026-12-11: con la regla de
	 * Bedrock, en Stonehill nunca acudía nadie). Salvo quien repara, quien corre a replegarse y quien está en el agua. Al
	 * despedirlos vuelven a la línea de la moral (`release`). El cuerno automático sigue con la regla de Bedrock.
	 */
	private fun hornCandidates(): List<RescueCandidate> = battle.defenders
		.filter { it.isAlive && it.unit.ranged == null && it.escort == null && it.repair == null && it.fallBackTo == null && !it.isInWater }
		.map { RescueCandidate(it.id, point(it)) }

	/** Revisión de cada segundo de oleada: el cuerno automático y los que se van. */
	fun tick() {
		// Quien ha muerto y reaparecido es otra entidad: sus escoltas pasan a la nueva (si no, defenderían el sitio donde cayó).
		for (d in battle.defenders) d.escort?.let { old -> if (old.isRemoved) level.getPlayerByUUID(old.uuid)?.let { d.escort = it } }
		val players = level.players().filter(::eligible)
		// Solo los de este lado del muro: los de fuera, con la puerta cerrada, no rodean a nadie de dentro.
		// Con un jugador en un lugar de fuera del muro (docs/planes/lugares.md), los de fuera que estén cerca de él también.
		// Solo esos: si no, los de delante de la puerta cerrada contaban para el jugador de dentro (revisión de la Fase 7).
		val outside = if (battle.severalSites) players.filter { !battle.inside(it) } else emptyList()
		val near = Rescue.DEFAULTS.clear * Rescue.DEFAULTS.clear
		val invaders = battle.invaders.filter { e ->
			e.isAlive && !e.isInWater && (battle.inside(e) || outside.any { it.distanceToSqr(e) <= near })
		}.map(::point)
		val result = escorts.tick(players.associate { it.uuid to point(it) }, invaders, candidates(), ::alive)
		for ((_, ids) in result.released) ids.forEach(::release)
		for ((uuid, ids) in result.rescues) {
			val player = players.firstOrNull { it.uuid == uuid } ?: continue
			if (ids.isEmpty()) {
				tell(player, "§7Suena el cuerno, pero no hay aliados libres: todos están peleando.")
				Bastion.LOGGER.info("[bastion] Cuerno automático de ${player.name.string}: ningún aliado puede acudir")
				continue
			}
			level.playSound(null, player.x, player.y, player.z, SoundEvents.GOAT_HORN_SOUND_VARIANTS[0].value(), SoundSource.PLAYERS, 4f, 1f)
			for (id in ids) defender(id)?.let { enlist(it, player) }
			tell(player, "§6¡Te rodean! ${if (ids.size == 1) "Un aliado acude" else "${ids.size} aliados acuden"} en tu ayuda.")
			Bastion.LOGGER.info("[bastion] Cuerno automático de ${player.name.string}: acuden ${ids.size} aliados")
		}
	}

	/** El jugador toca el cuerno de la mano: llama a su escolta, la completa o, agachado, la despide. */
	fun call(player: Player) {
		// Como el cuerno automático: solo para quien puede recibir ayuda. Si no, sacaba a 4 de su pelea y el siguiente
		// repaso (en un segundo) los soltaba (revisión de cierre de la Fase 5).
		if (!eligible(player)) {
			tell(player, "§7El cuerno solo llama a tu escolta si estás en el mapa y en supervivencia o aventura.")
			return
		}
		when (val r = escorts.call(player.uuid, point(player), player.isShiftKeyDown, hornCandidates(), ::alive)) {
			is Escorts.Call.Dismissed -> {
				r.ids.forEach(::release)
				tell(player, "§7Despides a tu escolta: vuelve a su puesto.")
				Bastion.LOGGER.info("[bastion] Cuerno de ${player.name.string}: despide a su escolta (${r.ids.size})")
			}
			Escorts.Call.NothingToDismiss -> tell(player, "§7No tienes escolta que despedir.")
			Escorts.Call.Full -> tell(player, "§7Tu escolta está completa.")
			is Escorts.Call.Cooldown -> tell(player, "§7El cuerno aún no está listo: faltan ${r.seconds} s.")
			Escorts.Call.Nobody -> {
				tell(player, "§7Suena el cuerno, pero no queda ningún aliado cuerpo a cuerpo que pueda acudir.")
				Bastion.LOGGER.info("[bastion] Cuerno de ${player.name.string}: ningún aliado puede acudir")
			}
			is Escorts.Call.Called -> {
				for (id in r.ids) defender(id)?.let { enlist(it, player) }
				val n = r.ids.size
				tell(player, if (r.refill) "§6¡Cuerno! ${if (n == 1) "Un aliado se suma" else "$n aliados se suman"} a tu escolta."
					else "§6¡Cuerno! ${if (n == 1) "Un aliado viene" else "$n aliados vienen"} a escoltarte hasta el fin de la oleada.")
				Bastion.LOGGER.info("[bastion] Cuerno de ${player.name.string}: $n aliados ${if (r.refill) "completan" else "forman"} su escolta: " +
					r.ids.mapNotNull(::defender).joinToString { "${it.id} en ${it.blockPosition().toShortString()}" })
			}
		}
	}

	/** Fin de la oleada (o de la partida): todos vuelven a lo suyo; si `tell`, se avisa a quien tenía escolta del cuerno. */
	fun dismissAll(tell: Boolean = true) {
		for ((uuid, entry) in escorts.dismissAll()) {
			val (ids, hadEscort) = entry
			ids.forEach(::release)
			if (tell && hadEscort) level.getPlayerByUUID(uuid)?.let { tell(it, "§7Fin de la oleada: tu escolta vuelve a su puesto.") }
		}
		// Por si alguno quedó marcado sin estar en la cuenta.
		for (d in battle.defenders) if (d.escort != null) release(d.id)
	}

	private fun enlist(d: Defender, player: Player) {
		d.escort = player
		d.escortMode = EscortMode.ESCORT
		d.hunting = false
		d.huntSpot = null
		d.sortieTarget = null
		d.target = null
		called++
	}

	/** Vuelve a la orden vigente: a su puesto, a la línea de la moral si ha caído (`DefenseLines.join`) o a la caza. */
	private fun release(id: Int) {
		val d = defender(id) ?: return
		if (d.escort == null) return
		d.escort = null
		d.escortMode = EscortMode.ESCORT
		d.target = null
		if (!d.isAlive) return
		lines.join(d, d.post ?: d.blockPosition())
		orders.resume(d)
	}

	private fun tell(player: Player, text: String) = player.sendSystemMessage(Component.literal(text))
}
