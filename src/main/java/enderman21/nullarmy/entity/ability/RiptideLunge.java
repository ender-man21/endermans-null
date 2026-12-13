package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Рывок трезубцем Riptide III (Wraiths, трезубец в левой руке): воин на месте делает короткий замах и выстреливает собой
 * в цель, как игрок с Riptide (в воде или под дождём), только работает где угодно: ванильная сила рывка 3.0, вращение
 * с уроном 8 по всем, кого заденет за 20 тиков. Дальше воин добивает цель в ближнем бою.
 */
public class RiptideLunge implements Ability {
	private static final int WINDUP = 6;
	private static final double MIN_RANGE = 6.0;
	private static final double MAX_RANGE = 28.0;
	private static final int RIPTIDE_LEVEL = 3;
	private static final int SPIN_TICKS = 20;
	private static final float SPIN_DAMAGE = 8.0F;

	private final NullWarrior warrior;
	private int windup;
	private boolean done;
	private boolean launched;
	private int spin;

	public RiptideLunge(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "riptide_lunge";
	}

	@Override
	public boolean usable() {
		return warrior.isWraith() && warrior.getWraithLoadout() == NullWarrior.WRAITH_TRIDENT_SWORD && warrior.getOffhandItem().is(Items.TRIDENT) && !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || warrior.isFallFlying()) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		return d >= MIN_RANGE && d <= MAX_RANGE && warrior.hasLineOfSight(target) ? 0.7F : 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return 120;
	}

	@Override
	public boolean canContinue() {
		LivingEntity target = warrior.getTarget();
		return !done && target != null && target.isAlive();
	}

	@Override
	public void start() {
		done = false;
		launched = false;
		windup = WINDUP;
		warrior.getNavigation().stop();
	}

	@Override
	public boolean tick() {
		LivingEntity target = warrior.getTarget();
		if (target == null) {
			return true;
		}
		warrior.getNavigation().stop();
		warrior.getLookControl().setLookAt(target, 60.0F, 60.0F);
		if (launched) {
			// Рывок: пока летит, один раз бьёт цель при сближении
			if (warrior.level() instanceof net.minecraft.server.level.ServerLevel sl) {
				sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, warrior.getX(), warrior.getY() + 1.0, warrior.getZ(), 6, 0.3, 0.4, 0.3, 0.1);
				if (warrior.distanceTo(target) < 2.8) {
					warrior.doHurtTarget(sl, target);
					done = true;
					return true;
				}
			}
			if (--spin <= 0) {
				done = true;
				return true;
			}
			return false;
		}
		if (--windup > 0) {
			return false;
		}
		Vec3 from = warrior.getEyePosition();
		Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		Vec3 dir = to.subtract(from);
		if (dir.lengthSqr() < 1.0e-4) {
			done = true;
			return true;
		}
		dir = dir.normalize();
		// Сила как у ванильного Riptide: 3.0 * (1 + уровень) / 4
		double power = 3.0 * (1 + RIPTIDE_LEVEL) / 4.0;
		warrior.setDeltaMovement(warrior.getDeltaMovement().add(dir.scale(power)));
		if (warrior.onGround()) {
			warrior.move(MoverType.SELF, new Vec3(0.0, 1.2, 0.0));
		}
		AbilityUtil.startSpin(warrior, SPIN_TICKS, SPIN_DAMAGE, warrior.getOffhandItem());
		launched = true;
		spin = SPIN_TICKS;
		AbilityUtil.sound(warrior, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.0F, 1.0F);
		return false;
	}

	@Override
	public void stop() {
		AbilityUtil.setSpinFlag(warrior, false);
	}
}
