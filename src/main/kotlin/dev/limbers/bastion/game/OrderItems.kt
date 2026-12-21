package dev.limbers.bastion.game

import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Instruments
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.InstrumentComponent
import net.minecraft.world.item.component.ItemLore

/**
 * Los objetos con los que el jugador manda (docs/planes/ordenes-y-cuerno.md), los de Bedrock (`loadout.ts`): la pluma de
 * la retirada, la vara de blaze del ataque y el cuerno de cabra del rescate. Llevan una marca propia en sus datos: una
 * pluma cualquiera no da órdenes.
 */
object OrderItems {
	/** Qué hace cada objeto. */
	enum class Kind(val tag: String) { RETREAT("retreat"), SORTIE("sortie"), HORN("horn") }

	/** La clave de la marca en los datos del objeto. */
	private const val KEY = "bastion_order"

	/** El objeto de esa orden, con su nombre, su descripción y la marca. El cuerno, el de cabra «Meditación» del juego. */
	fun create(kind: Kind, level: ServerLevel): ItemStack {
		val (stack, name, lore) = when (kind) {
			Kind.RETREAT -> Triple(ItemStack(Items.FEATHER), "§eOrden: retirada", "§7Úsala para que los aliados corran a sus puestos")
			Kind.SORTIE -> Triple(ItemStack(Items.BLAZE_ROD), "§cOrden: al ataque", "§7Úsala para que los aliados salgan a buscar al enemigo")
			Kind.HORN -> Triple(ItemStack(Items.GOAT_HORN), "§6Cuerno de rescate",
				"§7Tócalo y 4 aliados te escoltan hasta el fin de la oleada (una vez por minuto). Agachado, los despides")
		}
		if (kind == Kind.HORN) {
			val ponder = level.registryAccess().lookupOrThrow(Registries.INSTRUMENT).getOrThrow(Instruments.PONDER_GOAT_HORN)
			stack.set(DataComponents.INSTRUMENT, InstrumentComponent(ponder))
		}
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name))
		stack.set(DataComponents.LORE, ItemLore(listOf(Component.literal(lore))))
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().also { it.putString(KEY, kind.tag) }))
		return stack
	}

	/** Qué orden da ese objeto; nula si no es de los nuestros. */
	fun kindOf(stack: ItemStack): Kind? {
		val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr(KEY, "") ?: return null
		return Kind.entries.firstOrNull { it.tag == tag }
	}

	/**
	 * Le quita al jugador los objetos de las órdenes (al morir, antes de que se caigan al suelo: al reaparecer se le dan
	 * otra vez, `SiegeGames`). Devuelve cuántos.
	 */
	fun strip(player: Player): Int {
		var removed = 0
		for (i in 0 until player.inventory.containerSize) if (kindOf(player.inventory.getItem(i)) != null) {
			player.inventory.setItem(i, ItemStack.EMPTY)
			removed++
		}
		return removed
	}

	/** Da al jugador los objetos que aún no lleva, sin tocar el resto del inventario. Devuelve cuántos. */
	fun give(player: Player, level: ServerLevel): Int {
		val carried = HashSet<Kind>()
		for (i in 0 until player.inventory.containerSize) kindOf(player.inventory.getItem(i))?.let { carried.add(it) }
		var given = 0
		for (kind in Kind.entries) {
			if (kind in carried) continue
			if (player.inventory.add(create(kind, level))) given++
		}
		return given
	}

	/**
	 * Al usar uno de los objetos en el nivel de una partida, se da la orden (o se toca el cuerno). Solo en el servidor. La
	 * pluma y la vara no hacen nada más; el cuerno sigue sonando como el del juego.
	 */
	fun register() {
		UseItemCallback.EVENT.register { player, world, hand ->
			val level = world as? ServerLevel ?: return@register InteractionResult.PASS
			val kind = kindOf(player.getItemInHand(hand)) ?: return@register InteractionResult.PASS
			// Una pulsación prueba las dos manos: si la derecha ya lleva uno de los objetos, la izquierda no da otra orden.
			if (hand == InteractionHand.OFF_HAND && kindOf(player.mainHandItem) != null) return@register InteractionResult.PASS
			val game = SiegeGames.inLevel(level)
			if (game == null) {
				player.sendSystemMessage(Component.literal("§7Las órdenes solo funcionan durante un asedio."))
				return@register InteractionResult.PASS
			}
			when (kind) {
				Kind.RETREAT, Kind.SORTIE -> {
					game.order(kind, player)
					InteractionResult.SUCCESS
				}
				Kind.HORN -> {
					game.horn(player)
					InteractionResult.PASS
				}
			}
		}
	}
}
