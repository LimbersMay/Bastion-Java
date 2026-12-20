package dev.limbers.bastion.core.map

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.floor

/**
 * Un mapa de Bastion: los puntos de un castillo en su mundo (convertido de Bedrock con Chunker, que mantiene las
 * coordenadas). Un mapa = un archivo `data/bastion/maps/<id>.json`; `MapFormat` lo lee y `MapValidator` lo
 * comprueba. Las coordenadas son absolutas del mundo.
 *
 * Viene de `../Bastion/scripts/maps/types.ts`, **sin los parches de Bedrock**: rutas de subida y de regreso del
 * agua (en Java las unidades encuentran el camino), bloqueos invisibles, muros retirados y áreas cargadas por radio
 * (aquí, `area`). Si en Java vuelve a hacer falta alguno, se añade entonces.
 */
@Serializable
data class MapDef(
	val id: String,
	val name: String,
	val description: String = "",
	/** Dimensión del juego, por defecto el mundo normal. */
	val dimension: String = "minecraft:overworld",
	/** El campo de batalla entero: la subida, el castillo y sus alrededores. Todo punto del mapa debe caer dentro. */
	val area: BlockBox,
	/** Los accesos del castillo (al menos uno), cada uno con su muro, su meta y su tropa de brecha. */
	val gates: List<Gate>,
	/** Dónde aparecen los jugadores al empezar, en rotación. */
	val playerSpawns: List<Pos>,
	/** Aliados que se colocan al empezar. */
	val allies: List<UnitSpawn> = emptyList(),
	/** Puntos exteriores por donde entran las oleadas. */
	val invaderSpawns: List<Pos>,
	/** Otros frentes: parte de los soldados sale por aquí y se abre paso picando. Requiere `digZones`. */
	val flankSpawns: List<Pos> = emptyList(),
	/**
	 * Dónde salen los grupos que cruzan en barco (`UnitCount.boat`; docs/planes/old-fallen-castle.md): en la orilla, junto
	 * al agua. Vacío: salen donde los demás (`invaderSpawns`).
	 */
	val boatSpawns: List<Pos> = emptyList(),
	/** Donde los invasores pueden picar (regla de Limbers: solo en la zona del castillo, ni puentes ni orillas). */
	val digZones: List<BlockBox> = emptyList(),
	/** Puestos de defensa: cada aliado ocupa uno con la orden de retirada. */
	val defensePosts: List<DefensePost> = emptyList(),
	/** El patio: quien no cabe en un puesto espera aquí. */
	val rallyPoints: List<Pos> = emptyList(),
	/**
	 * La torre, el último reducto del repliegue: un punto por piso, del primero al último (docs/planes/torre-por-pisos.md).
	 * Los replegados se reparten entre todos; los invasores van al último, así que suben piso a piso. Vacía: sin torre.
	 */
	val keep: List<Pos> = emptyList(),
	/** Con la orden de ataque, adónde marchan los soldados si no alcanzan a nadie: junto a la puerta, por dentro. */
	val sortiePoint: Pos? = null,
	/** Cómo se llama la base principal en los avisos, con su artículo. */
	val baseName: String = "el castillo",
	/**
	 * Los demás lugares del mapa (aldeas, torres de vigía...; docs/planes/lugares.md). Los datos de arriba (aliados,
	 * puestos, patio, torre y salida) son los de la base principal. Vacío: un mapa con un solo lugar.
	 */
	val places: List<Place> = emptyList(),
	val reinforcements: Reinforcements? = null,
	val waves: List<Wave>,
	/** Vidas del equipo: cada muerte de un jugador gasta una. */
	val lives: Int,
	/**
	 * Cómo salen las oleadas (Limbers, 2026-12-15, docs/planes/fase-7.md): por etapas (escaramuza, choque, respiro y
	 * empuje) o seguidas, tanda tras tanda, como antes de la Fase 7.
	 */
	val pacing: Pacing = Pacing.STAGES,
	/** El presupuesto de cada oleada se ajusta, como mucho un 20 %, por los jugadores y los aliados vivos (`WaveBudget`). */
	val adjustBudget: Boolean = true,
	/** Tope de unidades de cada bando en el campo a la vez; nulo, el de `FieldCap.DEFAULT`. Lo que no cabe espera. */
	val fieldCap: Int? = null,
	val countdownSeconds: Double,
	val intermissionSeconds: Double,
) {
	/** Todos los lugares del mapa: el primero (`Places.BASE`), la base principal. */
	val sites: List<Place> get() = listOf(Place("base", baseName, allies, defensePosts, rallyPoints, keep, sortiePoint)) + places

	/** Aliados con los que empieza el mapa, en todos sus lugares. */
	val garrison: Int get() = allies.size + places.sumOf { it.allies.size }

	/**
	 * Los puntos donde se pone de pie una unidad o un jugador, con su nombre en el mapa (`allies[3]`). Sirven para
	 * comprobar el mapa sobre el mundo: en cada uno debe caber alguien de pie.
	 */
	fun standingPoints(): List<Pair<String, Pos>> = buildList {
		fun add(label: String, list: List<Pos>) = list.forEachIndexed { i, p -> add("$label[$i]" to p) }
		gates.forEachIndexed { i, g ->
			add("gates[$i].outside" to g.outside)
			add("gates[$i].inside" to g.inside)
		}
		add("playerSpawns", playerSpawns)
		allies.forEachIndexed { i, a -> add("allies[$i] (${a.unit})" to a.at) }
		add("invaderSpawns", invaderSpawns)
		add("flankSpawns", flankSpawns)
		add("boatSpawns", boatSpawns)
		defensePosts.forEachIndexed { i, p -> add("defensePosts[$i] (${p.kind.name.lowercase()})" to p.at) }
		add("rallyPoints", rallyPoints)
		add("keep", keep)
		sortiePoint?.let { add("sortiePoint" to it) }
		for (place in places) {
			val label = "places.${place.id}"
			place.allies.forEachIndexed { i, a -> add("$label.allies[$i] (${a.unit})" to a.at) }
			place.defensePosts.forEachIndexed { i, p -> add("$label.defensePosts[$i] (${p.kind.name.lowercase()})" to p.at) }
			add("$label.rallyPoints", place.rallyPoints)
			add("$label.keep", place.keep)
			place.sortiePoint?.let { add("$label.sortiePoint" to it) }
		}
		reinforcements?.let { add("reinforcements.spawns", it.spawns) }
	}
}

