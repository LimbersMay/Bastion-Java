package dev.limbers.bastion.test

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.core.unit.Variation
import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.RouteOptions
import dev.limbers.bastion.core.route.RoutePlanner
import dev.limbers.bastion.world.LevelCells
import dev.limbers.bastion.debug.AssaultScene
import dev.limbers.bastion.core.game.Phase
import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.DefensePost
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.map.PostKind
import dev.limbers.bastion.core.map.Reinforcements
import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.Wall
import dev.limbers.bastion.core.map.Wave
import dev.limbers.bastion.game.SiegeGame
import dev.limbers.bastion.game.SiegeGames
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.level.GameType
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/**
 * Pruebas dentro del juego. Se ejecutan con `./gradlew runGameTest` (y dentro de `./gradlew build`).
 *
 * Las de la escena A se repiten 5 veces y deben pasar las 5 (`maxAttempts`/`requiredSuccesses`): en Bedrock una sola
 * pasada engañó más de una vez. Ver docs/PRUEBA-INICIAL.md.
 */
class BastionGameTest {
	@GameTest
	fun elMundoExiste(helper: GameTestHelper) {
		val pos = BlockPos(1, 1, 1)
		helper.setBlock(pos, Blocks.STONE)
		helper.assertBlockPresent(Blocks.STONE, pos)
		helper.succeed()
	}

	/** El invasor coloca su escalera, sube y ataca al defensor de arriba en 30 s o menos. */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun asaltoConEscalera(helper: GameTestHelper) {
		val scene = scene(helper)
		val actors = scene.build(AssaultScene.Variant.LADDER)
		val invader = actors.invader
		val defender = actors.defender!!
		val maxHealth = defender.maxHealth
		val topY = scene.pos(0, scene.wallHeight + 1, 0).y - 0.1
		var reachedTop = false
		var topTick = -1L
		watchNoTeleport(helper, invader)
		// Se apunta si llega arriba en algún momento: después puede perder la pelea y caer, y eso también vale.
		helper.onEachTick {
			if (!reachedTop && invader.isAlive && invader.y >= topY && invader.onGround()) {
				reachedTop = true
				topTick = helper.tick
			}
		}
		helper.succeedWhen {
			helper.assertTrue(invader.laddersPlaced > 0, "no ha colocado ninguna escalera")
			helper.assertTrue(
				reachedTop,
				"no ha llegado arriba (invasor en ${helper.relativeVec(invader.position())}, vida ${invader.health}; " +
					"defensor en ${helper.relativeVec(defender.position())}, vida ${defender.health})",
			)
			helper.assertTrue(defender.health < maxHealth || !defender.isAlive, "el defensor no ha recibido daño")
			report(helper, "asaltoConEscalera", "arriba en el tick $topTick, ${invader.laddersPlaced} tramos colocados, defensor con ${defender.health} de vida")
		}
	}

	/** Sin escaleras, el invasor pica los tablones (grieta, golpes, tiempo según dureza) y pasa al otro lado en 40 s. */
	@GameTest(structure = ARENA, maxTicks = 800, maxAttempts = 5, requiredSuccesses = 5)
	fun asaltoPicando(helper: GameTestHelper) {
		val scene = scene(helper)
		val actors = scene.build(AssaultScene.Variant.DIG)
		val invader = actors.invader
		val destination = actors.destination!!
		watchNoTeleport(helper, invader)
		helper.succeedWhen {
			helper.assertTrue(invader.blocksBroken >= 2, "no ha picado los tablones")
			helper.assertTrue(invader.laddersPlaced == 0, "ha puesto escaleras sin llevarlas")
			val behind = Vec3.atBottomCenterOf(scene.pos(scene.wallF + 2, 1, 4))
			helper.assertTrue(invader.position().distanceToSqr(destination) <= 4.0 || invader.position().distanceToSqr(behind) <= 1.0, "no ha pasado al otro lado")
			report(helper, "asaltoPicando", "al otro lado, ${invader.blocksBroken} bloques picados")
		}
	}

