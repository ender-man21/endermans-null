package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.ArmyManager;
import enderman21.nullarmy.CommanderStore;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;

/**
 * Командир подбирает Тотем Нулла своей армии, если тот лежит на земле (по лору армия восстаёт,
 * когда тотем берёт Нулл). Даёт владельцу 5 секунд, чтобы поднять тотем самому.
 */
public class FetchTotemGoal extends Goal {
	private static final double RANGE = 20.0;

	private final NullWarrior warrior;
	private ItemEntity item;
	/** Тотем лежит в Сундуке Нулла: идём к нему. */
	private net.minecraft.core.BlockPos chest;
	private long chestSeenAt = -1;

	public FetchTotemGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	private ItemEntity find() {
		String id = warrior.getArmyId();
		if (!warrior.isCommander() || warrior.isBearer() || id.isEmpty() || CommanderStore.isRebel(id)) {
			return null;
		}
		ItemEntity found = ArmyManager.looseTotem(id);
		if (found == null || !found.isAlive() || found.level() != warrior.level()
				|| found.getAge() < (int) (enderman21.nullarmy.NullConfig.fetchTotemDelaySeconds * 20.0) || warrior.distanceToSqr(found) > RANGE * RANGE) {
			return null;
		}
		return found;
	}

	/** Позиция Сундука Нулла, если в нём лежит тотем армии уже дольше задержки; иначе null. */
	private net.minecraft.core.BlockPos findChest() {
		String id = warrior.getArmyId();
		if (!(warrior.level() instanceof net.minecraft.server.level.ServerLevel level) || level.getServer() == null
				|| !warrior.isCommander() || warrior.isBearer() || id.isEmpty() || CommanderStore.isRebel(id)
				|| !enderman21.nullarmy.BaseManager.isHq(id)
				|| !enderman21.nullarmy.BaseManager.dimOf(id).equals(enderman21.nullarmy.ArmyRegistry.dimKey(level))
				|| !enderman21.nullarmy.BaseManager.hasTotemInChest(level.getServer(), id)) {
			chestSeenAt = -1;
			return null;
		}
		net.minecraft.core.BlockPos c = enderman21.nullarmy.BaseManager.center(id);
		if (c == null || warrior.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(c)) > 64.0 * 64.0) {
			return null;
		}
		long now = level.getGameTime();
		if (chestSeenAt < 0) {
			chestSeenAt = now;
		}
		return now - chestSeenAt >= (long) (enderman21.nullarmy.NullConfig.fetchTotemDelaySeconds * 20.0) ? c : null;
	}

	@Override
	public boolean canUse() {
		item = find();
		if (item != null) {
			chest = null;
			return true;
		}
		chest = findChest();
		return chest != null;
	}

	@Override
	public boolean canContinueToUse() {
		if (chest != null) {
			return findChest() != null;
		}
		return item != null && item.isAlive() && find() == item;
	}

	@Override
	public void tick() {
		if (chest != null) {
			net.minecraft.world.phys.Vec3 c = net.minecraft.world.phys.Vec3.atBottomCenterOf(chest);
			if (warrior.distanceToSqr(c) < 6.0) {
				if (warrior.level().getServer() != null
						&& enderman21.nullarmy.BaseManager.takeTotemFromChest(warrior.level().getServer(), warrior.getArmyId())) {
					ArmyManager.capture(warrior);
				}
				chest = null;
				return;
			}
			warrior.getNavigation().moveTo(c.x, c.y, c.z, 1.3D);
			return;
		}
		if (item == null) {
			return;
		}
		if (warrior.distanceToSqr(item) < 2.25) {
			ArmyManager.capture(warrior, item);
			item = null;
			return;
		}
		warrior.getNavigation().moveTo(item, 1.3D);
	}

	@Override
	public void stop() {
		item = null;
		chest = null;
		warrior.getNavigation().stop();
	}
}
