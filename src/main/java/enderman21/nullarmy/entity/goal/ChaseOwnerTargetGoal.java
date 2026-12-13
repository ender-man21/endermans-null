package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/**
 * Режим CHASE: воины преследуют цель владельца (того, кого он ударил) и не бросают её, пока она жива
 * и владелец бил её не слишком давно, даже если она убежала далеко.
 */
public class ChaseOwnerTargetGoal extends Goal {
	/** Сколько тиков после последнего удара владельца цель считается актуальной (30 секунд). */
	private static final int MEMORY = 600;

	private final NullWarrior warrior;
	private LivingEntity victim;

	public ChaseOwnerTargetGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.TARGET));
	}

	private LivingEntity ownerTarget() {
		Player owner = warrior.getOwner();
		if (owner == null || warrior.getMode() != NullWarrior.Mode.CHASE
				|| warrior.getBehavior() == NullWarrior.Behavior.PASSIVE
				|| warrior.getBehavior() == NullWarrior.Behavior.PACIFIST) {
			return null;
		}
		LivingEntity hit = owner.getLastHurtMob();
		if (hit == null || !hit.isAlive() || hit == owner || hit.level() != warrior.level()
				|| owner.tickCount - owner.getLastHurtMobTimestamp() > MEMORY) {
			return null;
		}
		if (hit instanceof NullWarrior other && other.getOwner() == owner) {
			return null;
		}
		return hit;
	}

	@Override
	public boolean canUse() {
		this.victim = ownerTarget();
		return this.victim != null;
	}

	@Override
	public boolean canContinueToUse() {
		return ownerTarget() == this.victim && this.victim != null;
	}

	@Override
	public void start() {
		warrior.setTarget(this.victim);
	}

	@Override
	public void stop() {
		if (warrior.getTarget() == this.victim) {
			warrior.setTarget(null);
		}
		this.victim = null;
	}
}