/**
 * Un lugar del mapa que defienden sus propios aliados (docs/planes/lugares.md): la base principal o una aldea, una torre
 * de vigía... Sus datos son los mismos que los de la base en `MapDef`.
 */
@Serializable
data class Place(
	val id: String,
	/** Cómo se llama en los avisos, con su artículo: «la aldea», «el molino». */
	val name: String,
	/** Su guarnición al empezar. */
	val allies: List<UnitSpawn> = emptyList(),
	val defensePosts: List<DefensePost> = emptyList(),
	/** Su punto de reunión: donde aguantan los replegados y adonde van los invasores. */
	val rallyPoints: List<Pos> = emptyList(),
	/** Su último reducto, si lo tiene: un punto por piso, del primero al último. */
	val keep: List<Pos> = emptyList(),
	val sortiePoint: Pos? = null,
) {
	/** «a la aldea», «al castillo». */
	val toName: String get() = if (name.startsWith("el ")) "al " + name.drop(3) else "a $name"

	/** «de la aldea», «del castillo». */
	val ofName: String get() = if (name.startsWith("el ")) "del " + name.drop(3) else "de $name"

	/** Los puntos de lo que se defiende aquí. */
	fun points(): List<Pos> = allies.map { it.at } + defensePosts.map { it.at } + rallyPoints + listOfNotNull(sortiePoint) + keep
}

/** Un punto del mundo. En el JSON, `[x, y, z]`. */
@Serializable(with = PosSerializer::class)
data class Pos(val x: Double, val y: Double, val z: Double) {
	/** El bloque que contiene el punto. */
	val blockX: Int get() = floor(x).toInt()
	val blockY: Int get() = floor(y).toInt()
	val blockZ: Int get() = floor(z).toInt()
}

/** Una caja de bloques, con las dos esquinas incluidas y en cualquier orden. */
@Serializable
data class BlockBox(val from: Pos, val to: Pos) {
	val minX: Int get() = minOf(from.blockX, to.blockX)
	val minY: Int get() = minOf(from.blockY, to.blockY)
	val minZ: Int get() = minOf(from.blockZ, to.blockZ)
	val maxX: Int get() = maxOf(from.blockX, to.blockX)
	val maxY: Int get() = maxOf(from.blockY, to.blockY)
	val maxZ: Int get() = maxOf(from.blockZ, to.blockZ)
	val volume: Long get() = (maxX - minX + 1).toLong() * (maxY - minY + 1) * (maxZ - minZ + 1)

	fun contains(p: Pos): Boolean = contains(p.blockX, p.blockY, p.blockZ)

	fun contains(x: Int, y: Int, z: Int): Boolean = x in minX..maxX && y in minY..maxY && z in minZ..maxZ
}

