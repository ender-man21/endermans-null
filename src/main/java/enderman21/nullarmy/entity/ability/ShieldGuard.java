package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Щит (пассивно, у всех). Воин поднимает щит, когда враг рядом (на 24 тика из 30: короткое «окно» чтобы ударить самому)
 * или когда в него летит снаряд. Если щит выбили (топор, вынужденное опускание), он 5 секунд не поднимает его.
 */
public class ShieldGuard extends PassiveAbility {
	private static final double MELEE_RANGE = 5.5;
	private static final int CYCLE = 30;
	private static final int RAISED = 24;
	private static final int DISABLED_TICKS = 100;

	private final NullWarrior warrior;
	private boolean ours;
	private long disabledUntil;

	public ShieldGuard(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "shield_guard";
	}

	@Override
	public boolean usable() {
		return !warrior.isSurveying();
	}

	@Override
	public void passiveTick() {
		long now = warrior.level().getGameTime();
		boolean using = warrior.isUsingItem() && warrior.getUsedItemHand() == InteractionHand.OFF_HAND;
		if (ours && !using) {
			// Щит опустился не по нашей воле (выбит топором): пауза, как у игрока
			disabledUntil = now + DISABLED_TICKS;
			ours = false;
		}
		boolean want = warrior.getOffhandItem().is(Items.SHIELD) && !warrior.bossCombo && now >= disabledUntil && threatened(now);
		if (want && !using) {
			warrior.startUsingItem(InteractionHand.OFF_HAND);
			ours = true;
		} else if (!want && using && ours) {
			warrior.stopUsingItem();
			ours = false;
		}
	}

	private boolean threatened(long now) {
		LivingEntity target = warrior.getTarget();
		boolean melee = target != null && target.isAlive() && warrior.distanceToSqr(target) <= MELEE_RANGE * MELEE_RANGE
				&& now % CYCLE < RAISED;
		return melee || projectileIncoming();
	}

	private boolean projectileIncoming() {
		for (Projectile p : warrior.level().getEntitiesOfClass(Projectile.class, warrior.getBoundingBox().inflate(10.0),
				x -> x.getOwner() != warrior)) {
			Vec3 v = p.getDeltaMovement();
			if (v.lengthSqr() < 0.04) {
				continue;
			}
			Vec3 to = warrior.getEyePosition().subtract(p.position());
			if (to.lengthSqr() < 0.01 || v.normalize().dot(to.normalize()) > 0.8) {
				return true;
			}
		}
		return false;
	}
}
