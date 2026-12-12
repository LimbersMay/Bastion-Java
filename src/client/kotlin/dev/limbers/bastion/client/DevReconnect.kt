package dev.limbers.bastion.client

import dev.limbers.bastion.Bastion
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.DisconnectedScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress

/**
 * Solo en el entorno de desarrollo (`./gradlew runClient`): si el servidor local se cae (Claude lo reinicia tras cada
 * cambio), el cliente vuelve a conectarse solo, sin que Limbers tenga que pulsar nada (Limbers, 2026-12-11). Mientras
 * esté en la pantalla de desconexión, lo intenta cada [RETRY_TICKS] durante [GIVE_UP_TICKS] como mucho. Salir a mano
 * del servidor no lleva a esa pantalla, así que no vuelve a entrar. En un juego normal no hace nada.
 */
object DevReconnect {
	/** Cada cuánto lo vuelve a intentar: 3 s. */
	private const val RETRY_TICKS = 60

	/** Cuánto lo intenta antes de rendirse: 5 min (un servidor que no vuelve, por ejemplo, porque se ha parado del todo). */
	private const val GIVE_UP_TICKS = 6000

	/** El último servidor local al que se conectó; nulo si no es local. */
	private var last: ServerData? = null
	private var waited = 0

	/** La pantalla de desconexión que se ve ahora; nula si no se ve ninguna. */
	private var disconnected: Screen? = null

	fun register() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment) return
		ClientPlayConnectionEvents.JOIN.register { _, _, client ->
			last = client.currentServer?.takeIf { isLocal(it.ip) }
			waited = 0
		}
		ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
			if (screen !is DisconnectedScreen) return@register
			disconnected = screen
			ScreenEvents.remove(screen).register { if (disconnected === it) disconnected = null }
		}
		ClientTickEvents.END_CLIENT_TICK.register(::tick)
	}

	private fun isLocal(ip: String): Boolean {
		val host = ServerAddress.parseString(ip).host
		return host == "localhost" || host == "127.0.0.1"
	}

	private fun tick(client: Minecraft) {
		val server = last ?: return
		if (disconnected == null) return
		waited++
		if (waited > GIVE_UP_TICKS) {
			Bastion.LOGGER.info("[bastion] Reconexión: el servidor ${server.ip} no vuelve en ${GIVE_UP_TICKS / 20} s; se deja de intentar")
			last = null
			return
		}
		if (waited % RETRY_TICKS != 0) return
		Bastion.LOGGER.info("[bastion] Reconexión: se intenta volver a ${server.ip}")
		ConnectScreen.startConnecting(TitleScreen(), client, ServerAddress.parseString(server.ip), server, false, null)
	}
}
