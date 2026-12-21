package dev.limbers.bastion.core.unit

/** El bando decide quiénes son sus enemigos, de qué daño se libra y qué órdenes obedece. */
enum class Side { ALLY, INVADER }

/**
 * Cómo pelea.
 * - `MELEE`: cuerpo a cuerpo. Los invasores, además, pican y ponen escaleras.
 * - `CASTER`: lanza proyectiles. El aliado (pirómano) dispara desde su puesto sin romper bloques; el invasor (mago)
 *   ataca el muro hasta la brecha.
 * - `ARCHER`: dispara flechas a quien ve. No toca el muro.
 */
enum class Role { MELEE, CASTER, ARCHER }

/**
 * Ataque a distancia: segundos entre disparos (de `minInterval` a `maxInterval`, contando la carga), alcance (3D) y
 * daño de cada proyectil. `breachRadius`: alcance una vez abierta la brecha (el pirómano de Bedrock pasa de patrulla a
 * combate al abrirse la puerta); por defecto, el mismo. `breachMinInterval` y `breachMaxInterval`: segundos entre
 * disparos una vez abierta (el mago de Bedrock dispara más despacio a las unidades que al muro); por defecto, los mismos.
 */
data class Ranged(
	val minInterval: Double,
	val maxInterval: Double,
	val radius: Double,
	val damage: Double,
	val breachRadius: Double = radius,
	val breachMinInterval: Double = minInterval,
	val breachMaxInterval: Double = maxInterval,
) {
	init {
		require(minInterval > 0 && maxInterval >= minInterval) { "intervalo de disparo mal: $minInterval-$maxInterval s" }
		require(breachMinInterval > 0 && breachMaxInterval >= breachMinInterval) { "intervalo de disparo tras la brecha mal: $breachMinInterval-$breachMaxInterval s" }
		require(radius > 0 && breachRadius >= radius) { "alcance mal: $radius (tras la brecha, $breachRadius)" }
	}

	/** Alcance según si la puerta ya está abierta. */
	fun radius(breached: Boolean): Double = if (breached) breachRadius else radius

	/** Segundos mínimos y máximos entre disparos según si la puerta ya está abierta. */
	fun minInterval(breached: Boolean): Double = if (breached) breachMinInterval else minInterval
	fun maxInterval(breached: Boolean): Double = if (breached) breachMaxInterval else maxInterval
}

/**
 * Ficha de una unidad: qué es, no cómo se comporta (eso lo pone su rol en el mod).
 *
 * @property id el de la entidad (`bastion:<id>`), el de sus skins (`<id>_<n>.png`) y el de su nombre en los idiomas.
 * @property damage golpe cuerpo a cuerpo **con el arma incluida**. El juego suma a cualquier criatura lo que da el
 *   arma que lleva en la mano (el hacha de hierro, 8), así que el mod le pone de base `damage` menos eso.
 * @property weapon lo que lleva en la mano derecha, un objeto normal del juego (`minecraft:iron_axe`).
 * @property skins cuántas skins tiene; cada unidad sale con una al azar para que un ejército no sean clones.
 * @property knockbackResistance de 0 a 1: cuánto aguanta los empujones.
 * @property cost lo que gasta del presupuesto de la oleada (`core.wave.WaveBudget`). Costes de Limbers (2026-12-15):
 *   soldado 1, arquero y mago 2. Los aliados no se compran (salen del mapa y de la reserva): 1, sin uso.
 */
data class UnitDef(
	val id: String,
	val side: Side,
	val role: Role,
	val health: Double,
	val damage: Double,
	val speed: Double,
	val weapon: String,
	val skins: Int,
	val knockbackResistance: Double = 0.0,
	val ranged: Ranged? = null,
	val cost: Int = 1,
) {
	init {
		require(id.matches(Regex("[a-z0-9_]+"))) { "$id: el id solo puede llevar minúsculas, números y _" }
		require(health > 0 && damage >= 0 && speed > 0) { "$id: vida, golpe y velocidad deben ser positivos" }
		require(skins >= 1) { "$id: necesita al menos una skin" }
		require(knockbackResistance in 0.0..1.0) { "$id: la resistencia al empuje va de 0 a 1" }
		require(role == Role.MELEE || ranged != null) { "$id: quien dispara necesita datos de disparo" }
		require(role != Role.MELEE || ranged == null) { "$id: el cuerpo a cuerpo no lleva datos de disparo" }
		require(cost >= 1) { "$id: el coste es de 1 punto o más" }
	}
}

/**
 * Las unidades de Bastion, con las cifras de Bedrock (`../Bastion/scripts/units/catalog.ts`, v0.1.55), que eligió
 * Limbers; la vida, multiplicada por `HEALTH_SCALE`. Añadir una unidad: una ficha aquí, sus skins en
 * `assets/bastion/textures/entity/` y su nombre en los idiomas; si su rol ya existe en el mod, se registra en
 * `BastionEntities`.
 */
