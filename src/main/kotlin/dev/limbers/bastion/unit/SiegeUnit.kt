package dev.limbers.bastion.unit

import com.geckolib.animatable.GeoEntity
import com.geckolib.animatable.instance.AnimatableInstanceCache
import com.geckolib.animatable.manager.AnimatableManager
import com.geckolib.animation.AnimationController
import com.geckolib.animation.RawAnimation
import com.geckolib.animation.`object`.PlayState
import com.geckolib.util.GeckoLibUtil
import dev.limbers.bastion.Bastion
import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.core.unit.Variation
import dev.limbers.bastion.director.Battle
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.PathfinderMob
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.vehicle.boat.AbstractBoat
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemAttributeModifiers
import net.minecraft.world.item.component.SwingAnimation
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.DoorBlock
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import kotlin.math.floor

/**
 * Base de las unidades del asedio: modelo humanoide del juego con una skin elegida al azar al nacer, y las cifras de
 * su ficha (`unit`, de `core.unit.Units`).
 *
 * - **Vida:** la de la ficha ±10 % al nacer (`Variation`). Se guarda con la entidad.
 * - **Golpe:** el de la ficha (con el arma incluida) ±10 % en cada golpe.
 * - **Arma:** la de la ficha, en la mano.
 *
 * Es un `PathfinderMob` y no un `Monster`: no arde al sol ni desaparece en pacífico.
 *
 * Todas tienen modelo propio (GeckoLib, `tools/modelos`) y se animan con los controladores de aquí: andar, trepar,
 * apuntar (el arco, la carga del pirómano), el golpe (con el arma, al picar, al soltar la bola) y, si las lleva, las
 * escaleras. El mago tiene los suyos.
 */
abstract class SiegeUnit(type: EntityType<out SiegeUnit>, level: Level, val unit: UnitDef) : PathfinderMob(type, level), GeoEntity {
	private val animations: AnimatableInstanceCache = GeckoLibUtil.createInstanceCache(this)

	/** El arma de la ficha. Los invasores la guardan mientras llevan una escalera en la mano. */
	val weapon: ItemStack = ItemStack(weaponItem(unit))

	init {
		if (!level.isClientSide) {
			entityData.set(SKIN, random.nextInt(unit.skins))
			getAttribute(Attributes.MAX_HEALTH)!!.baseValue = Variation.roll(unit.health, random.nextDouble())
			health = maxHealth
			// El juego suma el arma de la mano al golpe de cualquier criatura: de base, la ficha menos el arma. Se
			// calcula aquí y no al registrar porque al arrancar el mod los objetos aún no tienen sus datos.
			getAttribute(Attributes.ATTACK_DAMAGE)!!.baseValue = (unit.damage - weaponBonus(weapon.item)).coerceAtLeast(0.0)
			// Las puertas de madera se abren (`openDoorAhead`): la navegación del juego cuenta con pasar por ellas.
			navigation.setCanOpenDoors(true)
		}
		setPersistenceRequired()
		holdWeapon()
	}

	/** La batalla en la que pelea, si la hay: entonces el director le asigna enemigo y sigue su campo de flujo. */
	var battle: Battle? = null

	/** Índice de la skin, para el cliente. */
	val skin: Int get() = entityData.get(SKIN)

	fun holdWeapon() = setItemSlot(EquipmentSlot.MAINHAND, weapon)

	/** Lleva escaleras de mano (a la espalda o en la mano): lo dibuja el modelo. Solo los invasores. */
	open val carriesLadders: Boolean get() = false

	/** Lleva el montón para reparar el muro: el haz de tablones y el martillo. Solo los defensores. */
	open val carriesPlanks: Boolean get() = false

	/** Carga sus disparos con `BoltCharge` (que marca `isAggressive` mientras carga): el modelo lo anima. */
	protected open val chargesShots: Boolean get() = false

	override fun getAnimatableInstanceCache(): AnimatableInstanceCache = animations

