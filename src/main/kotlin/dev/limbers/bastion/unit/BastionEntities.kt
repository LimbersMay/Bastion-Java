package dev.limbers.bastion.unit

import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.unit.Side
import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.core.unit.Units
import net.fabricmc.fabric.api.`object`.builder.v1.entity.FabricDefaultAttributeRegistry
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.level.Level

/**
 * Registro de las entidades del mod: una por ficha de `Units` (las 7 de Bedrock ya tienen rol), y los proyectiles
 * propios (la bola del pirómano y el proyectil del mago). Una ficha nueva se registra cuando llegue su rol: una unidad
 * sin comportamiento no debe poder nacer.
 */
object BastionEntities {
	/** Una entidad registrada, con su ficha. */
	class Registered<T : SiegeUnit>(val unit: UnitDef, val type: EntityType<T>, val attributes: () -> AttributeSupplier.Builder)

	val INVADER_SOLDIER = register(Units.INVADER_SOLDIER, ::Invader, Invader::createAttributes)
	val ALLY_SOLDIER = register(Units.ALLY_SOLDIER, ::Defender, Defender::createAttributes)

	/** El tanque de la brecha: un defensor como el soldado, pero no sale a perseguir tiradores (aguanta la puerta). */
	val ALLY_WARRIOR = register(Units.ALLY_WARRIOR, { type, level, unit -> Defender(type, level, unit).also { it.sallies = false } }, Defender::createAttributes)
	val INVADER_ARCHER = register(Units.INVADER_ARCHER, ::InvaderArcher, InvaderArcher::createAttributes)
	val ALLY_ARCHER = register(Units.ALLY_ARCHER, ::AllyArcher, AllyArcher::createAttributes)
	val ALLY_PYROMANCER = register(Units.ALLY_PYROMANCER, ::AllyPyromancer, AllyPyromancer::createAttributes)
	val INVADER_WIZARD = register(Units.INVADER_WIZARD, ::InvaderMage, InvaderMage::createAttributes)

	val ALL: List<Registered<*>> = listOf(INVADER_SOLDIER, ALLY_SOLDIER, ALLY_WARRIOR, INVADER_ARCHER, ALLY_ARCHER, ALLY_PYROMANCER, INVADER_WIZARD)

	/** La bola de fuego del pirómano aliado. */
	val ALLY_BOLT: EntityType<AllyBolt> = bolt("ally_bolt", ::AllyBolt)

	/** El proyectil arcano del mago invasor. */
	val ARCANE_BOLT: EntityType<ArcaneBolt> = bolt("arcane_bolt", ::ArcaneBolt)

	/** La entidad registrada para esa ficha, o nula si su rol aún no existe (no puede nacer). */
	/** Lo que se hunde al ir montado (en un barco): lo del jugador y el saqueador del juego, para ir sentado y no de pie. */
	private const val RIDING_OFFSET = -0.6f

	fun byId(id: String): Registered<*>? = ALL.firstOrNull { it.unit.id == id }

	private fun <T : SiegeUnit> register(
		unit: UnitDef,
		create: (EntityType<T>, Level, UnitDef) -> T,
		attributes: (UnitDef) -> AttributeSupplier.Builder,
	): Registered<T> {
		val key = ResourceKey.create(Registries.ENTITY_TYPE, Bastion.id(unit.id))
		val builder = EntityType.Builder.of<T>({ type, level -> create(type, level, unit) }, MobCategory.MISC).sized(0.6f, 1.8f).ridingOffset(RIDING_OFFSET).clientTrackingRange(10)
		// Regla de Bedrock (docs/PORTAR-DESDE-BEDROCK.md): los aliados son inmunes al fuego, no a las explosiones.
		if (unit.side == Side.ALLY) builder.fireImmune()
		val type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key))
		return Registered(unit, type) { attributes(unit) }
	}

	/** Un proyectil recto (`Bolt`): caja de 0,5 (la de los `*_bolt` de Bedrock), como las bolas del juego. */
	private fun <T : Bolt> bolt(id: String, create: (EntityType<T>, Level) -> T): EntityType<T> {
		val key = ResourceKey.create(Registries.ENTITY_TYPE, Bastion.id(id))
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.of<T>(create, MobCategory.MISC).noLootTable().sized(0.5f, 0.5f).clientTrackingRange(4).updateInterval(10).build(key))
	}

	fun initialize() {
		for (r in ALL) FabricDefaultAttributeRegistry.register(r.type, r.attributes())
	}
}
