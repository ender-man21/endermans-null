package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.ArmyRegistry;
import enderman21.nullarmy.BaseManager;
import enderman21.nullarmy.BuildManager;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.WorkPosts;
import enderman21.nullarmy.WorkStore;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;

/** Воин группы, назначенной на пост стройки, ставит блоки схемы, не сходя с места, если пост в пределах maxUnitBuildingRange. */
public class BuildGoal extends Goal {
	/** Дальше этого от поста воин стройку не замечает (блоков). */
	private static final double APPROACH = 192.0;

	private final NullWarrior warrior;
	private int walking;
	private WorkStore.Zone zone;
	private int timer;
	private int cooldown;

	public BuildGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	private boolean allowed() {
		if (!NullConfig.groupWork || !(warrior.level() instanceof ServerLevel)) {
			return false;
		}
		if (warrior.getTarget() != null || warrior.isCommander() || warrior.isWraith() || warrior.isBoss()
				|| warrior.isSurveying() || warrior.hasStasis() || warrior.getStealth() == 3 || warrior.getGroup() < 1) {
			return false;
		}
		NullWarrior.Mode mode = warrior.getMode();
		return mode == NullWarrior.Mode.FOLLOW || mode == NullWarrior.Mode.REST;
	}

	private boolean valid(ServerLevel level, WorkStore.Zone z) {
		String armyId = warrior.getArmyId();
		return z.job == WorkStore.JOB_BUILD && z.building && !armyId.isEmpty() && WorkStore.exists(z) && z.army.equals(armyId)
				&& z.hasGroup(warrior.getGroup()) && z.dim.equals(ArmyRegistry.dimKey(level)) && BaseManager.isHq(armyId)
				&& BaseManager.dimOf(armyId).equals(z.dim) && warrior.distanceToSqr(z.x + 0.5, z.y + 0.5, z.z + 0.5) <= APPROACH * APPROACH;
	}

	@Override
	public boolean canUse() {
		if (cooldown > 0) {
			cooldown--;
			return false;
		}
		if (!allowed() || warrior.tickCount % 20 != warrior.getId() % 20) {
			return false;
		}
		ServerLevel level = (ServerLevel) warrior.level();
		String armyId = warrior.getArmyId();
		if (armyId.isEmpty()) {
			return false;
		}
		for (WorkStore.Zone z : WorkStore.forGroup(armyId, warrior.getGroup())) {
			if (z.job == WorkStore.JOB_BUILD && z.building && level.hasChunkAt(z.pos())) {
				if (!WorkPosts.blockPresent(level, z)) {
					WorkStore.remove(z);
					continue;
				}
				if (valid(level, z) && BuildManager.hasWork(z)) {
					zone = z;
					return true;
				}
			}
		}
		cooldown = 60;
		return false;
	}

	@Override
	public boolean canContinueToUse() {
		return zone != null && allowed() && warrior.level() instanceof ServerLevel level && valid(level, zone);
	}

	@Override
	public void start() {
		timer = 0;
	}

	@Override
	public void tick() {
		ServerLevel level = (ServerLevel) warrior.level();
		net.minecraft.core.BlockPos target = BuildManager.nextTarget(zone);
		if (target == null) {
			zone.building = false;
			WorkStore.changed();
			zone = null;
			return;
		}
		double range = NullConfig.maxUnitBuildingRange;
		if (warrior.distanceToSqr(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5) > range * range * 0.64) {
			// Слишком далеко для постановки блока: подходим к месту стройки
			if (warrior.tickCount % 10 == 0) {
				warrior.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.1D);
			}
			if (++walking > 600) {
				walking = 0;
				cooldown = 200;
				zone = null;
			}
			return;
		}
		walking = 0;
		warrior.getNavigation().stop();
		if (++timer < NullConfig.buildIntervalTicks) {
			return;
		}
		timer = 0;
		int result = BuildManager.placeNext(level, warrior.getArmyId(), zone, warrior);
		if (result == BuildManager.FINISHED || result == BuildManager.NO_PLAN) {
			zone.building = false;
			WorkStore.changed();
			zone = null;
		} else if (result == BuildManager.WAITING) {
			cooldown = 80;
			zone = null;
		}
	}

	@Override
	public void stop() {
		zone = null;
	}
}
