package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.core.unit.WaterStuck
import dev.limbers.bastion.unit.ai.AssaultGoal
import dev.limbers.bastion.unit.ai.BoatGoal
import dev.limbers.bastion.unit.ai.FlowFieldGoal
import net.minecraft.core.BlockPos
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3

/**
 * Invasor cuerpo a cuerpo (de momento, el soldado invasor de `Units`).
 *
 * Lleva su arma y, si se le dan, escaleras de mano. Con `AssaultGoal` va hacia su objetivo por la ruta que él
 * mismo planea: camina, pica o pone escaleras, con su hacha o sus escaleras en la mano. En una batalla grande sigue
 * el campo de flujo de la batalla (`FlowFieldGoal`) y pelea con quien le asigne el director.
 */
open class Invader(type: EntityType<out Invader>, level: Level, unit: UnitDef) : SiegeUnit(type, level, unit) {
	/** Escaleras de mano que lleva. Cada una que coloca se gasta: no hay escaleras infinitas. */
	var ladders: Int = 0

	/** Adónde ir si no tiene a nadie a quien atacar (por ejemplo, el otro lado del muro). */
	var destination: Vec3? = null

	/**
	 * Dónde puede picar al planear su ruta; nulo, en cualquier sitio (las escenas de prueba). En una partida, solo los
	 * muros de la puerta y las zonas de asedio del mapa: no abre túneles en la ladera ni rompe el puente.
	 */
	var digArea: ((Int, Int, Int) -> Boolean)? = null

	/**
	 * Hasta este tick (de la criatura) no sigue el campo de los que llevan escaleras: no ha sabido dar el paso que le
	 * pedía (no le alcanzan los tramos, o el mundo ha cambiado). Mientras, sigue el de los soldados (`Battle.flowFor`),
	 * usando las escaleras que queden puestas; luego lo vuelve a intentar.
	 */
	var ladderFieldOffUntil = 0

	val ladderFieldFailed: Boolean get() = tickCount < ladderFieldOffUntil

	/**
	 * El bloque que está picando o que va a picar el primero en su ruta (`AssaultGoal`). Los demás lo miran para no
	 * amontonarse en el mismo bloque: quien llega y lo encuentra cogido abre otra columna del muro.
	 */
	var digClaim: BlockPos? = null

	/**
	 * Cruza el agua en barco (docs/planes/barcos.md). El cuerpo a cuerpo lleva el suyo, que se gasta al ponerlo en el agua;
	 * el arquero y el mago van de pasajeros en el de un soldado (docs/planes/pasajeros.md).
	 */
	var boat: Boolean = false

	/** Ha embarcado alguna vez: sigue el campo de los barcos aunque ya no lleve el suyo (`Battle.flowFor`). */
	var rowed: Boolean = false

	/** Contadores para las pruebas y el registro: lo que ha hecho él, no el juego. */
	var laddersPlaced: Int = 0
	var blocksBroken: Int = 0
	var boatsPlaced: Int = 0

	/** Si está atascado en el agua y cuánto lleva en ella (`ShoreEscapeGoal` y la red de seguridad de la oleada). */
	val water = WaterStuck()

	/**
	 * Atrapado en el agua: atascado y sin salidas que probar (para `WaveStall`). El soldado no tiene `ShoreEscapeGoal`:
	 * le basta con estar atascado.
	 */
	open val trapped: Boolean get() = water.stuck

	/** Si lleva escaleras, para el cliente (el haz a la espalda). */
	override val carriesLadders: Boolean get() = entityData.get(CARRIES_LADDERS)

	override fun defineSynchedData(entityData: SynchedEntityData.Builder) {
		super.defineSynchedData(entityData)
		entityData.define(CARRIES_LADDERS, false)
	}

	override fun aiStep() {
		super.aiStep()
		// Solo se manda si cambia.
		if (!level().isClientSide) entityData.set(CARRIES_LADDERS, ladders > 0)
		// Un salto desde el agua (al flotar o al intentar subir a la orilla) sigue contando como agua hasta que pisa suelo.
		if (!level().isClientSide) water.update(x, z, isInWater || water.waterTicks > 0 && !onGround())
	}

	/**
	 * Tiene con quién pelear cuerpo a cuerpo. En una batalla, solo quien ve: si su enemigo queda detrás de un muro, no
	 * se queda empujando la pared hacia él; sigue el campo de flujo, que le lleva a picarla o a rodearla.
	 */
	fun canFight(): Boolean {
		val enemy = target ?: return false
		return enemy.isAlive && (battle == null || sensing.hasLineOfSight(enemy))
	}

	fun holdLadders() = setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.LADDER, ladders.coerceIn(1, 64)))

	/**
	 * Su `AssaultGoal`, para ver su ruta en el juego. `lateinit` sin valor inicial a propósito: `registerGoals` se
	 * llama desde el constructor del juego, antes que los de esta clase, y un valor inicial lo borraría.
	 */
	lateinit var assault: AssaultGoal
		private set

	/** Si tiene `AssaultGoal` (los arqueros no la tienen: no pican ni ponen escaleras). */
	val hasAssault: Boolean get() = ::assault.isInitialized

	/** Su `BoatGoal`, si rema. `lateinit` por lo mismo que [assault]. */
	lateinit var rowing: BoatGoal
		private set

	/** Embarcar y remar (`BoatGoal`): lo llama `registerGoals` de cada clase de invasor. */
	protected fun addBoatGoals() {
		rowing = BoatGoal(this)
		goalSelector.addGoal(0, rowing)
		goalSelector.addGoal(0, rowing.aboard)
	}

	/** Va a embarcar en la orilla: el barco que espera a zarpar cuenta con él. */
	val boarding: Boolean get() = ::rowing.isInitialized && rowing.boarding

	override fun registerGoals() {
		assault = AssaultGoal(this)
		goalSelector.addGoal(0, FloatGoal(this))
		addBoatGoals()
		goalSelector.addGoal(1, assault)
		goalSelector.addGoal(2, object : MeleeAttackGoal(this, 1.0, true) {
			override fun canUse() = canFight() && super.canUse()
			override fun canContinueToUse() = canFight() && super.canContinueToUse()
		})
		goalSelector.addGoal(3, FlowFieldGoal(this) { canFight() })
		goalSelector.addGoal(8, RandomLookAroundGoal(this))
		targetSelector.addGoal(1, HurtByTargetGoal(this))
		// En una batalla el enemigo lo asigna el director; fuera de ella, lo busca él.
		targetSelector.addGoal(2, object : NearestAttackableTargetGoal<Defender>(this, Defender::class.java, false) {
			override fun canUse() = battle == null && super.canUse()
		})
	}

	companion object {
		private val CARRIES_LADDERS: EntityDataAccessor<Boolean> = SynchedEntityData.defineId(Invader::class.java, EntityDataSerializers.BOOLEAN)

		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = 48.0)
	}
}
