package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.entity.ability.Ability;
import enderman21.nullarmy.entity.ability.AbilityRegistry;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.ai.goal.Goal;

/** Тикает пассивные способности воина (щит, смена оружия): работают одновременно с боем и движением. */
public class PassiveAbilityGoal extends Goal {
	private final NullWarrior warrior;
	private final List<Ability> passives = new ArrayList<>();

	public PassiveAbilityGoal(NullWarrior warrior) {
		this.warrior = warrior;
		for (Ability ability : AbilityRegistry.create(warrior)) {
			if (ability.passive()) {
				passives.add(ability);
			}
		}
		this.setFlags(EnumSet.noneOf(Goal.Flag.class));
	}

	@Override
	public boolean canUse() {
		return !warrior.level().isClientSide();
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
		for (Ability ability : passives) {
			if (ability.usable()) {
				ability.passiveTick();
			}
		}
	}
}
