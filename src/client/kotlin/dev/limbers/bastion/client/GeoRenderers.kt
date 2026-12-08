package dev.limbers.bastion.client

import com.geckolib.model.DefaultedEntityGeoModel
import com.geckolib.renderer.GeoEntityRenderer
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.ArcaneBolt
import dev.limbers.bastion.unit.InvaderMage
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState

/**
 * Las unidades y proyectiles con modelo propio (GeckoLib, docs/planes/identidad-mago.md). Los modelos, animaciones y
 * texturas salen de los generadores de `tools/modelos`: `geckolib/models/entity/<id>.geo.json`,
 * `geckolib/animations/entity/` y `textures/entity/<id>.png`, con `<id>_glowmask.png` para lo que brilla en la
 * oscuridad.
 */
class InvaderMageRenderer(context: EntityRendererProvider.Context) :
	GeoEntityRenderer<InvaderMage, LivingEntityRenderState>(context, DefaultedEntityGeoModel(Bastion.id("invader_wizard"))) {
	init {
		withRenderLayer(AutoGlowingGeoLayer(this))
		shadowRadius = 0.5f
	}
}

/** El orbe del mago: todo él brilla. */
class ArcaneBoltRenderer(context: EntityRendererProvider.Context) :
	GeoEntityRenderer<ArcaneBolt, EntityRenderState>(context, DefaultedEntityGeoModel(Bastion.id("arcane_bolt"))) {
	init {
		withRenderLayer(AutoGlowingGeoLayer(this))
	}
}
