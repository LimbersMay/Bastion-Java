package dev.limbers.bastion.unit

import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.GuardPostMeleeGoal
import dev.limbers.bastion.unit.ai.RepairWallGoal
import dev.limbers.bastion.unit.ai.WallRepairJob
import dev.limbers.bastion.unit.ai.ReturnToPostGoal
import dev.limbers.bastion.unit.ai.SortieGoal
import net.minecraft.world.entity.LivingEntity
import net.minecraft.core.BlockPos
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.goal.FloatGoal
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level

/**
 * Defensor aliado cuerpo a cuerpo (el soldado y el guerrero aliados de `Units`): aguanta en su puesto (`post`), pelea
 * con quien llegue a él y, si no es guerrero, sale con la guardia a por los tiradores (`GuardSortie`).
 */
open class Defender(type: EntityType<out Defender>, level: Level, unit: UnitDef) : SiegeUnit(type, level, unit) {
	/** Su puesto: pelea con quien llegue a él y vuelve a él. Nulo: pelea donde sea. */
	var post: BlockPos? = null

	/** Hasta dónde del puesto sale a pelear. */
	var postRadius: Double = POST_RADIUS

	/** Si sale a perseguir tiradores (`GuardSortie`). El guerrero no: aguanta la brecha. */
	var sallies = true

	/** El tirador a por el que ha salido (`GuardSortie`); nulo si está en su puesto. Lo pone y lo quita el director. */
	var sortieTarget: LivingEntity? = null

	/**
	 * La reparación del muro en la que trabaja en este descanso (docs/planes/reparar-muro.md); nula si no repara. La pone
	 * y la quita la partida: al empezar el descanso y al empezar la oleada.
	 */
	var repair: WallRepairJob? = null

	/** Bloques del muro que le quedan en el montón (64 al empezar cada descanso, la decisión de Limbers). */
	var planks = 0

	/** El bloque que va a poner: los demás no lo cogen. */
	var repairClaim: BlockPos? = null

	/** Lleva el montón para reparar (el haz de tablones y el martillo del modelo). */
	override val carriesPlanks: Boolean get() = entityData.get(CARRIES_PLANKS)

	override fun defineSynchedData(entityData: SynchedEntityData.Builder) {
		super.defineSynchedData(entityData)
		entityData.define(CARRIES_PLANKS, false)
	}

	override fun aiStep() {
		super.aiStep()
		// Solo se manda si cambia.
		if (!level().isClientSide) entityData.set(CARRIES_PLANKS, repair != null && planks > 0)
	}

	override fun registerGoals() {
		goalSelector.addGoal(0, FloatGoal(this))
		goalSelector.addGoal(1, SortieGoal(this))
		// En el descanso no hay invasores: la salida y la reparación no coinciden.
		goalSelector.addGoal(1, RepairWallGoal(this))
		goalSelector.addGoal(2, GuardPostMeleeGoal(this, { post }) { postRadius })
		goalSelector.addGoal(3, ReturnToPostGoal(this) { post })
		goalSelector.addGoal(7, LookAtPlayerGoal(this, Player::class.java, 8f))
		goalSelector.addGoal(8, RandomLookAroundGoal(this))
		targetSelector.addGoal(1, HurtByTargetGoal(this))
		// En una batalla el enemigo lo asigna el director; fuera de ella, lo busca él.
		targetSelector.addGoal(2, object : NearestAttackableTargetGoal<Invader>(this, Invader::class.java, false) {
			override fun canUse() = battle == null && super.canUse()
		})
	}

	companion object {
		private val CARRIES_PLANKS: EntityDataAccessor<Boolean> = SynchedEntityData.defineId(Defender::class.java, EntityDataSerializers.BOOLEAN)

		/** Pelea con quien esté a 3 bloques o menos de su puesto. */
		const val POST_RADIUS = 3.0

		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = 32.0)
	}
}
