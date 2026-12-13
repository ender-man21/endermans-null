package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.entity.ability.Ability;
import enderman21.nullarmy.entity.ability.AbilityRegistry;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Единственная цель, которая запускает способности воина: из подходящих (usable, не на кулдауне, utility > 0)
 * выбирает самую полезную и ведёт её до конца. Кулдаун каждой способности хранится здесь.
 */
public class AbilityGoal extends Goal {
	private final NullWarrior warrior;
	private final List<Ability> abilities;
	private final long[] readyAt;
	private Ability current;
	private int currentIndex = -1;
	private boolean finished;

	public AbilityGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.abilities = AbilityRegistry.create(warrior);
		this.readyAt = new long[abilities.size()];
		java.util.Arrays.fill(this.readyAt, -1L);
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		long now = warrior.level().getGameTime();
		int best = -1;
		float bestUtility = 0.0F;
		for (int i = 0; i < abilities.size(); i++) {
			Ability ability = abilities.get(i);
			if (ability.passive() || !ability.usable()) {
				continue;
			}
			if (readyAt[i] < 0L) {
				readyAt[i] = now + ability.initialDelay();
			}
			if (now < readyAt[i]) {
				continue;
			}
			float utility = ability.utility();
			if (utility > bestUtility) {
				bestUtility = utility;
				best = i;
			}
		}
		if (best < 0) {
			return false;
		}
		this.currentIndex = best;
		this.current = abilities.get(best);
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		return current != null && !finished && current.usable() && current.canContinue();
	}

	@Override
	public void start() {
		finished = false;
		current.start();
	}

	@Override
	public void tick() {
		if (current != null && current.tick()) {
			finished = true;
		}
	}

	@Override
	public void stop() {
		if (current != null) {
			current.stop();
			readyAt[currentIndex] = warrior.level().getGameTime() + current.cooldownAfter();
		}
		current = null;
		currentIndex = -1;
		finished = false;
	}
}
