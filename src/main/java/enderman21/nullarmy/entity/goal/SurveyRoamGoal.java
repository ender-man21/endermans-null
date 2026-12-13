package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Свободное движение командира в режиме Survey: он не держится в строю, а ходит вокруг владельца
 * (на расстоянии до surveyRoamRadius), а если рядом есть враги, выдвигается к ближайшему и наблюдает с 9-18 блоков,
 * отходя, если подпустил его слишком близко. Сам не атакует.
 */
public class SurveyRoamGoal extends Goal {
	private static final double OBSERVE_NEAR = 9.0;
	private static final double OBSERVE_FAR = 18.0;
	private static final double OBSERVE_POINT = 14.0;

	private final NullWarrior warrior;
	private int replan;
	private Vec3 wanderPoint;

	public SurveyRoamGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	private Player owner() {
		return warrior.getOwner() instanceof Player p ? p : null;
	}

	@Override
	public boolean canUse() {
		return warrior.isSurveying() && !warrior.isAirSurvey() && owner() != null;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public void start() {
		replan = 0;
		wanderPoint = null;
	}

	@Override
	public void stop() {
		warrior.getNavigation().stop();
	}

	@Override
	public void tick() {
		if (--replan > 0) {
			return;
		}
		replan = 15;
		Player owner = owner();
		if (owner == null || !(warrior.level() instanceof ServerLevel level)) {
			return;
		}
		LivingEntity foe = nearestFoe(level, owner);
		Vec3 goal = null;
		if (foe != null) {
			double dist = warrior.distanceTo(foe);
			if (dist > OBSERVE_FAR || dist < OBSERVE_NEAR) {
				Vec3 away = warrior.position().subtract(foe.position());
				if (away.horizontalDistanceSqr() < 0.01) {
					away = owner.position().subtract(foe.position());
				}
				Vec3 dir = new Vec3(away.x, 0.0, away.z).normalize();
				goal = foe.position().add(dir.scale(OBSERVE_POINT));
			}
		} else {
			if (wanderPoint == null || warrior.position().distanceToSqr(wanderPoint) < 9.0 || warrior.getRandom().nextInt(8) == 0) {
				double radius = Math.min(NullConfig.surveyRoamRadius, 24.0);
				double angle = warrior.getRandom().nextDouble() * Math.PI * 2.0;
				double r = 6.0 + warrior.getRandom().nextDouble() * (radius - 6.0);
				wanderPoint = owner.position().add(Math.cos(angle) * r, 0.0, Math.sin(angle) * r);
			}
			goal = wanderPoint;
		}
		if (goal == null) {
			warrior.getNavigation().stop();
			return;
		}
		// Не дальше roamRadius от владельца
		Vec3 fromOwner = goal.subtract(owner.position());
		double leash = NullConfig.surveyRoamRadius;
		if (fromOwner.horizontalDistance() > leash) {
			Vec3 flat = new Vec3(fromOwner.x, 0.0, fromOwner.z).normalize().scale(leash);
			goal = owner.position().add(flat.x, 0.0, flat.z);
		}
		int gx = (int) Math.floor(goal.x);
		int gz = (int) Math.floor(goal.z);
		int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
		warrior.getNavigation().moveTo(goal.x, gy, goal.z, 1.15D);
	}

	private LivingEntity nearestFoe(ServerLevel level, Player owner) {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				owner.getBoundingBox().inflate(NullConfig.surveyRange), x -> isFoe(x, owner))) {
			double d = warrior.distanceToSqr(e);
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	private boolean isFoe(LivingEntity e, Player owner) {
		if (!e.isAlive() || e == owner || e instanceof NullWarrior) {
			return false;
		}
		if (e instanceof Player other) {
			return !other.isSpectator();
		}
		return e instanceof Enemy;
	}
}
