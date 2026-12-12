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
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress

/**
 * Solo en el entorno de desarrollo (`./gradlew runClient`): si el servidor local se cae (Claude lo reinicia tras cada
 * cambio), el cliente vuelve a conectarse solo, sin que Limbers tenga que pulsar nada (Limbers, 2026-12-11). Mientras
 * esté en la pantalla de desconexión, lo intenta cada [RETRY_TICKS] durante [GIVE_UP_TICKS] como mucho. Salir a mano
 * del servidor lleva al menú principal o a la lista de servidores, y ahí se olvida el servidor: no vuelve a entrar. Si
 * entra y lo echan enseguida [QUICK_DROPS] veces seguidas (por ejemplo, otro cliente con el mismo nombre), se rinde. En
 * un juego normal no hace nada.
 */
object DevReconnect {
	/** Cada cuánto lo vuelve a intentar: 3 s. */
	private const val RETRY_TICKS = 60

	/** Cuánto lo intenta antes de rendirse: 5 min (un servidor que no vuelve, por ejemplo, porque se ha parado del todo). */
	private const val GIVE_UP_TICKS = 6000

	/** Una conexión que dura menos que esto (1 min) cuenta como «lo han echado enseguida». */
	private const val SHORT_STAY_TICKS = 1200

	/** Echado enseguida tantas veces seguidas, se rinde. */
	private const val QUICK_DROPS = 5

	/** El último servidor local al que se conectó; nulo si no es local. */
	private var last: ServerData? = null
	private var waited = 0

	/** Ticks del cliente, cuándo entró por última vez y cuántas veces seguidas lo han echado enseguida. */
	private var ticks = 0L
	private var joinedAt = Long.MIN_VALUE
	private var drops = 0

	/** La pantalla de desconexión que se ve ahora; nula si no se ve ninguna. */
	private var disconnected: Screen? = null

	fun register() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment) return
		ClientPlayConnectionEvents.JOIN.register { _, _, client ->
			last = client.currentServer?.takeIf { isLocal(it.ip) }
			joinedAt = ticks
		}
		ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
			// Salir a mano pasa por aquí antes de elegir otro servidor: se olvida el de antes.
			if (screen is TitleScreen || screen is JoinMultiplayerScreen) {
				forget()
				return@register
			}
			if (screen !is DisconnectedScreen) return@register
			// Lo han echado: si llevaba poco dentro, cuenta como echado enseguida; si no, se empieza de cero.
			if (joinedAt != Long.MIN_VALUE) {
				drops = if (ticks - joinedAt < SHORT_STAY_TICKS) drops + 1 else 0
				if (drops == 0) waited = 0
				joinedAt = Long.MIN_VALUE
			}
			disconnected = screen
			ScreenEvents.remove(screen).register { if (disconnected === it) disconnected = null }
		}
		ClientTickEvents.END_CLIENT_TICK.register(::tick)
	}

	private fun isLocal(ip: String): Boolean {
		val host = ServerAddress.parseString(ip).host
		return host == "localhost" || host == "127.0.0.1"
	}

	private fun forget() {
		last = null
		waited = 0
		drops = 0
		joinedAt = Long.MIN_VALUE
	}

	private fun tick(client: Minecraft) {
		ticks++
		val server = last ?: return
		if (disconnected == null) return
		if (drops >= QUICK_DROPS) {
			Bastion.LOGGER.info("[bastion] Reconexión: el servidor ${server.ip} lo ha echado $drops veces seguidas nada más entrar; se deja de intentar")
			forget()
			return
		}
		waited++
		if (waited > GIVE_UP_TICKS) {
			Bastion.LOGGER.info("[bastion] Reconexión: el servidor ${server.ip} no vuelve en ${GIVE_UP_TICKS / 20} s; se deja de intentar")
			forget()
			return
		}
		if (waited % RETRY_TICKS != 0) return
		Bastion.LOGGER.info("[bastion] Reconexión: se intenta volver a ${server.ip}")
		ConnectScreen.startConnecting(TitleScreen(), client, ServerAddress.parseString(server.ip), server, false, null)
	}
}
