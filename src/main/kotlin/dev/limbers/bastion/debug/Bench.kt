package dev.limbers.bastion.debug

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.director.BattleDirector
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.SharedConstants
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Banco de medida (el equivalente al `cost.mjs` de Bedrock): durante N segundos mide cada tick del servidor y al
 * acabar escribe una línea con ticks por segundo, milisegundos por tick (media, p95 y peor) y las unidades en pie al
 * principio y al final. La línea va al registro y a `bastion-bench.txt` (en la carpeta del juego, `run/` en
 * desarrollo), con fecha y versiones, para comparar después.
 *
 * Los ticks de más de 50 ms se apuntan aparte, con la hora y los chunks cargados, descargados y el guardado de ese
 * tick, para saber de dónde salen los picos. El desglose de qué gasta cada milisegundo lo da Spark
 * (`/spark profiler start --timeout 120 --only-ticks-over 50`).
 */
object Bench {
	private class Run(val seconds: Int, val label: String, val startUnits: String) {
		val tickNanos = ArrayList<Long>()
		val startWall = System.nanoTime()
		var tickStart = 0L

		/** Los ticks de más de [SLOW_MS], con la hora y lo que pasó en ellos (docs/planes/pico-180ms.md). */
		val slow = ArrayList<String>()
	}

	/** Lo que pasa en el tick en curso, para explicar los ticks lentos. */
	private var chunkLoads = 0
	private var chunkUnloads = 0
	private var saveNanos = 0L
	private var saveStart = 0L

	/** Un tick lento: más de esto, en ms. */
	private const val SLOW_MS = 50.0

	/** Como mucho se apuntan tantos ticks lentos por medida. */
	private const val MAX_SLOW = 40

	private var run: Run? = null
	val running: Boolean get() = run != null

	fun register() {
		ServerTickEvents.START_SERVER_TICK.register {
			run?.tickStart = System.nanoTime()
			chunkLoads = 0
			chunkUnloads = 0
			saveNanos = 0L
		}
		ServerChunkEvents.CHUNK_LOAD.register { _, _, _ -> chunkLoads++ }
		ServerChunkEvents.CHUNK_UNLOAD.register { _, _ -> chunkUnloads++ }
		ServerLifecycleEvents.BEFORE_SAVE.register { _, _, _ -> saveStart = System.nanoTime() }
		ServerLifecycleEvents.AFTER_SAVE.register { _, _, _ -> saveNanos += System.nanoTime() - saveStart }
		ServerTickEvents.END_SERVER_TICK.register { server ->
			val r = run ?: return@register
			// El tick en el que se pidió la medida empezó antes de que existiera: no se cuenta.
			if (r.tickStart == 0L) return@register
			val nanos = System.nanoTime() - r.tickStart
			r.tickNanos.add(nanos)
			if (nanos / 1e6 > SLOW_MS && r.slow.size < MAX_SLOW) {
				r.slow.add("%s, tick %d: %.1f ms; chunks cargados %d, descargados %d; guardado %.1f ms; %s".format(
					LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS")), server.tickCount, nanos / 1e6,
					chunkLoads, chunkUnloads, saveNanos / 1e6, units()))
			}
			if (System.nanoTime() - r.startWall >= r.seconds * 1_000_000_000L) finish(server, r)
		}
	}

	fun start(seconds: Int, label: String) {
		run = Run(seconds, label, units())
		Bastion.LOGGER.info("[bastion] Medida: empieza ($seconds s, $label; ${units()})")
	}

	private fun units(): String {
		val (i, d) = BattleDirector.counts()
		return "$i invasores y $d defensores"
	}

	private fun finish(server: MinecraftServer, r: Run) {
		run = null
		val wallSeconds = (System.nanoTime() - r.startWall) / 1e9
		val ms = r.tickNanos.map { it / 1e6 }.sorted()
		val tps = r.tickNanos.size / wallSeconds
		val mean = ms.average()
		val p95 = ms[(ms.size * 0.95).toInt().coerceAtMost(ms.size - 1)]
		val worst = ms.last()
		val version = FabricLoader.getInstance().getModContainer(Bastion.MOD_ID).map { it.metadata.version.friendlyString }.orElse("?")
		val line = "%s | bastion %s | MC %s | %s | %.0f s | %.2f ticks/s | ms/tick media %.2f, p95 %.2f, peor %.2f | inicio: %s | fin: %s".format(
			LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), version,
			SharedConstants.getCurrentVersion().name(), r.label, wallSeconds, tps, mean, p95, worst, r.startUnits, units(),
		)
		Bastion.LOGGER.info("[bastion] Medida: $line")
		// Los ticks lentos se escriben al final, para no ensuciar la medida.
		for (s in r.slow) Bastion.LOGGER.info("[bastion] Medida: tick lento a las $s")
		val file = server.serverDirectory.resolve("bastion-bench.txt")
		Files.writeString(file, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND)
	}
}
