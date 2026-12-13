package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;

/** Режимы GUARD (пост NPC, радиус около 8 блоков) и REST (склад, личный радиус воина 10-30 блоков): бродят вокруг точки и издалека возвращаются к ней. */
public class GuardPointGoal extends Goal {
	private static final double GUARD_RADIUS = 8.0;

	private final NullWarrior warrior;
	private final double speed;

	public GuardPointGoal(NullWarrior warrior, double speed) {
		this.warrior = warrior;
		this.speed = speed;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	private boolean active() {
		NullWarrior.Mode mode = warrior.getMode();
		return mode == NullWarrior.Mode.GUARD || mode == NullWarrior.Mode.REST;
	}

	private double radius() {
		return warrior.getMode() == NullWarrior.Mode.REST ? warrior.restRadius() : GUARD_RADIUS;
	}

	@Override
	public boolean canUse() {
		BlockPos pos = warrior.getGuardPos();
		if (!active() || pos == null || !warrior.getNavigation().isDone()) {
			return false;
		}
		double radius = radius();
		boolean far = pos.distToCenterSqr(warrior.position()) > (radius + 2.0) * (radius + 2.0);
		return far || warrior.getRandom().nextInt(50) == 0;
	}

	@Override
	public boolean canContinueToUse() {
		return active() && !warrior.getNavigation().isDone();
	}

	@Override
	public void start() {
		BlockPos pos = warrior.getGuardPos();
		if (pos == null) {
			return;
		}
		double radius = radius();
		double x = pos.getX() + 0.5 + (warrior.getRandom().nextDouble() * 2.0 - 1.0) * radius;
		double z = pos.getZ() + 0.5 + (warrior.getRandom().nextDouble() * 2.0 - 1.0) * radius;
		warrior.getNavigation().moveTo(x, pos.getY(), z, speed * 0.8);
	}

	@Override
	public void stop() {
		warrior.getNavigation().stop();
	}
}
