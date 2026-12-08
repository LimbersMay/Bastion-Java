package dev.limbers.bastion.unit

import dev.limbers.bastion.Bastion
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec3

/**
 * El anillo que marca el área de una explosión de los lanzadores (`BoltBlast`), en un solo mensaje al cliente: el
 * centro, el radio y el color. Lo dibuja el cliente (`BlastRingClient`), punto a punto. Con `sendParticles` eran 32
 * paquetes por jugador en cada explosión (revisión de Astra, 2026-12-08).
 */
data class BlastRing(val center: Vec3, val radius: Float, val color: Int) : CustomPacketPayload {
	override fun type(): CustomPacketPayload.Type<BlastRing> = TYPE

	companion object {
		val TYPE: CustomPacketPayload.Type<BlastRing> = CustomPacketPayload.Type(Bastion.id("blast_ring"))

		val CODEC: StreamCodec<RegistryFriendlyByteBuf, BlastRing> = StreamCodec.composite(
			Vec3.STREAM_CODEC, BlastRing::center,
			ByteBufCodecs.FLOAT, BlastRing::radius,
			ByteBufCodecs.INT, BlastRing::color,
			::BlastRing,
		)

		/** Distancia a la que se manda: la de las partículas normales del juego (`ServerLevel.sendParticles`). */
		private const val RANGE = 32.0

		fun register() {
			PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC)
		}

		/** Manda el anillo a los jugadores cercanos que puedan recibirlo. */
		fun send(level: ServerLevel, ring: BlastRing) {
			for (player in PlayerLookup.around(level, ring.center, RANGE)) {
				if (ServerPlayNetworking.canSend(player, TYPE)) ServerPlayNetworking.send(player, ring)
			}
		}
	}
}
