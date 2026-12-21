package dev.limbers.bastion.unit

import dev.limbers.bastion.core.morale.Layer
import dev.limbers.bastion.core.orders.EscortMode
import dev.limbers.bastion.core.orders.Rescue
import dev.limbers.bastion.unit.ai.EscortGoal
import dev.limbers.bastion.core.unit.UnitDef
import dev.limbers.bastion.unit.ai.FallBackGoal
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

	/**
	 * Hasta dónde se ha replegado por la moral (docs/planes/moral.md): `FIELD` si sigue en su puesto. Lo pone y lo quita
	 * la partida (`game.DefenseLines`).
	 */
	var layer = Layer.FIELD

	/** Su puesto de antes de replegarse, al que vuelve en el descanso; nulo si no se ha replegado. */
	var homePost: BlockPos? = null

	/** El lugar del mapa que defiende (`MapDef.sites`, docs/planes/lugares.md): 0, la base principal. */
	var site = 0

	/** Su lugar de antes de retirarse a otro, al que vuelve en el descanso; nulo si sigue en el suyo. */
	var homeSite: Int? = null

	/** Cuánto se le deja para llegar al replegarse: más si va a otro lugar, según los pasos que haya. */
	var fallBackLimit = FallBackGoal.MAX_TICKS

	/** La casilla del patio o de la torre a la que corre al replegarse (`FallBackGoal`); nula si no corre. */
	var fallBackTo: BlockPos? = null

	/** Cuándo empezó a correr (su `tickCount`). */
	var fallBackStart = 0

	/**
	 * Sale a la caza con la orden de ataque del jugador (docs/planes/ordenes-y-cuerno.md): va a por el invasor más cercano
	 * al que se pueda llegar andando, esté donde esté. Lo pone y lo quita la partida (`game.AllyOrders`).
	 */
	var hunting = false

	/** Dónde espera en la salida mientras no hay a quién llegar (junto a la puerta, por dentro); nulo: en su puesto. */
	var huntSpot: BlockPos? = null

	/**
	 * El jugador al que escolta (el cuerno, docs/planes/ordenes-y-cuerno.md); nulo si no escolta. Lo pone y lo quita la
	 * partida (`game.HornEscorts`). Mientras escolta no obedece las órdenes generales ni se repliega.
	 */
	var escort: Player? = null

	/** Si va hacia su jugador o ya vigila a su lado (`Rescue.escortStep`). */
	var escortMode = EscortMode.ESCORT

	/**
	 * Lo que defiende: el jugador al que escolta, nada si sale a la caza (pelea donde sea) o su puesto. Los objetivos de
	 * los puestos (`GuardPostMeleeGoal`) pelean a [anchorRadius] de ahí.
	 */
	fun anchor(): BlockPos? = escort?.blockPosition() ?: if (hunting) null else post

	/**
	 * El escolta pelea con quien esté a 10 bloques de su jugador (Bedrock, `GUARD_RANGE`); el replegado, con el invasor
	 * que esté dentro del castillo, donde sea; si no, a su radio, o a [intruderRadius] si su objetivo es un monstruo del
	 * juego (docs/planes/intrusos.md).
	 */
	fun anchorRadius(): Double = when {
		escort != null -> Rescue.GUARD_RANGE
		chasesInCastle() -> Double.MAX_VALUE
		target.let { it != null && it !is SiegeUnit } -> intruderRadius()
		else -> postRadius
	}

	/**
	 * El replegado va a por un invasor que está dentro del castillo: lo sigue esté donde esté, mientras siga dentro
	 * (docs/planes/replegados-defienden-el-castillo.md). Si sale del castillo, vuelve el radio de su puesto.
	 */
	private fun chasesInCastle(): Boolean {
		val t = target as? Invader ?: return false
		val b = battle ?: return false
		// En el hueco de la brecha también: no se suelta al que un golpe devuelve al muro (`Battle.inBreach`).
		return layer != Layer.FIELD && site == 0 && (b.inCastle(t) || b.inBreach(t))
	}

	/**
	 * Hasta dónde de lo que defiende va a por un monstruo del juego dentro del castillo: 16 bloques de su puesto, la
	 * «Defensa» de Bedrock (con los invasores, su radio). El escolta, a 10 de su jugador.
	 */
	fun intruderRadius(): Double = if (escort != null) Rescue.GUARD_RANGE else maxOf(postRadius, INTRUDER_RADIUS)

	/**
	 * Un punto de paso antes de volver a su puesto; nulo si no hay. El replegado de la torre baja primero al patio en el
	 * descanso (`DefenseLines.recall`): desde los pisos de Stonehill, el buscador del juego tiraba por el camino de ronda
	 * hacia la puerta y acababa en un callejón sin salida sobre el pasaje (docs/planes/torre-por-pisos.md). Se borra al
	 * llegar, y también cuando otra tarea se lo lleva: el repliegue, la reparación del muro, la retirada o la caza.
	 */
	var via: BlockPos? = null

	/**
	 * A dónde vuelve cuando no pelea: el escolta, a ningún sitio (le sigue `EscortGoal`); con punto de paso, a él hasta
	 * llegar; en la salida, a su espera.
	 */
	private fun home(): BlockPos? {
		if (escort != null) return null
		via?.let { v ->
			if (distanceToSqr(v.x + 0.5, v.y.toDouble(), v.z + 0.5) > VIA_ARRIVED * VIA_ARRIVED) return v
			via = null
		}
		return if (hunting) huntSpot ?: post else post
	}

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
		// El repliegue y la salida no coinciden: quien corre al patio no sale con la guardia.
		goalSelector.addGoal(1, FallBackGoal(this))
		// En el descanso no hay invasores: la salida y la reparación no coinciden.
		goalSelector.addGoal(1, RepairWallGoal(this))
		goalSelector.addGoal(2, GuardPostMeleeGoal(this, { anchor() }) { anchorRadius() })
		goalSelector.addGoal(3, ReturnToPostGoal(this) { home() })
		goalSelector.addGoal(3, EscortGoal(this))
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

		/** Hasta dónde de su puesto va a por un monstruo del juego dentro del castillo (docs/planes/intrusos.md). */
		const val INTRUDER_RADIUS = 16.0

		/** A esta distancia del punto de paso ya ha pasado por él. */
		const val VIA_ARRIVED = 2.5

		/** Pelea con quien esté a 3 bloques o menos de su puesto. */
		const val POST_RADIUS = 3.0

		fun createAttributes(unit: UnitDef): AttributeSupplier.Builder = attributes(unit, followRange = 32.0)
	}
}
