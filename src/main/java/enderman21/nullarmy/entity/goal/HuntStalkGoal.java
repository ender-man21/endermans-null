package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Скрытное сближение на охоте: пока отряд не пошёл в атаку, воин идёт к точке кольца вокруг жертвы (её задаёт HuntManager)
 * и смотрит на жертву. Цель не берёт, поэтому в ближний бой не вступает. Приоритет выше, чем у следования за владельцем.
 */
public class HuntStalkGoal extends Goal {
	private final NullWarrior warrior;
	private int repath;

	public HuntStalkGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		return this.warrior.getHuntTarget() != null && !this.warrior.isHuntAttack() && this.warrior.getStalkPos() != null;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public void start() {
		this.repath = 0;
	}

	@Override
	public void tick() {
		Player hunted = this.warrior.level().getPlayerByUUID(this.warrior.getHuntTarget());
		if (hunted != null) {
			this.warrior.getLookControl().setLookAt(hunted, 30.0F, 30.0F);
		}
		Vec3 p = this.warrior.getStalkPos();
		if (p != null && --this.repath <= 0) {
			this.repath = 8;
			this.warrior.getNavigation().moveTo(p.x, p.y, p.z, 1.0D);
		}
	}

	@Override
	public void stop() {
		this.warrior.getNavigation().stop();
	}
}
