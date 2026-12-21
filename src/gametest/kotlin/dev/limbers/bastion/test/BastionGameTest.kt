package dev.limbers.bastion.test

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.director.Battle
import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.unit.AllyBolt
import dev.limbers.bastion.unit.BoltBlast
import dev.limbers.bastion.unit.ArcaneBolt
import dev.limbers.bastion.unit.ArcaneMagic
import dev.limbers.bastion.unit.Archery
import dev.limbers.bastion.unit.BoltShot
import dev.limbers.bastion.unit.Pyromancy
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.Invader
import dev.limbers.bastion.unit.Defender
import dev.limbers.bastion.unit.InvaderMage
import dev.limbers.bastion.unit.SiegeUnit
import dev.limbers.bastion.world.Debris
import dev.limbers.bastion.world.GateWalls
import dev.limbers.bastion.world.BastionBlocks
import dev.limbers.bastion.world.Digging
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.core.unit.Variation
import dev.limbers.bastion.core.flow.Box
import dev.limbers.bastion.core.flow.FlowField
import dev.limbers.bastion.core.route.Cell
import dev.limbers.bastion.core.route.RouteOptions
import dev.limbers.bastion.core.route.RoutePlanner
import dev.limbers.bastion.world.LevelCells
import dev.limbers.bastion.debug.AssaultScene
import dev.limbers.bastion.core.game.Phase
import dev.limbers.bastion.core.game.WaveStall
import dev.limbers.bastion.core.unit.ArcherAdvance
import dev.limbers.bastion.core.map.BlockBox
import dev.limbers.bastion.core.map.DefensePost
import dev.limbers.bastion.core.map.Gate
import dev.limbers.bastion.core.map.MapDef
import dev.limbers.bastion.core.map.Pacing
import dev.limbers.bastion.core.map.Place
import dev.limbers.bastion.core.map.Pos
import dev.limbers.bastion.core.map.PostKind
import dev.limbers.bastion.core.map.Reinforcements
import dev.limbers.bastion.core.map.Replace
import dev.limbers.bastion.core.map.UnitCount
import dev.limbers.bastion.core.map.UnitSpawn
import dev.limbers.bastion.core.map.Wall
import dev.limbers.bastion.core.map.Wave
import dev.limbers.bastion.core.wave.WaveStage
import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.game.DefenseLines
import dev.limbers.bastion.game.OrderItems
import dev.limbers.bastion.core.orders.EscortMode
import dev.limbers.bastion.core.orders.Rescue
import dev.limbers.bastion.game.SiegeGame
import dev.limbers.bastion.game.SiegeGames
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.AABB
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import dev.limbers.bastion.unit.Bolt
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import dev.limbers.bastion.core.unit.AreaDamage
import net.minecraft.world.level.GameType
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.SnowLayerBlock
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.item.FallingBlockEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.level.gamerules.GameRules
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.sqrt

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
	 * Una brecha que no se cruza a pie, como la del oeste de Ice Castle: el patio y la base del muro (x 12, y 2-5) están un
	 * bloque más altos que el suelo de fuera, y un mordisco abre el hueco a partir de y 3, dos por encima del suelo de fuera.
	 * Hay brecha, pero el mago de fuera sigue con el muro y el arquero, delante de la puerta. Otro mordisco abre lo de abajo:
	 * el campo de andar se recalcula y ya llega a los dos (docs/planes/ice-castle.md).
	 */
	@GameTest(structure = ARENA, maxTicks = 400, maxAttempts = 5, requiredSuccesses = 5)
	fun brechaEnAltoNoSeCruza(helper: GameTestHelper) {
		val origin = flat(helper)
		for (x in 12..22) for (z in 0..10) helper.level.setBlock(origin.offset(x, 1, z), Blocks.STONE.defaultBlockState(), 2)
		for (z in 0..10) for (y in 2..6) if (y == 6 || z !in 3..7) helper.level.setBlock(origin.offset(12, y, z), bricks, 2)
		fun up(x: Int) = Pos(origin.x + x + 0.5, origin.y + 2.0, origin.z + 5.5)
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = up(14),
			walls = listOf(Wall(Pos(origin.x + 12.0, origin.y + 2.0, origin.z + 3.0), Pos(origin.x + 12.0, origin.y + 5.0, origin.z + 7.0), "minecraft:dark_oak_planks")))
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 9)), rally = up(18), wave = wave, gates = listOf(gate), intermission = 10.0)
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		stillInvaders(helper, game)
		val b = game.battle
		var mage: SiegeUnit? = null
		var archer: SiegeUnit? = null
		var step = 0
		var high = ""
		helper.succeedWhen {
			val walls = game.walls ?: error("la partida no tiene muros")
			if (step == 0) {
				helper.assertTrue(game.state.phase == Phase.WAVE && b.approachFlow != null && b.castle != null, "esperando a la oleada y a los campos")
				mage = game.spawnAt("invader_wizard", at(origin, 6, 3).let { Vec3(it.x, it.y, it.z) })!!.also { it.isNoAi = true }
				archer = game.spawnAt("invader_archer", at(origin, 6, 7).let { Vec3(it.x, it.y, it.z) })!!.also { it.isNoAi = true }
				walls.bite(origin.offset(12, 4, 5), null)
				step = 1
			}
			if (step == 1) {
				helper.assertTrue(game.state.breached, "el hueco en alto no cuenta como brecha")
				helper.assertTrue(!b.reaches(b.flow, mage!!) && b.siegesWall(mage!!) && b.flowFor(archer!!) === b.approachFlow,
					"con el hueco en alto el mago deja el muro (${b.siegesWall(mage!!)}) o el arquero la puerta")
				high = "con el hueco en alto, el mago sigue con el muro"
				walls.bite(origin.offset(12, 2, 5), null)
				step = 2
			}
			helper.assertTrue(b.reaches(b.flow, mage!!) && b.reaches(b.flow, archer!!), "el campo de andar aún no llega a los de fuera")
			helper.assertTrue(!b.siegesWall(mage!!) && b.flowFor(archer!!) === b.flow, "con paso, el mago sigue con el muro o el arquero no entra")
			game.stop(discard = true)
			report(helper, "brechaEnAltoNoSeCruza", "$high; con paso, los dos entran")
		}
	}

	/**
	 * Una ladera nevada, como el camino de Ice Castle: de una losa (x 7) a 3 capas de nieve (x 8), 0,75 más arriba, que hay
	 * que saltar; luego una alfombra (x 9) y, un bloque más arriba (x 10), 4 capas de nieve en la mitad norte (z 0..5), que
	 * piden un salto de 1,31, imposible, y 2 en la sur. Luego más nieve y alfombra, y bajar. Los diez invasores, que salen
	 * por el norte, la cruzan por el sur siguiendo el campo, en 30 s o menos.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun campoEnLaderaNevada(helper: GameTestHelper) {
		val origin = flat(helper)
		// Por x: los bloques de piedra y las capas de nieve encima (-1, una alfombra; -2, una losa).
		val slope = listOf(5 to (0 to 1), 6 to (0 to 2), 7 to (0 to -2), 8 to (1 to 3), 9 to (1 to -1), 10 to (2 to 4), 11 to (2 to 3), 12 to (2 to -1), 13 to (2 to 2), 14 to (1 to 3), 15 to (1 to 1), 16 to (0 to 3), 17 to (0 to 2))
		for ((x, ground) in slope) for (z in 0..10) {
			val (stone, layers) = ground
			val cover = if (x == 10 && z > 5) 2 else layers
			for (y in 1..stone) helper.level.setBlock(origin.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2)
			helper.level.setBlock(origin.offset(x, stone + 1, z), when (cover) {
				-1 -> BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:brown_carpet")).defaultBlockState()
				-2 -> Blocks.SPRUCE_SLAB.defaultBlockState()
				else -> Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, cover)
			}, 2)
		}
		val box = Box(origin.x, origin.y + 1, origin.z, origin.x + 22, origin.y + 6, origin.z + 10)
		val flow = FlowField.compute(box, (0..10).map { Cell(origin.x + 21, origin.y + 1, origin.z + it) }, LevelCells(helper.level, ItemStack(Items.IRON_AXE)))
		val battle = Battle(helper.level, flow)
		val invaders = (0 until 10).map { i ->
			BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(2 + i % 2, 1, i / 2), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		}
		BattleDirector.start(battle)
		invaders.forEach { watchNoTeleport(helper, it) }
		helper.succeedWhen {
			helper.assertTrue(invaders.all { it.x >= origin.x + 18 }, "van por x ${invaders.map { (it.x - origin.x).toInt() }}")
			report(helper, "campoEnLaderaNevada", "los ${invaders.size} al otro lado de la ladera")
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

	// --- Arqueros ---

	/**
	 * El arquero aliado guarda la muralla: en una plataforma a 4 de alto, dispara a un invasor quieto a 18 bloques, le
	 * acierta con flechas de unos 5 puntos (la ficha) y no baja de la plataforma.
	 */
	@GameTest(structure = ARENA, maxTicks = 500)
	fun arqueroGuardaMuralla(helper: GameTestHelper) {
		val origin = flat(helper)
		for (x in 0..2) for (z in 4..6) helper.level.setBlock(origin.offset(x, 4, z), Blocks.STONE.defaultBlockState(), 2)
		val post = origin.offset(1, 5, 5)
		val archer = BastionEntities.ALLY_ARCHER.type.spawn(helper.level, post, EntitySpawnReason.COMMAND)!!.also { it.post = post }
		val target = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(19, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val hits = ArrayList<Float>()
		var last = target.health
		helper.onEachTick {
			if (target.health < last) hits.add(last - target.health)
			last = target.health
			if (archer.y < post.y - 0.5) helper.fail("el arquero ha bajado de la plataforma (y = ${archer.y - origin.y})")
		}
		helper.succeedWhen {
			helper.assertTrue(hits.size >= 2, "solo ${hits.size} flechas acertadas (${archer.bow.shots} sueltas)")
			helper.assertTrue(hits.all { it in 4f..6f }, "daño por flecha fuera de 4-6: $hits")
			listOf(archer, target).forEach { it.discard() }
			report(helper, "arqueroGuardaMuralla", "${hits.size} aciertos de ${archer.bow.shots} sueltas, daño $hits")
		}
	}

	/**
	 * Fuego amigo: un soldado aliado quieto entre el arquero aliado y el invasor. Las flechas que chocan con el soldado
	 * se paran sin quitarle vida. Alguna puede pasarle por encima o al lado (la curva y la dispersión del juego) y dar al
	 * invasor: es lo que haría una flecha de verdad, y la prueba no lo prohíbe.
	 */
	@GameTest(structure = ARENA, maxTicks = 300)
	fun flechaRespetaBando(helper: GameTestHelper) {
		val origin = flat(helper)
		val archer = BastionEntities.ALLY_ARCHER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!
		val friend = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(5, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val enemy = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(14, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		// Otras pruebas corren a la vez: el contador es de todo el servidor, así que solo se cuenta mientras el soldado
		// aliado no haya perdido vida y se exige que suba al menos una vez.
		val stopsBefore = Archery.friendlyStops
		helper.onEachTick {
			if (friend.health < friend.maxHealth) helper.fail("el soldado aliado ha perdido vida: ${friend.health}")
		}
		helper.succeedWhen {
			helper.assertTrue(archer.bow.shots >= 3, "solo ${archer.bow.shots} sueltas")
			helper.assertTrue(helper.tick >= 120, "esperando a que vuelen las flechas")
			helper.assertTrue(Archery.friendlyStops > stopsBefore, "ninguna flecha se ha parado en el soldado aliado")
			val passed = enemy.health < enemy.maxHealth
			listOf(archer, friend, enemy).forEach { it.discard() }
			report(helper, "flechaRespetaBando", "${archer.bow.shots} sueltas, aliado sin heridas; invasor de detrás ${if (passed) "alcanzado por encima" else "intacto"}")
		}
	}

	/**
	 * No tira contra el muro: el arquero aliado ve al invasor por una rendija a la altura de los ojos, pero la flecha
	 * sube en su curva y daría en el dintel. No suelta ninguna en 5 s. Con la rendija abierta hasta arriba, sí dispara.
	 */
	@GameTest(structure = ARENA, maxTicks = 200)
	fun arqueroNoTiraAlMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		val stone = Blocks.STONE.defaultBlockState()
		for (z in 3..7) for (y in 1..5) if (!(z == 5 && y == 2)) helper.level.setBlock(origin.offset(9, y, z), stone, 2)
		val archer = BastionEntities.ALLY_ARCHER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!
		val target = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(19, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		var opened = false
		var shotsBlocked = -1
		helper.onEachTick {
			if (archer.target == null) archer.target = target
			if (helper.tick == 100L) {
				shotsBlocked = archer.bow.shots
				helper.assertTrue(archer.sensing.hasLineOfSight(target), "el arquero no ve al invasor por la rendija")
				helper.assertTrue(shotsBlocked == 0, "ha tirado $shotsBlocked flechas contra el muro")
				for (y in 3..5) helper.level.setBlock(origin.offset(9, y, 5), Blocks.AIR.defaultBlockState(), 2)
				opened = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(opened && archer.bow.shots > 0, "con el hueco abierto aún no ha disparado")
			listOf(archer, target).forEach { it.discard() }
			report(helper, "arqueroNoTiraAlMuro", "0 sueltas con la rendija; dispara al abrir el hueco (tick ${helper.tick})")
		}
	}

	/**
	 * Cadencia de la ficha: la primera flecha tras tensar 20 ticks o más, y luego una cada 30-40 ticks el aliado y cada
	 * 40-60 el invasor (con 2 ticks de margen). Dos carriles separados, blancos quietos a 10 bloques.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun cadenciaDeArqueros(helper: GameTestHelper) {
		val origin = flat(helper)
		val ally = BastionEntities.ALLY_ARCHER.type.spawn(helper.level, origin.offset(2, 1, 1), EntitySpawnReason.COMMAND)!!
		val allyTarget = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(12, 1, 1), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val invader = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(20, 1, 9), EntitySpawnReason.COMMAND)!!
		val invaderTarget = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(10, 1, 9), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val allyShots = ArrayList<Long>()
		val invaderShots = ArrayList<Long>()
		helper.onEachTick {
			if (ally.bow.shots > allyShots.size) allyShots.add(helper.tick)
			if (invader.bow.shots > invaderShots.size) invaderShots.add(helper.tick)
		}
		fun check(name: String, shots: List<Long>, range: IntRange) {
			helper.assertTrue(shots.size >= 4, "$name: solo ${shots.size} sueltas")
			helper.assertTrue(shots.first() >= ArcherTiming.DRAW_TICKS, "$name: primera suelta en el tick ${shots.first()}")
			val gaps = shots.zipWithNext { a, b -> (b - a).toInt() }
			helper.assertTrue(gaps.all { it in (range.first - 2)..(range.last + 2) }, "$name: intervalos $gaps fuera de $range")
		}
		helper.succeedWhen {
			check("aliado", allyShots, 30..40)
			check("invasor", invaderShots, 40..60)
			listOf(ally, allyTarget, invader, invaderTarget).forEach { it.discard() }
			report(helper, "cadenciaDeArqueros", "aliado ${allyShots.zipWithNext { a, b -> b - a }}, invasor ${invaderShots.zipWithNext { a, b -> b - a }} ticks")
		}
	}

	/**
	 * El arquero invasor avanza con el campo de flujo mientras no tiene tiro, se para a 20 bloques o menos del defensor
	 * y le dispara antes de llegar a él. Al borde del alcance la dispersión del juego hace fallar a menudo: hay tiempo
	 * para unas 12 sueltas.
	 */
	@GameTest(structure = ARENA, maxTicks = 600)
	fun arqueroAvanzaYApoya(helper: GameTestHelper) {
		val origin = flat(helper)
		val a = origin.offset(0, 1, 0)
		val b = origin.offset(22, 3, 10)
		val flow = FlowField.compute(Box(a.x, a.y, a.z, b.x, b.y, b.z), listOf(origin.offset(21, 1, 5).let { Cell(it.x, it.y, it.z) }), LevelCells(helper.level, ItemStack(Items.IRON_AXE)))
		val battle = Battle(helper.level, flow)
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(0, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		val defender = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(22, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		// La escolta: con un soldado invasor vivo el arquero apoya desde fuera aunque falle (si no, entraría a pelear).
		val escort = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(0, 1, 10), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		BattleDirector.start(battle)
		val startX = archer.x
		var hitAt = -1.0
		helper.onEachTick { if (hitAt < 0 && defender.health < defender.maxHealth) hitAt = defender.x - archer.x }
		helper.succeedWhen {
			helper.assertTrue(hitAt > 0, "aún no le ha acertado (${archer.bow.shots} sueltas, va por x = ${"%.1f".format(archer.x - origin.x)})")
			helper.assertTrue(archer.x > startX + 0.5, "no ha avanzado")
			helper.assertTrue(hitAt in 2.5..20.5, "le acertó a ${"%.1f".format(hitAt)} bloques")
			BattleDirector.stop(battle)
			listOf(archer, defender, escort).forEach { it.discard() }
			report(helper, "arqueroAvanzaYApoya", "avanzó ${"%.1f".format(archer.x - startX)} bloques y acertó a ${"%.1f".format(hitAt)}")
		}
	}

	// --- El pirómano aliado (docs/planes/piromano.md) ---

	/**
	 * El pirómano guarda la muralla: en una plataforma a 4 de alto, lanza su bola a un invasor quieto a 18 bloques. Cada
	 * acierto quita 6 (la bola de Bedrock), la primera suelta llega tras cargar 20 ticks, luego una cada 60-80 ticks (con
	 * 2 de margen), y no baja de la plataforma.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun piromanoGuardaMuralla(helper: GameTestHelper) {
		val origin = flat(helper)
		for (x in 0..2) for (z in 4..6) helper.level.setBlock(origin.offset(x, 4, z), Blocks.STONE.defaultBlockState(), 2)
		val post = origin.offset(1, 5, 5)
		val pyro = BastionEntities.ALLY_PYROMANCER.type.spawn(helper.level, post, EntitySpawnReason.COMMAND)!!.also { it.post = post }
		val target = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(19, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val hits = ArrayList<Float>()
		val shots = ArrayList<Long>()
		var last = target.health
		helper.onEachTick {
			if (target.health < last) hits.add(last - target.health)
			last = target.health
			if (pyro.fireball.shots > shots.size) shots.add(helper.tick)
			if (pyro.y < post.y - 0.5) helper.fail("el pirómano ha bajado de la plataforma (y = ${pyro.y - origin.y})")
		}
		helper.succeedWhen {
			helper.assertTrue(hits.size >= 3, "solo ${hits.size} aciertos (${pyro.fireball.shots} sueltas)")
			// El golpe directo (6) y la explosión llegan en el mismo tick: el juego no los suma, se queda con el mayor
			// (docs/planes/dano-en-area.md). Aquí la explosión queda por debajo de 6 (estalla en el cuerpo, a más de un
			// bloque de sus pies), así que cada bola quita justo 6; sumados serían 7 o más (la explosión quita al menos 1).
			helper.assertTrue(hits.all { abs(it - AllyBolt.DAMAGE) < 0.01f }, "daño por bola distinto de ${AllyBolt.DAMAGE}: $hits")
			helper.assertTrue(shots.first() >= ArcherTiming.DRAW_TICKS, "primera suelta en el tick ${shots.first()}, sin cargar")
			val gaps = shots.zipWithNext { a, b -> (b - a).toInt() }
			helper.assertTrue(gaps.all { it in 59..81 }, "intervalos $gaps fuera de 60-80")
			listOf(pyro, target).forEach { it.discard() }
			report(helper, "piromanoGuardaMuralla", "${hits.size} aciertos de ${shots.size} sueltas, daño $hits, intervalos $gaps ticks")
		}
	}

	/**
	 * Con el director: un invasor cerca, tapado por un muro, y otro más lejos a la vista. El pirómano no gasta bolas en
	 * el tapado: le da al de la vista.
	 */
	@GameTest(structure = ARENA, maxTicks = 300)
	fun piromanoBuscaTiroLimpio(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..4) for (y in 1..3) helper.level.setBlock(origin.offset(6, y, z), Blocks.STONE.defaultBlockState(), 2)
		val battle = flatBattle(helper, origin)
		val post = origin.offset(2, 1, 5)
		val pyro = BastionEntities.ALLY_PYROMANCER.type.spawn(helper.level, post, EntitySpawnReason.COMMAND)!!.also { it.post = post; battle.add(it) }
		val hidden = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(8, 1, 2), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		val exposed = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(16, 1, 8), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		BattleDirector.start(battle)
		helper.onEachTick {
			if (hidden.health < hidden.maxHealth) helper.fail("le ha dado al invasor tapado por el muro")
		}
		helper.succeedWhen {
			helper.assertTrue(exposed.maxHealth - exposed.health >= 2 * AllyBolt.DAMAGE - 0.01f, "al de la vista le quedan ${exposed.health} de ${exposed.maxHealth} (${pyro.fireball.shots} sueltas)")
			BattleDirector.stop(battle)
			listOf(pyro, hidden, exposed).forEach { it.discard() }
			report(helper, "piromanoBuscaTiroLimpio", "${pyro.fireball.shots} sueltas, todas al invasor de la vista")
		}
	}

	/**
	 * Fuego amigo: un soldado aliado se cruza delante de una bola ya en vuelo. La bola choca con él, desaparece sin
	 * quitarle vida y el invasor de detrás queda intacto. Y el pirómano, por su cuenta, no suelta con un aliado en medio.
	 */
	@GameTest(structure = ARENA, maxTicks = 200)
	fun bolaRespetaBando(helper: GameTestHelper) {
		val origin = flat(helper)
		val pyro = BastionEntities.ALLY_PYROMANCER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.post = it.blockPosition() }
		val friend = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(7, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val enemy = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(14, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		var bolt: AllyBolt? = null
		helper.onEachTick {
			if (pyro.target == null) pyro.target = enemy
			if (friend.health < friend.maxHealth) helper.fail("el soldado aliado ha perdido vida: ${friend.health}")
			if (enemy.health < enemy.maxHealth) helper.fail("la bola ha pasado a través del aliado y ha dado al invasor")
			// A mano, como si el aliado se hubiera cruzado tras la suelta.
			if (helper.tick == 100L) bolt = Pyromancy.shoot(pyro, enemy) ?: error("no se pudo lanzar la bola")
		}
		helper.succeedWhen {
			helper.assertTrue(helper.tick >= 140, "esperando a la bola")
			helper.assertTrue(bolt?.isRemoved == true, "la bola sigue en vuelo")
			helper.assertTrue(pyro.fireball.shots == 0, "ha soltado ${pyro.fireball.shots} bolas por su cuenta con un aliado en medio")
			listOf(pyro, friend, enemy).forEach { it.discard() }
			report(helper, "bolaRespetaBando", "la bola se para en el aliado sin herirle; 0 sueltas por su cuenta")
		}
	}

	/**
	 * Los aliados no rompen el castillo (Limbers, 2026-12-06): con `mobGriefing` activado, una bola contra un muro de
	 * tablones y otra contra un bloque de TNT. Los bloques siguen ahí, sin fuego y sin TNT encendida.
	 */
	@GameTest(structure = ARENA, maxTicks = 100)
	fun bolaNoRompeNiQuema(helper: GameTestHelper) {
		val origin = flat(helper)
		val griefing = helper.level.gameRules.get(GameRules.MOB_GRIEFING)
		helper.level.gameRules.set(GameRules.MOB_GRIEFING, true, helper.level.server)
		for (z in 3..7) for (y in 1..3) helper.level.setBlock(origin.offset(9, y, z), Blocks.OAK_PLANKS.defaultBlockState(), 2)
		val tnt = origin.offset(9, 2, 9)
		helper.level.setBlock(tnt, Blocks.TNT.defaultBlockState(), 2)
		val pyro = BastionEntities.ALLY_PYROMANCER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val bolts = ArrayList<AllyBolt>()
		helper.onEachTick {
			if (helper.tick == 5L) {
				for (at in listOf(origin.offset(9, 2, 5), tnt)) bolts.add(Pyromancy.launch(pyro, Vec3.atCenterOf(at).subtract(Pyromancy.origin(pyro))) ?: error("no se pudo lanzar la bola"))
			}
		}
		helper.succeedWhen {
			helper.assertTrue(helper.tick >= 60, "esperando a las bolas")
			helper.assertTrue(bolts.size == 2 && bolts.all { it.isRemoved }, "alguna bola sigue en vuelo")
			for (z in 3..7) for (y in 1..3) helper.assertTrue(helper.level.getBlockState(origin.offset(9, y, z)).`is`(Blocks.OAK_PLANKS), "falta un tablón en z ${z}, y ${y}")
			helper.assertTrue(helper.level.getBlockState(tnt).`is`(Blocks.TNT), "la TNT ya no está")
			val area = AABB(Vec3.atLowerCornerOf(origin), Vec3.atLowerCornerOf(origin.offset(23, 7, 11)))
			helper.assertTrue(helper.level.getEntitiesOfClass(PrimedTnt::class.java, area).isEmpty(), "la TNT se ha encendido")
			for (x in 0..22) for (z in 0..10) for (y in 1..6) helper.assertTrue(!helper.level.getBlockState(origin.offset(x, y, z)).`is`(BlockTags.FIRE), "hay fuego en $x, $y, $z")
			pyro.discard()
			helper.level.gameRules.set(GameRules.MOB_GRIEFING, griefing, helper.level.server)
			report(helper, "bolaNoRompeNiQuema", "tablones y TNT intactos, sin fuego, con mobGriefing activado")
		}
	}

	// --- El empate de los arqueros (docs/planes/empate-arqueros.md) ---

	/** Batalla en el llano con el campo de flujo hacia (21, 5), como `arqueroAvanzaYApoya`. */
	private fun flatBattle(helper: GameTestHelper, origin: BlockPos): Battle {
		val a = origin.offset(0, 1, 0)
		val b = origin.offset(22, 3, 10)
		return Battle(helper.level, FlowField.compute(Box(a.x, a.y, a.z, b.x, b.y, b.z), listOf(origin.offset(21, 1, 5).let { Cell(it.x, it.y, it.z) }),
			LevelCells(helper.level, ItemStack(Items.IRON_AXE))))
	}

	/**
	 * Retira las flechas en vuelo del llano, como si todas fallaran. Sirve para probar el fuego ineficaz: a una
	 * criatura invulnerable el juego no deja apuntarle (`canBeSeenAsEnemy`).
	 */
	private fun dropArrows(helper: GameTestHelper, origin: BlockPos) =
		helper.level.getEntitiesOfClass(AbstractArrow::class.java, AABB(Vec3.atLowerCornerOf(origin), Vec3.atLowerCornerOf(origin.offset(23, 8, 11)))).forEach { it.discard() }

	/** Un soldado aliado en su puesto (su sitio), con el radio de la partida. */
	private fun guard(helper: GameTestHelper, at: BlockPos, battle: Battle) =
		BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, at, EntitySpawnReason.COMMAND)!!.also {
			it.post = at
			it.postRadius = 6.0
			battle.add(it)
		}

	/**
	 * Sin escolta y sin hacer daño (sus flechas se retiran en el aire, como si fallaran), el arquero invasor suelta 4 flechas,
	 * deja el arco, cruza la puerta (de x 8 a x 12) andando y pelea dentro cuerpo a cuerpo. Mientras entra no suelta.
	 */
	@GameTest(structure = ARENA, maxTicks = 700)
	fun arqueroEntraSinEscolta(helper: GameTestHelper) {
		val origin = flat(helper)
		val battle = flatBattle(helper, origin)
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(0, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		archer.gate = Vec3(origin.x + 8.5, origin.y + 1.0, origin.z + 5.5) to Vec3(origin.x + 12.5, origin.y + 1.0, origin.z + 5.5)
		val defender = guard(helper, origin.offset(18, 1, 5), battle)
		BattleDirector.start(battle)
		var shotsAtAdvance = -1
		var crossed = false
		var hitInside = false
		var lastHealth = defender.health
		helper.onEachTick {
			if (shotsAtAdvance < 0) dropArrows(helper, origin)
			if (shotsAtAdvance < 0 && archer.advance.state != ArcherAdvance.State.SUPPORT) shotsAtAdvance = archer.bow.shots
			if (archer.isAlive && archer.pastGate()) crossed = true
			// Un golpe suyo ya dentro: el defensor pierde vida después del cruce (sus flechas ya no salen).
			if (crossed && defender.health < lastHealth) hitInside = true
			lastHealth = defender.health
			if (shotsAtAdvance >= 0 && archer.bow.shots > shotsAtAdvance) helper.fail("ha soltado mientras entraba")
		}
		helper.succeedWhen {
			helper.assertTrue(shotsAtAdvance >= ArcherAdvance.WINDOW, "aún apoya desde fuera (${archer.bow.shots} sueltas)")
			helper.assertTrue(crossed, "no ha cruzado la puerta (va por x = ${"%.1f".format(archer.x - origin.x)})")
			helper.assertTrue(hitInside, "dentro aún no ha golpeado")
			BattleDirector.stop(battle)
			listOf(archer, defender).forEach { it.discard() }
			report(helper, "arqueroEntraSinEscolta", "$shotsAtAdvance sueltas sin daño, entró y peleó dentro")
		}
	}

	/** Con un soldado invasor vivo (la escolta), el arquero sigue apoyando desde fuera aunque no haga daño. */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun arqueroCubreConEscolta(helper: GameTestHelper) {
		val origin = flat(helper)
		val battle = flatBattle(helper, origin)
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(0, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		val escort = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(0, 1, 10), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		val defender = guard(helper, origin.offset(18, 1, 5), battle)
		BattleDirector.start(battle)
		helper.onEachTick {
			dropArrows(helper, origin)
			if (archer.advance.state != ArcherAdvance.State.SUPPORT) helper.fail("ha dejado de apoyar con escolta")
		}
		helper.succeedWhen {
			helper.assertTrue(archer.bow.shots >= 6, "solo ${archer.bow.shots} sueltas")
			BattleDirector.stop(battle)
			listOf(archer, escort, defender).forEach { it.discard() }
			report(helper, "arqueroCubreConEscolta", "${archer.bow.shots} sueltas sin daño y sigue fuera")
		}
	}

	/**
	 * Tres soldados en sus puestos y un arquero invasor (con escolta, para que no entre) a 16 bloques. Las flechas no
	 * llegan (se retiran en el aire) y aun así salen dos a por él, uno se queda guardando todo el tiempo, lo matan y
	 * vuelven cada uno a su puesto.
	 */
	@GameTest(structure = ARENA, maxTicks = 700)
	fun guardiasSalenAunqueFallen(helper: GameTestHelper) {
		val origin = flat(helper)
		val battle = flatBattle(helper, origin)
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		val escort = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(0, 1, 10), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		val guards = listOf(3, 5, 7).map { z -> guard(helper, origin.offset(18, 1, z), battle) }
		BattleDirector.start(battle)
		var most = 0
		helper.onEachTick {
			dropArrows(helper, origin)
			most = maxOf(most, guards.count { it.sortieTarget != null })
			if (guards.none { it.sortieTarget == null && it.id !in battle.sortie.returning && it.distanceToSqr(Vec3.atBottomCenterOf(it.post!!)) <= 36.0 })
				helper.fail("nadie guarda los puestos")
		}
		helper.succeedWhen {
			helper.assertTrue(most == 2, "salieron $most (se esperaban 2)")
			helper.assertTrue(!archer.isAlive, "el arquero sigue vivo")
			helper.assertTrue(battle.sortie.active == null && battle.sortie.returning.isEmpty(), "aún no han vuelto todos")
			helper.assertTrue(guards.all { it.distanceToSqr(Vec3.atBottomCenterOf(it.post!!)) <= 2.5 * 2.5 }, "alguno no está en su puesto")
			BattleDirector.stop(battle)
			(guards + escort).forEach { it.discard() }
			report(helper, "guardiasSalenAunqueFallen", "salieron 2, quedó 1; tirador abatido y de vuelta a los puestos")
		}
	}

	/**
	 * Los guerreros aguantan la brecha: con dos guerreros y dos soldados en sus puestos, ante un tirador que no
	 * alcanzan, sale un soldado (el otro se queda) y ningún guerrero.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun guerrerosNoSalen(helper: GameTestHelper) {
		val origin = flat(helper)
		val battle = flatBattle(helper, origin)
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		val escort = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(0, 1, 10), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		val warriors = listOf(4, 6).map { z ->
			val at = origin.offset(18, 1, z)
			BastionEntities.ALLY_WARRIOR.type.spawn(helper.level, at, EntitySpawnReason.COMMAND)!!.also { it.post = at; it.postRadius = 6.0; battle.add(it) }
		}
		val soldiers = listOf(2, 8).map { z -> guard(helper, origin.offset(18, 1, z), battle) }
		BattleDirector.start(battle)
		var most = 0
		helper.onEachTick {
			dropArrows(helper, origin)
			if (warriors.any { it.sortieTarget != null }) helper.fail("ha salido un guerrero")
			most = maxOf(most, soldiers.count { it.sortieTarget != null })
		}
		helper.succeedWhen {
			helper.assertTrue(most == 1, "salieron $most soldados (se esperaba 1)")
			BattleDirector.stop(battle)
			(warriors + soldiers + listOf(archer, escort)).forEach { it.discard() }
			report(helper, "guerrerosNoSalen", "salió 1 soldado; los guerreros, en la puerta")
		}
	}

	/**
	 * Partida real de una oleada con un arquero invasor y tres soldados aliados en sus puestos: la oleada termina en
	 * victoria por combate (la salida de la guardia lo abate), sin retirar invasores desde la prueba.
	 */
	@GameTest(structure = ARENA, maxTicks = 900)
	fun oleadaTerminaPorCombate(helper: GameTestHelper) {
		val origin = flat(helper)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_archer", 1)), batchSize = 1, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		listOf(3, 5, 7).forEach { z -> guard(helper, origin.offset(18, 1, z), game.battle) }
		var sallied = false
		helper.onEachTick { if (game.battle.sortie.active != null) sallied = true }
		helper.succeedWhen {
			helper.assertTrue(game.finished, "la partida sigue (${game.state.phase}, ${game.battle.invaders.size} invasores)")
			helper.assertTrue(game.state.phase == Phase.VICTORY, "terminó en ${game.state.phase}")
			helper.assertTrue(sallied, "ganó sin salida de la guardia")
			game.battle.defenders.forEach { it.discard() }
			report(helper, "oleadaTerminaPorCombate", "victoria por combate tras una salida")
		}
	}

	// --- La partida (fase 3) ---

	/**
	 * Oleada de 4 soldados, 2 arqueros y 1 mago en tandas de 2 cada 20 ticks, tras 1 s de cuenta atrás: todos salen a su
	 * hora por los dos puntos (ya no hay unidades sin rol que saltarse) y, al caer los 7, la partida (de una oleada) se gana.
	 */
	@GameTest(structure = ARENA, maxTicks = 200)
	fun partidaOleadas(helper: GameTestHelper) {
		val origin = flat(helper)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 3), at(origin, 2, 7)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 4), UnitCount("invader_archer", 2), UnitCount("invader_wizard", 1)), batchSize = 2, batchIntervalTicks = 20))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var cleared = false
		var mages = 0
		helper.onEachTick {
			if (!cleared && game.invaderSpawnTicks.size == 7 && game.ticks > 81) {
				mages = game.battle.invaders.count { it is InvaderMage }
				game.battle.invaders.forEach { it.discard() }
				cleared = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.phase == Phase.VICTORY, "la partida está en ${game.state.phase}")
			helper.assertTrue(game.invaderSpawnTicks == listOf(20L, 20L, 40L, 40L, 60L, 60L, 80L), "salidas en los ticks ${game.invaderSpawnTicks}; se esperaban 20, 20, 40, 40, 60, 60, 80")
			helper.assertTrue(game.skipped.isEmpty(), "saltadas: ${game.skipped}")
			helper.assertTrue(mages == 1, "magos en la oleada: $mages")
			helper.assertTrue(game.finished, "la partida no se ha cerrado")
			report(helper, "partidaOleadas", "salidas en ${game.invaderSpawnTicks}, $mages mago, victoria")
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
		val high = at(origin, 18, 10)
		// El invasor espera en la otra esquina, a más de 16 bloques: nadie pelea y la oleada no se acaba sola.
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 0, 0)), rally = at(origin, 1, 0),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0),
			reinforcements = Reinforcements(listOf(at(origin, 21, 9), at(origin, 20, 10)), listOf("ally_soldier", "ally_archer"),
				minField = 3, reservePerWave = 5, batch = 2, everySeconds = 1.0),
			posts = listOf(DefensePost(post, PostKind.FRONT), DefensePost(high, PostKind.HIGH)))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val seen = ArrayList<String>()
		var killed = false
		helper.onEachTick {
			// Oleada en el tick 20; refuerzos en los ticks 40 (2), 60 (1), 80 (0); cae uno en el 90 y se repone en el 100.
			if (game.ticks == 85L) seen.add("${game.battle.defenders.size}/${game.reserve}")
			if (game.ticks == 90L && !killed) { game.battle.defenders.first().discard(); killed = true }
			if (game.ticks == 105L) seen.add("${game.battle.defenders.size}/${game.reserve}")
			if (game.ticks == 110L) {
				// Los soldados, a la puerta (frontal); los arqueros, al puesto alto.
				fun block(p: Pos) = BlockPos(p.blockX, p.blockY, p.blockZ)
				helper.assertTrue(game.battle.defenders.all { it.post == block(if (it.unit.ranged != null) high else post) }, "algún refuerzo sin su puesto")
				helper.assertTrue(game.battle.defenders.any { it.unit.ranged != null }, "ningún arquero entre los refuerzos")
				game.battle.invaders.forEach { it.discard() }
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.finished, "la partida sigue (${game.state.phase})")
			helper.assertTrue(seen == listOf("3/2", "3/1"), "aliados/reserva: $seen; se esperaba 3/2 y 3/1")
			report(helper, "partidaRefuerzos", "aliados/reserva $seen")
		}
	}

	// --- Tope, etapas y derrota (fase 7, bloque B: docs/planes/fase-7.md) ---

	/**
	 * Tope de 4 invasores en el campo: una oleada de 12 en tandas de 2. Nunca hay más de 4 en pie, y cuando caen dos, la
	 * tanda siguiente entra entera, en el mismo tick (la reserva entra por grupos, no de uno en uno).
	 */
	@GameTest(structure = ARENA, maxTicks = 600)
	fun topeEnElCampo(helper: GameTestHelper) {
		val origin = flat(helper)
		// Lejos de todo, para que nadie pelee: solo cuenta quién nace y cuándo.
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 0, 0), at(origin, 0, 10)), rally = at(origin, 22, 5), fieldCap = 4,
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 12)), batchSize = 2, batchIntervalTicks = 10))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var maxAlive = 0
		var full = 0
		helper.onEachTick {
			val alive = game.battle.invaders.count { it.isAlive && !it.isRemoved }
			maxAlive = maxOf(maxAlive, alive)
			// Con el campo lleno 20 ticks, caen dos.
			full = if (alive >= 4) full + 1 else 0
			if (full >= 20) {
				game.battle.invaders.take(2).forEach { it.discard() }
				full = 0
			}
			if (game.invaderSpawnTicks.size == 12 && game.waiting == 0) game.battle.invaders.forEach { it.discard() }
		}
		helper.succeedWhen {
			helper.assertTrue(game.invaderSpawnTicks.size == 12, "nacieron ${game.invaderSpawnTicks.size} de 12")
			helper.assertTrue(maxAlive <= 4, "llegó a haber $maxAlive invasores en pie con un tope de 4")
			// De dos en dos: cada tick de salida, dos.
			val perTick = game.invaderSpawnTicks.groupingBy { it }.eachCount().values
			helper.assertTrue(perTick.all { it == 2 }, "tandas partidas: ${game.invaderSpawnTicks}")
			helper.assertTrue(game.state.phase == Phase.VICTORY, "la partida está en ${game.state.phase}")
			report(helper, "topeEnElCampo", "como mucho $maxAlive en pie; salidas en ${game.invaderSpawnTicks}")
		}
	}

	/**
	 * Oleada por etapas: 20 soldados en tandas de 5. La escaramuza (3) sale primero; al caer, el choque (10); luego un
	 * respiro de 20 a 30 s sin que salga nadie, y el empuje (7).
	 */
	@GameTest(structure = ARENA, maxTicks = 1200)
	fun oleadaPorEtapas(helper: GameTestHelper) {
		val origin = flat(helper)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 0, 0), at(origin, 0, 10)), rally = at(origin, 22, 5), pacing = Pacing.STAGES,
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 20)), batchSize = 5, batchIntervalTicks = 10))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val stages = ArrayList<WaveStage>()
		helper.onEachTick {
			game.stage?.let { if (stages.lastOrNull() != it) stages.add(it) }
			// Cada uno cae 5 ticks después de nacer: la escaramuza no aguanta y el choque llega enseguida.
			game.battle.invaders.filter { it.tickCount >= 5 }.forEach { it.discard() }
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.phase == Phase.VICTORY, "la partida está en ${game.state.phase} (etapas $stages)")
			val ticks = game.invaderSpawnTicks
			helper.assertTrue(ticks.size == 20, "nacieron ${ticks.size} de 20")
			helper.assertTrue(stages.take(4) == listOf(WaveStage.SKIRMISH, WaveStage.CLASH, WaveStage.BREATHER, WaveStage.PUSH), "etapas: $stages")
			// El hueco más largo entre dos salidas es el respiro: de 20 a 30 s.
			val gap = ticks.zipWithNext { a, b -> b - a }.max()
			helper.assertTrue(gap in 400L..610L, "el respiro duró $gap ticks; salidas en $ticks")
			report(helper, "oleadaPorEtapas", "etapas $stages, respiro de $gap ticks")
		}
	}

	/** Sin aliados en pie ni refuerzos, en plena oleada, la partida se pierde aunque queden vidas (Limbers, 2026-12-15). */
	@GameTest(structure = ARENA, maxTicks = 200)
	fun derrotaSinTropas(helper: GameTestHelper) {
		val origin = flat(helper)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 0, 0)), rally = at(origin, 22, 5),
			allies = listOf(UnitSpawn("ally_soldier", at(origin, 20, 5))),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var killedAt = -1L
		helper.onEachTick {
			if (killedAt < 0 && game.state.phase == Phase.WAVE && game.ticks > 30) {
				game.battle.defenders.forEach { it.discard() }
				killedAt = game.ticks
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.phase == Phase.DEFEAT, "la partida está en ${game.state.phase}")
			helper.assertTrue(game.state.lives == 3, "se gastaron vidas: ${game.state.lives}")
			helper.assertTrue(game.finished, "la partida no se ha cerrado")
			game.battle.invaders.forEach { it.discard() }
			report(helper, "derrotaSinTropas", "derrota sin tropas con ${game.state.lives} vidas")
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
	 * La puerta reforzada (docs/planes/puerta-reforzada.md): su dureza es 60, y con el hacha de hierro del soldado cada
	 * bloque tarda 300 ticks (15 s, la cifra de Bedrock). Una puerta de 2 de grosor y 3 de alto en un muro de ladrillo:
	 * un soldado solo la pica entera y pasa. Cada bloque desaparece al menos 300 ticks después del anterior, y la brecha,
	 * con 4 bloques que picar, llega entre 1.200 y 1.500 ticks después de que llegue a la puerta. Si volviera a empezar un
	 * bloque a medias, se pasaría de ese tope.
	 */
	@GameTest(structure = ARENA, maxTicks = 2000, maxAttempts = 5, requiredSuccesses = 5)
	fun puertaReforzadaTarda(helper: GameTestHelper) {
		val origin = flat(helper)
		val bricks = Blocks.STONE_BRICKS.defaultBlockState()
		val gateBlock = BastionBlocks.REINFORCED_GATE.defaultBlockState()
		for (x in 12..13) for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(x, y, z), if (z in 4..6 && y <= 3) gateBlock else bricks, 2)
		val gateCells = (12..13).flatMap { x -> (4..6).flatMap { z -> (1..3).map { y -> origin.offset(x, y, z) } } }
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 15, 5),
			walls = listOf(Wall(at(origin, 12, 4), Pos(origin.x + 13.5, origin.y + 3.0, origin.z + 6.5), "bastion:reinforced_gate")))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val hardness = gateBlock.getDestroySpeed(helper.level, gateCells.first())
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var arrived = -1L
		var breached = -1L
		var perBlock = -1.0
		var standing = gateCells.size
		val removed = ArrayList<Long>()
		helper.onEachTick {
			val invader = game.battle.invaders.firstOrNull() ?: return@onEachTick
			if (perBlock < 0) perBlock = Digging.ticksToBreak(helper.level, gateCells.first(), gateBlock, invader.weapon)
			if (arrived < 0 && invader.x >= origin.x + 10.0) arrived = helper.tick
			val now = gateCells.count { helper.level.getBlockState(it).`is`(BastionBlocks.REINFORCED_GATE) }
			repeat(standing - now) { removed.add(helper.tick) }
			standing = now
			if (breached < 0 && game.state.breached) breached = helper.tick
		}
		helper.succeedWhen {
			val invader = game.battle.invaders.firstOrNull()
			helper.assertTrue(invader != null, "el invasor aún no ha salido")
			helper.assertTrue(hardness == 60f, "la puerta tiene dureza $hardness; se esperaba 60")
			helper.assertTrue(perBlock == 300.0, "un bloque tarda $perBlock ticks; se esperaban 300")
			helper.assertTrue(breached >= 0, "la puerta sigue cerrada")
			helper.assertTrue(invader!!.x >= origin.x + 18, "el invasor va por x = ${"%.1f".format(invader.x - origin.x)}")
			val gaps = removed.zipWithNext { a, b -> b - a }
			helper.assertTrue(removed.isNotEmpty() && removed.first() - arrived >= 300, "el primer bloque cayó a los ${removed.firstOrNull()?.minus(arrived)} ticks de llegar")
			helper.assertTrue(gaps.all { it >= 300 }, "bloques demasiado seguidos: $gaps ticks entre uno y otro")
			val took = breached - arrived
			helper.assertTrue(took in 1200..1500, "brecha a los $took ticks de llegar; se esperaban de 1.200 a 1.500")
			game.stop(discard = true)
			report(helper, "puertaReforzadaTarda", "brecha a los $took ticks de llegar; ${removed.size} bloques, cada uno ${gaps.joinToString()} ticks tras el anterior")
		}
	}

	/**
	 * Los golpes no se pierden: a mitad del primer bloque de una puerta reforzada (300 ticks), algo empuja al soldado
	 * lejos de ella. Vuelve y sigue donde lo dejó: el bloque cae antes de 420 ticks desde que llegó. Si lo empezara otra
	 * vez, serían al menos 150 + 300.
	 */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun picarNoPierdeLosGolpes(helper: GameTestHelper) {
		val origin = flat(helper)
		val bricks = Blocks.STONE_BRICKS.defaultBlockState()
		val gateBlock = BastionBlocks.REINFORCED_GATE.defaultBlockState()
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(12, y, z), if (z in 4..6 && y <= 3) gateBlock else bricks, 2)
		val gateCells = (4..6).flatMap { z -> (1..3).map { y -> origin.offset(12, y, z) } }
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 14, 5),
			walls = listOf(Wall(at(origin, 12, 4), Pos(origin.x + 12.5, origin.y + 3.0, origin.z + 6.5), "bastion:reinforced_gate")))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var near = -1L
		var pushed = false
		var fell = -1L
		helper.onEachTick {
			val invader = game.battle.invaders.firstOrNull() ?: return@onEachTick
			// Junto a la puerta y con un bloque suyo: está picando.
			if (near < 0 && invader.digClaim != null && invader.x >= origin.x + 10.5) near = helper.tick
			if (near >= 0 && !pushed && helper.tick - near >= 150) {
				pushed = true
				// Un empujón hacia atrás, como el de un golpe: lejos del alcance del bloque.
				invader.deltaMovement = Vec3(-1.2, 0.4, 0.0)
			}
			if (fell < 0 && gateCells.any { !helper.level.getBlockState(it).`is`(BastionBlocks.REINFORCED_GATE) }) fell = helper.tick
		}
		helper.succeedWhen {
			helper.assertTrue(pushed, "aún no se le ha empujado")
			helper.assertTrue(fell >= 0, "el primer bloque sigue en pie")
			val took = fell - near
			helper.assertTrue(took < 420, "el primer bloque cayó a los $took ticks de llegar; se esperaban menos de 420")
			game.stop(discard = true)
			report(helper, "picarNoPierdeLosGolpes", "empujado a los 150 ticks; el bloque cae a los $took")
		}
	}

	/**
	 * No se amontonan en el mismo bloque (Limbers, 2026-12-08): tres soldados ante una puerta reforzada de 3 de ancho. El
	 * campo manda a todos por la misma columna, y quien encuentra su bloque ya cogido abre otra al lado. Bien cuando hay
	 * al menos dos bloques distintos de la puerta picándose a la vez.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun puertaReforzadaSeReparte(helper: GameTestHelper) {
		val origin = flat(helper)
		val bricks = Blocks.STONE_BRICKS.defaultBlockState()
		val gateBlock = BastionBlocks.REINFORCED_GATE.defaultBlockState()
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(12, y, z), if (z in 4..6 && y <= 3) gateBlock else bricks, 2)
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 14, 5),
			walls = listOf(Wall(at(origin, 12, 4), Pos(origin.x + 12.5, origin.y + 3.0, origin.z + 6.5), "bastion:reinforced_gate")))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 3)), batchSize = 3, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var most = 0
		helper.onEachTick {
			// Bloques de la puerta que alguien tiene cogidos estando a su lado (picándolos ya).
			val digging = game.battle.invaders.mapNotNull { inv ->
				inv.digClaim?.takeIf { helper.level.getBlockState(it).`is`(BastionBlocks.REINFORCED_GATE) && inv.eyePosition.distanceToSqr(Vec3.atCenterOf(it)) <= 3.0 * 3.0 }
			}.toSet()
			most = maxOf(most, digging.size)
		}
		helper.succeedWhen {
			helper.assertTrue(most >= 2, "como mucho $most bloques picándose a la vez")
			game.stop(discard = true)
			report(helper, "puertaReforzadaSeReparte", "$most bloques de la puerta picándose a la vez")
		}
	}

	// --- La reparación del muro en el descanso (fase 4, bloque C, docs/planes/reparar-muro.md) ---

	/**
	 * Una partida de dos oleadas con una puerta reforzada de 2 de grosor (x 12 y 13, z 3..7, y 1..3) en la muralla de
	 * `gateArena`, y el invasor de cada oleada retirado en cuanto sale: la primera se vence sola y empieza el descanso.
	 * Al levantarse el muro, `onBroken` le arranca los bloques que diga la prueba.
	 */
	private fun repairGame(helper: GameTestHelper, origin: BlockPos, intermission: Double, holes: List<BlockPos>): SiegeGame {
		val plain = gateArena(helper, origin, thickness = 2)
		val gate = plain.copy(walls = listOf(plain.walls.single().copy(block = "bastion:reinforced_gate")))
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5), wave = wave, gates = listOf(gate),
			waves = listOf(wave, wave), intermission = intermission)
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var broken = false
		helper.onEachTick {
			val walls = game.walls ?: return@onEachTick
			if (!broken && walls.total > 0) {
				broken = true
				for (p in holes) helper.level.setBlock(p, Blocks.AIR.defaultBlockState(), 2)
			}
			// El invasor se retira cuando ya se ha visto la brecha (o enseguida, si no hay hueco que ver).
			if (game.state.breached || holes.isEmpty()) game.battle.invaders.forEach { it.discard() }
		}
		return game
	}

	/** Las casillas de la puerta de `repairGame` (2 de grosor). */
	private fun gateCells(origin: BlockPos) = (12..13).flatMap { x -> (3..7).flatMap { z -> (1..3).map { y -> origin.offset(x, y, z) } } }

	/**
	 * En la oleada se le arrancan a la puerta 8 bloques (un paso de 2 de ancho y 2 de alto que la atraviesa: brecha) y la
	 * oleada se vence. En el descanso, dos soldados aliados la reparan entera ellos mismos: siempre desde dentro (ni en la
	 * caja del muro ni fuera), cada uno un bloque cada 4 ticks como mucho, con su montón de 64. La puerta vuelve a estar
	 * cerrada y el campo de andar ya no llega fuera.
	 */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun muroSeRepara(helper: GameTestHelper) {
		val origin = flat(helper)
		val holes = (4..5).flatMap { z -> (1..2).flatMap { y -> (12..13).map { x -> origin.offset(x, y, z) } } }
		val game = repairGame(helper, origin, intermission = 40.0, holes = holes)
		val crew = listOf(3, 7).map { z -> guard(helper, origin.offset(18, 1, z), game.battle) }
		var wasBreached = false
		val placedAt = crew.associateWith { ArrayList<Long>() }
		val lastPlanks = HashMap<Any, Int>()
		helper.onEachTick {
			if (game.state.breached) wasBreached = true
			for (g in crew) {
				val cell = g.blockPosition()
				if (cell.x - origin.x <= 13 && g.repair != null) helper.fail("un reparador ha pisado la caja del muro o ha salido: x ${cell.x - origin.x}")
				val before = lastPlanks[g]
				if (before != null && g.planks == before - 1) placedAt.getValue(g).add(helper.tick)
				lastPlanks[g] = g.planks
			}
		}
		helper.succeedWhen {
			helper.assertTrue(wasBreached, "no llegó a haber brecha")
			helper.assertTrue(game.state.phase == Phase.INTERMISSION, "la partida está en ${game.state.phase}")
			val missing = gateCells(origin).filterNot { helper.level.getBlockState(it).`is`(BastionBlocks.REINFORCED_GATE) }
			helper.assertTrue(missing.isEmpty(), "faltan ${missing.size} bloques de la puerta")
			helper.assertTrue(!game.state.breached && game.battle.sieging, "la puerta no consta como cerrada (brecha ${game.state.breached})")
			val flow = game.battle.flow
			helper.assertTrue(flow.distance(origin.x + 10, origin.y + 1, origin.z + 5) < 0, "el campo de andar aún llega fuera")
			val placed = placedAt.values.sumOf { it.size }
			helper.assertTrue(placed == holes.size, "los soldados han puesto $placed bloques; faltaban ${holes.size}")
			val gaps = placedAt.values.flatMap { it.zipWithNext { a, b -> b - a } }
			helper.assertTrue(gaps.all { it >= 4 }, "bloques demasiado seguidos: $gaps")
			val who = placedAt.values.map { it.size }
			game.stop(discard = true)
			report(helper, "muroSeRepara", "$placed bloques puestos (${who.joinToString(" y ")} por soldado), puerta cerrada")
		}
	}

	/**
	 * No se cierra con un aliado fuera: igual que `muroSeRepara`, pero un arquero aliado espera en su puesto delante de
	 * la puerta. Los soldados ponen todo menos el bloque que la cerraría. Al cabo de un rato su puesto pasa a estar dentro:
	 * entra andando por el hueco y la puerta se cierra cuando ya ha salido de él (x 14 o más), no con él en el muro.
	 */
	@GameTest(structure = ARENA, maxTicks = 1200, maxAttempts = 5, requiredSuccesses = 5)
	fun noCierraConAliadoFuera(helper: GameTestHelper) {
		val origin = flat(helper)
		val holes = (4..5).flatMap { z -> (1..2).flatMap { y -> (12..13).map { x -> origin.offset(x, y, z) } } }
		val game = repairGame(helper, origin, intermission = 50.0, holes = holes)
		val crew = listOf(3, 7).map { z -> guard(helper, origin.offset(18, 1, z), game.battle) }
		val outsider = BastionEntities.ALLY_ARCHER.type.spawn(helper.level, origin.offset(7, 1, 5), EntitySpawnReason.COMMAND)!!.also {
			it.post = origin.offset(7, 1, 5)
			game.battle.add(it)
		}
		var restStart = -1L
		var openWhileOut = false
		var closedAt = -1L
		var outsiderX = Double.NaN
		helper.onEachTick {
			if (restStart < 0 && game.state.phase == Phase.INTERMISSION) restStart = helper.tick
			if (restStart < 0) return@onEachTick
			val t = helper.tick - restStart
			// A los 300 ticks los soldados ya han tenido tiempo de sobra para todo: la puerta debe seguir abierta.
			if (t == 300L) {
				openWhileOut = game.walls?.opening() != null && crew.any { it.repair != null }
				outsider.post = origin.offset(18, 1, 5)
			}
			if (closedAt < 0 && t > 0 && game.walls?.opening() == null) {
				closedAt = t
				outsiderX = outsider.x - origin.x
			}
		}
		helper.succeedWhen {
			helper.assertTrue(openWhileOut, "a los 300 ticks del descanso la puerta ya estaba cerrada con el arquero fuera")
			helper.assertTrue(closedAt > 300, "la puerta no se ha cerrado (o se cerró antes de que entrara): $closedAt")
			helper.assertTrue(outsiderX >= 14.0, "se cerró con el arquero en x ${"%.1f".format(outsiderX)}")
			game.stop(discard = true)
			report(helper, "noCierraConAliadoFuera", "abierta con el arquero fuera; cerrada a los $closedAt ticks del descanso, con él en x ${"%.1f".format(outsiderX)}")
		}
	}

	/**
	 * Al empezar la oleada se acaba la reparación aunque quede hueco (Limbers, 2026-12-07): con la puerta entera
	 * arrancada, un solo soldado y un descanso de 3 s, al llegar la segunda oleada ya no tiene orden ni montón y siguen
	 * faltando bloques.
	 */
	@GameTest(structure = ARENA, maxTicks = 400, maxAttempts = 5, requiredSuccesses = 5)
	fun reparadoresVuelvenAlPuesto(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = repairGame(helper, origin, intermission = 3.0, holes = gateCells(origin))
		val soldier = guard(helper, origin.offset(18, 1, 5), game.battle)
		var repaired = false
		var atWave = ""
		helper.onEachTick {
			if (soldier.repair != null) repaired = true
			if (atWave.isEmpty() && game.state.phase == Phase.WAVE && game.state.wave == 1) {
				val missing = gateCells(origin).count { !helper.level.getBlockState(it).`is`(BastionBlocks.REINFORCED_GATE) }
				atWave = "orden ${soldier.repair != null}, montón ${soldier.planks}, sitio ${soldier.repairClaim}, faltan $missing"
				helper.assertTrue(soldier.repair == null && soldier.planks == 0 && soldier.repairClaim == null, "sigue reparando en la oleada: $atWave")
				helper.assertTrue(missing > 0, "se reparó entera en 3 s: $atWave")
			}
		}
		helper.succeedWhen {
			helper.assertTrue(repaired, "el soldado no llegó a reparar")
			helper.assertTrue(atWave.isNotEmpty(), "aún no ha llegado la segunda oleada")
			// Y vuelve andando a su puesto (no solo se le quita la orden).
			val post = soldier.post!!
			val away = sqrt(soldier.distanceToSqr(post.x + 0.5, post.y.toDouble(), post.z + 0.5))
			helper.assertTrue(away < 1.5, "aún no ha vuelto a su puesto: está a %.1f".format(away))
			game.stop(discard = true)
			report(helper, "reparadoresVuelvenAlPuesto", "$atWave; de vuelta en su puesto (a %.1f)".format(away))
		}
	}

	// --- La moral y el repliegue (docs/planes/moral.md) ---

	/**
	 * Una partida de moral en el llano: 6 soldados invasores salen juntos de (2, 5) y van al patio; el patio, en `rally`, y
	 * la torre, en `keep`. Con `waves` 2 y un descanso de 10 s, hay descanso entre las dos.
	 */
	private fun moraleGame(helper: GameTestHelper, origin: BlockPos, rally: Pos, keep: List<Pos> = emptyList(), waves: Int = 1,
		countdown: Double = 1.0): SiegeGame {
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 6)), batchSize = 6, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = rally, wave = wave, waves = List(waves) { wave },
			intermission = 10.0, keep = keep, countdown = countdown)
		return SiegeGames.start(SiegeGame(helper.level, map))
	}

	/**
	 * Un soldado aliado en su puesto con una parte de su vida. Invulnerable, para que la prueba no dependa de cómo vaya la
	 * pelea: los invasores no le atacan (el juego no deja apuntar a quien no se puede herir) y su vida no cambia, pero su
	 * moral cuenta igual.
	 */
	private fun moraleGuard(helper: GameTestHelper, at: BlockPos, battle: Battle, health: Float) = guard(helper, at, battle).also {
		it.health = it.maxHealth * health
		it.setPermanentlyInvulnerable(true)
	}

	/** Ningún aliado da un salto de más de 1,5 bloques entre un tick y el siguiente: corren, no se teletransportan. */
	private fun watchNoTeleport(helper: GameTestHelper, units: List<SiegeUnit>) {
		val last = HashMap<SiegeUnit, Vec3>()
		helper.onEachTick {
			for (u in units) {
				val now = u.position()
				val before = last.put(u, now) ?: continue
				if (now.distanceToSqr(before) > 1.5 * 1.5) helper.fail("El aliado ${u.id} ha saltado de $before a $now en un tick")
			}
		}
	}

	private fun distance(u: SiegeUnit, p: Pos) = sqrt(u.distanceToSqr(p.x, p.y, p.z))

	/**
	 * 3 soldados aliados al 30 % de vida en sus puestos (x 9) y 6 invasores enteros a 7 bloques: superados (108 de vida
	 * contra 480) y castigados (30 %). Se repliegan al patio (x 20), corriendo ellos mismos, sin saltos, y al llegar lo
	 * defienden.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun moralRepliegaAlPatio(helper: GameTestHelper) {
		val origin = flat(helper)
		val rally = at(origin, 20, 5)
		val game = moraleGame(helper, origin, rally)
		val guards = listOf(4, 5, 6).map { z -> moraleGuard(helper, origin.offset(9, 1, z), game.battle, 0.3f) }
		watchNoTeleport(helper, guards)
		var routedAt = -1L
		helper.onEachTick { if (routedAt < 0 && guards.all { it.layer == Layer.COURTYARD }) routedAt = helper.tick }
		helper.succeedWhen {
			helper.assertTrue(guards.all { it.layer == Layer.COURTYARD }, "capas: ${guards.map { it.layer }}")
			helper.assertTrue(guards.all { it.fallBackTo == null }, "alguno aún corre")
			val far = guards.map { distance(it, rally) }
			helper.assertTrue(far.all { it <= 3.5 }, "lejos del patio: ${far.map { "%.1f".format(it) }}")
			helper.assertTrue(game.lines.line == Layer.COURTYARD, "la línea está en ${game.lines.line}")
			helper.assertTrue(guards.all { it.postRadius == DefenseLines.RALLY_RADIUS }, "radios: ${guards.map { it.postRadius }}")
			game.stop(discard = true)
			report(helper, "moralRepliegaAlPatio", "repliegue en el tick $routedAt; en el patio a ${far.joinToString { "%.1f".format(it) }}")
		}
	}

	/**
	 * Un solo soldado con la vida entera contra los 6: superado (unos 120 de vida contra 480), pero no castigado. No se
	 * repliega en 7 s de oleada.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun moralAguantaEntero(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = moraleGame(helper, origin, at(origin, 20, 5))
		val guards = listOf(moraleGuard(helper, origin.offset(9, 1, 5), game.battle, 1f))
		helper.assertTrue(guards.single().maxHealth * 2 < 6 * 80 * 0.9f, "el soldado no estaría superado")
		helper.onEachTick {
			if (guards.any { it.layer != Layer.FIELD }) helper.fail("se han replegado con la vida entera: ${guards.map { it.layer }}")
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.phase == Phase.WAVE && game.ticks >= 160, "aún no van 7 s de oleada (${game.state.phase}, ${game.ticks})")
			helper.assertTrue(game.battle.invaders.size == 6, "invasores: ${game.battle.invaders.size}")
			game.stop(discard = true)
			report(helper, "moralAguantaEntero", "nadie se repliega en ${game.ticks - 20} ticks de oleada")
		}
	}

	/**
	 * Tras replegarse al patio se vence la oleada: en el descanso vuelven andando a su puesto de antes y ya no constan
	 * como replegados.
	 */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun repliegadosVuelvenEnElDescanso(helper: GameTestHelper) {
		val origin = flat(helper)
		val rally = at(origin, 20, 5)
		val game = moraleGame(helper, origin, rally, waves = 2)
		val posts = listOf(4, 5, 6).map { z -> origin.offset(9, 1, z) }
		val guards = posts.map { moraleGuard(helper, it, game.battle, 0.3f) }
		watchNoTeleport(helper, guards)
		var arrived = false
		helper.onEachTick {
			if (!arrived && guards.all { it.layer == Layer.COURTYARD && it.fallBackTo == null }) {
				arrived = true
				game.battle.invaders.forEach { it.discard() }
			}
		}
		helper.succeedWhen {
			helper.assertTrue(arrived, "no llegaron a replegarse")
			helper.assertTrue(game.state.phase == Phase.INTERMISSION, "la partida está en ${game.state.phase}")
			helper.assertTrue(guards.all { it.layer == Layer.FIELD && it.homePost == null }, "siguen replegados: ${guards.map { it.layer }}")
			helper.assertTrue(guards.zip(posts).all { (g, p) -> g.post == p }, "puestos: ${guards.map { it.post?.toShortString() }}")
			helper.assertTrue(guards.all { it.postRadius == SiegeGame.POST_RADIUS }, "radios: ${guards.map { it.postRadius }}")
			val away = guards.map { g -> g.post!!.let { sqrt(g.distanceToSqr(it.x + 0.5, it.y.toDouble(), it.z + 0.5)) } }
			helper.assertTrue(away.all { it < 1.5 }, "aún no han vuelto: ${away.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			report(helper, "repliegadosVuelvenEnElDescanso", "de vuelta en sus puestos a ${away.joinToString { "%.1f".format(it) }}")
		}
	}

	/**
	 * Con los aliados ya en el patio (x 15) y heridos, se repliegan a la torre (x 20, z 1). La línea cae a la torre y el
	 * campo de andar de los invasores pasa a tenerla de meta, en vez del patio (x 18, z 8).
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun invasoresVanTrasLaTorre(helper: GameTestHelper) {
		val origin = flat(helper)
		val rally = at(origin, 18, 8)
		val keep = at(origin, 20, 1)
		val game = moraleGame(helper, origin, rally, keep = listOf(keep))
		val guards = listOf(5, 6, 7).map { z ->
			moraleGuard(helper, origin.offset(15, 1, z), game.battle, 0.3f).also {
				it.homePost = origin.offset(9, 1, z)
				it.layer = Layer.COURTYARD
			}
		}
		watchNoTeleport(helper, guards)
		helper.succeedWhen {
			helper.assertTrue(guards.all { it.layer == Layer.KEEP && it.fallBackTo == null }, "capas: ${guards.map { it.layer }}, corren: ${guards.count { it.fallBackTo != null }}")
			val far = guards.map { distance(it, keep) }
			helper.assertTrue(far.all { it <= 3.5 }, "lejos de la torre: ${far.map { "%.1f".format(it) }}")
			helper.assertTrue(game.lines.line == Layer.KEEP, "la línea está en ${game.lines.line}")
			val flow = game.battle.flow
			helper.assertTrue(flow.distance(keep.blockX, keep.blockY, keep.blockZ) == 0, "la torre no es la meta del campo de andar")
			helper.assertTrue(flow.distance(rally.blockX, rally.blockY, rally.blockZ) > 0, "el patio sigue siendo meta")
			game.stop(discard = true)
			report(helper, "invasoresVanTrasLaTorre", "en la torre a ${far.joinToString { "%.1f".format(it) }}; el campo lleva a la torre")
		}
	}

	// --- Los lugares (docs/planes/lugares.md) ---

	/** Una partida en el llano con la base en `rally` y los `places` que se den; los invasores salen de (2, 5). */
	private fun placesGame(helper: GameTestHelper, origin: BlockPos, rally: Pos, places: List<Place>, invaders: Int = 6, waves: Int = 1,
		gates: List<Gate> = emptyList(), allies: List<UnitSpawn> = emptyList(), reinforcements: Reinforcements? = null): SiegeGame {
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", invaders)), batchSize = invaders, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = rally, wave = wave, waves = List(waves) { wave },
			intermission = 10.0, gates = gates, allies = allies, reinforcements = reinforcements).copy(places = places)
		return SiegeGames.start(SiegeGame(helper.level, map))
	}

	/** Tres soldados de la aldea (x 9) al 30 % de vida, ya replegados en su centro: si los superan, les toca irse a otro lugar. */
	private fun villageGuards(helper: GameTestHelper, origin: BlockPos, game: SiegeGame) = listOf(4, 5, 6).map { z ->
		moraleGuard(helper, origin.offset(9, 1, z), game.battle, 0.3f).also {
			it.site = 1
			it.layer = Layer.COURTYARD
		}
	}

	/**
	 * Los 3 de la aldea, superados por 6 invasores, se van corriendo al molino (x 21, z 1), que resiste con un soldado
	 * entero, aunque la base (x 20, z 8), vacía, les quede más cerca. Andando, sin saltos, y al llegar son de los suyos.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun superadosLleganAlOtroLugar(helper: GameTestHelper) {
		val origin = flat(helper)
		val mill = at(origin, 21, 1)
		val game = placesGame(helper, origin, rally = at(origin, 20, 8), places = listOf(
			Place("aldea", "la aldea", rallyPoints = listOf(at(origin, 9, 5))), Place("molino", "el molino", rallyPoints = listOf(mill))))
		val guards = villageGuards(helper, origin, game)
		moraleGuard(helper, origin.offset(21, 1, 2), game.battle, 1f).site = 2
		watchNoTeleport(helper, guards)
		helper.succeedWhen {
			helper.assertTrue(guards.all { it.site == 2 && it.homeSite == 1 }, "lugares: ${guards.map { it.site }}")
			helper.assertTrue(guards.all { it.fallBackTo == null && it.layer == Layer.COURTYARD }, "alguno aún corre")
			val far = guards.map { distance(it, mill) }
			helper.assertTrue(far.all { it <= 3.5 }, "lejos del molino: ${far.map { "%.1f".format(it) }}")
			helper.assertTrue(game.lines.moved == 3, "retirados a otro lugar: ${game.lines.moved}")
			helper.assertTrue(game.lines.line == Layer.FIELD, "la línea de la base se ha movido: ${game.lines.line}")
			game.stop(discard = true)
			report(helper, "superadosLleganAlOtroLugar", "en el molino a ${far.joinToString { "%.1f".format(it) }}")
		}
	}

	/** Al irse los de la aldea, la aldea cae y los invasores, que iban a ella, siguen andando hasta la base. */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun invasoresSiguenAlSiguienteLugar(helper: GameTestHelper) {
		val origin = flat(helper)
		val village = at(origin, 9, 5)
		val base = at(origin, 20, 5)
		val game = placesGame(helper, origin, rally = base, places = listOf(Place("aldea", "la aldea", rallyPoints = listOf(village))))
		val guards = villageGuards(helper, origin, game)
		var villageFirst = false
		helper.onEachTick {
			val flow = game.battle.flow
			if (!game.lines.fallen(1) && flow.distance(village.blockX, village.blockY, village.blockZ) == 0) villageFirst = true
			// Ya en la base, quietos: si pelearan, tumbarían a los invasores antes de que llegasen.
			for (g in guards) if (g.site == 0 && g.fallBackTo == null) g.isNoAi = true
		}
		helper.succeedWhen {
			helper.assertTrue(villageFirst, "la aldea no ha sido meta de los invasores")
			helper.assertTrue(game.lines.fallen(1) && !game.lines.fallen(0), "caídos: aldea ${game.lines.fallen(1)}, base ${game.lines.fallen(0)}")
			helper.assertTrue(guards.all { it.site == 0 }, "lugares: ${guards.map { it.site }}")
			helper.assertTrue(game.battle.flow.distance(village.blockX, village.blockY, village.blockZ) > 0, "la aldea caída sigue siendo meta")
			val far = game.battle.invaders.map { distance(it, base) }
			helper.assertTrue(far.size == 6 && far.all { it <= 5.0 }, "invasores lejos de la base: ${far.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			report(helper, "invasoresSiguenAlSiguienteLugar", "los 6 en la base a ${far.joinToString { "%.1f".format(it) }}")
		}
	}

	/** Vencida la oleada, los que se fueron a la base vuelven andando a la aldea, que deja de estar caída. */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun vuelvenASuLugarEnElDescanso(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = placesGame(helper, origin, rally = at(origin, 20, 5), waves = 2,
			places = listOf(Place("aldea", "la aldea", rallyPoints = listOf(at(origin, 9, 5)))))
		val guards = villageGuards(helper, origin, game)
		val posts = guards.map { it.post }
		watchNoTeleport(helper, guards)
		var arrived = false
		helper.onEachTick {
			if (!arrived && game.lines.fallen(1) && guards.all { it.site == 0 && it.fallBackTo == null }) {
				arrived = true
				game.battle.invaders.forEach { it.discard() }
			}
		}
		helper.succeedWhen {
			helper.assertTrue(arrived, "no llegaron a la base")
			helper.assertTrue(game.state.phase == Phase.INTERMISSION, "la partida está en ${game.state.phase}")
			helper.assertTrue(guards.all { it.site == 1 && it.homeSite == null && it.layer == Layer.FIELD }, "lugares: ${guards.map { it.site }}")
			helper.assertTrue(guards.map { it.post } == posts, "puestos: ${guards.map { it.post?.toShortString() }}")
			helper.assertTrue(!game.lines.fallen(1), "la aldea sigue caída en el descanso")
			val away = guards.map(::awayFromPost)
			helper.assertTrue(away.all { it < 1.5 }, "aún no han vuelto: ${away.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			report(helper, "vuelvenASuLugarEnElDescanso", "de vuelta en la aldea a ${away.joinToString { "%.1f".format(it) }}")
		}
	}

	/** La orden de ataque de un jugador que está en la aldea (x 5) solo mueve a los de la aldea; sin jugador, a todos. */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun ordenSoloEnSuLugar(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = placesGame(helper, origin, rally = at(origin, 20, 5), invaders = 1,
			places = listOf(Place("aldea", "la aldea", rallyPoints = listOf(at(origin, 5, 5)))))
		stillInvaders(helper, game)
		val villager = moraleGuard(helper, origin.offset(6, 1, 9), game.battle, 1f).also { it.site = 1 }
		val keeper = moraleGuard(helper, origin.offset(20, 1, 5), game.battle, 1f)
		var local = -1L
		helper.onEachTick {
			if (local >= 0 || game.state.phase != Phase.WAVE) return@onEachTick
			val player = hornPlayer(helper, game, origin, 5.5, 5.5)
			helper.assertTrue(game.order(OrderItems.Kind.SORTIE, player), "no se ha dado la orden")
			helper.assertTrue(villager.hunting && !keeper.hunting, "cazan: aldea ${villager.hunting}, base ${keeper.hunting}")
			local = helper.tick
			player.discard()
		}
		helper.succeedWhen {
			helper.assertTrue(local >= 0 && helper.tick - local >= 20, "aún no toca la segunda orden")
			helper.assertTrue(keeper.hunting || game.order(OrderItems.Kind.SORTIE, null), "no se ha dado la segunda orden")
			helper.assertTrue(villager.hunting && keeper.hunting, "con la orden a todos no salen los dos")
			game.stop(discard = true)
			report(helper, "ordenSoloEnSuLugar", "primero solo la aldea y después todos")
		}
	}

	/**
	 * La base (x 20) y la aldea (x 10) tienen un soldado cada una y un invasor quieto junto a la aldea: el refuerzo, que nace
	 * en la base, es para la aldea y va andando a su puesto.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun refuerzoAlLugarQueLoNecesita(helper: GameTestHelper) {
		val origin = flat(helper)
		val post = at(origin, 12, 8)
		val game = placesGame(helper, origin, rally = at(origin, 20, 5), invaders = 1, allies = listOf(UnitSpawn("ally_soldier", at(origin, 20, 5))),
			reinforcements = Reinforcements(listOf(at(origin, 21, 2)), listOf("ally_soldier"), minField = 3, reservePerWave = 1, batch = 1, everySeconds = 1.0),
			places = listOf(Place("aldea", "la aldea", allies = listOf(UnitSpawn("ally_soldier", at(origin, 11, 2))),
				defensePosts = listOf(DefensePost(post, PostKind.FRONT, 1)), rallyPoints = listOf(at(origin, 10, 5)))))
		stillInvaders(helper, game)
		helper.succeedWhen {
			val all = game.battle.defenders
			helper.assertTrue(all.size == 3, "aliados: ${all.size}")
			helper.assertTrue(all.take(2).map { it.site } == listOf(0, 1), "guarnición: ${all.map { it.site }}")
			val fresh = all.last()
			helper.assertTrue(fresh.site == 1, "el refuerzo es del lugar ${fresh.site}")
			helper.assertTrue(distance(fresh, post) < 1.5, "aún no está en su puesto: a %.1f".format(distance(fresh, post)))
			game.stop(discard = true)
			report(helper, "refuerzoAlLugarQueLoNecesita", "el refuerzo, en el puesto de la aldea")
		}
	}

	/**
	 * Una aldea (x 7) fuera del muro (x 12) y la base (x 19) dentro, con la puerta cerrada. Los invasores de fuera amenazan
	 * al de la aldea, que se repliega a su centro y ahí resiste (a la base no se llega), y no al de la base, igual de herido.
	 * El mago pelea en la aldea y no tira al muro; al caer ella, sí.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun aldeaFueraDelMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		val gate = gateArena(helper, origin, thickness = 2)
		val game = placesGame(helper, origin, rally = at(origin, 19, 5), gates = listOf(gate),
			places = listOf(Place("aldea", "la aldea", rallyPoints = listOf(at(origin, 7, 5)))))
		stillInvaders(helper, game)
		val villager = moraleGuard(helper, origin.offset(9, 1, 5), game.battle, 0.3f).also { it.site = 1 }
		val keeper = moraleGuard(helper, origin.offset(14, 1, 5), game.battle, 0.3f)
		var mage: SiegeUnit? = null
		var before = ""
		helper.onEachTick {
			if (keeper.layer != Layer.FIELD) helper.fail("el de la base se repliega por los de fuera del muro")
			if (villager.site != 1) helper.fail("el de la aldea se va a un lugar al que no se llega")
			if (mage == null && game.state.phase == Phase.WAVE && game.battle.invaders.size == 6) mage = game.spawnAt("invader_wizard", at(origin, 3, 8).let { Vec3(it.x, it.y, it.z) })
			// Ya replegado en su centro: se mira cómo está todo y cae.
			if (before.isEmpty() && mage != null && villager.layer == Layer.COURTYARD && villager.fallBackTo == null) {
				val b = game.battle
				before = "dentro ${b.invaders.count { b.inside(it) }}, al muro ${b.siegesWall(mage!!)}, aldea caída ${game.lines.fallen(1)}"
				helper.assertTrue(b.invaders.none { b.inside(it) } && !b.siegesWall(mage!!) && !game.lines.fallen(1), before)
				villager.discard()
			}
		}
		helper.succeedWhen {
			helper.assertTrue(before.isNotEmpty(), "el de la aldea aún no se ha replegado (${villager.layer})")
			helper.assertTrue(game.lines.fallen(1), "la aldea no ha caído")
			helper.assertTrue(game.battle.siegesWall(mage!!), "con la aldea caída, el mago no ataca el muro")
			game.stop(discard = true)
			report(helper, "aldeaFueraDelMuro", "antes: $before; después, el mago va al muro")
		}
	}

	/**
	 * Un castillo (x 8..15, z 2..10) con una puerta al oeste y otra al este, y paso por fuera de una a la otra (z 0..1). Se
	 * abre la del oeste: el mago del este, aunque el campo de andar ya le llega rodeando, sigue con su puerta y no cuenta
	 * como dentro. Luego se abre la suya, y sale su tropa de brecha por su lado. Al cerrar la del oeste, la otra sigue
	 * abierta (docs/planes/ice-castle.md).
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun dosPuertasCadaUnaPorSuCuenta(helper: GameTestHelper) {
		val origin = flat(helper)
		for (x in 8..15) for (z in 2..10) for (y in 1..4) if (x == 8 || x == 15 || z == 2 || z == 10) helper.level.setBlock(origin.offset(x, y, z), bricks, 2)
		fun gate(id: String, x: Int, outside: Int, inside: Int, troops: List<UnitCount> = emptyList()): Gate {
			for (z in 5..7) for (y in 1..3) helper.level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2)
			return Gate(id, outside = at(origin, outside, 6), inside = at(origin, inside, 6), breachTroops = troops, name = "la puerta del $id",
				walls = listOf(Wall(Pos(origin.x + x.toDouble(), origin.y + 1.0, origin.z + 5.0), Pos(origin.x + x.toDouble(), origin.y + 3.0, origin.z + 7.0), "minecraft:dark_oak_planks")))
		}
		val gates = listOf(gate("oeste", 8, 6, 10), gate("este", 15, 17, 13, listOf(UnitCount("invader_soldier", 2))))
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 2)), batchSize = 2, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 6), at(origin, 20, 6)), rally = at(origin, 12, 4), wave = wave, gates = gates, intermission = 10.0)
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		stillInvaders(helper, game)
		val b = game.battle
		var mage: SiegeUnit? = null
		var step = 0
		fun around() = b.reaches(b.flow, mage!!)
		helper.succeedWhen {
			val walls = game.walls ?: error("la partida no tiene muros")
			if (step == 0) {
				helper.assertTrue(game.state.phase == Phase.WAVE && b.invaders.size == 2 && b.approachFlow != null && b.castle != null, "esperando a la oleada y a los campos")
				mage = game.spawnAt("invader_wizard", at(origin, 19, 8).let { Vec3(it.x, it.y, it.z) })!!
				helper.assertTrue(b.siegesWall(mage!!) && b.invaders.none { b.inside(it) }, "con todo cerrado, el mago no va al muro o alguien cuenta como dentro")
				walls.forceOpening()
				step = 1
			}
			if (step == 1) {
				helper.assertTrue(b.openGates == setOf("oeste") && around(), "abiertas ${b.openGates}; el campo rodea hasta el mago: ${around()}")
				helper.assertTrue(b.siegesWall(mage!!) && b.flowFor(mage!!) === b.approachFlow, "el mago del este deja su puerta")
				helper.assertTrue(b.invaders.filter { b.inside(it) }.map { it.x < origin.x + 11 } == listOf(true), "dentro: ${b.invaders.filter { b.inside(it) }.map { it.x - origin.x }}")
				walls.forceOpening()
				step = 2
			}
			if (step == 2) {
				helper.assertTrue(b.openGates == setOf("oeste", "este"), "la segunda brecha no se nota: ${b.openGates}")
				helper.assertTrue(!b.siegesWall(mage!!) && b.invaders.all { b.inside(it) }, "con las dos abiertas, sigue el asedio")
				helper.assertTrue(b.invaders.size == 5 && b.invaders.count { it.x > origin.x + 15 } == 4, "tropa de brecha en x ${b.invaders.map { (it.x - origin.x).toInt() }}")
				for (hole in walls.holes(gates[0])) walls.mend(hole.at, mage!!)
				step = 3
			}
			helper.assertTrue(b.openGates == setOf("este") && game.state.breached, "al cerrar la del oeste: abiertas ${b.openGates}, brecha ${game.state.breached}")
			game.stop(discard = true)
			report(helper, "dosPuertasCadaUnaPorSuCuenta", "oeste, este y oeste cerrada otra vez, cada una por su cuenta")
		}
	}

	/**
	 * Revisión de cierre de la Fase 7. El castillo de `dosPuertasCadaUnaPorSuCuenta`, con la puerta del este en alto: su
	 * muro (x 15, y 2-5) se apoya en un ladrillo, un bloque por encima del suelo. Se abre la del oeste a ras de suelo, y en
	 * la del este un hueco de y 3 a 5, dos bloques por encima del suelo de fuera: cuenta como brecha, pero no se cruza.
	 * El mago del este sigue con su muro, aunque el campo de andar le llegue rodeando por el oeste. Luego se quita a mano
	 * (sin proyectil que avise) el bloque de muro de abajo: el campo se rehace y el mago entra por su puerta.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun puertaEnAltoNoSeRodea(helper: GameTestHelper) {
		val origin = flat(helper)
		val level = helper.level
		for (x in 8..15) for (z in 2..10) for (y in 1..5) if (x == 8 || x == 15 || z == 2 || z == 10) level.setBlock(origin.offset(x, y, z), bricks, 2)
		for (z in 5..7) for (y in 1..3) level.setBlock(origin.offset(8, y, z), Blocks.AIR.defaultBlockState(), 2)
		for (z in 5..7) for (y in 2..5) level.setBlock(origin.offset(15, y, z), Blocks.AIR.defaultBlockState(), 2)
		fun wall(x: Int, y0: Int, y1: Int) = Wall(Pos(origin.x + x.toDouble(), origin.y + y0.toDouble(), origin.z + 5.0), Pos(origin.x + x.toDouble(), origin.y + y1.toDouble(), origin.z + 7.0), "minecraft:dark_oak_planks")
		val gates = listOf(
			Gate("oeste", outside = at(origin, 7, 6), inside = at(origin, 9, 6), name = "la puerta del oeste", walls = listOf(wall(8, 1, 3))),
			Gate("este", outside = at(origin, 16, 6), inside = at(origin, 14, 6), name = "la puerta del este", walls = listOf(wall(15, 2, 5))),
		)
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 6)), rally = at(origin, 12, 6), wave = wave, gates = gates, intermission = 10.0)
		val game = SiegeGames.start(SiegeGame(level, map))
		stillInvaders(helper, game)
		val b = game.battle
		var mage: SiegeUnit? = null
		var step = 0
		var high = ""
		helper.succeedWhen {
			val walls = game.walls ?: error("la partida no tiene muros")
			if (step == 0) {
				helper.assertTrue(game.state.phase == Phase.WAVE && b.approachFlow != null && b.castle != null, "esperando a la oleada y a los campos")
				mage = game.spawnAt("invader_wizard", at(origin, 19, 8).let { Vec3(it.x, it.y, it.z) })!!.also { it.isNoAi = true }
				walls.forceOpening()
				step = 1
			}
			if (step == 1) {
				helper.assertTrue(b.openGates == setOf("oeste"), "abiertas ${b.openGates}")
				for (z in 5..7) for (y in 3..5) level.setBlock(origin.offset(15, y, z), Blocks.AIR.defaultBlockState(), 2)
				step = 2
			}
			if (step == 2) {
				helper.assertTrue(b.openGates == setOf("oeste", "este") && b.reaches(b.flow, mage!!), "abiertas ${b.openGates}; el campo rodea hasta el mago: ${b.reaches(b.flow, mage!!)}")
				helper.assertTrue(b.siegesWall(mage!!) && !b.inside(mage!!), "con el hueco en alto, el mago del este se va a rodear el castillo")
				high = "con el hueco en alto, el mago sigue con su muro"
				for (z in 5..7) level.setBlock(origin.offset(15, 2, z), Blocks.AIR.defaultBlockState(), 2)
				step = 3
			}
			helper.assertTrue(!b.siegesWall(mage!!) && b.inside(mage!!), "con paso por su puerta, el mago sigue con el muro")
			game.stop(discard = true)
			report(helper, "puertaEnAltoNoSeRodea", "$high; con paso, entra por la suya")
		}
	}

	/**
	 * Los replegados defienden todo el castillo (docs/planes/replegados-defienden-el-castillo.md). El muro de la puerta
	 * está en x 8: un invasor quieto fuera (x 6) y otro dentro, en la otra punta (x 21, z 9). Los 3 soldados se repliegan
	 * al patio (x 12, junto al muro) con un radio de 3. El más cercano es el de fuera, al que no se llega; el de dentro les
	 * queda a unos 9: van a por él igual, lo derriban y vuelven a su casilla. Al de fuera no van.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun repliegadosVanAPorLosDeDentro(helper: GameTestHelper) {
		val origin = flat(helper)
		val wall = Wall(Pos(origin.x + 8.0, origin.y + 1.0, origin.z + 0.0), Pos(origin.x + 8.0, origin.y + 4.0, origin.z + 10.0), "minecraft:stone")
		val gate = Gate("puerta", outside = at(origin, 6, 5), inside = at(origin, 10, 5), walls = listOf(wall))
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 6, 5)), rally = at(origin, 12, 5), wave = wave, gates = listOf(gate), intermission = 10.0)
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		stillInvaders(helper, game)
		val guards = (4..6).map { z -> guard(helper, origin.offset(18, 1, z), game.battle) }
		var inside: SiegeUnit? = null
		var outside: SiegeUnit? = null
		helper.onEachTick {
			if (inside == null && game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty() && game.battle.castle != null) {
				outside = game.battle.invaders.first()
				val forced = game.lines.forceFallBack(Layer.COURTYARD)
				if (forced != 3) helper.fail("se han replegado $forced de 3")
				guards.forEach { it.postRadius = 3.0 }
				inside = game.spawnAt("invader_soldier", Vec3(origin.x + 21.5, origin.y + 1.0, origin.z + 9.5))
			}
			if (guards.any { it.x < origin.x + 9.0 }) helper.fail("un soldado ha cruzado el muro: ${guards.map { "%.1f".format(it.x - origin.x) }}")
		}
		helper.succeedWhen {
			val i = inside
			helper.assertTrue(i != null, "aún no hay invasor dentro")
			helper.assertTrue(game.battle.inCastle(outside!!).not(), "el de fuera cuenta como de dentro")
			helper.assertTrue(!i!!.isAlive, "el de dentro sigue en pie; objetivos ${guards.map { it.target?.id }}, a ${guards.map { "%.1f".format(sqrt(it.distanceToSqr(i))) }}")
			helper.assertTrue(i.lastHurtByMob is Defender, "no lo han derribado los aliados: ${i.lastHurtByMob}")
			helper.assertTrue(outside!!.isAlive, "el de fuera ha caído")
			helper.assertTrue(guards.all { it.fallBackTo == null && awayFromPost(it) <= 2.0 }, "no han vuelto a su casilla: ${guards.map { "%.1f".format(awayFromPost(it)) }}")
			game.stop(discard = true)
			report(helper, "repliegadosVanAPorLosDeDentro", "derriban al de dentro y vuelven; el de fuera, intacto")
		}
	}

	/**
	 * La torre por pisos (docs/planes/torre-por-pisos.md): el piso de abajo en el llano (x 12, z 8) y el de arriba en una
	 * plataforma de piedra a 3 bloques (x 17..22, z 0..3, se está de pie a y 4), a la que se sube por tres escalones en
	 * x 19. Los 4 aliados del patio se repliegan a la torre (con el atajo, en la cuenta atrás: sin invasores, que con el
	 * radio de 16 de la torre se llevarían a los de arriba a pelear abajo): se reparten entre los dos pisos (2 arriba),
	 * cada uno en su casilla y sin nadie pegado, y el campo de andar de los invasores lleva al piso de arriba.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun torrePorPisos(helper: GameTestHelper) {
		val origin = flat(helper)
		val stone = Blocks.STONE.defaultBlockState()
		for (x in 17..22) for (z in 0..3) helper.level.setBlock(origin.offset(x, 3, z), stone, 3)
		// Escalones de un bloque, de z 6 (a ras de suelo) a la plataforma (z 3): los soldados saltan un bloque, como un jugador.
		for ((z, top) in listOf(6 to 1, 5 to 2, 4 to 3)) for (y in 1..top) helper.level.setBlock(origin.offset(19, y, z), stone, 3)
		val rally = at(origin, 15, 9)
		val floors = listOf(at(origin, 12, 8), Pos(origin.x + 20.5, origin.y + 4.0, origin.z + 1.5))
		val game = moraleGame(helper, origin, rally, keep = floors, countdown = 60.0)
		val guards = listOf(7, 8, 9, 10).map { z -> moraleGuard(helper, origin.offset(14, 1, z), game.battle, 1f) }
		watchNoTeleport(helper, guards)
		var forced = 0
		helper.onEachTick {
			if (forced == 0) forced = game.lines.forceFallBack(Layer.KEEP)
		}
		helper.succeedWhen {
			helper.assertTrue(forced == 4, "se han replegado $forced de 4")
			helper.assertTrue(game.state.phase == Phase.COUNTDOWN, "la partida está en ${game.state.phase}")
			helper.assertTrue(guards.all { it.layer == Layer.KEEP && it.fallBackTo == null }, "capas: ${guards.map { it.layer }}, corren: ${guards.count { it.fallBackTo != null }}")
			val up = guards.count { it.y >= origin.y + 3.9 }
			helper.assertTrue(up == 2, "arriba hay $up de 4: ${guards.map { "%.1f".format(it.y - origin.y) }}")
			val posts = guards.map { it.post!! }
			for (a in posts) for (b in posts) if (a !== b && abs(a.x - b.x) < 2 && abs(a.z - b.z) < 2 && abs(a.y - b.y) <= 1) helper.fail("casillas pegadas: $a y $b")
			val flow = game.battle.flow
			val top = floors.last()
			helper.assertTrue(flow.distance(top.blockX, top.blockY, top.blockZ) == 0, "el piso de arriba no es la meta del campo de andar")
			helper.assertTrue(flow.distance(floors[0].blockX, floors[0].blockY, floors[0].blockZ) > 0, "el piso de abajo también es meta")
			game.stop(discard = true)
			report(helper, "torrePorPisos", "$up arriba y ${4 - up} abajo, sin nadie pegado; el campo lleva arriba")
		}
	}

	/**
	 * El replegado justo debajo de su casilla (docs/planes/torre-por-pisos.md): la torre es una plataforma a 3 bloques (x
	 * 17..22, z 0..3) con escalones en x 19, z 6 a 4, y el soldado está debajo, en una sala cerrada por el oeste (x 16) y
	 * el sur (z 4) cuya única salida es un hueco en (16, z 0). Como en la sala de abajo de la torre de Stonehill, el camino
	 * del juego (con poco alcance, 6) se rinde dentro y lo deja debajo; con el campo de andar sale por el hueco, da la
	 * vuelta y sube por los escalones, andando.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun repliegueSaleDeDebajo(helper: GameTestHelper) {
		val origin = flat(helper)
		val stone = Blocks.STONE.defaultBlockState()
		for (x in 17..22) for (z in 0..3) helper.level.setBlock(origin.offset(x, 3, z), stone, 3)
		for ((z, top) in listOf(6 to 1, 5 to 2, 4 to 3)) for (y in 1..top) helper.level.setBlock(origin.offset(19, y, z), stone, 3)
		for (y in 1..2) {
			for (z in 1..3) helper.level.setBlock(origin.offset(16, y, z), stone, 3)
			for (x in 16..22) helper.level.setBlock(origin.offset(x, y, 4), stone, 3)
		}
		val top = Pos(origin.x + 20.5, origin.y + 4.0, origin.z + 1.5)
		val game = moraleGame(helper, origin, at(origin, 12, 8), keep = listOf(top), countdown = 60.0)
		val guard = moraleGuard(helper, origin.offset(21, 1, 2), game.battle, 1f).also {
			it.getAttribute(Attributes.FOLLOW_RANGE)!!.baseValue = 6.0
		}
		watchNoTeleport(helper, listOf(guard))
		var forced = false
		helper.onEachTick {
			if (!forced) forced = game.lines.forceFallBack(Layer.KEEP) == 1
		}
		helper.succeedWhen {
			helper.assertTrue(forced, "no se ha replegado")
			helper.assertTrue(guard.fallBackTo == null && guard.y >= origin.y + 3.9, "sigue en y ${"%.1f".format(guard.y - origin.y)}, x ${"%.1f".format(guard.x - origin.x)}, z ${"%.1f".format(guard.z - origin.z)}")
			game.stop(discard = true)
			report(helper, "repliegueSaleDeDebajo", "arriba en ${helper.tick} ticks, dando la vuelta andando")
		}
	}

	/**
	 * Las puertas de madera se abren (docs/planes/moral.md: la torre de Stonehill tiene una). Un muro de piedra de lado a
	 * lado en x 12 con una puerta de roble cerrada en z 5. El campo de flujo pasa por ella; un invasor que lo sigue y un
	 * aliado que va andando a su puesto (con el buscador del juego) la cruzan abriéndola ellos, sin romper nada. Van en
	 * batallas separadas a propósito: en la misma, el director los emparejaba y el aliado mataba al invasor en la puerta
	 * (fallaba 1 de cada 5 pasadas con «el invasor está en x 13.3», la x de su cuerpo).
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun puertaDeMaderaSeAbre(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..10) for (y in 1..3) helper.level.setBlock(origin.offset(12, y, z), Blocks.STONE.defaultBlockState(), 3)
		val door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
		helper.level.setBlock(origin.offset(12, 1, 5), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3)
		helper.level.setBlock(origin.offset(12, 2, 5), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3)
		val battle = flatBattle(helper, origin)
		helper.assertTrue(battle.flow.distance(origin.x + 2, origin.y + 1, origin.z + 5) > 0, "el campo no pasa por la puerta")
		val invader = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		BattleDirector.start(battle)
		// El aliado nace delante del muro con el puesto detrás: va a él con el buscador de caminos del juego.
		val allyBattle = flatBattle(helper, origin)
		val ally = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(4, 1, 3), EntitySpawnReason.COMMAND)!!.also {
			it.post = origin.offset(18, 1, 8)
			it.postRadius = 6.0
			allyBattle.add(it)
		}
		BattleDirector.start(allyBattle)
		watchNoTeleport(helper, invader)
		helper.succeedWhen {
			helper.assertTrue(invader.isAlive && ally.isAlive, "ha caído uno: invasor vivo ${invader.isAlive}, aliado vivo ${ally.isAlive}")
			helper.assertTrue(invader.x - origin.x > 15.0, "el invasor está en x ${"%.1f".format(invader.x - origin.x)}")
			helper.assertTrue(ally.x - origin.x > 15.0, "el aliado está en x ${"%.1f".format(ally.x - origin.x)}")
			helper.assertTrue(helper.level.getBlockState(origin.offset(12, 1, 5)).`is`(Blocks.OAK_DOOR), "la puerta ya no está")
			val walls = (0..10).sumOf { z -> (1..3).count { y -> helper.level.getBlockState(origin.offset(12, y, z)).`is`(Blocks.STONE) } }
			helper.assertTrue(walls == 31, "se ha roto el muro: quedan $walls de 31")
			helper.assertTrue(invader.blocksBroken == 0, "el invasor ha picado ${invader.blocksBroken} bloques")
			BattleDirector.stop(battle)
			BattleDirector.stop(allyBattle)
			invader.discard()
			ally.discard()
			report(helper, "puertaDeMaderaSeAbre", "los dos al otro lado; puerta abierta por ellos, muro intacto")
		}
	}

	// --- Las órdenes y el cuerno (docs/planes/ordenes-y-cuerno.md) ---

	/**
	 * Una partida para las órdenes en el llano: dos oleadas (con un descanso entre ellas) de un solo soldado invasor que nace
	 * en (2, 5) y se queda quieto (`stillInvaders`, sin IA); el patio en (20, 5). Así la oleada dura lo que haga falta y
	 * nadie ataca a nadie solo.
	 */
	private fun ordersGame(helper: GameTestHelper, origin: BlockPos, sortiePoint: Pos? = null): SiegeGame {
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5), wave = wave, waves = List(2) { wave },
			intermission = 10.0, sortiePoint = sortiePoint)
		return SiegeGames.start(SiegeGame(helper.level, map))
	}

	/** Deja quietos (sin IA) a los invasores de la partida en cuanto nacen. */
	private fun stillInvaders(helper: GameTestHelper, game: SiegeGame) = helper.onEachTick { game.battle.invaders.forEach { it.isNoAi = true } }

	/**
	 * Un jugador en el mundo (`makeMockServerPlayerInLevel`), con el cliente cargado, en (x, z) del llano. El del juego
	 * siempre dice estar en creativo, y el cuerno no ayuda a quien está en creativo: la partida lo cuenta igual
	 * (`HornEscorts.helpsCreative`).
	 */
	private fun hornPlayer(helper: GameTestHelper, game: SiegeGame, origin: BlockPos, x: Double, z: Double) = helper.makeMockServerPlayerInLevel().also {
		it.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
		it.setPos(origin.x + x, origin.y + 1.0, origin.z + z)
		game.horns.helpsCreative = true
	}

	private fun awayFromPost(d: Defender) = d.post!!.let { sqrt(d.distanceToSqr(it.x + 0.5, it.y.toDouble(), it.z + 0.5)) }

	/**
	 * 3 soldados a 12 bloques de su puesto (x 16), como tras una salida. Con la orden de retirada corren a él (`fallBackTo`),
	 * sin saltos y sin pararse a pelear con el invasor que tienen al lado, y al llegar se quedan en él.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun retiradaVuelvenCorriendo(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = listOf(4, 5, 6).map { z ->
			guard(helper, origin.offset(16, 1, z), game.battle).also {
				it.setPermanentlyInvulnerable(true)
				it.snapTo(origin.x + 4.5, origin.y + 1.0, origin.z + z + 0.5, 0f, 0f)
			}
		}
		watchNoTeleport(helper, guards)
		var ordered = false
		var ran = 0
		helper.onEachTick {
			if (!ordered && game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty()) {
				ordered = game.order(OrderItems.Kind.RETREAT, null)
				ran = guards.count { it.fallBackTo != null }
			}
			for (g in guards) if (g.fallBackTo != null && g.target != null) helper.fail("el aliado ${g.id} se para a pelear mientras corre")
		}
		helper.succeedWhen {
			helper.assertTrue(ordered, "no se ha dado la orden")
			helper.assertTrue(ran == 3, "corren $ran de 3")
			helper.assertTrue(guards.all { it.fallBackTo == null && it.homePost == null }, "alguno aún corre o no llegó a tiempo")
			val away = guards.map(::awayFromPost)
			helper.assertTrue(away.all { it < 1.5 }, "lejos de su puesto: ${away.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			report(helper, "retiradaVuelvenCorriendo", "en sus puestos a ${away.joinToString { "%.1f".format(it) }}")
		}
	}

	/**
	 * Un invasor quieto a 14 bloques de los puestos (x 16), al alcance del campo de andar. Sin orden, en 2 s nadie sale a
	 * por él. Con la orden de ataque, los soldados van hasta él y lo derriban; vencida la oleada, dejan de cazar.
	 */
	@GameTest(structure = ARENA, maxTicks = 800, maxAttempts = 5, requiredSuccesses = 5)
	fun salidaVaAPorElInvasor(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = listOf(4, 5, 6).map { z -> guard(helper, origin.offset(16, 1, z), game.battle) }
		watchNoTeleport(helper, guards)
		var waveAt = -1L
		var invader: Invader? = null
		var ordered = false
		helper.onEachTick {
			if (waveAt < 0 && game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty()) {
				waveAt = helper.tick
				invader = game.battle.invaders.first()
			}
			if (waveAt < 0 || ordered) return@onEachTick
			if (guards.any { awayFromPost(it) > 2.5 }) helper.fail("han salido sin orden: ${guards.map { "%.1f".format(awayFromPost(it)) }}")
			if (helper.tick - waveAt >= 40) ordered = game.order(OrderItems.Kind.SORTIE, null)
		}
		helper.succeedWhen {
			helper.assertTrue(ordered, "aún no se ha dado la orden")
			val target = invader!!
			helper.assertTrue(!target.isAlive, "el invasor sigue en pie; los aliados a ${guards.map { "%.1f".format(it.distanceTo(target)) }}")
			// Vencida la oleada, la salida termina: nadie sigue a la caza.
			helper.assertTrue(game.state.phase == Phase.INTERMISSION, "la partida está en ${game.state.phase}")
			helper.assertTrue(guards.none { it.hunting } && game.orders.order == dev.limbers.bastion.core.orders.Order.DEFEND, "siguen a la caza: ${guards.count { it.hunting }}")
			game.stop(discard = true)
			report(helper, "salidaVaAPorElInvasor", "invasor derribado a los ${helper.tick - waveAt - 40} ticks de la orden")
		}
	}

	/**
	 * Al vencer la oleada, los aliados vivos se curan del todo (`restoreAllies` de Bedrock): un soldado herido a un tercio
	 * de su vida empieza el descanso con la vida entera.
	 */
	@GameTest(structure = ARENA, maxTicks = 400, maxAttempts = 5, requiredSuccesses = 5)
	fun aliadosSeCuranEnElDescanso(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = listOf(4, 6).map { z -> guard(helper, origin.offset(16, 1, z), game.battle) }
		var skipped = false
		helper.onEachTick {
			if (skipped || game.state.phase != Phase.WAVE || game.battle.invaders.isEmpty()) return@onEachTick
			guards.forEach { it.health = it.maxHealth / 3f }
			skipped = game.skipWave() > 0
		}
		helper.succeedWhen {
			helper.assertTrue(skipped && game.state.phase == Phase.INTERMISSION, "la partida está en ${game.state.phase}")
			helper.assertTrue(guards.all { it.isAlive && it.health >= it.maxHealth }, "sin curar: ${guards.map { "%.0f/%.0f".format(it.health, it.maxHealth) }}")
			game.stop(discard = true)
			report(helper, "aliadosSeCuranEnElDescanso", "los ${guards.size} heridos, con la vida entera en el descanso")
		}
	}

	/**
	 * El invasor, tras un muro de piedra sin paso (x 8). Con la orden de ataque, los soldados no tienen a quién llegar
	 * andando: esperan en el punto de salida (x 12) sin ir a por él, cada uno en su casilla, también tras repetir la orden.
	 */
	@GameTest(structure = ARENA, maxTicks = 800, maxAttempts = 5, requiredSuccesses = 5)
	fun salidaEsperaTrasElMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(8, y, z), Blocks.STONE.defaultBlockState(), 3)
		val sortie = at(origin, 12, 5)
		val game = ordersGame(helper, origin, sortiePoint = sortie)
		stillInvaders(helper, game)
		val guards = listOf(4, 5, 6).map { z -> guard(helper, origin.offset(16, 1, z), game.battle) }
		watchNoTeleport(helper, guards)
		var orderedAt = -1L
		var again = false
		helper.onEachTick {
			if (orderedAt < 0 && game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty() && game.order(OrderItems.Kind.SORTIE, null)) orderedAt = helper.tick
			// Repetir la orden no amontona a nadie: cada uno sigue con una casilla distinta.
			if (orderedAt >= 0 && !again && helper.tick - orderedAt >= 20) again = game.order(OrderItems.Kind.SORTIE, null)
			for (g in guards) if (g.x < origin.x + 9.0) helper.fail("el aliado ${g.id} ha cruzado el muro")
		}
		helper.succeedWhen {
			helper.assertTrue(orderedAt >= 0 && again && helper.tick - orderedAt >= 120, "aún no van 6 s de orden")
			helper.assertTrue(guards.all { it.hunting && it.huntSpot != null && it.target == null }, "cazan: ${guards.map { it.hunting }}, objetivos: ${guards.map { it.target?.id }}")
			helper.assertTrue(guards.map { it.huntSpot }.toSet().size == 3, "comparten casilla: ${guards.map { it.huntSpot?.toShortString() }}")
			val far = guards.map { g -> g.huntSpot!!.let { sqrt(g.distanceToSqr(it.x + 0.5, it.y.toDouble(), it.z + 0.5)) } }
			helper.assertTrue(far.all { it < 1.5 }, "lejos de su sitio de espera: ${far.map { "%.1f".format(it) }}")
			helper.assertTrue(game.battle.invaders.single().isAlive, "el invasor ha caído")
			game.stop(discard = true)
			report(helper, "salidaEsperaTrasElMuro", "esperan en el punto de salida a ${far.joinToString { "%.1f".format(it) }}")
		}
	}

	/**
	 * El cuerno de la mano saca de su pelea y de su repliegue (decisión de Limbers del 2026-12-11). 4 soldados replegados al
	 * patio (x 20), con un invasor quieto pegado a ellos (x 21, a menos de 6 bloques: con la regla de Bedrock no acudiría
	 * ninguno). Al tocar el cuerno acuden los 4 y llegan al lado del jugador (12, 1.5).
	 */
	@GameTest(structure = ARENA, maxTicks = 700, maxAttempts = 5, requiredSuccesses = 5)
	fun cuernoSacaDeLaPelea(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (2..5).map { z -> guard(helper, origin.offset(20, 1, z), game.battle).also { it.setPermanentlyInvulnerable(true) } }
		val player = hornPlayer(helper, game, origin, 12.5, 1.5)
		var called = -1
		helper.onEachTick {
			if (called >= 0 || game.state.phase != Phase.WAVE || game.battle.invaders.isEmpty()) return@onEachTick
			if (game.lines.forceFallBack(Layer.COURTYARD) != 4) helper.fail("no se han replegado los 4")
			guards.forEach { it.fallBackTo = null }
			game.spawnAt("invader_soldier", Vec3(origin.x + 21.5, origin.y + 1.0, origin.z + 3.5))?.isNoAi = true
			game.horn(player)
			called = guards.count { it.escort === player }
			if (called != 4) helper.fail("acuden $called de 4; capas ${guards.map { it.layer }}")
		}
		helper.succeedWhen {
			helper.assertTrue(called == 4, "aún no ha sonado el cuerno")
			helper.assertTrue(guards.all { it.escort === player && it.escortMode == EscortMode.GUARD },
				"no han llegado: a ${guards.map { "%.1f".format(it.distanceTo(player)) }}")
			game.stop(discard = true)
			player.discard()
			report(helper, "cuernoSacaDeLaPelea", "4 replegados y con un invasor al lado acuden al cuerno")
		}
	}

	/**
	 * Un jugador en (12, 1.5) con 5 soldados en sus puestos (x 20). Al tocar el cuerno llegan 4 a su lado y pasan a
	 * vigilar; el quinto se queda. Otro toque no llama a nadie más (completa). Agachado, los despide y vuelven a su puesto.
	 */
	@GameTest(structure = ARENA, maxTicks = 900, maxAttempts = 5, requiredSuccesses = 5)
	fun cuernoLlamaEscolta(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (2..6).map { z -> guard(helper, origin.offset(20, 1, z), game.battle).also { it.setPermanentlyInvulnerable(true) } }
		val player = hornPlayer(helper, game, origin, 12.5, 1.5)
		watchNoTeleport(helper, guards)
		var stage = 0
		var arrivedAt = -1L
		helper.onEachTick {
			val escorts = guards.filter { it.escort === player }
			when (stage) {
				0 -> if (game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty()) {
					game.horn(player)
					val called = guards.count { it.escort === player }
					if (called != 4) helper.fail("acuden $called de 4")
					stage = 1
				}
				1 -> if (escorts.size == 4 && escorts.all { it.escortMode == EscortMode.GUARD && it.distanceTo(player) <= Rescue.ESCORT_ARRIVED + 0.5 }) {
					arrivedAt = helper.tick
					game.horn(player)
					if (game.horns.called != 4) helper.fail("otro toque ha llamado a más: ${game.horns.called}")
					player.isShiftKeyDown = true
					game.horn(player)
					if (guards.any { it.escort != null }) helper.fail("agachado no los ha despedido")
					stage = 2
				}
			}
		}
		helper.succeedWhen {
			helper.assertTrue(stage == 2, "etapa $stage; escoltas ${guards.count { it.escort === player }}, a ${guards.map { "%.1f".format(it.distanceTo(player)) }}; " +
				"jugador en ${"%.1f %.1f %.1f".format(player.x - origin.x, player.y - origin.y, player.z - origin.z)}, ${player.gameMode()}, vivo ${player.isAlive}, " +
				"en el nivel ${helper.level.players().contains(player)}, en el área ${game.map.area.contains(dev.limbers.bastion.core.map.Pos(player.x, player.y, player.z))}")
			val away = guards.map(::awayFromPost)
			helper.assertTrue(away.all { it < 1.5 }, "aún no han vuelto: ${away.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			player.discard()
			report(helper, "cuernoLlamaEscolta", "4 a su lado en el tick $arrivedAt; despedidos, de vuelta en sus puestos")
		}
	}

	/**
	 * Un jugador en (6, 5) con 3 invasores quietos e invulnerables a 2-4 bloques: rodeado. Acuden los 4 soldados de los
	 * puestos (x 16). Cuando los invasores se apartan más de 8 bloques, el rescate termina y vuelven a lo suyo.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun cuernoAutomaticoRodeado(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (3..6).map { z -> guard(helper, origin.offset(16, 1, z), game.battle).also { it.setPermanentlyInvulnerable(true) } }
		val player = hornPlayer(helper, game, origin, 6.5, 5.5)
		watchNoTeleport(helper, guards)
		var stage = 0
		var extra = emptyList<SiegeUnit>()
		helper.onEachTick {
			when (stage) {
				0 -> if (game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty()) {
					extra = listOf(Vec3(origin.x + 6.5, origin.y + 1.0, origin.z + 3.5), Vec3(origin.x + 6.5, origin.y + 1.0, origin.z + 7.5))
						.mapNotNull { game.spawnAt("invader_soldier", it) }
					(game.battle.invaders + extra).forEach { it.setPermanentlyInvulnerable(true) }
					stage = 1
				}
				1 -> if (guards.all { it.escort === player }) {
					// Los invasores se apartan: el jugador queda libre.
					(game.battle.invaders + extra).toSet().forEachIndexed { i, u -> u.snapTo(origin.x + 20.5, origin.y + 1.0, origin.z + 1.5 + 4 * i, 0f, 0f) }
					stage = 2
				}
			}
		}
		helper.succeedWhen {
			helper.assertTrue(stage == 2, "etapa $stage; acuden ${guards.count { it.escort === player }}")
			helper.assertTrue(guards.none { it.escort != null }, "siguen escoltando: ${guards.count { it.escort != null }}")
			helper.assertTrue(game.state.phase == Phase.WAVE, "la oleada ha terminado: ${game.state.phase}")
			game.stop(discard = true)
			player.discard()
			report(helper, "cuernoAutomaticoRodeado", "acudieron los 4 y volvieron al quedar libre")
		}
	}

	/**
	 * Con la puerta cerrada, los invasores del otro lado del muro (x 8) no rodean a nadie: 3 a 3-5 bloques de un jugador que
	 * está dentro (x 9) no hacen sonar el cuerno automático en 4 s.
	 */
	@GameTest(structure = ARENA, maxTicks = 300)
	fun cuernoNoCuentaLosDeFuera(helper: GameTestHelper) {
		val origin = flat(helper)
		val wall = Wall(Pos(origin.x + 8.0, origin.y + 1.0, origin.z + 0.0), Pos(origin.x + 8.0, origin.y + 4.0, origin.z + 10.0), "minecraft:stone")
		val gate = Gate("puerta", outside = at(origin, 6, 5), inside = at(origin, 10, 5), walls = listOf(wall))
		val wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 3)), batchSize = 3, batchIntervalTicks = 0)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 6, 5)), rally = at(origin, 20, 5), wave = wave, gates = listOf(gate), intermission = 10.0)
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		stillInvaders(helper, game)
		val guards = (3..6).map { z -> guard(helper, origin.offset(16, 1, z), game.battle) }
		val player = hornPlayer(helper, game, origin, 9.5, 5.5)
		var waveAt = -1L
		helper.onEachTick {
			if (waveAt < 0 && game.state.phase == Phase.WAVE && game.battle.invaders.size == 3) waveAt = helper.tick
			if (guards.any { it.escort != null }) helper.fail("ha sonado el cuerno por los de fuera del muro")
		}
		helper.succeedWhen {
			helper.assertTrue(waveAt >= 0 && helper.tick - waveAt >= 80, "aún no van 4 s de oleada")
			helper.assertTrue(!game.state.breached, "la puerta está abierta")
			val near = game.battle.invaders.map { sqrt(it.distanceToSqr(player)) }
			helper.assertTrue(near.count { it <= Rescue.DEFAULTS.radius } >= 3, "los invasores no están junto al jugador: ${near.map { "%.1f".format(it) }}")
			game.stop(discard = true)
			player.discard()
			report(helper, "cuernoNoCuentaLosDeFuera", "3 invasores a ${near.joinToString { "%.1f".format(it) }} tras el muro: nadie acude")
		}
	}

	/**
	 * La escolta no obedece las órdenes generales: con 2 escoltas y la orden de ataque, sale a la caza solo el tercero. Al
	 * despedirlos, retoman la orden vigente: salen a la caza también.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun escoltaNoObedeceOrdenes(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (3..5).map { z -> guard(helper, origin.offset(20, 1, z), game.battle).also { it.setPermanentlyInvulnerable(true) } }
		val player = hornPlayer(helper, game, origin, 12.5, 1.5)
		var done = false
		helper.onEachTick {
			if (done || game.state.phase != Phase.WAVE || game.battle.invaders.isEmpty()) return@onEachTick
			done = true
			game.horn(player)
			val escorts = guards.filter { it.escort === player }
			// Con 3 soldados libres acuden los 3; se despide a uno a mano para que quede uno libre.
			helper.assertTrue(escorts.size == 3, "acuden ${escorts.size}")
			escorts.first().escort = null
			helper.assertTrue(game.order(OrderItems.Kind.SORTIE, null), "no se ha dado la orden")
			helper.assertTrue(guards.count { it.hunting } == 1 && guards.none { it.hunting && it.escort != null }, "cazan ${guards.map { it.hunting }}")
			player.isShiftKeyDown = true
			game.horn(player)
			helper.assertTrue(guards.all { it.escort == null && it.hunting }, "tras despedirlos: escoltas ${guards.count { it.escort != null }}, cazan ${guards.count { it.hunting }}")
		}
		helper.succeedWhen {
			helper.assertTrue(done, "aún no hay oleada")
			game.stop(discard = true)
			player.discard()
			report(helper, "escoltaNoObedeceOrdenes", "la escolta no sale; al despedirla, sale")
		}
	}

	// --- Los monstruos del juego en el castillo (docs/planes/intrusos.md) ---

	/**
	 * Un monstruo quieto y que no se retira (un husk: no arde al sol) en (x, z) del llano. La zona del castillo de `ordersGame` es el círculo
	 * de 8 bloques alrededor del patio (20, 5).
	 */
	private fun stillMonster(helper: GameTestHelper, origin: BlockPos, x: Int, z: Int) =
		EntityTypes.HUSK.spawn(helper.level, origin.offset(x, 1, z), EntitySpawnReason.COMMAND)!!.also {
			it.isNoAi = true
			// Sin esto el juego lo retira si el jugador más cercano (el simulado de otra prueba) está a más de 128 bloques.
			it.setPersistenceRequired()
		}

	/** Un husk dentro del castillo, a 8 bloques de los puestos (x 21): más que su radio con los invasores (6). Lo derriban. */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun intrusoEnElCastillo(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (4..6).map { z -> guard(helper, origin.offset(21, 1, z), game.battle) }
		val husk = stillMonster(helper, origin, 13, 5)
		helper.succeedWhen {
			helper.assertTrue(!husk.isAlive, "el intruso sigue en pie; intrusos ${game.battle.intruders.size}, objetivos ${guards.map { it.target?.type?.toShortString() }}")
			helper.assertTrue(husk.lastHurtByMob is Defender, "no lo han derribado los aliados: ${husk.lastHurtByMob}")
			helper.assertTrue(husk.id in game.intruders.seen, "no constaba como intruso")
			game.stop(discard = true)
			report(helper, "intrusoEnElCastillo", "derribado por los aliados")
		}
	}

	/**
	 * El mismo husk dentro de la zona, pero tras un muro de piedra sin paso (x 16, de lado a lado): es intruso, pero no se
	 * llega a él andando. Los soldados no dejan su puesto para quedarse pegados al muro (revisión del bloque C).
	 */
	@GameTest(structure = ARENA, maxTicks = 400, maxAttempts = 5, requiredSuccesses = 5)
	fun intrusoTrasElMuroNoSaca(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(16, y, z), Blocks.STONE.defaultBlockState(), 3)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (4..6).map { z -> guard(helper, origin.offset(21, 1, z), game.battle) }
		val husk = stillMonster(helper, origin, 13, 5)
		var seenAt = -1L
		helper.onEachTick {
			if (seenAt < 0 && husk in game.battle.intruders) seenAt = helper.tick
			if (guards.any { awayFromPost(it) > 2.5 }) helper.fail("han dejado el puesto: ${guards.map { "%.1f".format(awayFromPost(it)) }}")
		}
		helper.succeedWhen {
			helper.assertTrue(seenAt >= 0 && helper.tick - seenAt >= 100, "intruso visto en el tick $seenAt")
			helper.assertTrue(husk.isAlive && guards.none { it.target === husk }, "van a por él: ${guards.map { it.target?.type?.toShortString() }}")
			game.stop(discard = true)
			report(helper, "intrusoTrasElMuroNoSaca", "intruso tras el muro 5 s sin que nadie deje su puesto")
		}
	}

	/** Un invasor y un husk junto a los puestos: los soldados van antes a por el invasor (Bedrock: después de los invasores). */
	@GameTest(structure = ARENA, maxTicks = 800, maxAttempts = 5, requiredSuccesses = 5)
	fun intrusoDespuesDeInvasores(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (4..6).map { z -> guard(helper, origin.offset(21, 1, z), game.battle) }
		var husk: Mob? = null
		var invader: SiegeUnit? = null
		var invaderDiedAt = -1L
		var huskDiedAt = -1L
		helper.onEachTick {
			// Los dos a la vez, ya en la oleada: el husk antes estaría solo y sería lo lógico ir a por él.
			if (invader == null && game.state.phase == Phase.WAVE && game.battle.invaders.isNotEmpty()) {
				invader = game.spawnAt("invader_soldier", Vec3(origin.x + 17.5, origin.y + 1.0, origin.z + 3.5))?.also { it.isNoAi = true }
				husk = stillMonster(helper, origin, 17, 7)
			}
			val i = invader ?: return@onEachTick
			val husk = husk!!
			if (invaderDiedAt < 0 && !i.isAlive) invaderDiedAt = helper.tick
			if (huskDiedAt < 0 && !husk.isAlive) huskDiedAt = helper.tick
			if (i.isAlive && guards.any { it.target === husk }) helper.fail("van a por el intruso con un invasor al lado")
		}
		helper.succeedWhen {
			helper.assertTrue(invaderDiedAt >= 0 && huskDiedAt >= 0, "invasor caído en $invaderDiedAt, intruso en $huskDiedAt")
			helper.assertTrue(huskDiedAt >= invaderDiedAt, "el intruso cayó antes que el invasor")
			game.stop(discard = true)
			report(helper, "intrusoDespuesDeInvasores", "invasor en el tick $invaderDiedAt, intruso en el $huskDiedAt")
		}
	}

	/**
	 * Un husk fuera del castillo (11, 1), a 8 bloques de los puestos (x 18), sin herir a nadie: no es intruso y nadie va a por
	 * él en 4 s. Cuando hiere al jugador, pasa a serlo y lo derriban.
	 */
	@GameTest(structure = ARENA, maxTicks = 700, maxAttempts = 5, requiredSuccesses = 5)
	fun monstruoQueHiereEsIntruso(helper: GameTestHelper) {
		val origin = flat(helper)
		val game = ordersGame(helper, origin)
		stillInvaders(helper, game)
		val guards = (4..6).map { z -> guard(helper, origin.offset(18, 1, z), game.battle) }
		val husk = stillMonster(helper, origin, 11, 1)
		val zone = dev.limbers.bastion.core.map.BaseZone.of(game.map)!!
		helper.assertTrue(!zone.inside(husk.x, husk.y, husk.z), "el husk está dentro de la zona")
		val player = helper.makeMockServerPlayerInLevel().also {
			it.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
			it.setPos(origin.x + 10.5, origin.y + 1.0, origin.z + 1.5)
			// El jugador simulado está en creativo: sin esto, el golpe no le haría nada y no contaría.
			it.abilities.invulnerable = false
		}
		var hurtAt = -1L
		helper.onEachTick {
			if (hurtAt < 0) {
				if (guards.any { it.target === husk }) helper.fail("van a por un monstruo de fuera que no ha herido a nadie")
				if (helper.tick >= 80) {
					helper.assertTrue(game.battle.intruders.isEmpty(), "intrusos: ${game.battle.intruders.size}")
					val before = player.health
					player.hurtServer(helper.level, helper.level.damageSources().mobAttack(husk), 1f)
					helper.assertTrue(player.health < before, "el golpe no ha herido al jugador")
					hurtAt = helper.tick
				}
			}
		}
		helper.succeedWhen {
			helper.assertTrue(hurtAt >= 0, "aún no ha herido al jugador")
			helper.assertTrue(!husk.isAlive && husk.lastHurtByMob is Defender, "sigue en pie (intrusos ${game.battle.intruders.size})")
			game.stop(discard = true)
			player.discard()
			report(helper, "monstruoQueHiereEsIntruso", "ignorado hasta herir al jugador; derribado ${helper.tick - hurtAt} ticks después")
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

	// --- El muro de la puerta y los magos (fase 4, docs/planes/muro-y-magos.md) ---

	private val bricks get() = Blocks.STONE_BRICKS.defaultBlockState()

	/**
	 * Una muralla de ladrillo de lado a lado, de x 12 a x 12 + `thickness` - 1 y 4 de alto, con el hueco de la puerta
	 * vacío (z 3..7, y 1..3). Devuelve la puerta con su muro de tablones, que levanta la partida (o `GateWalls.place`).
	 */
	private fun gateArena(helper: GameTestHelper, origin: BlockPos, thickness: Int, troops: List<UnitCount> = emptyList()): Gate {
		val last = 12 + thickness - 1
		for (x in 12..last) for (z in 0..10) for (y in 1..4) if (y == 4 || z !in 3..7) helper.level.setBlock(origin.offset(x, y, z), bricks, 2)
		return Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, last + 2, 5),
			walls = listOf(Wall(Pos(origin.x + 12.0, origin.y + 1.0, origin.z + 3.0), Pos(origin.x + last.toDouble(), origin.y + 3.0, origin.z + 7.0), "minecraft:dark_oak_planks")),
			breachTroops = troops)
	}

	/** Una pared al fondo del llano (x 22): los proyectiles que pasan de largo se paran aquí y no llegan a otra prueba. */
	private fun backstop(helper: GameTestHelper, origin: BlockPos) {
		for (z in 0..10) for (y in 1..5) helper.level.setBlock(origin.offset(22, y, z), bricks, 2)
	}

	private fun assertNoFire(helper: GameTestHelper, origin: BlockPos) {
		for (x in 0..22) for (z in 0..10) for (y in 1..6) helper.assertTrue(!helper.level.getBlockState(origin.offset(x, y, z)).`is`(BlockTags.FIRE), "hay fuego en $x, $y, $z")
	}

	private fun isPlank(helper: GameTestHelper, pos: BlockPos) = helper.level.getBlockState(pos).`is`(Blocks.DARK_OAK_PLANKS)

	private fun mage(helper: GameTestHelper, at: BlockPos, ai: Boolean = false) =
		BastionEntities.INVADER_WIZARD.type.spawn(helper.level, at, EntitySpawnReason.COMMAND)!!.also { it.isNoAi = !ai }

	/**
	 * La partida levanta el muro de la puerta al empezar, solo sobre aire: un bloque que ya estaba en la caja se respeta,
	 * salvo los que el tramo sustituye (`replace`): un tablón de abeto dentro de su caja se cambia por el muro y otro
	 * fuera de ella se queda. Con el muro puesto no hay brecha, la batalla está en asedio y el campo de flujo llega dentro
	 * pero no fuera.
	 */
	@GameTest(structure = ARENA, maxTicks = 100)
	fun muroSeLevanta(helper: GameTestHelper) {
		val origin = flat(helper)
		val plain = gateArena(helper, origin, thickness = 1)
		val kept = origin.offset(12, 1, 3)
		helper.level.setBlock(kept, Blocks.STONE.defaultBlockState(), 2)
		val swapped = origin.offset(12, 2, 5)
		val spared = origin.offset(12, 3, 7)
		for (p in listOf(swapped, spared)) helper.level.setBlock(p, Blocks.SPRUCE_PLANKS.defaultBlockState(), 2)
		val wall = plain.walls.single()
		val gate = plain.copy(walls = listOf(wall.copy(replace = Replace(Pos(origin.x + 12.0, origin.y + 1.0, origin.z + 4.0),
			Pos(origin.x + 12.0, origin.y + 3.0, origin.z + 6.0), listOf("minecraft:spruce_planks")))))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		helper.succeedWhen {
			helper.assertTrue(game.ticks >= 12, "esperando al muro y al campo de flujo")
			val walls = game.walls ?: error("la partida no tiene muros")
			for (z in 3..7) for (y in 1..3) {
				val pos = origin.offset(12, y, z)
				if (pos == kept) helper.assertTrue(helper.level.getBlockState(pos).`is`(Blocks.STONE), "el muro ha pisado el bloque que ya estaba")
				else if (pos == spared) helper.assertTrue(helper.level.getBlockState(pos).`is`(Blocks.SPRUCE_PLANKS), "ha sustituido el abeto de fuera de su caja")
				else helper.assertTrue(isPlank(helper, pos), "falta el tablón de z $z, y $y")
			}
			helper.assertTrue(walls.total == 13 && walls.integrity == 100, "muro de ${walls.total} bloques al ${walls.integrity} %")
			helper.assertTrue(!game.state.breached && game.battle.sieging, "brecha ${game.state.breached}, asedio ${game.battle.sieging}")
			val flow = game.battle.flow
			helper.assertTrue(flow.distance(origin.x + 14, origin.y + 1, origin.z + 5) >= 0, "el campo de flujo no llega dentro")
			helper.assertTrue(flow.distance(origin.x + 10, origin.y + 1, origin.z + 5) < 0, "el campo de flujo llega fuera con el muro puesto")
			val total = walls.total
			game.stop(discard = true)
			report(helper, "muroSeLevanta", "$total tablones sobre el aire y el abeto sustituido, la piedra y el abeto de fuera intactos, sin brecha")
		}
	}

	/**
	 * Un proyectil del mago contra el borde del muro (3 de grosor): se lleva el bloque tocado y los vecinos que son muro
	 * (5 de la cruz de 7: los otros 2 caen fuera de la caja). Un tablón igual pegado por fuera sigue en su sitio, el resto
	 * del muro también, y no hay fuego, con `mobGriefing` activado.
	 */
	@GameTest(structure = ARENA, maxTicks = 100)
	fun proyectilMuerdeElMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		val griefing = helper.level.gameRules.get(GameRules.MOB_GRIEFING)
		helper.level.gameRules.set(GameRules.MOB_GRIEFING, true, helper.level.server)
		backstop(helper, origin)
		// Sin muralla alrededor: solo el muro de la puerta, y un tablón igual pegado a su borde, fuera de la caja.
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 16, 5),
			walls = listOf(Wall(Pos(origin.x + 12.0, origin.y + 1.0, origin.z + 3.0), Pos(origin.x + 14.0, origin.y + 3.0, origin.z + 7.0), "minecraft:dark_oak_planks")))
		val battle = flatBattle(helper, origin)
		val walls = GateWalls(helper.level, listOf(gate)).also { battle.walls = it }
		val total = walls.place()
		val outside = origin.offset(12, 2, 2)
		helper.level.setBlock(outside, Blocks.DARK_OAK_PLANKS.defaultBlockState(), 2)
		val caster = mage(helper, origin.offset(4, 1, 3)).also { battle.add(it) }
		val hit = origin.offset(12, 2, 3)
		val bitten = setOf(hit, hit.east(), hit.above(), hit.below(), hit.south())
		var bolt: ArcaneBolt? = null
		helper.onEachTick {
			if (helper.tick == 5L) bolt = ArcaneMagic.launch(caster, Vec3.atCenterOf(hit).subtract(BoltShot.origin(caster))) ?: error("no se pudo lanzar el proyectil")
		}
		helper.succeedWhen {
			helper.assertTrue(bolt?.isRemoved == true, "el proyectil sigue en vuelo")
			for (x in 12..14) for (z in 3..7) for (y in 1..3) {
				val pos = origin.offset(x, y, z)
				if (pos in bitten) helper.assertTrue(helper.level.getBlockState(pos).isAir, "sigue en pie el bloque de la cruz en $x, $y, $z")
				else helper.assertTrue(isPlank(helper, pos), "se ha roto un bloque de fuera de la cruz en $x, $y, $z")
			}
			helper.assertTrue(isPlank(helper, outside), "se ha roto el tablón de fuera del muro")
			helper.assertTrue(total == 45 && walls.remaining() == 40, "quedan ${walls.remaining()} de $total")
			assertNoFire(helper, origin)
			caster.discard()
			helper.level.gameRules.set(GameRules.MOB_GRIEFING, griefing, helper.level.server)
			report(helper, "proyectilMuerdeElMuro", "5 bloques del muro en cruz; el tablón de fuera y el resto, intactos; sin fuego")
		}
	}

	/**
	 * Los bloques que muerde el proyectil salen volando como escombros (`Debris`) y se deshacen al caer: salen los 6 de
	 * la cruz que son muro, con su etiqueta; todos se separan hacia el lado del disparo (-X), al menos la mitad más de un
 * bloque (los que tienen muro encima y debajo se apoyan enseguida), y alguno salta; todos desaparecen, no se ha
	 * colocado ningún tablón fuera del muro y no hay objetos sueltos.
	 */
	@GameTest(structure = ARENA, maxTicks = 160)
	fun escombrosSaltanDelMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		backstop(helper, origin)
		val gate = Gate("puerta", outside = at(origin, 10, 5), inside = at(origin, 16, 5),
			walls = listOf(Wall(Pos(origin.x + 12.0, origin.y + 1.0, origin.z + 3.0), Pos(origin.x + 14.0, origin.y + 3.0, origin.z + 7.0), "minecraft:dark_oak_planks")))
		val battle = flatBattle(helper, origin)
		val walls = GateWalls(helper.level, listOf(gate)).also { battle.walls = it }
		walls.place()
		val caster = mage(helper, origin.offset(4, 1, 5)).also { battle.add(it) }
		val hit = origin.offset(12, 2, 5)
		// Toda la arena y más: un escombro que saliera de una caja pequeña se daría por desaparecido.
		val area = AABB.encapsulatingFullBlocks(origin.offset(-16, -4, -16), origin.offset(40, 24, 28))
		var bolt: ArcaneBolt? = null
		// Cada escombro: dónde nació, lo más alto y lo más lejos hacia el mago (-X) que ha llegado.
		class Flight(val start: Vec3, var top: Double, var farthest: Double)
		val debris = HashMap<FallingBlockEntity, Flight>()
		helper.onEachTick {
			if (helper.tick == 5L) bolt = ArcaneMagic.launch(caster, Vec3.atCenterOf(hit).subtract(BoltShot.origin(caster))) ?: error("no se pudo lanzar el proyectil")
			for (e in helper.level.getEntitiesOfClass(FallingBlockEntity::class.java, area)) {
				// Solo los que nacen en la cruz mordida: la caja es tan grande que alcanza los escombros de las pruebas
				// que corren a la vez al lado (los magos que abren el muro).
				if (e !in debris && e.position().distanceTo(Vec3.atCenterOf(hit)) > 2.0) continue
				val f = debris.getOrPut(e) { Flight(e.position(), e.y, e.x) }
				f.top = maxOf(f.top, e.y)
				f.farthest = minOf(f.farthest, e.x)
			}
		}
		helper.succeedWhen {
			helper.assertTrue(bolt?.isRemoved == true, "el proyectil sigue en vuelo")
			helper.assertTrue(walls.remaining() == 39, "quedan ${walls.remaining()} bloques del muro (deberían faltar los 6 de la cruz que son muro)")
			helper.assertTrue(debris.size == 6, "han salido ${debris.size} escombros, no 6")
			helper.assertTrue(debris.keys.all { Debris.isDebris(it) }, "un escombro sin su etiqueta")
			helper.assertTrue(debris.keys.all { it.isRemoved }, "quedan escombros en el aire")
			helper.assertTrue(debris.values.any { it.top - it.start.y >= 0.5 }, "ningún escombro ha saltado: ${debris.values.map { "%.2f".format(it.top - it.start.y) }}")
			helper.assertTrue(debris.values.all { it.start.x - it.farthest >= 0.2 } && debris.values.count { it.start.x - it.farthest >= 1.0 } >= 3,
				"los escombros no salen hacia el lado del disparo: ${debris.values.map { "%.2f".format(it.start.x - it.farthest) }}")
			helper.assertTrue(helper.level.getEntitiesOfClass(ItemEntity::class.java, area).isEmpty(), "los escombros han soltado objetos")
			var planks = 0
			for (x in 0..24) for (y in 1..8) for (z in 0..12) if (isPlank(helper, origin.offset(x, y, z))) planks++
			helper.assertTrue(planks == 39, "hay $planks tablones: algún escombro se ha colocado")
			caster.discard()
			val rise = debris.values.maxOf { it.top - it.start.y }
			val reach = debris.values.maxOf { it.start.x - it.farthest }
			report(helper, "escombrosSaltanDelMuro", "6 escombros; suben hasta ${"%.1f".format(rise)} y llegan a ${"%.1f".format(reach)} bloques; al caer no se colocan ni sueltan nada")
		}
	}

	/**
	 * La explosión del proyectil hiere al aliado que está a un bloque del impacto y no al invasor que está igual de
	 * cerca; no rompe ni los tablones ni la piedra de alrededor, ni prende fuego, con `mobGriefing` activado.
	 */
	@GameTest(structure = ARENA, maxTicks = 100)
	fun explosionHiereSoloAlEnemigo(helper: GameTestHelper) {
		val origin = flat(helper)
		val griefing = helper.level.gameRules.get(GameRules.MOB_GRIEFING)
		helper.level.gameRules.set(GameRules.MOB_GRIEFING, true, helper.level.server)
		backstop(helper, origin)
		// Un pilar de tablones (no es muro de ninguna puerta) entre dos de piedra.
		val pillar = (1..3).map { origin.offset(12, it, 5) }
		pillar.forEach { helper.level.setBlock(it, Blocks.OAK_PLANKS.defaultBlockState(), 2) }
		val stone = listOf(4, 6).flatMap { z -> (1..3).map { origin.offset(13, it, z) } }
		stone.forEach { helper.level.setBlock(it, Blocks.STONE.defaultBlockState(), 2) }
		val ally = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(11, 1, 6), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val invader = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(11, 1, 4), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val caster = mage(helper, origin.offset(4, 1, 5))
		var bolt: ArcaneBolt? = null
		helper.onEachTick {
			if (helper.tick == 5L) bolt = ArcaneMagic.launch(caster, Vec3.atCenterOf(pillar[0]).subtract(BoltShot.origin(caster))) ?: error("no se pudo lanzar el proyectil")
		}
		helper.succeedWhen {
			helper.assertTrue(bolt?.isRemoved == true, "el proyectil sigue en vuelo")
			helper.assertTrue(ally.health < ally.maxHealth, "la explosión no ha herido al aliado")
			helper.assertTrue(invader.health == invader.maxHealth, "la explosión ha herido al invasor: ${invader.health} de ${invader.maxHealth}")
			helper.assertTrue(pillar.all { helper.level.getBlockState(it).`is`(Blocks.OAK_PLANKS) }, "la explosión ha roto tablones")
			helper.assertTrue(stone.all { helper.level.getBlockState(it).`is`(Blocks.STONE) }, "la explosión ha roto piedra")
			assertNoFire(helper, origin)
			val lost = ally.maxHealth - ally.health
			listOf(ally, invader, caster).forEach { it.discard() }
			helper.level.gameRules.set(GameRules.MOB_GRIEFING, griefing, helper.level.server)
			report(helper, "explosionHiereSoloAlEnemigo", "el aliado pierde ${"%.1f".format(lost)}; el invasor, nada; ningún bloque roto ni fuego")
		}
	}

	/**
	 * El daño de la explosión se reparte (Limbers, 2026-12-08), en los dos bandos. Caen cuatro proyectiles de verdad al
	 * suelo, cada uno en el centro de una escena:
	 *
	 * - del mago, con un aliado solo a un bloque y un jugador en creativo al otro lado (no recibe daño, así que no cuenta);
	 * - del mago, con tres aliados a un bloque, y un invasor y un aldeano también a un bloque;
	 * - del pirómano, con un invasor solo a un bloque, un aliado al otro lado y un soporte de armadura a un bloque, que no
	 *   se mueve (la explosión aliada no empuja objetos);
	 * - del pirómano, con tres invasores a un bloque y un aliado también a un bloque.
	 *
	 * Cada solo pierde lo del juego a un bloque con potencia 1 (6,25, `AreaDamage.explosion`), y cada uno de los tres, un
	 * tercio. Los del bando que lanza, el aldeano y el jugador en creativo, nada.
	 */
	@GameTest(structure = ARENA, maxTicks = 60)
	fun explosionSeReparte(helper: GameTestHelper) {
		val origin = flat(helper)
		fun <T : Mob> place(type: EntityType<T>, x: Double, z: Double) = type.spawn(helper.level, origin.offset(0, 1, 0), EntitySpawnReason.COMMAND)!!
			.also { it.isNoAi = true; it.setPos(origin.x + x, origin.y + 1.0, origin.z + z) }
		fun <T : Mob> ring(type: EntityType<T>, x: Double, z: Double) = listOf(x + 1 to z, x - 1 to z, x to z + 1).map { (a, b) -> place(type, a, b) }
		val ally = BastionEntities.ALLY_SOLDIER.type
		// Los invasores, magos: sin armadura, para comparar con la cifra del juego.
		val invader = BastionEntities.INVADER_WIZARD.type
		val mageAlone = place(ally, 5.5, 2.5)
		// Un jugador de verdad en el mundo (el de `makeMockPlayer` no está en él ni tiene la invulnerabilidad del creativo),
		// con el cliente cargado: hasta entonces el juego lo hace invulnerable a todo y no probaría nada.
		val creative = helper.makeMockServerPlayerInLevel().also {
			it.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
			it.setGameMode(GameType.CREATIVE)
			it.setPos(origin.x + 3.5, origin.y + 1.0, origin.z + 2.5)
		}
		// Con `mobGriefing`, como en una partida normal: sin él, el juego ya no empuja los soportes de armadura.
		val griefing = helper.level.gameRules.get(GameRules.MOB_GRIEFING)
		helper.level.gameRules.set(GameRules.MOB_GRIEFING, true, helper.level.server)
		val stand = ArmorStand(helper.level, origin.x + 4.5, origin.y + 1.0, origin.z + 9.5).also { helper.level.addFreshEntity(it) }
		val standAt = stand.position()
		val mageGroup = ring(ally, 15.5, 5.5)
		val spared = listOf(place(BastionEntities.INVADER_SOLDIER.type, 15.5, 4.5), place(EntityTypes.VILLAGER, 15.5 + 0.7071, 5.5 - 0.7071),
			place(ally, 3.5, 8.5), place(ally, 20.5, 1.5))
		val pyroAlone = place(invader, 5.5, 8.5)
		val pyroGroup = ring(invader, 20.5, 2.5)
		val bolts = ArrayList<Bolt>()
		helper.onEachTick {
			if (helper.tick == 5L) {
				// Cada proyectil, un bloque por encima del suelo y cayendo: choca con el suelo en el centro de su escena.
				for ((type, x, z) in listOf(Triple(BastionEntities.ARCANE_BOLT, 4.5, 2.5), Triple(BastionEntities.ARCANE_BOLT, 15.5, 5.5),
					Triple(BastionEntities.ALLY_BOLT, 4.5, 8.5), Triple(BastionEntities.ALLY_BOLT, 20.5, 2.5))) {
					val bolt = type.create(helper.level, EntitySpawnReason.COMMAND)!!
					bolt.setPos(origin.x + x, origin.y + 2.0, origin.z + z)
					bolt.deltaMovement = Vec3(0.0, -ArcaneBolt.SPEED, 0.0)
					helper.level.addFreshEntity(bolt)
					bolts.add(bolt)
				}
			}
		}
		helper.succeedWhen {
			// Unos ticks tras las explosiones (en el tick 6): el empuje mueve en los ticks siguientes.
			helper.assertTrue(bolts.size == 4 && bolts.all { it.isRemoved } && helper.tick >= 12, "esperando a las explosiones")
			val expected = AreaDamage.explosion(ArcaneBolt.POWER.toDouble(), 1.0, 1.0).toFloat()
			fun lost(e: LivingEntity) = e.maxHealth - e.health
			for ((name, alone) in listOf("aliado" to mageAlone, "invasor" to pyroAlone)) {
				helper.assertTrue(abs(lost(alone) - expected) < 0.01f, "el $name solo pierde ${lost(alone)}, no $expected")
			}
			for ((name, group) in listOf("aliados" to mageGroup, "invasores" to pyroGroup)) {
				helper.assertTrue(group.all { abs(lost(it) - expected / 3) < 0.01f }, "los tres $name no pierden ${expected / 3} cada uno: ${group.map(::lost)}")
			}
			helper.assertTrue(spared.all { lost(it) == 0f }, "la explosión ha herido a uno del bando que lanza o al aldeano: ${spared.map(::lost)}")
			helper.assertTrue(creative.health == creative.maxHealth, "la explosión ha herido al jugador en creativo")
			helper.assertTrue(stand.position().distanceTo(standAt) < 0.01, "la explosión aliada ha movido el soporte de armadura")
			(mageGroup + pyroGroup + spared + mageAlone + pyroAlone + stand + creative).forEach { it.discard() }
			helper.level.gameRules.set(GameRules.MOB_GRIEFING, griefing, helper.level.server)
			report(helper, "explosionSeReparte", "solos, pierden ${"%.2f".format(lost(mageAlone))} y ${"%.2f".format(lost(pyroAlone))}; " +
				"de tres, ${(mageGroup + pyroGroup).joinToString { "%.2f".format(lost(it)) }}; los demás, nada")
		}
	}

	/**
	 * La bola del pirómano también hace daño en área (Limbers, 2026-12-08): contra un invasor con otro invasor y un
	 * aliado a su lado, una tabla y un marco en el suelo junto al blanco. Los dos invasores pierden vida; el aliado, no;
	 * la tabla sigue en pie y el marco no se cae (la explosión aliada no empuja objetos), y no hay fuego. El reparto
	 * exacto lo mira `explosionSeReparte`.
	 */
	@GameTest(structure = ARENA, maxTicks = 100)
	fun bolaAliadaHiereEnArea(helper: GameTestHelper) {
		val origin = flat(helper)
		backstop(helper, origin)
		val plank = origin.offset(11, 1, 4)
		helper.level.setBlock(plank, Blocks.OAK_PLANKS.defaultBlockState(), 2)
		val frame = ItemFrame(helper.level, origin.offset(11, 1, 5), Direction.UP).also { helper.level.addFreshEntity(it) }
		val pyro = BastionEntities.ALLY_PYROMANCER.type.spawn(helper.level, origin.offset(2, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val target = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(12, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val beside = BastionEntities.INVADER_SOLDIER.type.spawn(helper.level, origin.offset(12, 1, 6), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		val friend = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(12, 1, 4), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true }
		var bolt: AllyBolt? = null
		helper.onEachTick {
			if (helper.tick == 5L) bolt = Pyromancy.shoot(pyro, target) ?: error("no se pudo lanzar la bola")
		}
		helper.succeedWhen {
			helper.assertTrue(bolt?.isRemoved == true, "la bola sigue en vuelo")
			helper.assertTrue(target.health < target.maxHealth, "el blanco no ha perdido vida")
			helper.assertTrue(beside.health < beside.maxHealth, "la explosión no ha herido al invasor de al lado")
			helper.assertTrue(friend.health == friend.maxHealth, "la explosión ha herido al aliado: ${friend.health} de ${friend.maxHealth}")
			helper.assertTrue(helper.level.getBlockState(plank).`is`(Blocks.OAK_PLANKS), "la explosión ha roto la tabla")
			helper.assertTrue(!frame.isRemoved, "la explosión ha tirado el marco")
			assertNoFire(helper, origin)
			val lost = listOf(target, beside).map { it.maxHealth - it.health }
			listOf(pyro, target, beside, friend, frame).forEach { it.discard() }
			report(helper, "bolaAliadaHiereEnArea", "los invasores pierden ${lost.joinToString { "%.1f".format(it) }}; el aliado, nada; tabla y marco intactos; sin fuego")
		}
	}

	/**
	 * Partida con tres magos y ningún soldado ante una puerta cerrada por un muro de 3 de grosor, y un soldado aliado
	 * dentro, a un lado de la puerta (fuera de la línea de los proyectiles). Mientras la puerta está cerrada, los magos
	 * solo disparan al muro (al punto de mira común) y abren brecha ellos solos en 60 s o menos. Con la brecha de la
	 * partida dejan el muro: entran y disparan al aliado, que pierde vida. No se rompe ni un ladrillo de la muralla, no hay
	 * fuego y nadie se teletransporta.
	 */
	@GameTest(structure = ARENA, maxTicks = 1800)
	fun magosAbrenElMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		backstop(helper, origin)
		val gate = gateArena(helper, origin, thickness = 3)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5), at(origin, 2, 3), at(origin, 2, 7)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_wizard", 3)), batchSize = 3, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val ally = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(19, 1, 9), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; game.battle.add(it) }
		val last = HashMap<Int, Vec3>()
		fun mages() = game.battle.invaders.filterIsInstance<InvaderMage>()
		var wallShots = 0
		var breachTick = -1L
		var healthAtBreach = 0f
		helper.onEachTick {
			for (m in game.battle.invaders) {
				last[m.id]?.let { if (m.position().distanceToSqr(it) > 1.5 * 1.5) helper.fail("El mago ha saltado de $it a ${m.position()} en un tick") }
				last[m.id] = m.position()
			}
			if (!game.state.breached) {
				wallShots = mages().sumOf { it.bolt.wallShots }
				if (mages().any { it.bolt.shots > it.bolt.wallShots }) helper.fail("un mago ha disparado a una unidad con la puerta cerrada")
			} else if (breachTick < 0) {
				breachTick = game.ticks
				healthAtBreach = ally.health
				helper.assertTrue(breachTick <= 20 + 1200, "la brecha ha tardado más de 60 s")
			}
		}
		helper.succeedWhen {
			helper.assertTrue(game.state.breached, "la puerta sigue cerrada (muro al ${game.walls?.integrity} %, $wallShots proyectiles)")
			helper.assertTrue(wallShots > 0, "brecha sin proyectiles contra el muro")
			helper.assertTrue(game.battle.breached && !game.battle.sieging, "la batalla sigue en asedio tras la brecha")
			val unitShots = mages().sumOf { it.bolt.shots - it.bolt.wallShots }
			helper.assertTrue(unitShots > 0 && ally.health < healthAtBreach, "tras la brecha, $unitShots proyectiles a unidades y el aliado con ${ally.health} de $healthAtBreach")
			helper.assertTrue(mages().sumOf { it.bolt.wallShots } == wallShots, "siguen disparando al muro tras la brecha")
			for (x in 12..14) for (z in 0..10) for (y in 1..4) if (y == 4 || z !in 3..7) {
				helper.assertTrue(helper.level.getBlockState(origin.offset(x, y, z)).`is`(Blocks.STONE_BRICKS), "falta un ladrillo de la muralla en $x, $y, $z")
			}
			assertNoFire(helper, origin)
			val left = game.walls?.integrity
			game.stop(discard = true)
			ally.discard()
			// La oleada sale en el tick 20 de la partida: el tiempo de la brecha se cuenta desde ahí.
			report(helper, "magosAbrenElMuro", "brecha a los ${"%.1f".format((breachTick - 20) / 20.0)} s de salir, con $wallShots proyectiles; quedaba el $left % del muro; " +
				"después, $unitShots proyectiles al aliado; muralla intacta, sin fuego")
		}
	}

	/**
	 * Sin muro, el mago dispara a los defensores con la cadencia de las unidades: con el director, hiere al soldado aliado
	 * que tiene a tiro, carga 20 ticks antes de la primera suelta y luego suelta cada 3-5 s (60-100 ticks, con 2 de margen).
	 */
	@GameTest(structure = ARENA, maxTicks = 500)
	fun magoTrasLaBrecha(helper: GameTestHelper) {
		val origin = flat(helper)
		backstop(helper, origin)
		val battle = flatBattle(helper, origin)
		val caster = mage(helper, origin.offset(4, 1, 5), ai = true).also { battle.add(it) }
		val target = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(14, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; battle.add(it) }
		BattleDirector.start(battle)
		val shots = ArrayList<Long>()
		var hits = 0
		var health = target.health
		helper.onEachTick {
			if (caster.bolt.shots > shots.size) shots.add(helper.tick)
			if (target.health < health) hits++
			health = target.health
		}
		helper.succeedWhen {
			helper.assertTrue(hits >= 3, "solo $hits aciertos (${caster.bolt.shots} sueltas)")
			helper.assertTrue(shots.first() >= ArcherTiming.DRAW_TICKS, "primera suelta en el tick ${shots.first()}, sin cargar")
			val gaps = shots.zipWithNext { a, b -> (b - a).toInt() }
			helper.assertTrue(gaps.all { it in 59..101 }, "intervalos $gaps fuera de 60-100")
			helper.assertTrue(caster.bolt.wallShots == 0, "ha disparado al muro sin muro")
			val lost = target.maxHealth - target.health
			BattleDirector.stop(battle)
			listOf(caster, target).forEach { it.discard() }
			report(helper, "magoTrasLaBrecha", "$hits aciertos de ${shots.size} sueltas, ${"%.1f".format(lost)} de daño, intervalos $gaps ticks")
		}
	}

	/**
	 * La tropa de brecha sube desde el valle (Limbers, 2026-12-06): un soldado pica la puerta y, al abrirse, los 3 de la
	 * tropa nacen en los puntos de salida de la oleada, fuera de la muralla, no dentro. Cuentan para la oleada.
	 */
	@GameTest(structure = ARENA, maxTicks = 600)
	fun tropaDeBrechaSubeDesdeElValle(helper: GameTestHelper) {
		val origin = flat(helper)
		val gate = gateArena(helper, origin, thickness = 1, troops = listOf(UnitCount("invader_soldier", 3)))
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5), at(origin, 2, 3)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		helper.succeedWhen {
			helper.assertTrue(game.state.breached, "la puerta sigue cerrada")
			helper.assertTrue(game.breachTroopSpawns.size == 3, "han salido ${game.breachTroopSpawns.size} de 3 de la tropa de brecha")
			helper.assertTrue(game.breachTroopSpawns.all { it.x < origin.x + 6 }, "alguno ha nacido lejos de los puntos de salida: ${game.breachTroopSpawns}")
			helper.assertTrue(game.invaderSpawnTicks.size == 4 && game.state.phase == Phase.WAVE, "${game.invaderSpawnTicks.size} invasores, fase ${game.state.phase}")
			val spawns = game.breachTroopSpawns.map { "${it.blockX - origin.x},${it.blockZ - origin.z}" }
			game.stop(discard = true)
			report(helper, "tropaDeBrechaSubeDesdeElValle", "los 3 de la tropa nacen fuera, en $spawns")
		}
	}

	// --- El campo de flujo de asalto y las escaleras (fase 4, docs/planes/escaleras-y-flujo.md) ---

	/** Dónde está un invasor y qué le dice su campo, para los mensajes de las pruebas: casilla, distancia, siguiente y si es especial. */
	private fun where(game: SiegeGame, origin: BlockPos, u: Invader): String {
		val flow = game.battle.flowFor(u)
		val x = kotlin.math.floor(u.x).toInt()
		val y = kotlin.math.floor(u.y + 0.01).toInt()
		val z = kotlin.math.floor(u.z).toInt()
		val next = flow.next(x, y, z)?.let { "${it.x - origin.x},${it.y - origin.y},${it.z - origin.z}" }
		return "(%.1f,%.1f,%.1f d=%d sig=%s esp=%s ruta=%d obj=%s)".format(u.x - origin.x, u.y - origin.y, u.z - origin.z, flow.distance(x, y, z), next, flow.special(x, y, z),
			if (u.hasAssault) u.assault.plannedRoute.size else -1, u.target?.type?.toShortString())
	}

	/**
	 * Con la puerta cerrada, el campo de asalto llega hasta donde salen los soldados (cuenta picar la puerta): los tres lo
	 * siguen andando, pican cada uno lo suyo y llegan al patio en 30 s o menos. No planean rutas largas (solo la corta que
	 * cruza la puerta) y nadie se teletransporta.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun soldadosSiguenElCampoHastaLaPuerta(helper: GameTestHelper) {
		val origin = flat(helper)
		val gate = gateArena(helper, origin, thickness = 1)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5), at(origin, 2, 3), at(origin, 2, 7)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 3)), batchSize = 3, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val last = HashMap<Int, Vec3>()
		var longest = 0
		var reached = false
		helper.onEachTick {
			for (u in game.battle.invaders) {
				last[u.id]?.let { if (u.position().distanceToSqr(it) > 1.5 * 1.5) helper.fail("Un soldado ha saltado de $it a ${u.position()} en un tick") }
				last[u.id] = u.position()
				if (u.hasAssault) longest = maxOf(longest, u.assault.plannedRoute.size)
			}
			// Antes de que nadie pique: el campo de asalto ya llega al punto de salida, a través de la puerta cerrada.
			if (game.ticks == 21L) reached = (game.battle.assaultFlow?.distance(origin.x + 2, origin.y + 1, origin.z + 5) ?: -1) >= 0
		}
		helper.succeedWhen {
			val soldiers = game.battle.invaders
			helper.assertTrue(soldiers.size == 3, "han salido ${soldiers.size} de 3 soldados")
			helper.assertTrue(reached, "el campo de asalto no llegaba al punto de salida con la puerta cerrada")
			helper.assertTrue(soldiers.all { it.x >= origin.x + 17 }, "van por ${soldiers.map { where(game, origin, it) }}; brecha ${game.state.breached}")
			val broken = soldiers.sumOf { it.blocksBroken }
			helper.assertTrue(game.state.breached && broken >= 2, "brecha ${game.state.breached}, $broken bloques picados")
			helper.assertTrue(longest in 1..4, "la ruta más larga que ha planeado un soldado tiene $longest pasos (se esperaba solo cruzar la puerta)")
			game.stop(discard = true)
			report(helper, "soldadosSiguenElCampoHastaLaPuerta", "3 soldados en el patio, $broken bloques picados, rutas de $longest pasos como mucho")
		}
	}

	/**
	 * Una muralla que no se pica (4 de alto, sin puerta). El soldado que lleva 16 tramos de escalera sigue el campo de los
	 * que las llevan: pone su escalera, sube, pone otra por dentro y baja. Los otros dos, que no llevan, esperan a que haya
	 * camino y suben y bajan por las de él. Los tres llegan al otro lado en 60 s o menos, sin teletransportes.
	 */
	@GameTest(structure = ARENA, maxTicks = 1200, maxAttempts = 5, requiredSuccesses = 5)
	fun escaleristaAbreOtroFrente(helper: GameTestHelper) {
		val origin = flat(helper)
		for (z in 0..10) for (y in 1..4) helper.level.setBlock(origin.offset(12, y, z), bricks, 2)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5), at(origin, 2, 3), at(origin, 2, 7)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1, ladders = 16), UnitCount("invader_soldier", 2)), batchSize = 3, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val last = HashMap<Int, Vec3>()
		// Quién ha estado agarrado a una escalera por fuera (subiendo) y por dentro (bajando).
		val climbedUp = HashSet<Int>()
		val climbedDown = HashSet<Int>()
		helper.onEachTick {
			for (u in game.battle.invaders) {
				last[u.id]?.let { if (u.position().distanceToSqr(it) > 1.5 * 1.5) helper.fail("Un soldado ha saltado de $it a ${u.position()} en un tick") }
				last[u.id] = u.position()
				if (u.onClimbable()) (if (u.x < origin.x + 12) climbedUp else climbedDown).add(u.id)
			}
		}
		helper.succeedWhen {
			val soldiers = game.battle.invaders
			helper.assertTrue(soldiers.size == 3, "han salido ${soldiers.size} de 3 soldados")
			helper.assertTrue(soldiers.all { it.x >= origin.x + 14 && it.y < origin.y + 2 }, "van por ${soldiers.map { where(game, origin, it) }}")
			val placed = soldiers.map { it.laddersPlaced }.sortedDescending()
			// 4 para subir y de 1 a 4 para bajar (los últimos 3 bloques se pueden saltar); los que no llevan, ninguno.
			helper.assertTrue(placed[0] in 5..8 && placed[1] == 0 && placed[2] == 0, "tramos colocados por cada uno: $placed (se esperaba de 5 a 8 el que lleva y 0 los otros)")
			helper.assertTrue(soldiers.sumOf { it.ladders } == 16 - placed[0], "le quedan ${soldiers.sumOf { it.ladders }} tramos tras colocar ${placed[0]} de 16")
			// Nadie ha pasado de otra forma (un salto, un empujón): todos han trepado por fuera y han bajado por dentro.
			helper.assertTrue(soldiers.all { it.id in climbedUp && it.id in climbedDown }, "han trepado ${climbedUp.size} y han bajado por la escalera ${climbedDown.size} de 3")
			for (z in 0..10) for (y in 1..4) helper.assertTrue(helper.level.getBlockState(origin.offset(12, y, z)).`is`(Blocks.STONE_BRICKS), "falta un ladrillo de la muralla")
			game.stop(discard = true)
			report(helper, "escaleristaAbreOtroFrente", "los 3 al otro lado; ${placed[0]} tramos puestos por el que lleva, 0 por los otros")
		}
	}

	/**
	 * Un defensor justo detrás de la puerta cerrada. El director se lo da como enemigo al soldado, que no lo ve: en vez de
	 * quedarse empujando la pared hacia él, sigue el campo, pica la puerta y entonces pelea.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun soldadoNoSeQuedaAnteElMuro(helper: GameTestHelper) {
		val origin = flat(helper)
		val gate = gateArena(helper, origin, thickness = 1)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val defender = BastionEntities.ALLY_SOLDIER.type.spawn(helper.level, origin.offset(14, 1, 5), EntitySpawnReason.COMMAND)!!.also { it.isNoAi = true; game.battle.add(it) }
		var targeted = false
		helper.onEachTick {
			val soldier = game.battle.invaders.firstOrNull() ?: return@onEachTick
			if (!game.state.breached && soldier.target === defender) targeted = true
		}
		helper.succeedWhen {
			val soldier = game.battle.invaders.firstOrNull()
			helper.assertTrue(soldier != null, "el soldado aún no ha salido")
			helper.assertTrue(targeted, "el director no le ha dado al defensor de detrás de la puerta como enemigo")
			helper.assertTrue(soldier!!.blocksBroken >= 2, "ha picado ${soldier.blocksBroken} bloques")
			helper.assertTrue(defender.health < defender.maxHealth, "no ha llegado a pegar al defensor")
			val broken = soldier.blocksBroken
			game.stop(discard = true)
			defender.discard()
			report(helper, "soldadoNoSeQuedaAnteElMuro", "$broken bloques picados y el defensor herido")
		}
	}

	/**
	 * Con la puerta cerrada, el arquero y el mago (que no pican) suben hacia ella siguiendo el campo de acercamiento de
	 * la partida, rodeando un murete, sin pedirle ninguna ruta al buscador del juego: el arquero llega hasta delante de la
	 * puerta y el mago se para en cuanto tiene el muro a tiro y le dispara. En 20 s o menos y sin saltos.
	 */
	@GameTest(structure = ARENA, maxTicks = 400)
	fun tiradoresSeAcercanALaPuertaPorElCampo(helper: GameTestHelper) {
		val origin = flat(helper)
		backstop(helper, origin)
		val gate = gateArena(helper, origin, thickness = 3)
		// Un murete alto en medio del camino: tapa la puerta desde la salida y no deja ir en línea recta.
		for (z in 2..8) for (y in 1..4) helper.level.setBlock(origin.offset(6, y, z), bricks, 2)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5), at(origin, 2, 4)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_archer", 1), UnitCount("invader_wizard", 1)), batchSize = 2, batchIntervalTicks = 0), gates = listOf(gate))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		val last = HashMap<Int, Vec3>()
		var searched = false
		var reached = false
		var archerAtGate = false
		var mageShotFrom = Double.NaN
		helper.onEachTick {
			if (game.ticks == 21L) reached = (game.battle.approachFlow?.distance(origin.x + 2, origin.y + 1, origin.z + 5) ?: -1) >= 0
			for (u in game.battle.invaders) {
				last[u.id]?.let { if (u.position().distanceToSqr(it) > 1.5 * 1.5) helper.fail("Un tirador ha saltado de $it a ${u.position()} en un tick") }
				last[u.id] = u.position()
				if (u.navigation.path != null) searched = true
				if (u is InvaderMage) {
					if (mageShotFrom.isNaN() && u.bolt.wallShots > 0) mageShotFrom = u.x - origin.x
				} else if (u.distanceToSqr(origin.x + 10.5, origin.y + 1.0, origin.z + 5.5) <= 2.5 * 2.5) archerAtGate = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(reached, "el campo de acercamiento no llegaba al punto de salida")
			helper.assertTrue(archerAtGate, "el arquero no ha llegado delante de la puerta: ${game.battle.invaders.map { where(game, origin, it) }}")
			// Desde donde nace (x = 2,5) el murete le tapa el muro: para disparar ha tenido que andar hasta su esquina.
			helper.assertTrue(mageShotFrom > 5.0, "el mago no ha disparado al muro tras andar hasta el murete (primer disparo desde x = $mageShotFrom)")
			helper.assertTrue(!searched, "alguno ha pedido una ruta al buscador del juego")
			game.stop(discard = true)
			report(helper, "tiradoresSeAcercanALaPuertaPorElCampo", "el arquero, delante de la puerta; el mago dispara al muro desde x = ${"%.1f".format(mageShotFrom)}; sin buscar ruta")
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

	// --- El agua (arquero atascado en el arroyo de Stonehill, docs/planes/arquero-arroyo.md) ---

	/**
	 * Un arquero invasor cae a un arroyo en zanja (2 de ancho, agua de 2 de hondo, las dos orillas a 2 bloques sobre el
	 * agua: de frente no sube). A un lado, 6 bloques más allá, hay un escalón de un bloque. Debe salir por él nadando, sin
	 * teletransportes, y seguir hacia su destino al otro lado.
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun arqueroSaleDelArroyo(helper: GameTestHelper) = streamEscape(helper, "arqueroSaleDelArroyo", guided = true)

	/**
	 * Lo mismo sin destino: la navegación del juego no le guía (`ApproachGateGoal` no hace nada) y el campo de flujo no
	 * llega al agua. Se queda flotando, se nota atascado y sale él solo por el escalón (`ShoreEscapeGoal`).
	 */
	@GameTest(structure = ARENA, maxTicks = 600, maxAttempts = 5, requiredSuccesses = 5)
	fun arqueroSaleDelArroyoSinGuia(helper: GameTestHelper) = streamEscape(helper, "arqueroSaleDelArroyoSinGuia", guided = false)

	private fun streamEscape(helper: GameTestHelper, name: String, guided: Boolean) {
		val origin = trench(helper, step = true)
		val a = origin.offset(0, 1, 0)
		val b = origin.offset(22, 6, 10)
		val battle = Battle(helper.level, FlowField.compute(Box(a.x, a.y, a.z, b.x, b.y, b.z), listOf(origin.offset(21, 4, 5).let { Cell(it.x, it.y, it.z) }),
			LevelCells(helper.level, ItemStack(Items.IRON_AXE))))
		val archer = BastionEntities.INVADER_ARCHER.type.spawn(helper.level, origin.offset(6, 2, 2), EntitySpawnReason.COMMAND)!!.also { battle.add(it) }
		if (guided) archer.destination = Vec3(origin.x + 21.5, origin.y + 4.0, origin.z + 5.5)
		BattleDirector.start(battle)
		watchNoTeleport(helper, archer)
		var outAt = -1L
		helper.onEachTick { if (outAt < 0 && !archer.isInWater && archer.onGround() && archer.x > origin.x + 7) outAt = helper.tick }
		helper.succeedWhen {
			helper.assertTrue(outAt >= 0, "sigue en el agua en ${archer.blockPosition().toShortString()}")
			// Medido: unos 12 s guiado y 15 s sin guía (3 s hasta notarse atascado y nadar 7 casillas). Margen hasta 20 s.
			helper.assertTrue(outAt <= 400, "ha tardado ${outAt / 20.0} s en salir")
			helper.assertTrue(archer.x > origin.x + 12, "ha salido pero no sigue hacia su destino (x = ${"%.1f".format(archer.x - origin.x)})")
			if (!guided) helper.assertTrue(archer.shore.escapes >= 1, "ha salido sin ShoreEscapeGoal")
			BattleDirector.stop(battle)
			archer.discard()
			report(helper, name, "fuera del agua a los ${outAt / 20.0} s (salidas por sí mismo: ${archer.shore.escapes})")
		}
	}

	/**
	 * Red de seguridad: el único invasor de la oleada queda en una poza sin salida (la zanja sin escalón). A los 45 s
	 * atrapado y sin combate, la partida lo retira, lo registra y la oleada termina.
	 */
	@GameTest(structure = ARENA, maxTicks = 1300)
	fun oleadaSinSalidaTermina(helper: GameTestHelper) {
		val origin = trench(helper, step = false)
		fun on(x: Int, z: Int) = Pos(origin.x + x + 0.5, origin.y + 4.0, origin.z + z + 0.5)
		val map = testMap(origin, invaderSpawns = listOf(on(2, 5)), rally = on(20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_archer", 1)), batchSize = 1, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var dropped = false
		helper.onEachTick {
			// Lo echa a la poza la prueba, no la partida: así se prueba la red de seguridad sola.
			val archer = game.battle.invaders.firstOrNull()
			if (!dropped && archer != null) {
				archer.snapTo(origin.x + 5.5, origin.y + 2.0, origin.z + 5.5, 0f, 0f)
				dropped = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(dropped, "no ha salido el arquero")
			helper.assertTrue(game.finished && game.state.phase == Phase.VICTORY, "la partida sigue (${game.state.phase}, ${game.battle.invaders.size} invasores)")
			helper.assertTrue(game.stranded == 1, "retirados: ${game.stranded}")
			helper.assertTrue(game.ticks >= 20 + WaveStall.LIMIT, "lo ha retirado antes de 45 s (tick ${game.ticks})")
			report(helper, "oleadaSinSalidaTermina", "retirado y oleada vencida en el tick ${game.ticks} de la partida")
		}
	}

	/**
	 * Red de seguridad en tierra: el único soldado de la oleada queda en un pozo de lecho de roca de 3 de alto, del que no
	 * se sale ni saltando ni picando (como el de la cueva del risco de Stonehill, que replaneaba el mismo paso sin fin). A
	 * los 60 s sin acercarse ni hacer nada y sin combate, la partida lo retira, lo registra y la oleada termina.
	 */
	@GameTest(structure = ARENA, maxTicks = 1500)
	fun oleadaConAtascadoTermina(helper: GameTestHelper) {
		val origin = flat(helper)
		for (dx in -1..1) for (dz in -1..1) for (y in 1..3) if (dx != 0 || dz != 0) helper.level.setBlock(origin.offset(5 + dx, y, 5 + dz), Blocks.BEDROCK.defaultBlockState(), 2)
		helper.level.setBlock(origin.offset(5, 0, 5), Blocks.BEDROCK.defaultBlockState(), 2)
		val map = testMap(origin, invaderSpawns = listOf(at(origin, 2, 5)), rally = at(origin, 20, 5),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 1)), batchSize = 1, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		var dropped = false
		helper.onEachTick {
			// Lo mete en el pozo la prueba, no la partida: así se prueba la red de seguridad sola.
			val soldier = game.battle.invaders.firstOrNull()
			if (!dropped && soldier != null) {
				soldier.snapTo(origin.x + 5.5, origin.y + 1.0, origin.z + 5.5, 0f, 0f)
				dropped = true
			}
		}
		helper.succeedWhen {
			helper.assertTrue(dropped, "no ha salido el soldado")
			helper.assertTrue(game.finished && game.state.phase == Phase.VICTORY, "la partida sigue (${game.state.phase}, ${game.battle.invaders.size} invasores)")
			helper.assertTrue(game.stranded == 1, "retirados: ${game.stranded}")
			helper.assertTrue(game.ticks >= 20 + WaveStall.STUCK_LIMIT, "lo ha retirado antes de 60 s (tick ${game.ticks})")
			report(helper, "oleadaConAtascadoTermina", "retirado y oleada vencida en el tick ${game.ticks} de la partida")
		}
	}

	/**
	 * Llano de piedra con los pies a y 4 y una zanja con agua en x 5..6, z 1..9 (agua en y 1..2, aire en y 3). Con
	 * `step`, un escalón en x 7, z 8..9 con los pies a y 3: un bloque sobre el agua, de ahí se sale nadando.
	 */
	private fun trench(helper: GameTestHelper, step: Boolean): BlockPos {
		val origin = helper.absolutePos(BlockPos(0, 0, 0))
		fun set(x: Int, y: Int, z: Int, block: net.minecraft.world.level.block.Block) = helper.level.setBlock(origin.offset(x, y, z), block.defaultBlockState(), 2)
		for (x in 0..22) for (z in 0..10) {
			for (y in 0..3) set(x, y, z, Blocks.STONE)
			for (y in 4..6) set(x, y, z, Blocks.AIR)
		}
		for (x in 5..6) for (z in 1..9) {
			for (y in 1..2) set(x, y, z, Blocks.WATER)
			set(x, 3, z, Blocks.AIR)
		}
		if (step) for (z in 8..9) set(7, 3, z, Blocks.AIR)
		return origin
	}

	/**
	 * Escena B (docs/PRUEBA-INICIAL.md, docs/planes/barcos.md): 6 soldados con barco, en la orilla de un lago de 14 bloques
	 * que no se rodea. Ponen ellos mismos los barcos en el agua, de dos en dos si coinciden, reman y desembarcan en la
	 * playa baja de la otra orilla (el resto es un bloque más alto). Los 6 en tierra al otro lado en 40 s o menos desde que
	 * salen.
	 */
	@GameTest(structure = ARENA, maxTicks = 1000, maxAttempts = 5, requiredSuccesses = 5)
	fun soldadosCruzanElLagoEnBarco(helper: GameTestHelper) {
		val origin = lakeArena(helper, bridge = false)
		val map = testMap(origin, invaderSpawns = listOf(onLake(origin, 1, 3), onLake(origin, 1, 5), onLake(origin, 1, 7)), rally = onLake(origin, 20, 5, high = true),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 6, boat = true)), batchSize = 6, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		watchNoTeleports(helper, game)
		var spawnedAt = -1L
		helper.onEachTick { if (spawnedAt < 0 && game.battle.invaders.size == 6) spawnedAt = helper.tick }
		helper.succeedWhen {
			val soldiers = game.battle.invaders
			helper.assertTrue(soldiers.size == 6, "han salido ${soldiers.size} de 6 soldados")
			helper.assertTrue(soldiers.all { landed(origin, it) }, "van por ${soldiers.map { where(game, origin, it) }}")
			helper.assertTrue(soldiers.all { it.rowed }, "han cruzado sin embarcar: ${soldiers.count { !it.rowed }}")
			val seconds = (helper.tick - spawnedAt) / 20.0
			helper.assertTrue(seconds <= 40.0, "han tardado ${"%.1f".format(seconds)} s")
			val boats = soldiers.sumOf { it.boatsPlaced }
			helper.assertTrue(boats in 3..6, "barcos puestos: $boats")
			game.stop(discard = true)
			report(helper, "soldadosCruzanElLagoEnBarco", "6 soldados al otro lado en ${"%.1f".format(seconds)} s, en $boats barcos")
		}
	}

	/**
	 * El mismo lago con un puente de 2 de ancho por un extremo, lejos de donde salen. Los 3 que llevan barco cruzan el agua,
	 * que es lo corto; los 3 que no, dan el rodeo por el puente. Los 6 llegan al otro lado.
	 */
	@GameTest(structure = ARENA, maxTicks = 1200, maxAttempts = 5, requiredSuccesses = 5)
	fun conBarcoCruzanSinBarcoRodean(helper: GameTestHelper) {
		val origin = lakeArena(helper, bridge = true)
		val map = testMap(origin, invaderSpawns = listOf(onLake(origin, 1, 8), onLake(origin, 1, 9)), rally = onLake(origin, 20, 6, high = true),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 3, boat = true), UnitCount("invader_soldier", 3)), batchSize = 6, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		watchNoTeleports(helper, game)
		val withBoat = HashSet<Int>()
		val bridged = HashSet<Int>()
		helper.onEachTick {
			for (u in game.battle.invaders) {
				if (u.boat) withBoat.add(u.id)
				if (u.z < origin.z + 2.0 && u.x > origin.x + 6 && u.x < origin.x + 15) bridged.add(u.id)
			}
		}
		helper.succeedWhen {
			val soldiers = game.battle.invaders
			helper.assertTrue(soldiers.size == 6, "han salido ${soldiers.size} de 6 soldados")
			helper.assertTrue(soldiers.all { landed(origin, it) }, "van por ${soldiers.map { where(game, origin, it) }}")
			val rowers = soldiers.filter { it.id in withBoat }
			val walkers = soldiers.filter { it.id !in withBoat }
			helper.assertTrue(rowers.size == 3 && rowers.all { it.rowed }, "de los que llevaban barco, han embarcado ${rowers.count { it.rowed }} de ${rowers.size}")
			helper.assertTrue(walkers.none { it.rowed }, "uno sin barco ha embarcado")
			helper.assertTrue(walkers.all { it.id in bridged }, "no todos los que no llevaban barco han ido por el puente")
			game.stop(discard = true)
			report(helper, "conBarcoCruzanSinBarcoRodean", "3 en barco (${rowers.sumOf { it.boatsPlaced }} barcos) y 3 por el puente")
		}
	}

	/**
	 * Pasajeros (docs/planes/pasajeros.md): 3 soldados con barco y 3 arqueros que cruzan de pasajeros, en el lago sin
	 * rodeo. Los arqueros no ponen ningún barco: esperan en la orilla y suben a los de los soldados, que los esperan. Los 6
	 * en tierra al otro lado en 40 s o menos.
	 */
	@GameTest(structure = ARENA, maxTicks = 1000, maxAttempts = 5, requiredSuccesses = 5)
	fun arquerosCruzanDePasajeros(helper: GameTestHelper) {
		val origin = lakeArena(helper, bridge = false)
		val map = testMap(origin, invaderSpawns = listOf(onLake(origin, 1, 3), onLake(origin, 1, 5), onLake(origin, 1, 7)), rally = onLake(origin, 20, 5, high = true),
			wave = Wave("Prueba", listOf(UnitCount("invader_soldier", 3, boat = true), UnitCount("invader_archer", 3, boat = true)), batchSize = 6, batchIntervalTicks = 0))
		val game = SiegeGames.start(SiegeGame(helper.level, map))
		watchNoTeleports(helper, game)
		var spawnedAt = -1L
		helper.onEachTick { if (spawnedAt < 0 && game.battle.invaders.size == 6) spawnedAt = helper.tick }
		helper.succeedWhen {
			val all = game.battle.invaders
			helper.assertTrue(all.size == 6, "han salido ${all.size} de 6")
			helper.assertTrue(all.all { landed(origin, it) }, "van por ${all.map { where(game, origin, it) }}")
			val archers = all.filter { !it.hasAssault }
			helper.assertTrue(archers.size == 3 && archers.all { it.rowed }, "arqueros que han embarcado: ${archers.count { it.rowed }} de ${archers.size}")
			helper.assertTrue(archers.none { it.boatsPlaced > 0 }, "un arquero ha puesto un barco")
			val seconds = (helper.tick - spawnedAt) / 20.0
			helper.assertTrue(seconds <= 40.0, "han tardado ${"%.1f".format(seconds)} s")
			val boats = all.sumOf { it.boatsPlaced }
			game.stop(discard = true)
			report(helper, "arquerosCruzanDePasajeros", "6 al otro lado en ${"%.1f".format(seconds)} s, en $boats barcos de soldado")
		}
	}

	/** En tierra al otro lado del lago: fuera del barco y con los pies en el suelo. */
	private fun landed(origin: BlockPos, u: Invader) = !u.isPassenger && u.x >= origin.x + 18.0 && u.onGround() && !u.isInWater

	/**
	 * Sin trampas: ningún salto de más de 2,5 bloques entre un tick y el siguiente. Más que los 1,5 de las demás pruebas
	 * porque al bajar del barco el juego pone al pasajero junto a él, del lado al que mira: 1,27 bloques desde el centro
	 * del barco, más 0,6 el de atrás por su asiento, y un poco hacia arriba (o encima del barco, si la orilla es alta). Lo
	 * mismo que a un jugador que se baja.
	 */
	private fun watchNoTeleports(helper: GameTestHelper, game: SiegeGame) {
		val last = HashMap<Int, Vec3>()
		helper.onEachTick {
			for (u in game.battle.invaders) {
				last[u.id]?.let { if (u.position().distanceToSqr(it) > 2.5 * 2.5) helper.fail("Un invasor ha saltado de $it a ${u.position()} en un tick") }
				last[u.id] = u.position()
			}
		}
	}

	/**
	 * Un lago de orilla a orilla en x 4..17 (agua en y 1..3, 3 de hondo). Orilla de salida en x 0..3 con los pies a y 4,
	 * al nivel del agua; la de llegada, en x 18..22, un bloque más alta (pies a y 5) salvo una playa baja en x 18..19,
	 * z 3..7, con los pies a y 4: se desembarca en ella y se sube el escalón andando. Con `bridge`, un puente de piedra en
	 * z 0..1 con los pies a y 4.
	 */
	private fun lakeArena(helper: GameTestHelper, bridge: Boolean): BlockPos {
		val origin = helper.absolutePos(BlockPos(0, 0, 0))
		fun set(x: Int, y: Int, z: Int, block: net.minecraft.world.level.block.Block) = helper.level.setBlock(origin.offset(x, y, z), block.defaultBlockState(), 2)
		for (x in 0..22) for (z in 0..10) {
			set(x, 0, z, Blocks.STONE)
			val top = when {
				x <= 3 -> 3
				x <= 19 && z in 3..7 && x >= 18 -> 3
				x >= 18 -> 4
				else -> 0
			}
			for (y in 1..top) set(x, y, z, Blocks.STONE)
			if (x in 4..17) for (y in 1..3) set(x, y, z, if (bridge && z <= 1) Blocks.STONE else Blocks.WATER)
			for (y in top + 1..12) if (x !in 4..17 || y > 3) set(x, y, z, Blocks.AIR)
		}
		return origin
	}

	/** El punto de pie en (x, z) del lago: en la orilla de salida (o en la alta, con `high`). */
	private fun onLake(origin: BlockPos, x: Int, z: Int, high: Boolean = false) =
		Pos(origin.x + x + 0.5, origin.y + if (high) 5.0 else 4.0, origin.z + z + 0.5)

	/** Un mapa pequeño sobre el llano de la prueba: una oleada, sin aliados de inicio, cuenta atrás de 1 s. */
	private fun testMap(origin: BlockPos, invaderSpawns: List<Pos>, rally: Pos, wave: Wave, reinforcements: Reinforcements? = null,
		posts: List<DefensePost> = emptyList(), gates: List<Gate> = emptyList(), waves: List<Wave> = listOf(wave), intermission: Double = 1.0,
		keep: List<Pos> = emptyList(), sortiePoint: Pos? = null, countdown: Double = 1.0,
		// Las pruebas de antes de la Fase 7 cuentan con las tandas seguidas y la oleada del mapa tal cual.
		pacing: Pacing = Pacing.STEADY, adjustBudget: Boolean = false, fieldCap: Int? = null, allies: List<UnitSpawn> = emptyList()) = MapDef(
		id = "prueba", name = "Prueba", pacing = pacing, adjustBudget = adjustBudget, fieldCap = fieldCap, allies = allies,
		area = BlockBox(Pos(origin.x.toDouble(), origin.y.toDouble(), origin.z.toDouble()), Pos(origin.x + 22.0, origin.y + 6.0, origin.z + 10.0)),
		gates = gates, playerSpawns = listOf(rally), invaderSpawns = invaderSpawns, defensePosts = posts, rallyPoints = listOf(rally), keep = keep, sortiePoint = sortiePoint,
		reinforcements = reinforcements, waves = waves, lives = 3, countdownSeconds = countdown, intermissionSeconds = intermission,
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
