package dev.limbers.bastion.world

import dev.limbers.bastion.core.map.BlockBox
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.world.level.material.FluidState

/**
 * Deja que el agua de la zona de un mapa se asiente con las reglas del juego (docs/planes/old-fallen-castle.md).
 *
 * Al convertir de Bedrock, el lago de Old Fallen Castle quedó con manchas de agua corriente encima del agua quieta, sin
 * manantial que las alimente. Java no las toca mientras nada a su lado cambie, y un barco que pasa por debajo se hunde
 * (para el juego va «bajo agua corriente»). Aquí solo se avisa al juego de que mire cada bloque de agua corriente, como
 * cuando se pone un bloque al lado: la que no tiene de dónde venir se seca en unos segundos, y la que sí, se queda.
 * No se pone ni se quita nada a mano.
 */
object WaterSettling {
	/**
	 * Pide al juego que revise el agua corriente de `area`; devuelve cuántos bloques. Los chunks deben estar cargados.
	 * Solo en los mapas con barcos (`SiegeGame`): en los demás, el agua se deja como venga.
	 */
	fun settle(level: ServerLevel, area: BlockBox): Int {
		var count = 0
		val pos = BlockPos.MutableBlockPos()
		for (cx in SectionPos.blockToSectionCoord(area.minX)..SectionPos.blockToSectionCoord(area.maxX)) {
			for (cz in SectionPos.blockToSectionCoord(area.minZ)..SectionPos.blockToSectionCoord(area.maxZ)) {
				val chunk = level.chunkSource.getChunkNow(cx, cz) ?: continue
				for (sy in SectionPos.blockToSectionCoord(area.minY)..SectionPos.blockToSectionCoord(area.maxY)) {
					val index = chunk.getSectionIndexFromSectionY(sy)
					if (index < 0 || index >= chunk.sections.size) continue
					val section = chunk.getSection(index)
					// La mayoría de secciones no tienen agua corriente: se saltan sin leer bloque a bloque.
					if (section.hasOnlyAir() || !section.maybeHas { flowing(it.fluidState) }) continue
					for (y in 0..15) for (z in 0..15) for (x in 0..15) {
						val fluid = section.getBlockState(x, y, z).fluidState
						if (!flowing(fluid)) continue
						pos.set(SectionPos.sectionToBlockCoord(cx) + x, SectionPos.sectionToBlockCoord(sy) + y, SectionPos.sectionToBlockCoord(cz) + z)
						if (pos.x < area.minX || pos.x > area.maxX || pos.y < area.minY || pos.y > area.maxY ||
							pos.z < area.minZ || pos.z > area.maxZ) continue
						level.scheduleTick(pos.immutable(), fluid.type, fluid.type.getTickDelay(level))
						count++
					}
				}
			}
		}
		return count
	}

	/** Agua corriente: la lava se deja como está. */
	private fun flowing(fluid: FluidState) = !fluid.isEmpty && !fluid.isSource && fluid.`is`(FluidTags.WATER)
}
