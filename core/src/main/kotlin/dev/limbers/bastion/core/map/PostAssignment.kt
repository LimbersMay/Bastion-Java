package dev.limbers.bastion.core.map

object PostAssignment {
	/**
	 * Devuelve el índice del puesto del aliado nuevo o `null` si debe esperar en el patio.
	 * Un tirador va al puesto alto con plaza más cercano en tres dimensiones. En empate, elige el primero del mapa.
	 * Un aliado cuerpo a cuerpo va al primer puesto frontal o lateral con plaza en el orden del mapa.
	 * Cada puesto tiene plaza cuando `occupied[i] < posts[i].slots`. Las dos listas deben tener el mismo tamaño.
	 */
	fun choose(posts: List<DefensePost>, occupied: List<Int>, ranged: Boolean, from: Pos): Int? {
		require(occupied.size == posts.size) { "Debe haber un recuento de ocupantes por puesto" }
		val available = posts.indices.asSequence().filter { occupied[it] < posts[it].slots }
		if (!ranged) {
			return available.firstOrNull {
				val kind = posts[it].kind
				kind == PostKind.FRONT || kind == PostKind.SIDE
			}
		}
		return available.filter { posts[it].kind == PostKind.HIGH }.minByOrNull {
			val at = posts[it].at
			val dx = at.x - from.x
			val dy = at.y - from.y
			val dz = at.z - from.z
			dx * dx + dy * dy + dz * dz
		}
	}
}