	/** Si le rompen la escalera mientras sube, cae: no se queda flotando ni se teletransporta. */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun escaleraDerribada(helper: GameTestHelper) {
		val scene = scene(helper)
		val actors = scene.build(AssaultScene.Variant.LADDER)
		val invader = actors.invader
		val floorY = scene.pos(0, 1, 0).y.toDouble()
		var brokenAt = -1L
		watchNoTeleport(helper, invader)
		helper.onEachTick {
			// Cuando va por la mitad, el «defensor» (la prueba) rompe todos los tramos de escalera.
			if (brokenAt < 0 && invader.y >= floorY + 4 && invader.onClimbable()) {
				for (f in scene.wallF - 1..scene.wallF - 1) for (s in 0..8) for (y in 1..scene.wallHeight + 1) {
					val pos = scene.pos(f, y, s)
					if (helper.level.getBlockState(pos).block is LadderBlock) helper.level.destroyBlock(pos, false)
				}
				brokenAt = helper.tick
			}
		}
		helper.succeedWhen {
			helper.assertTrue(brokenAt >= 0, "aún no se ha roto la escalera")
			helper.assertTrue(invader.onGround() && invader.y < floorY + 0.5, "no ha caído al suelo")
			report(helper, "escaleraDerribada", "rota en el tick $brokenAt, en el suelo ${helper.tick - brokenAt} ticks después")
		}
	}