	override fun registerControllers(controllers: AnimatableManager.ControllerRegistrar) {
		controllers.add(AnimationController<SiegeUnit>("base", 3) {
			it.setAndContinue(if (isPassenger) SIT else if (onClimbable() && !onGround()) CLIMB else if (it.isMoving) WALK else IDLE)
		})
		// El equipo que se ve a ratos: las escaleras (en la mano al ponerlas, el juego manda al cliente lo que lleva en la
		// mano, o a la espalda) y el haz de tablones y el martillo de quien repara el muro.
		controllers.add(AnimationController<SiegeUnit>("gear") {
			when {
				mainHandItem.`is`(Items.LADDER) -> it.setAndContinue(LADDER_HOLD)
				carriesLadders -> it.setAndContinue(LADDER_PACK)
				carriesPlanks -> it.setAndContinue(REPAIR)
				else -> PlayState.STOP
			}
		})
		// Apuntar: tensar el arco (el juego manda al cliente que lo está usando) o cargar la bola. Los cuerpo a cuerpo
		// también marcan `isAggressive` al pelear, por eso la carga solo cuenta en quien carga.
		controllers.add(AnimationController<SiegeUnit>("aim") {
			when {
				isUsingItem -> it.setAndContinue(DRAW)
				chargesShots && isAggressive -> it.setAndContinue(CHARGE)
				else -> PlayState.STOP
			}
		})
		// El último: el golpe pisa a lo demás mientras dura.
		controllers.add(AnimationController<SiegeUnit>(ACTION) { PlayState.STOP }.triggerableAnim(SWING, SWING_ANIM))
	}

	/**
	 * El golpe del juego (al pelear, al picar, al poner una escalera): en el servidor, además, la animación del modelo,
	 * que GeckoLib manda a los clientes.
	 */
	override fun swing(hand: InteractionHand, animation: SwingAnimation, updateSelf: Boolean): Boolean {
		val swung = super.swing(hand, animation, updateSelf)
		if (!level().isClientSide) animateSwing()
		return swung
	}

	protected open fun animateSwing() = triggerAnim(ACTION, SWING)

	override fun aiStep() {
		super.aiStep()
		if (!level().isClientSide && tickCount % DOOR_CHECK_TICKS == 0) openDoorAhead()
	}

	/**
	 * No se sube sola a ningún barco. El barco del juego sube a cualquier criatura que choca con él; un invasor solo
	 * embarca cuando su ruta lo pide (`BoatGoal`, que sube sin pasar por aquí), y un aliado no embarca nunca.
	 */
	override fun canRide(vehicle: Entity): Boolean = vehicle !is AbstractBoat && super.canRide(vehicle)

	/**
	 * Abre ella misma la puerta de madera cerrada contra la que va, como un jugador (el brazo y el sonido del juego). Las
	 * de hierro no: esas solo se abren con un mecanismo. En Bedrock, aliados e invasores abrían puertas (v0.1.21); en
	 * Stonehill, la sala de la torre, el último reducto del repliegue (docs/planes/moral.md), tiene una. El campo de flujo
	 * y el buscador de rutas cuentan las puertas de madera como paso (`LevelCells`). Solo si se mueve o choca: quien
	 * espera en su puesto junto a una puerta no la abre. La deja abierta.
	 */
	private fun openDoorAhead() {
		val motion = deltaMovement
		if (motion.x * motion.x + motion.z * motion.z < MOVING_SQR && !horizontalCollision) return
		val box = boundingBox.inflate(DOOR_REACH, 0.0, DOOR_REACH)
		val y = floor(box.minY + 0.01).toInt()
		for (pos in BlockPos.betweenClosed(floor(box.minX).toInt(), y, floor(box.minZ).toInt(), floor(box.maxX).toInt(), y + 1, floor(box.maxZ).toInt())) {
			val state = level().getBlockState(pos)
			val door = state.block as? DoorBlock ?: continue
			if (!DoorBlock.isWoodenDoor(state) || door.isOpen(state)) continue
			door.setOpen(this, level(), state, pos.immutable(), true)
			swingForAttack(InteractionHand.MAIN_HAND)
			return
		}
	}

	/**
	 * Caída máxima que acepta al buscar camino: 3, como `RoutePlanner`. El juego deja a una criatura con objetivo y
	 * mucha vida tirarse desde muy alto (con 60 de vida, hasta 43 bloques): el defensor saltaba del muro.
	 */
	override fun getMaxFallDistance(): Int = 3

