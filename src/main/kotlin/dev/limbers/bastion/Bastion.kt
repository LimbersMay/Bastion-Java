package dev.limbers.bastion

import dev.limbers.bastion.director.BattleDirector
import dev.limbers.bastion.debug.Bench
import dev.limbers.bastion.debug.FieldLab
import dev.limbers.bastion.debug.DebugView
import dev.limbers.bastion.command.BastionCommands
import dev.limbers.bastion.game.SiegeGames
import dev.limbers.bastion.game.OrderItems
import dev.limbers.bastion.map.BastionMaps
import dev.limbers.bastion.unit.Archery
import dev.limbers.bastion.unit.BastionEntities
import dev.limbers.bastion.unit.BlastRing
import dev.limbers.bastion.world.BastionBlocks
import net.fabricmc.api.ModInitializer
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory

/** Punto de entrada común (servidor y cliente). */
object Bastion : ModInitializer {
	const val MOD_ID: String = "bastion"

	/** Todo lo que escribe el mod lleva el prefijo «[bastion]», para poder contar líneas en el log. */
	val LOGGER = LoggerFactory.getLogger(MOD_ID)

	override fun onInitialize() {
		BastionBlocks.initialize()
		BastionEntities.initialize()
		BlastRing.register()
		Archery.register()
		BastionMaps.register()
		BastionCommands.register()
		BattleDirector.register()
		SiegeGames.register()
		OrderItems.register()
		Bench.register()
		FieldLab.register()
		DebugView.register()
		LOGGER.info("[bastion] Cargado")
	}

	fun id(path: String): Identifier = Identifier.fromNamespaceAndPath(MOD_ID, path)
}