/** Un acceso al castillo: un muro que romper y lo que pasa cuando se abre. */
@Serializable
data class Gate(
	val id: String,
	/** Delante del muro, fuera, a nivel del suelo. */
	val outside: Pos,
	/** La meta de los invasores: justo detrás del muro, dentro. */
	val inside: Pos,
	/** Los tramos de muro que cierran el acceso. */
	val walls: List<Wall>,
	/**
	 * La tropa de brecha: invasores de más que salen cuando se abre el acceso. Suben desde los puntos de aparición del
	 * mapa, como el resto (Limbers, 2026-12-06); en Bedrock aparecían dentro, detrás del muro (`breachSpawns`).
	 */
	val breachTroops: List<UnitCount> = emptyList(),
	/** Cómo se la nombra en los avisos, con su artículo («la puerta del oeste»): hace falta con más de una. */
	val name: String = "la puerta",
)

/**
 * Tramo de muro: una caja de bloques de un material (`block`, un id de bloque sin estados). Se levanta al empezar,
 * solo sobre aire. Su grosor es su lado horizontal más corto. Con `replace`, además, los bloques de esos tipos dentro
 * de su caja se cambian por el del muro.
 */
@Serializable
data class Wall(val from: Pos, val to: Pos, val block: String, val replace: Replace? = null) {
	val box: BlockBox get() = BlockBox(from, to)
}

/**
 * Bloques del mundo que el muro sustituye al levantarse, dentro de una caja de su tramo: lo que en el mapa es parte de
 * la puerta pero más débil que el muro. En Stonehill, la hoja de madera del castillo, en medio del arco (Limbers,
 * 2026-12-08, docs/planes/puerta-reforzada.md). `blocks`: ids de bloque sin estados.
 */
@Serializable
data class Replace(val from: Pos, val to: Pos, val blocks: List<String>) {
	val box: BlockBox get() = BlockBox(from, to)
}

/**
 * Un grupo de unidades iguales. `ladders`: tramos de escalera de mano que lleva cada una (solo sirven a los invasores
 * cuerpo a cuerpo, que son los que las ponen); cada tramo que coloca se gasta. Por defecto, ninguno. `boat`: cruzan el
 * agua en barco (docs/planes/barcos.md): cada cuerpo a cuerpo lleva el suyo y lo rema; los arqueros y magos van de
 * pasajeros en el de un soldado (docs/planes/pasajeros.md).
 */
@Serializable
data class UnitCount(val unit: String, val count: Int, val ladders: Int = 0, val boat: Boolean = false)

@Serializable
data class UnitSpawn(val unit: String, val at: Pos)

@Serializable
enum class PostKind {
	/** Corta el paso de los invasores. */
	@SerialName("front") FRONT,

	/** Cubre desde un costado. */
	@SerialName("side") SIDE,

	/** En alto, para los que disparan. */
	@SerialName("high") HIGH,
}

/** Un puesto de defensa. `capacity`: cuántos caben (por defecto 3 en el frente y 2 en los demás). */
@Serializable
data class DefensePost(val at: Pos, val kind: PostKind, val capacity: Int? = null) {
	val slots: Int get() = capacity ?: if (kind == PostKind.FRONT) 3 else 2
}

/**
 * Aliados de refuerzo durante la oleada: cuando quedan menos de `minField` en el campo, cada `everySeconds` salen
 * hasta `batch` unidades (de `units`, en rotación) de una reserva de `reservePerWave`.
 */
@Serializable
data class Reinforcements(
	val spawns: List<Pos>,
	val units: List<String>,
	val minField: Int,
	val reservePerWave: Int,
	val batch: Int,
	val everySeconds: Double,
)

/**
 * Una oleada: sus grupos salen por tandas de `batchSize`, con `batchIntervalTicks` entre tandas (20 = 1 s). `budget`:
 * los puntos que gasta (`WaveBudget`); nulo, lo que cuestan sus grupos. Los grupos dan la mezcla: qué parte del
 * presupuesto va a cada uno.
 */
@Serializable
data class Wave(val name: String = "", val groups: List<UnitCount>, val batchSize: Int, val batchIntervalTicks: Int, val budget: Int? = null)

/** Cómo salen las oleadas. */
@Serializable
enum class Pacing {
	/** Escaramuza, choque fuerte, respiro y nuevo empuje (`core.wave.WaveRelease`). */
	@SerialName("stages") STAGES,

	/** Tanda tras tanda hasta acabar, sin pausas (como hasta la Fase 6). */
	@SerialName("steady") STEADY,
}

/** `[x, y, z]` en el JSON, más cómodo de escribir a mano que `{"x": ..., "y": ..., "z": ...}`. */
object PosSerializer : KSerializer<Pos> {
	private val list = ListSerializer(Double.serializer())
	override val descriptor: SerialDescriptor = list.descriptor

	override fun serialize(encoder: Encoder, value: Pos) = list.serialize(encoder, listOf(value.x, value.y, value.z))

	override fun deserialize(decoder: Decoder): Pos {
		val v = list.deserialize(decoder)
		require(v.size == 3) { "un punto son 3 números [x, y, z], no ${v.size}" }
		return Pos(v[0], v[1], v[2])
	}
}
