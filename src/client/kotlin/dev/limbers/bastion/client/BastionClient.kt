package dev.limbers.bastion.client

import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.SiegeUnit
import net.fabricmc.api.ClientModInitializer
import net.minecraft.client.renderer.entity.EntityRenderers
import net.minecraft.client.renderer.entity.ThrownItemRenderer

/** Punto de entrada del cliente: dibujo, modelos y teclas. */
object BastionClient : ClientModInitializer {
	override fun onInitializeClient() {
		// Cada unidad, con el modelo de jugador y las skins de su ficha (`<id>_<n>.png`), salvo las de modelo propio.
		for (r in BastionEntities.ALL) if (r !in OWN_MODEL) register(r)
		EntityRenderers.register(BastionEntities.INVADER_WIZARD.type, ::InvaderMageRenderer)
		for (r in SOLDIERS) registerSoldier(r)
		// La bola del pirómano, como la del Ghast (`EntityRenderers`: carga ígnea a escala 3 y siempre iluminada), a la
		// mitad: su caja es la mitad de grande.
		EntityRenderers.register(BastionEntities.ALLY_BOLT) { ThrownItemRenderer(it, 1.5f, true) }
		// El proyectil del mago, con su modelo propio.
		EntityRenderers.register(BastionEntities.ARCANE_BOLT, ::ArcaneBoltRenderer)
		// El anillo que marca el área de sus explosiones.
		BlastRingClient.register()
	}

	/** Las unidades de modelo propio (GeckoLib, `tools/modelos`). */
	private val SOLDIERS = listOf(BastionEntities.INVADER_SOLDIER, BastionEntities.ALLY_SOLDIER)
	private val OWN_MODEL = SOLDIERS + BastionEntities.INVADER_WIZARD

	private fun <T : SiegeUnit> registerSoldier(r: BastionEntities.Registered<T>) {
		EntityRenderers.register(r.type) { SoldierRenderer<T>(it, r.unit.id, r.unit.skins) }
	}

	private fun <T : SiegeUnit> register(r: BastionEntities.Registered<T>) {
		EntityRenderers.register(r.type) { SiegeUnitRenderer<T>(it, r.unit.id, r.unit.skins) }
	}
}
