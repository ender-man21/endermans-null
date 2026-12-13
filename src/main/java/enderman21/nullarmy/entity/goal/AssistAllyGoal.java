package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Общее агро армии. Воин без цели помогает своим: берёт обидчика (его самого, владельца или соседа по армии)
 * либо цель соседа. Из нескольких целей выбирает ту, на которую назначено меньше всего своих, потому что армия
 * не сбегается на одного. Здесь же держится и сбрасывается цель: мёртвая, ушедшая слишком далеко
 * или давно не видимая цель отбрасывается, и воин сразу берёт следующую.
 */
public class AssistAllyGoal extends Goal {
	/** Сколько тиков после удара обидчик ещё считается угрозой (как у ванильной памяти об ударе). */
	private static final int THREAT_MEMORY = 100;
	/** Сколько тиков цель может быть вне видимости, прежде чем её бросают (если она дальше UNSEEN_MIN_DIST). */
	private static final int UNSEEN_LIMIT = 200;
	private static final double UNSEEN_MIN_DIST = 12.0;
	/** Дальше этого расстояния цель бросается в любом случае. */
	private static final double DROP_RANGE = 48.0;
	private static final int PERIOD = 8;

	private final NullWarrior warrior;
	private int cooldown = 0;
	private int unseenTicks = 0;
	private LivingEntity found;

	public AssistAllyGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.TARGET));
	}

	@Override
	public boolean canUse() {
		if (!warrior.takesPartInGroupAggro()) {
			return false;
		}
		if (--cooldown > 0) {
			return false;
		}
		cooldown = PERIOD;
		keepOrDropTarget();
		if (warrior.getTarget() != null) {
			return false;
		}
		found = pick();
		return found != null;
	}

	@Override
	public boolean canContinueToUse() {
		return false;
	}

	@Override
	public void start() {
		warrior.setTarget(found);
		unseenTicks = 0;
		found = null;
	}

	/** Мёртвая, недосягаемая или слишком давно потерянная из вида цель сбрасывается, чтобы воин мог взять следующую. */
	private void keepOrDropTarget() {
		LivingEntity target = warrior.getTarget();
		if (target == null) {
			unseenTicks = 0;
			return;
		}
		double dist = warrior.distanceTo(target);
		if (!target.isAlive() || target.isRemoved() || target.level() != warrior.level()
				|| !warrior.canAttack(target) || dist > DROP_RANGE) {
			warrior.setTarget(null);
			unseenTicks = 0;
			return;
		}
		if (warrior.hasLineOfSight(target)) {
			unseenTicks = 0;
		} else {
			unseenTicks += PERIOD;
			if (unseenTicks > UNSEEN_LIMIT && dist > UNSEEN_MIN_DIST) {
				warrior.setTarget(null);
				unseenTicks = 0;
			}
		}
	}

	private boolean recentlyHurtBy(LivingEntity victim, LivingEntity attacker) {
		return attacker != null && victim.tickCount - victim.getLastHurtByMobTimestamp() <= THREAT_MEMORY;
	}

	private LivingEntity pick() {
		double range = NullConfig.assistRange;
		AABB box = warrior.getBoundingBox().inflate(range);
		List<NullWarrior> allies = new ArrayList<>();
		for (NullWarrior a : warrior.level().getEntitiesOfClass(NullWarrior.class, box)) {
			if (a != warrior && a.isAlive() && warrior.sameArmy(a)) {
				allies.add(a);
			}
		}

		// Кандидаты: обидчики (достаточно факта удара) и цели соседей (только настоящие враги)
		Map<LivingEntity, Boolean> candidates = new IdentityHashMap<>();
		LivingEntity self = warrior.getLastHurtByMob();
		if (recentlyHurtBy(warrior, self)) {
			candidates.put(self, true);
		}
		Player owner = warrior.getOwner();
		if (owner != null && warrior.distanceToSqr(owner) <= range * range) {
			LivingEntity ownerFoe = owner.getLastHurtByMob();
			if (recentlyHurtBy(owner, ownerFoe)) {
				candidates.put(ownerFoe, true);
			}
		}
		Map<LivingEntity, Integer> counts = new IdentityHashMap<>();
		for (NullWarrior a : allies) {
			LivingEntity attacker = a.getLastHurtByMob();
			if (recentlyHurtBy(a, attacker)) {
				candidates.put(attacker, true);
			}
			LivingEntity theirs = a.getTarget();
			if (theirs != null) {
				counts.merge(theirs, 1, Integer::sum);
				if (!candidates.containsKey(theirs) && (theirs instanceof Enemy || theirs instanceof Player)
						&& !(theirs instanceof TamableAnimal pet && pet.isTame())) {
					candidates.put(theirs, false);
				}
			}
		}

		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity c : candidates.keySet()) {
			if (!usable(c, range)) {
				continue;
			}
			// Меньше всего назначенных своих, потом ближайший; обидчик слегка предпочтительнее
			double score = counts.getOrDefault(c, 0) * 100.0 + warrior.distanceTo(c) - (candidates.get(c) ? 5.0 : 0.0);
			if (score < bestScore) {
				bestScore = score;
				best = c;
			}
		}
		return best;
	}

	private boolean usable(LivingEntity c, double range) {
		return c != warrior && c.isAlive() && !c.isRemoved() && !c.isSpectator() && c.level() == warrior.level()
				&& warrior.distanceToSqr(c) <= range * range
				&& warrior.canAttack(c)
				&& NullMeleeGoal.canEngage(warrior, c);
	}
}
