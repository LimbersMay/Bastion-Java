package dev.limbers.bastion.world

import dev.limbers.bastion.Bastion
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument
import net.minecraft.world.level.material.MapColor

/** Los bloques del mod. */
object BastionBlocks {
	/**
	 * La puerta reforzada (docs/planes/puerta-reforzada.md): tablones de abeto con flejes de hierro, el muro de las
	 * puertas de los mapas. Es más dura de verdad, no una regla para los invasores. Con dureza 60, un hacha de hierro
	 * tarda 60 × 30 / 6 = 300 ticks, los 15 s por bloque de Bedrock (`GATE_WALL_HITS`), igual para un soldado que para
	 * un jugador. Resiste las explosiones como la puerta de hierro del juego (5).
	 *
	 * No suelta nada, porque es escenario. Tampoco arde: no se registra como inflamable. Se pica con hacha porque está
	 * en `minecraft:mineable/axe`.
	 */
	val REINFORCED_GATE: Block = register(
		"reinforced_gate",
		BlockBehaviour.Properties.of()
			.mapColor(MapColor.PODZOL)
			.instrument(NoteBlockInstrument.BASS)
			.strength(60f, 5f)
			.sound(SoundType.WOOD)
			.noLootTable(),
	)

	private fun register(id: String, properties: BlockBehaviour.Properties): Block {
		val key = ResourceKey.create(Registries.BLOCK, Bastion.id(id))
		val block = Registry.register(BuiltInRegistries.BLOCK, key, Block(properties.setId(key)))
		// Con su objeto, para poder ponerla a mano en creativo (montar un mapa, probar).
		val itemKey = ResourceKey.create(Registries.ITEM, Bastion.id(id))
		Registry.register(BuiltInRegistries.ITEM, itemKey, BlockItem(block, Item.Properties().setId(itemKey).useBlockDescriptionPrefix()))
		return block
	}

	/** Carga el objeto (y con él los registros de arriba) al arrancar. */
	fun initialize() = Unit
}
