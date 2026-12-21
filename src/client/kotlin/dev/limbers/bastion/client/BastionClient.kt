package dev.limbers.bastion.client

import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.SiegeUnit
import net.fabricmc.api.ClientModInitializer
import net.minecraft.client.renderer.entity.EntityRenderers
import net.minecraft.client.renderer.entity.ThrownItemRenderer

/** Punto de entrada del cliente: dibujo, modelos y teclas. */
object BastionClient : ClientModInitializer {
	override fun onInitializeClient() {
		// Cada tropa, con su modelo propio (GeckoLib, `tools/modelos`) y las texturas de su ficha (`<id>_<n>.png`). El
		// mago, con el suyo.
		for (r in BastionEntities.ALL) if (r !== BastionEntities.INVADER_WIZARD) register(r)
		EntityRenderers.register(BastionEntities.INVADER_WIZARD.type, ::InvaderMageRenderer)
		// La bola del pirómano, como la del Ghast (`EntityRenderers`: carga ígnea a escala 3 y siempre iluminada), a la
		// mitad: su caja es la mitad de grande.
		EntityRenderers.register(BastionEntities.ALLY_BOLT) { ThrownItemRenderer(it, 1.5f, true) }
		// El proyectil del mago, con su modelo propio.
		EntityRenderers.register(BastionEntities.ARCANE_BOLT, ::ArcaneBoltRenderer)
		// El anillo que marca el área de sus explosiones.
		BlastRingClient.register()
		// En desarrollo, vuelve a entrar solo al servidor local cuando se reinicia.
		DevReconnect.register()
	}

	private fun <T : SiegeUnit> register(r: BastionEntities.Registered<T>) {
		val glows = r === BastionEntities.ALLY_PYROMANCER
		EntityRenderers.register(r.type) { UnitRenderer<T>(it, r.unit.id, r.unit.skins, glows) }
	}
}
