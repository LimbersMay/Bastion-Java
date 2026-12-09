package dev.limbers.bastion.client

import com.geckolib.constant.dataticket.DataTicket
import com.geckolib.model.DefaultedEntityGeoModel
import com.geckolib.renderer.base.BoneSnapshots
import com.geckolib.renderer.base.GeoRenderState
import com.geckolib.renderer.base.RenderPassInfo
import com.geckolib.renderer.GeoEntityRenderer
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.unit.ArcaneBolt
import dev.limbers.bastion.unit.InvaderMage
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState
import net.minecraft.resources.Identifier
import net.minecraft.util.Mth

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

	override fun adjustModelBonesForRender(info: RenderPassInfo<LivingEntityRenderState>, snapshots: BoneSnapshots) {
		super.adjustModelBonesForRender(info, snapshots)
		turnHead(info.renderState(), snapshots)
	}
}

/**
 * La cabeza sigue la mirada, como la del modelo humanoide del juego (`HumanoidModel`: el giro de la cabeza respecto
 * al cuerpo y su inclinación), sumada a lo que la anime.
 */
internal fun turnHead(state: LivingEntityRenderState, snapshots: BoneSnapshots) {
	snapshots.ifPresent("head") {
		it.setRotX(it.rotX + state.xRot * Mth.DEG_TO_RAD)
		it.setRotY(it.rotY + state.yRot * Mth.DEG_TO_RAD)
	}
}

/** El orbe del mago: todo él brilla. */
class ArcaneBoltRenderer(context: EntityRendererProvider.Context) :
	GeoEntityRenderer<ArcaneBolt, EntityRenderState>(context, DefaultedEntityGeoModel(Bastion.id("arcane_bolt"))) {
	init {
		withRenderLayer(AutoGlowingGeoLayer(this))
	}
}

/** La skin de la unidad (`SiegeUnit.skin`), para elegir la textura al dibujarla. */
private val SKIN: DataTicket<Int> = DataTicket.create("bastion_skin", Int::class.javaObjectType)

/** Modelo con una textura por variante: `textures/entity/<id>_<n>.png`, como las skins de la ficha. */
class SkinnedUnitModel<T : SiegeUnit>(id: String, skins: Int) : DefaultedEntityGeoModel<T>(Bastion.id(id)) {
	private val textures: List<Identifier> = List(skins) { Bastion.id("textures/entity/${id}_$it.png") }

	override fun addAdditionalStateData(animatable: T, relatedObject: Any?, renderState: GeoRenderState) {
		super.addAdditionalStateData(animatable, relatedObject, renderState)
		renderState.addGeckolibData(SKIN, animatable.skin)
	}

	override fun getTextureResource(renderState: GeoRenderState): Identifier =
		textures[(renderState.getOrDefaultGeckolibData(SKIN, 0) ?: 0).coerceIn(0, textures.size - 1)]
}

/**
 * Las tropas con su modelo propio y una textura por variante: el arma, el escudo, el arco y las escaleras van en el
 * modelo, no como objetos en la mano. Se animan con los controladores de `SiegeUnit`. Con `glows`, lo que brilla en la
 * oscuridad (la llama del pirómano) sale de `<id>_<n>_glowmask.png`.
 */
class UnitRenderer<T : SiegeUnit>(context: EntityRendererProvider.Context, id: String, skins: Int, glows: Boolean) :
	GeoEntityRenderer<T, LivingEntityRenderState>(context, SkinnedUnitModel<T>(id, skins)) {
	init {
		if (glows) withRenderLayer(AutoGlowingGeoLayer(this))
		shadowRadius = 0.5f
	}

	override fun adjustModelBonesForRender(info: RenderPassInfo<LivingEntityRenderState>, snapshots: BoneSnapshots) {
		super.adjustModelBonesForRender(info, snapshots)
		turnHead(info.renderState(), snapshots)
	}
}