object Units {
	/**
	 * La vida de Bedrock se multiplica por esto (Limbers, 2026-11-07). En Java, con el golpe de la ficha y un golpe por
	 * segundo, un duelo entre soldados duraba de 3 a 4,7 s; su regla es de 6 a 10,5 s. Se sube la vida y no se baja el
	 * golpe, para que cada golpe siga pareciendo fuerte. Un solo factor para todas: así se mantiene el equilibrio entre
	 * ellas. Con arqueros y magos habrá que ver si sus flechas y proyectiles (que no cambian) se quedan cortos.
	 */
	const val HEALTH_SCALE = 2.0

	val ALLY_SOLDIER = UnitDef("ally_soldier", Side.ALLY, Role.MELEE, health = 60.0 * HEALTH_SCALE, damage = 10.0, speed = 0.29, weapon = "minecraft:iron_sword", skins = 4)

	/** El tanque de la brecha (Limbers, 2026-11-06): más vida y golpe, más lento, y no lo empujan. */
	val ALLY_WARRIOR = UnitDef("ally_warrior", Side.ALLY, Role.MELEE, health = 80.0 * HEALTH_SCALE, damage = 13.0, speed = 0.26, weapon = "minecraft:iron_axe", skins = 4, knockbackResistance = 1.0)

	/**
	 * Pirómano: desde su puesto, una bola de fuego (aspecto de la del Ghast) que quita 6 al primero que toca, sin
	 * explosión ni fuego: los aliados no rompen el castillo (Limbers, 2026-12-06). Cifras del `ally_bolt` y del
	 * `ally_wizard` de Bedrock: una cada 3-4 s, a 32 bloques y a 40 tras la brecha. El 2 es su golpe cuerpo a cuerpo.
	 */
	val ALLY_PYROMANCER = UnitDef("ally_pyromancer", Side.ALLY, Role.CASTER, health = 30.0 * HEALTH_SCALE, damage = 2.0, speed = 0.24, weapon = "minecraft:blaze_rod", skins = 4,
		ranged = Ranged(3.0, 4.0, 32.0, 6.0, breachRadius = 40.0))

	/** Cifras de Limbers (2026-11-06): flecha de 5, una cada 1,5-2 s, a 24 bloques. */
	val ALLY_ARCHER = UnitDef("ally_archer", Side.ALLY, Role.ARCHER, health = 30.0 * HEALTH_SCALE, damage = 3.0, speed = 0.25, weapon = "minecraft:bow", skins = 4, ranged = Ranged(1.5, 2.0, 24.0, 5.0))

	val INVADER_SOLDIER = UnitDef("invader_soldier", Side.INVADER, Role.MELEE, health = 40.0 * HEALTH_SCALE, damage = 9.0, speed = 0.28, weapon = "minecraft:iron_axe", skins = 5)

	/**
	 * Mago: ataca el muro de la puerta hasta la brecha con un proyectil arcano que explota, y luego a los defensores.
	 * Cifras del `arcane_bolt` y del `invader_wizard` de Bedrock, tal cual (Limbers, 2026-12-06): 6 al que toca, a 16
	 * bloques, uno cada 2-3 s contra el muro y cada 3-5 s contra las unidades. El 2 es su golpe cuerpo a cuerpo.
	 */
	val INVADER_WIZARD = UnitDef("invader_wizard", Side.INVADER, Role.CASTER, health = 24.0 * HEALTH_SCALE, damage = 2.0, speed = 0.24, weapon = "minecraft:breeze_rod", skins = 4,
		ranged = Ranged(2.0, 3.0, 16.0, 6.0, breachMinInterval = 3.0, breachMaxInterval = 5.0), cost = 2)

	/** Cifras de Limbers (2026-11-06): flecha de 4, una cada 2-3 s, a 20 bloques. Nunca apunta al muro. */
	val INVADER_ARCHER = UnitDef("invader_archer", Side.INVADER, Role.ARCHER, health = 24.0 * HEALTH_SCALE, damage = 3.0, speed = 0.26, weapon = "minecraft:bow", skins = 4, ranged = Ranged(2.0, 3.0, 20.0, 4.0), cost = 2)

	val ALL: List<UnitDef> = listOf(ALLY_SOLDIER, ALLY_WARRIOR, ALLY_PYROMANCER, ALLY_ARCHER, INVADER_SOLDIER, INVADER_WIZARD, INVADER_ARCHER)

	/** La ficha con ese id, o nula. */
	fun byId(id: String): UnitDef? = ALL.firstOrNull { it.id == id }
}
