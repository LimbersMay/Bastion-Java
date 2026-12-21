package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.orders.EscortMode
import dev.limbers.bastion.core.orders.Rescue
import dev.limbers.bastion.unit.Defender
import net.minecraft.world.entity.ai.goal.Goal
import java.util.EnumSet

/**
 * La escolta del cuerno (docs/planes/ordenes-y-cuerno.md): el aliado va andando hacia su jugador (`Defender.escort`) hasta
 * estar a 4 bloques y, desde ahí, vigila: pelea con quien se le acerque al jugador (`GuardPostMeleeGoal`, con el
 * jugador como ancla). Si el jugador se aleja más de 10 bloques, vuelve a seguirle, corriendo. Las cifras son las de
 * Bedrock (`rescueLogic.ts`).
 */
class EscortGoal(private val guard: Defender) : Goal() {
	private var repathIn = 0

	init {
		setFlags(EnumSet.of(Flag.MOVE))
	}

	/** Pone al día el modo con la distancia al jugador; sigue si va hacia él. */
	private fun following(): Boolean {
		val player = guard.escort ?: return false
		if (!player.isAlive || player.isRemoved || player.level() !== guard.level()) return false
		guard.escortMode = Rescue.escortStep(guard.distanceTo(player).toDouble(), guard.escortMode)
		return guard.escortMode == EscortMode.ESCORT
	}

	override fun canUse(): Boolean = following()

	override fun canContinueToUse(): Boolean = following()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		repathIn = 0
	}

	override fun stop() {
		guard.navigation.stop()
	}

	override fun tick() {
		val player = guard.escort ?: return
		guard.lookControl.setLookAt(player, 30f, 30f)
		if (--repathIn > 0) return
		repathIn = REPATH_TICKS
		// Lejos, corre (el sprint del juego, como el repliegue); cerca, anda.
		val speed = if (guard.distanceTo(player) > Rescue.ESCORT_LEASH) FallBackGoal.RUN_SPEED else 1.0
		guard.navigation.moveTo(player, speed)
	}

	companion object {
		/** Cada cuánto se vuelve a pedir ruta: el jugador se mueve. */
		const val REPATH_TICKS = 10
	}
}
