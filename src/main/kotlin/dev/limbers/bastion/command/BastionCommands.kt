package dev.limbers.bastion.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.MapScale
import dev.limbers.bastion.map.BastionMaps
import com.mojang.brigadier.context.CommandContext
import dev.limbers.bastion.debug.Bench
import dev.limbers.bastion.debug.DebugView
import dev.limbers.bastion.debug.AssaultScene
import dev.limbers.bastion.debug.BattleScene
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.debug.FieldScene
import dev.limbers.bastion.game.SiegeGame
import dev.limbers.bastion.game.SiegeGames
import dev.limbers.bastion.game.OrderItems
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.coordinates.Vec3Argument
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey

/**
 * Órdenes del mod.
 *
 * - `/bastion escena escalera`: monta delante del jugador la escena A con escaleras y defensor.
 * - `/bastion escena picar`: la misma escena, sin escaleras: el invasor pica los tablones y pasa al otro lado.
 * - `/bastion escena batalla [por bando]`: la escena C, la batalla grande (200 contra 200 por defecto), en un llano; con
 *   más de 200 por bando, más ancha y con una puerta por cada 40 bloques (hasta 1.000).
 * - `/bastion escena batalla-terreno [por bando]`: la misma batalla sobre el terreno tal cual (mapa real).
 * - `/bastion medir [segundos]`: mide ticks/s y ms por tick durante ese tiempo (120 por defecto).
 * - `/bastion mapas`: los mapas leídos (`data/<espacio>/maps/<id>.json`).
 * - `/bastion mapa <id> comprobar`: comprueba el mapa sobre el mundo cargado (que en cada punto quepa alguien de pie).
 * - `/bastion mapa <id> ir`: lleva a quien lo pide al primer punto de los jugadores del mapa.
 * - `/bastion partida empezar <mapa>`: empieza una partida en ese mapa (el mundo cargado debe ser el del mapa).
 * - `/bastion partida empezar <mapa> <veces>`: la misma, con las oleadas y los refuerzos multiplicados, para medir el
 *   techo de unidades (`MapScale`).
 * - `/bastion partida parar`: termina la partida y retira sus unidades.
 * - `/bastion partida estado`: fase, oleada, tiempo, vidas y unidades de la partida.
 * - Atajos de pruebas, para no esperar a la oleada: `/bastion partida brecha` (abre un paso en la puerta),
 *   `/bastion partida repliegue patio|torre` (los soldados se repliegan sin esperar a la moral),
 *   `/bastion partida descanso` (da por vencida la oleada: sus invasores se retiran) y
 *   `/bastion partida invasor <unidad> <x y z>` (hace nacer una unidad de la partida ahí).
 * - `/bastion escena campo [aliados invasores]`: la pelea en campo abierto para medir la «bolita» (`FieldScene`), 30
 *   contra 50 si no se dice otra cosa.
 * - `/bastion ver rutas|campo|nada`: enseña con partículas las rutas de los invasores o el campo de flujo (`DebugView`).
 */
object BastionCommands {
	fun register() {
		CommandRegistrationCallback.EVENT.register { dispatcher, _, _ -> registerAll(dispatcher) }
	}