	/**
	 * Escena C en pequeño: 10 invasores de una batalla siguen el campo de flujo y cruzan la puerta de un muro, sin
	 * calcular rutas propias, en 30 s o menos.
	 */
	@GameTest(structure = ARENA, maxTicks = 600)
	fun campoDeFlujo(helper: GameTestHelper) {
		val level = helper.level
		val origin = helper.absolutePos(BlockPos(0, 0, 0))
		fun p(x: Int, y: Int, z: Int) = origin.offset(x, y, z)
		for (x in 0..22) for (z in 0..10) {
			level.setBlock(p(x, 0, z), Blocks.STONE.defaultBlockState(), 2)
			for (y in 1..4) level.setBlock(p(x, y, z), if (x == 12 && z !in 4..5) Blocks.STONE_BRICKS.defaultBlockState() else Blocks.AIR.defaultBlockState(), 2)
		}
		val a = p(0, 1, 0)
		val b = p(22, 3, 10)
		val box = Box(a.x, a.y, a.z, b.x, b.y, b.z)
		val goals = (0..10).map { z -> p(20, 1, z).let { Cell(it.x, it.y, it.z) } }
		val flow = FlowField.compute(box, goals, LevelCells(level, ItemStack(Items.IRON_AXE)))
		val battle = Battle(level, flow)
		val invaders = (0 until 10).map { i ->
			BastionEntities.INVADER_SOLDIER.type.spawn(level, p(2 + i % 2, 1, i), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		}
		BattleDirector.start(battle)
		invaders.forEach { watchNoTeleport(helper, it) }
		helper.succeedWhen {
			val behind = invaders.count { it.x >= origin.x + 14 }
			helper.assertTrue(behind == invaders.size, "solo $behind de ${invaders.size} han cruzado la puerta")
			report(helper, "campoDeFlujo", "${invaders.size} invasores al otro lado del muro")
		}
	}

	/**
	 * La ficha llega a la entidad: 10 de cada soldado nacen con su arma en la mano, el golpe de la ficha (el arma
	 * contada una sola vez) y la vida de la ficha ±10 %, distinta entre ellos.
	 */
	@GameTest(structure = ARENA, maxTicks = 40)
	fun fichaDeUnidades(helper: GameTestHelper) {
		val origin = flat(helper)
		val units = BastionEntities.ALL.flatMap { r -> (0 until 10).map { i -> r.type.spawn(helper.level, origin.offset(2 + i, 1, if (r.unit.side == Side.ALLY) 1 else 9), EntitySpawnReason.COMMAND)!! } }
		helper.succeedWhen {
			helper.assertTrue(helper.tick >= 2, "esperando a que se equipen")
			for (u in units) {
				val def = u.unit
				val spread = Variation.spread(def.health)
				helper.assertTrue(u.mainHandItem.item == SiegeUnit.weaponItem(def), "${def.id} sin su arma: ${u.mainHandItem}")
				helper.assertTrue(abs(u.getAttributeValue(Attributes.ATTACK_DAMAGE) - def.damage) < 1e-6, "${def.id} pega ${u.getAttributeValue(Attributes.ATTACK_DAMAGE)}, la ficha dice ${def.damage}")
				helper.assertTrue(u.maxHealth in (def.health - spread).toFloat()..(def.health + spread).toFloat(), "${def.id} con ${u.maxHealth} de vida, fuera de ${def.health} ± $spread")
				helper.assertTrue(u.health == u.maxHealth, "${def.id} no nace con la vida llena")
			}
			for (r in BastionEntities.ALL) {
				val healths = units.filter { it.unit == r.unit }.map { it.maxHealth }
				helper.assertTrue(healths.toSet().size > 1, "${r.unit.id}: los 10 con la misma vida, sin variación")
			}
			val summary = BastionEntities.ALL.joinToString("; ") { r ->
				val hs = units.filter { it.unit == r.unit }.map { it.maxHealth }
				"${r.unit.id} golpe ${r.unit.damage}, vida ${"%.1f".format(hs.min())}-${"%.1f".format(hs.max())}"
			}
			units.forEach { it.discard() }
			report(helper, "fichaDeUnidades", summary)
		}
	}

	/**
	 * Duelo de un soldado invasor contra un soldado aliado en campo abierto, sin puesto ni batalla. Regla de Limbers
	 * (de Bedrock): un duelo entre soldados dura de 6 a 10,5 s desde el primer golpe.
	 */
	@GameTest(structure = ARENA, maxTicks = 1200)
	fun duelo(helper: GameTestHelper) {
		val origin = flat(helper)
		val invader = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(8, 1, 5), EntitySpawnReason.COMMAND)!!
		val ally = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(14, 1, 5), EntitySpawnReason.COMMAND)!!
		var firstHit = -1L
		helper.onEachTick {
			// Solo se pelean entre ellos: buscando enemigo por su cuenta (hasta 48 bloques) podían irse a por las unidades
			// de otra prueba que corre al lado (pasó una vez: 57,8 s).
			if (invader.isAlive && ally.isAlive) {
				if (invader.target !== ally) invader.target = ally
				if (ally.target !== invader) ally.target = invader
			}
			if (firstHit < 0 && (invader.health < invader.maxHealth || ally.health < ally.maxHealth)) firstHit = helper.tick
		}
		helper.succeedWhen {
			helper.assertTrue(!invader.isAlive || !ally.isAlive, "el duelo sigue (invasor ${invader.health}, aliado ${ally.health})")
			val winner = if (invader.isAlive) "gana el invasor con ${invader.health}" else "gana el aliado con ${ally.health}"
			val seconds = (helper.tick - firstHit) / 20.0
			listOf(invader, ally).forEach { it.discard() }
			helper.assertTrue(seconds in 6.0..10.5, "el duelo ha durado ${"%.1f".format(seconds)} s; la regla es de 6 a 10,5 s")
			report(helper, "duelo", "${"%.1f".format(seconds)} s desde el primer golpe; $winner")
		}
	}

	// --- La partida (fase 3) ---

	/**
	 * Oleada de 4 soldados y 2 arqueros en tandas de 2 cada 20 ticks, tras 1 s de cuenta atrás: los soldados salen a su
	 * hora por los dos puntos, los arqueros (sin rol aún) se saltan, y al caer los 4 la partida (de una oleada) se gana.
	 */
	@GameTest(structure = ARENA, maxTicks = 200)
	fun partidaOleadas(helper: GameTestHelper) {
		val origin = flat(helper)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 3), at(origin, 2, 7)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 4), UnitCount("invader_archer", 2)), batchSize = 2, batchIntervalTicks = 20))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var cleared = false
		helper.onEachTick {
			if (!cleared && game.invaderSpawnTicks.size == 4 && game.ticks > 41) {
				game.battle.invaders.forEach { it.discard() }
				cleared = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.phase == Phase.VICTORY, "la partida está en ${game.state.phase}")
			helper.assertTrue(game.invaderSpawnTicks == listOf(20L, 20L, 40L, 40L), "salidas en los ticks ${game.invaderSpawnTicks}; se esperaban 20, 20, 40, 40")
			helper.assertTrue(game.skipped == mapOf("invader_archer" to 2), "saltadas: ${game.skipped}")
			helper.assertTrue(game.finished, "la partida no se ha cerrado")
			report(helper, "partidaOleadas", "salidas en ${game.invaderSpawnTicks}, saltados ${game.skipped}, victoria")
		}
	}

	/**
	 * Refuerzos: mínimo 3 aliados en el campo, reserva de 5, tandas de 2, cada segundo. Con 0 en el campo salen 2, luego 1;
	 * al caer uno sale otro; y cada uno va a su puesto.
	 */
	@GameTest(structure = ARENA, maxTicks = 300)
	fun partidaRefuerzos(helper: GameTestHelper) {
		val origin = flat(helper)
		val post = at(origin, 21, 10)
		// El invasor espera en la otra esquina, a más de 16 bloques: nadie pelea y la oleada no se acaba sola.
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 0, 0)), rally = at(origin, 1, 0),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0),
			reinforcements = Reinforcements(listOf(at(origin, 21, 9), at(origin, 20, 10)), listOf("ally_soldier", "ally_archer"),
				minField = 3, reservePerWave = 5, batch = 2, everySeconds = 1.0),
			posts = listOf(DefensePost(post, PostKind.FRONT)))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val seen = ArrayList<String>()
		var killed = false
		helper.onEachTick {
			// Oleada en el tick 20; refuerzos en los ticks 40 (2), 60 (1), 80 (0); cae uno en el 90 y se repone en el 100.
			if (game.ticks == 85L) seen.add("${game.battle.defenders.size}/${game.reserve}")
			if (game.ticks == 90L && !killed) { game.battle.defenders.first().discard(); killed = true }
			if (game.ticks == 105L) seen.add("${game.battle.defenders.size}/${game.reserve}")
			if (game.ticks == 110L) {
				helper.assertTrue(game.battle.defenders.all { it.post == post.let { p -> BlockPos(p.blockX, p.blockY, p.blockZ) } }, "algún refuerzo sin su puesto")
				game.battle.invaders.forEach { it.discard() }
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.finished, "la partida sigue (${game.state.phase})")
			helper.assertTrue(seen == listOf("3/2", "3/1"), "aliados/reserva: $seen; se esperaba 3/2 y 3/1")
			report(helper, "partidaRefuerzos", "aliados/reserva $seen")
		}
	}

	/**
	 * La puerta: un muro de ladrillo con una puerta de tablones de roble oscuro. El campo de flujo no llega fuera, así que
	 * el invasor planea su ruta y pica la puerta él mismo; la partida ve el hueco (brecha), recalcula el campo y el invasor
	 * llega al patio, en 30 s o menos y sin saltos.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun partidaPuerta(helper: GameTestHelper) {
		val origin = flat(helper)
		val bricks = Blocks.STONE_BRICKS.defaultBlockState()
		val planks = Blocks.DARK_OAK_PLANKS.defaultBlockState()
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(12, y, z), if (z in 4..6 && y <= 3) planks else bricks, 2)
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 14, 5),
			walls = listOf(Wall(at(origin, 12, 4), Pos(origin.x + 12.5, origin.y + 3.0, origin.z + 6.5), "minecraft:dark_oak_planks")))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		// Sin saltos de más de 1,5 bloques entre ticks. Se vigila aquí y no con `watchNoTeleport`: el invasor aún no
		// existe, y añadir tareas por tick desde dentro de otra rompe la lista que el juego está recorriendo.
		var last: Vec3? = null
		helper.onEachTick {
			val now = game.battle.invaders.firstOrNull()?.position() ?: return@onEachTick
			last?.let { if (now.distanceToSqr(it) > 1.5 * 1.5) helper.fail("El invasor ha saltado de $it a $now en un tick") }
			last = now
		}
		helper.succeedWhen {
			val invader = game.battle.invaders.firstOrNull()
			helper.assertTrue(invader != null, "el invasor aún no ha salido")
			helper.assertTrue(game.state.breached, "la puerta sigue cerrada")
			helper.assertTrue(invader!!.x >= origin.x + 18, "el invasor va por x = ${"%.1f".format(invader.x - origin.x)}")
			val broken = invader.blocksBroken
			game.stop(discard = true)
			helper.assertTrue(broken > 0, "ha pasado sin picar")
			report(helper, "partidaPuerta", "$broken bloques picados; brecha y patio")
		}
	}

	/**
	 * En una partida solo se pica en la puerta: con un muro de tablones de lado a lado y la puerta en un extremo, la ruta
	 * sin límite pica en línea recta; con la zona de la partida, todos los bloques que pica están en la puerta.
	 */
	@GameTest(structure = ARENA, maxTicks = 40)
	fun picarSoloEnLaPuerta(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(12, y, z), if (y <= 3) Blocks.OAK_PLANKS.defaultBlockState() else Blocks.STONE_BRICKS.defaultBlockState(), 2)
		val gate = BlockBox(Pos(origin.x + 12.0, origin.y + 1.0, origin.z + 8.0), Pos(origin.x + 12.0, origin.y + 3.0, origin.z + 10.0))
		fun breaks(canDig: ((Int, Int, Int) -> Boolean)?): List<Cell> {
			val route = RoutePlanner.plan(origin.x + 2.5, origin.y + 1.0, origin.z + 0.5, origin.x + 20.5, origin.y + 1.0, origin.z + 0.5,
				LevelCells(helper.level, ItemStack(Items.IRON_AXE), canDig), RouteOptions(maxNodes = 4000, reach = 1.0))
			helper.assertTrue(route != null && route.complete, "sin ruta completa (zona: ${canDig != null})")
			return route!!.steps.flatMap { it.breaks }
		}
		helper.succeedWhen {
			val free = breaks(null)
			val limited = breaks { x, y, z -> gate.contains(Pos(x.toDouble(), y.toDouble(), z.toDouble())) }
			helper.assertTrue(free.any { it.z - origin.z < 8 }, "sin límite debería picar fuera de la puerta: $free")
			helper.assertTrue(limited.isNotEmpty() && limited.all { gate.contains(Pos(it.x.toDouble(), it.y.toDouble(), it.z.toDouble())) }, "con la zona pica fuera de la puerta: $limited")
			report(helper, "picarSoloEnLaPuerta", "sin límite pica en z ${free.map { it.z - origin.z }.distinct()}, con la zona en z ${limited.map { it.z - origin.z }.distinct()}")
		}
	}

	/**
	 * Sin defensores cerca, el invasor elige al jugador más cercano en supervivencia; no al de creativo ni al que está a
	 * más de 16 bloques.
	 */
	@GameTest(structure = ARENA, maxTicks = 20)
	fun invasorBuscaJugador(helper: GameTestHelper) {
		val origin = flat(helper)
		fun player(mode: GameType, x: Double) = helper.makeMockPlayer(mode).also { it.setPos(origin.x + x, origin.y + 1.0, origin.z + 5.5) }
		val creative = player(GameType.CREATIVE, 3.5)
		val near = player(GameType.SURVIVAL, 10.5)
		val far = player(GameType.SURVIVAL, 22.5)
		helper.succeedWhen {
			val chosen = BattleDirector.nearestPlayer(listOf(creative, near, far), origin.x + 2.5, origin.z + 5.5)
			helper.assertTrue(chosen === near, "eligió a ${chosen?.gameMode()} en x = ${chosen?.x?.minus(origin.x)}")
			helper.assertTrue(BattleDirector.nearestPlayer(listOf(creative, far), origin.x + 2.5, origin.z + 5.5) == null, "eligió al creativo o al lejano")
			report(helper, "invasorBuscaJugador", "elige al de supervivencia a 8 bloques")
		}
	}

	/** Un mapa pequeño sobre el llano de la prueba: una oleada, sin aliados de inicio, cuenta atrás de 1 s. */
	private fun testMap(origin: BlockPos, invaderSpawns: List<Pos>, rally: Pos, wave: Wave, reinforcements: Reinforcements? = null,
		posts: List<DefensePost> = emptyList(), gates: List<Gate> = emptyList()) = MapDef(
		id = "prueba", name = "Prueba",
		area = BlockBox(Pos(origin.x.toDouble(), origin.y.toDouble(), origin.z.toDouble()), Pos(origin.x + 22.0, origin.y + 6.0, origin.z + 10.0)),
		gates = gates, playerSpawns = listOf(rally), invaderSpawns = invaderSpawns, defensePosts = posts, rallyPoints = listOf(rally),
		reinforcements = reinforcements, waves = listOf(wave), lives = 3, countdownSeconds = 1.0, intermissionSeconds = 1.0,
	)

	/** El punto de pie en (x, z) del llano: centro de la casilla, encima del suelo. */
	private fun at(origin: BlockPos, x: Int, z: Int) = Pos(origin.x + x + 0.5, origin.y + 1.0, origin.z + z + 0.5)

	/** Llano de piedra en toda la estructura, sin muros: devuelve la esquina (y = suelo). */
	private fun flat(helper: GameTestHelper): BlockPos {
		val origin = helper.absolutePos(BlockPos(0, 0, 0))
		for (x in 0..22) for (z in 0..10) {
			helper.level.setBlock(origin.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2)
			for (y in 1..6) helper.level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2)
		}
		return origin
	}

	/** Una línea por prueba superada, con los ticks: así se pueden sacar tiempos de los registros. */
	private fun report(helper: GameTestHelper, name: String, detail: String) =
		Bastion.LOGGER.info("[bastion] Prueba $name: bien en ${helper.tick} ticks (${"%.1f".format(helper.tick / 20.0)} s); $detail")

	private fun scene(helper: GameTestHelper) = AssaultScene(helper.level, helper.absolutePos(BlockPos(1, 0, 1)), Direction.EAST)

	/** Sin trampas: ningún salto de más de 1,5 bloques entre un tick y el siguiente. */
	private fun watchNoTeleport(helper: GameTestHelper, invader: Invader) {
		var last = invader.position()
		helper.onEachTick {
			val now = invader.position()
			if (now.distanceToSqr(last) > 1.5 * 1.5) helper.fail("El invasor ha saltado de $last a $now en un tick")
			last = now
		}
	}

	companion object {
		const val ARENA = "bastion-gametest:arena"
	}
}