	/** Cada golpe, el de la ficha ±10 %: se suma la diferencia solo durante este golpe. */
	override fun doHurtTarget(level: ServerLevel, target: Entity): Boolean {
		val attack = getAttribute(Attributes.ATTACK_DAMAGE) ?: return super.doHurtTarget(level, target)
		val delta = Variation.roll(unit.damage, random.nextDouble()) - unit.damage
		if (delta == 0.0) return super.doHurtTarget(level, target)
		attack.addTransientModifier(AttributeModifier(HIT_VARIATION, delta, AttributeModifier.Operation.ADD_VALUE))
		try {
			return super.doHurtTarget(level, target)
		} finally {
			attack.removeModifier(HIT_VARIATION)
		}
	}

	override fun defineSynchedData(entityData: SynchedEntityData.Builder) {
		super.defineSynchedData(entityData)
		entityData.define(SKIN, 0)
	}

	override fun addAdditionalSaveData(output: ValueOutput) {
		super.addAdditionalSaveData(output)
		output.putInt("Skin", skin)
	}

	override fun readAdditionalSaveData(input: ValueInput) {
		super.readAdditionalSaveData(input)
		entityData.set(SKIN, input.getIntOr("Skin", 0).coerceIn(0, unit.skins - 1))
	}

	companion object {
		private val SKIN: EntityDataAccessor<Int> = SynchedEntityData.defineId(SiegeUnit::class.java, EntityDataSerializers.INT)
		private val HIT_VARIATION: Identifier = Bastion.id("hit_variation")

		/** Cada cuánto mira si va contra una puerta, y a qué distancia de su caja. */
		private const val DOOR_CHECK_TICKS = 4
		private const val DOOR_REACH = 0.35

		/** Por debajo de este movimiento por tick (al cuadrado, en horizontal) está quieto. */
		private const val MOVING_SQR = 1.0e-4

		private const val ACTION = "action"
		private const val SWING = "swing"
		private val IDLE = RawAnimation.begin().thenLoop("misc.idle")
		private val WALK = RawAnimation.begin().thenLoop("move.walk")
		private val CLIMB = RawAnimation.begin().thenLoop("move.climb")

		/** Sentado en un barco (solo los invasores embarcan: las demás animaciones no la tienen). */
		private val SIT = RawAnimation.begin().thenLoop("misc.sit")
		private val LADDER_HOLD = RawAnimation.begin().thenLoop("misc.ladder_hold")
		private val LADDER_PACK = RawAnimation.begin().thenLoop("misc.ladder_pack")
		private val REPAIR = RawAnimation.begin().thenLoop("misc.repair")
		private val SWING_ANIM = RawAnimation.begin().thenPlay("attack.swing")
		private val DRAW = RawAnimation.begin().thenPlayAndHold("attack.draw")
		private val CHARGE = RawAnimation.begin().thenPlayAndHold("attack.charge")

		/** El objeto del arma de la ficha. Un id que no existe es un error de la ficha: se dice cuál. */
		fun weaponItem(unit: UnitDef): Item =
			BuiltInRegistries.ITEM.getOptional(Identifier.parse(unit.weapon)).orElseThrow { IllegalStateException("${unit.id}: no existe el arma ${unit.weapon}") }

		/** Lo que el arma suma al golpe de quien la lleva en la mano (hacha de hierro, 8; espada de hierro, 5). */
		fun weaponBonus(item: Item): Double =
			item.components().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()
				.filter { it.attribute() == Attributes.ATTACK_DAMAGE && it.slot().test(EquipmentSlot.MAINHAND) && it.modifier().operation() == AttributeModifier.Operation.ADD_VALUE }
				.sumOf { it.modifier().amount() }

		/** Atributos de la ficha. El golpe de base se corrige al nacer, restando el arma (ver `init`). */
		fun attributes(unit: UnitDef, followRange: Double): AttributeSupplier.Builder = createMobAttributes()
			.add(Attributes.MAX_HEALTH, unit.health)
			.add(Attributes.ATTACK_DAMAGE, unit.damage)
			.add(Attributes.MOVEMENT_SPEED, unit.speed)
			.add(Attributes.KNOCKBACK_RESISTANCE, unit.knockbackResistance)
			.add(Attributes.FOLLOW_RANGE, followRange)
	}
}