	private fun registerAll(dispatcher: CommandDispatcher<CommandSourceStack>) {
		val escena = Commands.literal("escena")
		for (variant in AssaultScene.Variant.entries) {
			escena.then(Commands.literal(variant.label).executes { buildScene(it, variant) })
		}
		for ((name, onTerrain) in listOf("batalla" to false, "batalla-terreno" to true)) {
			escena.then(
				Commands.literal(name)
					.executes { buildBattle(it, 200, onTerrain) }
					.then(Commands.argument("porBando", IntegerArgumentType.integer(1, 1000)).executes { buildBattle(it, IntegerArgumentType.getInteger(it, "porBando"), onTerrain) }),
			)
		}
		escena.then(
			Commands.literal("campo")
				.executes { buildField(it, 30, 50) }
				.then(Commands.argument("aliados", IntegerArgumentType.integer(1, 200))
					.then(Commands.argument("invasores", IntegerArgumentType.integer(1, 200)).executes {
						buildField(it, IntegerArgumentType.getInteger(it, "aliados"), IntegerArgumentType.getInteger(it, "invasores"))
					})),
		)
		val medir = Commands.literal("medir")
			.executes { measure(it, 120) }
			.then(Commands.argument("segundos", IntegerArgumentType.integer(5, 1800)).executes { measure(it, IntegerArgumentType.getInteger(it, "segundos")) })
		val mapId = Commands.argument("id", StringArgumentType.word()).suggests { _, builder -> SharedSuggestionProvider.suggest(BastionMaps.maps.keys, builder) }
		val mapa = Commands.literal("mapa").then(
			mapId
				.then(Commands.literal("comprobar").executes { checkMap(it) })
				.then(Commands.literal("ir").executes { goToMap(it) }),
		)
		val gameMap = Commands.argument("id", StringArgumentType.word()).suggests { _, builder -> SharedSuggestionProvider.suggest(BastionMaps.maps.keys, builder) }
		val partida = Commands.literal("partida")
			.then(Commands.literal("empezar").then(gameMap.executes { startGame(it, 1) }
				.then(Commands.argument("veces", IntegerArgumentType.integer(1, 20)).executes { startGame(it, IntegerArgumentType.getInteger(it, "veces")) })))
			.then(Commands.literal("parar").executes { stopGame(it) })
			.then(Commands.literal("estado").executes { gameStatus(it) })
			.then(Commands.literal("brecha").executes { shortcut(it) { g -> "Abierto un paso en la puerta: ${g.forceBreach()} bloques rotos." } })
			.then(
				Commands.literal("orden")
					.then(Commands.literal("retirada").executes { shortcut(it) { g -> if (g.order(OrderItems.Kind.RETREAT, null)) "Orden de retirada dada." else "No se puede dar la orden ahora." } })
					.then(Commands.literal("ataque").executes { shortcut(it) { g -> if (g.order(OrderItems.Kind.SORTIE, null)) "Orden de ataque dada." else "No se puede dar la orden ahora." } }),
			)
			.then(Commands.literal("objetos").executes { c ->
				val player = c.source.playerOrException
				val n = OrderItems.give(player, c.source.level)
				c.source.sendSuccess({ Component.literal(if (n == 0) "Ya llevas los objetos de las órdenes." else "Recibes $n objetos de las órdenes.") }, false)
				1
			})
			.then(Commands.literal("repliegue")
				.then(Commands.literal("patio").executes { shortcut(it) { g -> "Se repliegan al patio: ${g.lines.forceFallBack(Layer.COURTYARD)} aliados." } })
				.then(Commands.literal("torre").executes { shortcut(it) { g -> "Se repliegan a la torre: ${g.lines.forceFallBack(Layer.KEEP)} aliados." } }))
			.then(Commands.literal("descanso").executes { shortcut(it) { g -> g.skipWave().let { n -> if (n < 0) "No hay oleada en curso." else "Oleada dada por vencida: $n invasores retirados." } } })
			.then(
				Commands.literal("invasor").then(
					Commands.argument("unidad", StringArgumentType.word())
						.suggests { _, builder -> SharedSuggestionProvider.suggest(listOf("invader_soldier", "invader_archer", "invader_wizard"), builder) }
						.then(Commands.argument("pos", Vec3Argument.vec3()).executes { c ->
							val unit = StringArgumentType.getString(c, "unidad")
							val at = Vec3Argument.getVec3(c, "pos")
							shortcut(c) { g -> g.spawnAt(unit, at)?.let { u -> "Ha nacido ${unit} (${u.id}) en ${u.blockPosition().toShortString()}." } ?: "No existe la unidad $unit." }
						}),
				),
			)
		dispatcher.register(
			Commands.literal("bastion")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(escena)
				.then(medir)
				.then(Commands.literal("mapas").executes { listMaps(it) })
				.then(
					Commands.literal("ver")
						.then(Commands.literal("rutas").executes { view(it, routes = !DebugView.routes, flow = DebugView.flow) })
						.then(Commands.literal("campo").executes { view(it, routes = DebugView.routes, flow = !DebugView.flow) })
						.then(Commands.literal("nada").executes { view(it, routes = false, flow = false) }),
				)
				.then(mapa)
				.then(partida),
		)
	}

