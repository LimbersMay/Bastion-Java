package dev.limbers.bastion.client

import dev.limbers.bastion.unit.BlastRing
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.core.particles.DustParticleOptions
import kotlin.math.cos
import kotlin.math.sin

/** Dibuja el anillo de las explosiones de los lanzadores (`BlastRing`): polvo del color del lanzador, en el suelo. */
object BlastRingClient {
	/** Puntos del anillo. */
	private const val POINTS = 32

	fun register() {
		ClientPlayNetworking.registerGlobalReceiver(BlastRing.TYPE) { ring, context ->
			val level = context.client().level ?: return@registerGlobalReceiver
			val dust = DustParticleOptions(ring.color, 1.5f)
			val c = ring.center
			for (i in 0 until POINTS) {
				val angle = 2.0 * Math.PI * i / POINTS
				level.addParticle(dust, c.x + cos(angle) * ring.radius, c.y, c.z + sin(angle) * ring.radius, 0.0, 0.0, 0.0)
			}
		}
	}
}
