package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Выбор оружия Джамато: меч по умолчанию, топор, пока цель держит щит (ванильный топор отключает щит на 5 секунд). */
public class BossArmsGoal extends Goal {
	private final NullWarrior boss;
	private long axeUntil;

	public BossArmsGoal(NullWarrior boss) {
		this.boss = boss;
		this.setFlags(EnumSet.noneOf(Goal.Flag.class));
	}

	@Override
	public boolean canUse() {
		return boss.isBoss() && !boss.bossCombo;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		if (boss.bossCombo) {
			return;
		}
		long now = boss.level().getGameTime();
		LivingEntity target = boss.getTarget();
		if (target != null && target.isBlocking() && boss.distanceToSqr(target) < 36.0) {
			axeUntil = now + 50L;
		}
		Item want = now < axeUntil ? Items.NETHERITE_AXE : Items.NETHERITE_SWORD;
		if (!boss.getMainHandItem().is(want)) {
			NullGear.giveBossWeapon(boss, now < axeUntil ? 1 : 0);
		}
	}
}