	/** `veces`: las oleadas y los refuerzos multiplicados, para medir el techo (`MapScale`); 1, el mapa tal cual. */
	private fun startGame(context: CommandContext<CommandSourceStack>, times: Int): Int {
		val map = MapScale.scaled(mapArg(context) ?: return 0, times)
		// La partida va en la dimensión del mapa, se pida desde donde se pida.
		val dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(map.dimension))
		val level = context.source.server.getLevel(dimension) ?: run {
			context.source.sendFailure(Component.literal("El mapa ${map.name} es de la dimensión ${map.dimension}, que no existe en este mundo."))
			return 0
		}
		SiegeGames.inLevel(level)?.let {
			context.source.sendFailure(Component.literal("Ya hay una partida en ${it.map.name}. Párala con /bastion partida parar."))
			return 0
		}
		// La partida comprueba el mundo y monta a los aliados cuando el juego ha cargado los chunks de la zona (leerlos
		// aquí los cargaría de golpe en este tick); el resultado llega después.
		val source = context.source
		try {
			SiegeGames.start(SiegeGame(level, map) { ok, message ->
				if (ok) source.sendSuccess({ Component.literal(message) }, true) else source.sendFailure(Component.literal(message))
			})
		} catch (e: IllegalStateException) {
			source.sendFailure(Component.literal("No se puede empezar en ${map.name}: ${e.message}"))
			return 0
		}
		val scaled = if (times > 1) " con las oleadas y los refuerzos por $times (medida del techo)" else ""
		if (times > 1) Bastion.LOGGER.info("[bastion] Partida en ${map.id}$scaled")
		source.sendSuccess({ Component.literal("Preparando la partida en ${map.name}$scaled: cargando la zona...") }, true)
		return 1
	}

	private fun stopGame(context: CommandContext<CommandSourceStack>): Int {
		val game = SiegeGames.inLevel(context.source.level) ?: SiegeGames.active.firstOrNull() ?: run {
			context.source.sendFailure(Component.literal("No hay ninguna partida en marcha."))
			return 0
		}
		game.stop(discard = true)
		context.source.sendSuccess({ Component.literal("Partida en ${game.map.name} parada; unidades retiradas.") }, true)
		return 1
	}

	/** Un atajo de pruebas sobre la partida en marcha; el texto de `run` se le devuelve a quien lo pidió. */
	private fun shortcut(context: CommandContext<CommandSourceStack>, run: (SiegeGame) -> String): Int {
		val game = SiegeGames.inLevel(context.source.level) ?: SiegeGames.active.firstOrNull() ?: run {
			context.source.sendFailure(Component.literal("No hay ninguna partida en marcha."))
			return 0
		}
		val message = run(game)
		context.source.sendSuccess({ Component.literal(message) }, true)
		return 1
	}

	private fun gameStatus(context: CommandContext<CommandSourceStack>): Int {
		val game = SiegeGames.inLevel(context.source.level) ?: SiegeGames.active.firstOrNull() ?: run {
			context.source.sendFailure(Component.literal("No hay ninguna partida en marcha."))
			return 0
		}
		context.source.sendSuccess({ Component.literal(game.summary()) }, false)
		return 1
	}

	/**
	 * Dónde y hacia dónde: la posición y la dirección de quien da la orden. Vale para un jugador y para la consola del
	 * servidor con `execute positioned ... rotated ... run bastion ...` (así se mide sin abrir el juego).
	 */
	private fun placement(source: CommandSourceStack): Pair<BlockPos, Direction> =
		BlockPos.containing(source.position) to Direction.fromYRot(source.rotation.y.toDouble())

	private fun buildField(context: CommandContext<CommandSourceStack>, allies: Int, invaders: Int): Int {
		val source = context.source
		val (at, facing) = placement(source)
		// El llano empieza 3 bloques por delante, centrado en quien lo pide a lo ancho.
		val origin = at.relative(facing, 3).relative(facing.counterClockWise, 24).below()
		val battle = FieldScene(source.level, origin, facing).build(allies, invaders)
		source.sendSuccess({
			Component.literal("Campo (la bolita): ${battle.defenders.size} aliados a la caza contra ${battle.invaders.size} invasores. " +
				"Al acabar sale el informe en el chat y en el registro.")
		}, true)
		return 1
	}

	private fun buildBattle(context: CommandContext<CommandSourceStack>, perSide: Int, onTerrain: Boolean): Int {
		val source = context.source
		val (at, facing) = placement(source)
		// El llano empieza 3 bloques por delante, centrado en quien lo pide a lo ancho (24 con la escena de 200 por bando).
		val half = (BattleScene.sMaxFor(perSide) - BattleScene.S_MIN) / 2 - 1
		val origin = at.relative(facing, 3 - BattleScene.F_MIN).relative(facing.counterClockWise, half).below()
		val battle = BattleScene(source.level, origin, facing, perSide).build(perSide, onTerrain)
		source.sendSuccess({
			Component.literal("Escena C (batalla): ${battle.invaders.size} invasores contra ${battle.defenders.size} defensores. " +
				"Mide con /bastion medir y /spark profiler start --timeout 120.")
		}, true)
		return 1
	}

	private fun measure(context: CommandContext<CommandSourceStack>, seconds: Int): Int {
		if (Bench.running) {
			context.source.sendFailure(Component.literal("Ya hay una medida en marcha."))
			return 0
		}
		Bench.start(seconds, "batalla")
		context.source.sendSuccess({ Component.literal("Midiendo $seconds s... el resultado sale en el registro y en bastion-bench.txt.") }, true)
		return 1
	}

	/** Enciende o apaga lo que se ve; `ver rutas` y `ver campo` alternan. */
	private fun view(context: CommandContext<CommandSourceStack>, routes: Boolean, flow: Boolean): Int {
		DebugView.routes = routes
		DebugView.flow = flow
		val on = listOfNotNull("rutas de los invasores".takeIf { routes }, "campo de flujo".takeIf { flow })
		context.source.sendSuccess({ Component.literal(if (on.isEmpty()) "Sin partículas de depuración." else "Se ve: ${on.joinToString(" y ")}.") }, true)
		return 1
	}

	private fun listMaps(context: CommandContext<CommandSourceStack>): Int {
		val maps = BastionMaps.maps.values
		val text = if (maps.isEmpty()) "No hay mapas (mira el registro: un mapa con errores se salta)." else maps.joinToString("\n") { "${it.id}: ${it.name} (${it.gates.size} puerta(s), ${it.waves.size} oleadas)" }
		context.source.sendSuccess({ Component.literal(text) }, false)
		return maps.size
	}

	/** El mapa del argumento `id`, o nulo tras avisar. */
	private fun mapArg(context: CommandContext<CommandSourceStack>): MapDef? {
		val id = StringArgumentType.getString(context, "id")
		return BastionMaps.maps[id] ?: run {
			context.source.sendFailure(Component.literal("No hay ningún mapa «$id». Mapas: ${BastionMaps.maps.keys.joinToString()}"))
			null
		}
	}

	private fun checkMap(context: CommandContext<CommandSourceStack>): Int {
		val map = mapArg(context) ?: return 0
		val total = map.standingPoints().size
		val problems = BastionMaps.check(context.source.level, map)
		for (p in problems) Bastion.LOGGER.warn("[bastion] Mapa ${map.id}: ${p.label} [${p.at.x}, ${p.at.y}, ${p.at.z}]: ${p.what}")
		val summary = "Mapa ${map.id}: ${total - problems.size} de $total puntos bien."
		if (problems.isEmpty()) {
			context.source.sendSuccess({ Component.literal("$summary El mundo es el del mapa.") }, true)
		} else {
			val list = problems.take(8).joinToString("\n") { "${it.label}: ${it.what}" } + if (problems.size > 8) "\n... y ${problems.size - 8} más (en el registro)" else ""
			context.source.sendFailure(Component.literal("$summary Con problemas:\n$list"))
		}
		return total - problems.size
	}

	private fun goToMap(context: CommandContext<CommandSourceStack>): Int {
		val map = mapArg(context) ?: return 0
		val player = context.source.playerOrException
		val at = map.playerSpawns.first()
		// Mover al jugador que lo pide (no a las tropas): es una orden de depuración.
		player.teleportTo(context.source.level, at.x, at.y, at.z, setOf(), player.yRot, player.xRot, true)
		context.source.sendSuccess({ Component.literal("En ${map.name}.") }, false)
		return 1
	}

	private fun buildScene(context: CommandContext<CommandSourceStack>, variant: AssaultScene.Variant): Int {
		val source = context.source
		val (at, facing) = placement(source)
		// El patio empieza 3 bloques por delante, con el suelo a la altura del que pisa quien lo pide.
		val origin: BlockPos = at.relative(facing, 3 - AssaultScene.F_MIN).relative(facing.counterClockWise, 4).below()
		val actors = AssaultScene(source.level, origin, facing).build(variant)
		val what = when (variant) {
			AssaultScene.Variant.LADDER -> "con ${actors.invader.ladders} escaleras; el defensor espera arriba del muro"
			AssaultScene.Variant.DIG -> "sin escaleras; tiene que picar los tablones"
		}
		source.sendSuccess({ Component.literal("Escena A (${variant.label}): invasor $what.") }, true)
		return 1
	}
}
