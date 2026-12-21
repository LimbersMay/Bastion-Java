package dev.limbers.bastion.unit.ai

import dev.limbers.bastion.core.unit.ArcherTiming
import dev.limbers.bastion.core.unit.Ranged
import dev.limbers.bastion.unit.ArcaneMagic
import dev.limbers.bastion.unit.SiegeUnit
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.phys.Vec3
import java.util.EnumSet

/**
 * Lanzar el proyectil arcano del mago invasor (`ArcaneBolt`), en uno de dos modos (docs/planes/muro-y-magos.md):
 *
 * - **Contra el muro**, mientras la puerta de su batalla siga cerrada (`Battle.sieging`): apunta al punto de mira de
 *   la partida (`GateWalls.aim`, que salta cada 3 s). A su alcance y con la línea libre de terreno, se para, carga y
 *   suelta, cada 2-3 s. No mira a las unidades: como en Bedrock, primero abre la puerta.
 * - **Contra las unidades**, con la puerta abierta (o sin muro): a quien le asigne el director, con la línea libre de
 *   bloques, cada 3-5 s.
 *
 * La carga y la espera son las del pirómano (`BoltCharge`). No persigue: sin tiro, avanzan las otras tareas (acercarse
 * a la puerta, seguir el campo de flujo).
 */
class MageBoltGoal(private val mage: SiegeUnit) : Goal() {
	/** La ficha de disparo, leída al usarla (el juego crea las tareas antes de que la criatura tenga su ficha). */
	private val ranged: Ranged get() = mage.unit.ranged ?: error("${mage.unit.id} no tiene ficha de disparo")

	private val charge = BoltCharge(mage)

	/** Sueltas, para las pruebas y el registro: en total y las que fueron contra el muro. */
	var shots = 0
		private set
	var wallShots = 0
		private set

	/** Último cálculo de la línea del proyectil: a qué (criatura o punto), en qué tick y si llegaba. */
	private var checkedAim: Any? = null
	private var checkedAt = 0
	private var clear = false

	init {
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK))
	}

	private val breached: Boolean get() = mage.battle?.let { it.breached && !it.atClosedGate(mage) } == true

	private val radiusSqr: Double get() = ranged.radius(breached).let { it * it }

	/** El punto del muro al que apunta ahora; nulo si no ataca el muro (o no queda muro que se vea desde fuera). */
	private fun wallSpot(): Vec3? {
		val battle = mage.battle ?: return null
		if (!battle.siegesWall(mage)) return null
		return battle.walls?.aim(mage.position(), battle.ticks)
	}

	/** Si la línea hacia `aim` está libre, mirándola como mucho cada [ArcherBowGoal.RECHECK_TICKS] con el mismo blanco. */
	private fun clearTo(aim: Any, check: () -> Boolean): Boolean {
		if (aim != checkedAim || mage.tickCount - checkedAt >= ArcherBowGoal.RECHECK_TICKS) {
			checkedAim = aim
			checkedAt = mage.tickCount
			clear = check()
		}
		return clear
	}

	private fun wallShot(spot: Vec3): Boolean {
		val walls = mage.battle?.walls ?: return false
		return mage.distanceToSqr(spot) <= radiusSqr && ArcaneMagic.canHitWall(mage, spot, walls)
	}

	private fun unitShot(target: LivingEntity): Boolean = target.isAlive && mage.distanceToSqr(target) <= radiusSqr && ArcaneMagic.canHit(mage, target)

	/** Tiene a qué disparar: el muro, mientras lo ataca; si no, su enemigo. */
	fun hasShot(): Boolean {
		if (mage.battle?.siegesWall(mage) == true) {
			val spot = wallSpot() ?: return false
			return clearTo(spot) { wallShot(spot) }
		}
		val target = mage.target ?: return false
		return clearTo(target) { unitShot(target) }
	}

	override fun canUse(): Boolean = hasShot()

	override fun canContinueToUse(): Boolean = hasShot()

	override fun requiresUpdateEveryTick(): Boolean = true

	override fun start() {
		mage.navigation.stop()
	}

	/** Sin tiro se cancela la carga; la espera desde la última suelta sigue corriendo. */
	override fun stop() = charge.cancel()

	override fun tick() {
		mage.navigation.stop()
		if (mage.battle?.siegesWall(mage) == true) {
			val spot = wallSpot() ?: return
			mage.lookControl.setLookAt(spot.x, spot.y, spot.z, 30f, 30f)
			if (!charge.tick(spot)) return
			// Al soltar se mira otra vez, sin la caché.
			if (!wallShot(spot)) return recheck()
			ArcaneMagic.shootAt(mage, spot) ?: return
			wallShots++
			released(atWall = true)
			return
		}
		val target = mage.target ?: return
		mage.lookControl.setLookAt(target, 30f, 30f)
		if (!charge.tick(target)) return
		if (!unitShot(target)) return recheck()
		ArcaneMagic.shoot(mage, target) ?: return
		released(atWall = false)
	}

	/** Al ir a soltar ya no había tiro: la próxima pregunta vuelve a mirar la línea. */
	private fun recheck() {
		clear = false
		checkedAt = mage.tickCount
	}

	/**
	 * Ha soltado. La espera sale de a qué disparó, no de si hay brecha: contra el muro, el intervalo normal de la ficha
	 * (2-3 s); contra una unidad, el de tras la brecha (3-5 s), también en un mapa sin muros o fuera de una batalla.
	 */
	private fun released(atWall: Boolean) {
		shots++
		charge.released(ArcherTiming.intervalTicks(ranged, mage.random.nextDouble(), breached = !atWall))
	}
}
