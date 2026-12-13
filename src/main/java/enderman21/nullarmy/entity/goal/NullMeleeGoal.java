package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/** Обычная ближняя атака, но с учётом режима: HOLD и GUARD не уходят далеко за целью. */
public class NullMeleeGoal extends MeleeAttackGoal {
	private static final double HOLD_RANGE = 6.0;
	private static final double GUARD_RANGE = 20.0;

	private final NullWarrior warrior;

	public NullMeleeGoal(NullWarrior warrior, double speed) {
		super(warrior, speed, true);
		this.warrior = warrior;
	}

	@Override
	public boolean canUse() {
		return allowed() && super.canUse();
	}

	@Override
	public boolean canContinueToUse() {
		return allowed() && super.canContinueToUse();
	}

	/** Прыжок перед ударом: к моменту готовности удара воин уже падает, и удар выходит критическим. */
	@Override
	public void tick() {
		super.tick();
		LivingEntity target = warrior.getTarget();
		if (target != null && enderman21.nullarmy.NullConfig.critHits && warrior.onGround() && !warrior.isInWater()
				&& !warrior.isAirSurvey() && !warrior.isFallFlying() && !warrior.isPassenger()
				&& !warrior.getMainHandItem().is(net.minecraft.world.item.Items.MACE)
				&& warrior.ticksSinceMelee() >= 12 && warrior.distanceToSqr(target) <= 20.0) {
			warrior.getJumpControl().jump();
		}
	}

	private boolean allowed() {
		LivingEntity target = warrior.getTarget();
		return target != null && canEngage(warrior, target);
	}

	/** Может ли воин в своём режиме вообще драться с этой целью (HOLD и GUARD не уходят далеко за целью). */
	public static boolean canEngage(NullWarrior warrior, LivingEntity target) {
		return switch (warrior.getMode()) {
			case HOLD -> warrior.distanceToSqr(target) <= HOLD_RANGE * HOLD_RANGE;
			case GUARD, REST -> {
				BlockPos guard = warrior.getGuardPos();
				// у склада воин уходит за целью дальше своего радиуса бродяжничества не более чем на 15 блоков
				double range = warrior.getMode() == NullWarrior.Mode.REST ? warrior.restRadius() + 15.0 : GUARD_RANGE;
				yield guard == null || guard.distToCenterSqr(target.position()) <= range * range;
			}
			default -> true;
		};
	}
}
