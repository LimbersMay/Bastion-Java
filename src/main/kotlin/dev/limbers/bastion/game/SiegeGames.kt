package dev.limbers.bastion.game

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.TicketType
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Mob
import dev.limbers.bastion.core.map.Pos

/**
 * Las partidas en marcha: las hace avanzar al final de cada tick de su nivel y les avisa cuando muere un jugador de
 * su nivel. Con órdenes hay como mucho una por nivel; las pruebas pueden tener varias a la vez.
 */
object SiegeGames {
	private val games = ArrayList<SiegeGame>()

	/** Jugadores a los que se les quitaron los objetos de las órdenes al recibir un golpe mortal (ver `register`). */
	private val stripped = HashSet<java.util.UUID>()

	/**
	 * Ticket de carga de las partidas: mantiene cargados sus chunks con las criaturas en marcha (como `/forceload`),
	 * pero no se guarda con el mundo.
	 */
	lateinit var TICKET: TicketType
		private set

	val active: List<SiegeGame> get() = games

	fun inLevel(level: ServerLevel): SiegeGame? = games.firstOrNull { it.level === level }

	/** Monta la partida y la pone en marcha. */
	fun start(game: SiegeGame): SiegeGame {
		game.start()
		games.add(game)
		return game
	}

	fun register() {
		TICKET = Registry.register(BuiltInRegistries.TICKET_TYPE, Bastion.id("siege"),
			TicketType(0L, TicketType.FLAG_LOADING or TicketType.FLAG_SIMULATION or TicketType.FLAG_KEEP_DIMENSION_ACTIVE))
		ServerTickEvents.END_LEVEL_TICK.register { level ->
			for (game in games.toList()) if (game.level === level) game.tick()
			if (stripped.isNotEmpty()) for (p in level.players()) if (p.uuid in stripped && p.isAlive && !p.isDeadOrDying) {
				stripped.remove(p.uuid)
				OrderItems.give(p, level)
			}
			games.removeIf { it.finished }
		}
		// Daño de verdad entre los de una partida (o de uno de ellos a un jugador, o de un jugador a uno de ellos): es
		// combate, y la red de seguridad de la oleada vuelve a esperar (`SiegeGame.watchStall`).
		ServerLivingEntityEvents.AFTER_DAMAGE.register { victim, source, _, taken, _ ->
			if (taken <= 0f) return@register
			// Un monstruo del juego que hiere a un jugador pasa a ser intruso (docs/planes/intrusos.md).
			val attacker = source.entity
			if (victim is ServerPlayer && attacker is Mob && Intruders.isMonster(attacker)) {
				games.filter { it.level === victim.level() && it.map.area.contains(Pos(victim.x, victim.y, victim.z)) }
					.forEach { it.intruders.hurtPlayer(attacker, it.ticks) }
			}
			val battles = listOfNotNull((victim as? SiegeUnit)?.battle, (source.entity as? SiegeUnit)?.battle)
			if (battles.isEmpty()) return@register
			games.filter { it.battle in battles }.forEach { it.combat() }
		}
		ServerLivingEntityEvents.AFTER_DEATH.register { entity, _ ->
			if (entity is ServerPlayer) games.filter { it.level === entity.level() }.forEach { it.playerDied(entity.blockPosition()) }
		}
		// Los objetos de las órdenes siempre a mano mientras haya partida (Limbers, 2026-12-11): al morir no se caen al
		// suelo (se quitan antes), y al reaparecer o al entrar en el servidor se dan otra vez. ALLOW_DEATH llega antes
		// del tótem de la inmortalidad: a quien se le quitan se le apunta, y si al final del tick sigue vivo (el tótem lo
		// ha salvado) se le devuelven (revisión de cierre de la Fase 5).
		ServerLivingEntityEvents.ALLOW_DEATH.register { entity, _, _ ->
			if (entity is ServerPlayer && games.isNotEmpty() && OrderItems.strip(entity) > 0) stripped.add(entity.uuid)
			true
		}
		ServerPlayerEvents.AFTER_RESPAWN.register { _, player, _ ->
			// También si reaparece en otra dimensión (un ancla de reaparición): se le quitaron al morir en la partida.
			if (stripped.remove(player.uuid) || inLevel(player.level()) != null) OrderItems.give(player, player.level())
		}
		ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
			val player = handler.player
			inLevel(player.level())?.let { OrderItems.give(player, player.level()) }
		}
		// Al cerrar el servidor las partidas no se guardan: se terminan (las unidades quedan en el mundo).
		ServerLifecycleEvents.SERVER_STOPPING.register { _ ->
			games.forEach { it.stop(discard = false) }
			games.clear()
		}
	}
}
