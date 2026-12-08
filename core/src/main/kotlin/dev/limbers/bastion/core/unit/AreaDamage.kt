package dev.limbers.bastion.core.unit

/**
 * Daño en área de los lanzadores (docs/planes/dano-en-area.md): la explosión del juego, con su daño **repartido**
 * entre los que alcanza (decisión de Limbers, 2026-12-08).
 */
object AreaDamage {
	/**
	 * El daño que hace el juego a una criatura en una explosión de potencia `power`, a `distance` bloques del centro (de
	 * sus pies) y con la fracción `seen` de su cuerpo a la vista (`ExplosionDamageCalculator.getEntityDamageAmount`):
	 * `(i² + i) / 2 · 7 · diámetro + 1`, con `i = (1 − distancia / diámetro) · visibilidad` y diámetro = 2 · potencia.
	 * Más allá de un diámetro no alcanza (0).
	 */
	fun explosion(power: Double, distance: Double, seen: Double): Double {
		val diameter = 2.0 * power
		if (distance > diameter) return 0.0
		val impact = (1.0 - distance / diameter) * seen
		return (impact * impact + impact) / 2.0 * 7.0 * diameter + 1.0
	}

	/** La parte de `damage` que le toca a cada uno cuando la explosión alcanza a `victims`: a partes iguales. */
	fun share(damage: Float, victims: Int): Float = if (victims <= 1) damage else damage / victims
}
