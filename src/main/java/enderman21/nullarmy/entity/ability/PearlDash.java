package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Жемчуг (генералы и командиры, Jamato не использует): если цель слишком далеко (18-45 блоков) или высоко (от 6 блоков выше),
 * воин «бросает жемчуг» и появляется рядом с ней. Реальный жемчуг не создаётся: телепорт с частицами и звуком.
 */
public class PearlDash implements Ability {
	private static final int WINDUP = 8;

	private final NullWarrior warrior;
	private int windup;
	private boolean done;
	private Vec3 landing;

	public PearlDash(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "pearl_dash";
	}

	@Override
	public boolean usable() {
		return !warrior.isBoss() && (warrior.isWraith() || warrior.getRank() != NullWarrior.Rank.SOLDIER) && !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || !warrior.onGround() || warrior.isInWater()) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		boolean far = d >= 18.0 && d <= (warrior.isWraith() ? 30.0 : 45.0);
		boolean high = target.getY() - warrior.getY() >= 6.0 && d <= 30.0;
		return (far || high) && landingNear(target) != null ? 0.55F : 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return warrior.isWraith() ? 700 : 300;
	}

	@Override
	public boolean canContinue() {
		LivingEntity target = warrior.getTarget();
		return !done && target != null && target.isAlive();
	}

	@Override
	public void start() {
		done = false;
		windup = WINDUP;
		// Точка приземления выбирается один раз, воин сразу разворачивается к ней и бросает жемчуг туда же
		LivingEntity t = warrior.getTarget();
		landing = t == null ? null : landingNear(t);
		warrior.getNavigation().stop();
		warrior.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.ENDER_PEARL));
		AbilityUtil.sound(warrior, SoundEvents.ENDER_PEARL_THROW, 0.8F, 1.0F);
	}

	@Override
	public boolean tick() {
		LivingEntity target = warrior.getTarget();
		if (target == null) {
			return true;
		}
		warrior.getNavigation().stop();
		Vec3 point = landing != null ? landing : landingNear(target);
		AbilityUtil.faceNow(warrior, point != null ? point.add(0.0, 1.0, 0.0) : target.position());
		if (--windup > 0) {
			return false;
		}
		if (point != null && warrior.level() instanceof ServerLevel level) {
			Vec3 start = warrior.position();
			for (int i = 1; i <= 8; i++) {
				Vec3 p = start.lerp(point, i / 8.0);
				level.sendParticles(ParticleTypes.PORTAL, p.x, p.y + 1.0, p.z, 4, 0.1, 0.1, 0.1, 0.1);
			}
			fx(level, start);
			warrior.setPos(point.x, point.y, point.z);
			warrior.setDeltaMovement(0.0, 0.0, 0.0);
			warrior.fallDistance = 0;
			fx(level, point);
		}
		done = true;
		return true;
	}

	@Override
	public void stop() {
		NullGear.giveWeapon(warrior);
	}

	private void fx(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.PORTAL, at.x, at.y + 1.0, at.z, 40, 0.4, 0.9, 0.4, 0.4);
		AbilityUtil.sound(warrior, SoundEvents.ENDERMAN_TELEPORT, 1.0F, 1.0F);
	}

	/** Свободное место на земле в 2.5-4 блоках от цели. */
	private Vec3 landingNear(LivingEntity target) {
		for (int tries = 0; tries < 12; tries++) {
			double a = warrior.getRandom().nextDouble() * Math.PI * 2.0;
			double r = 2.5 + warrior.getRandom().nextDouble() * 1.5;
			double x = target.getX() + Math.cos(a) * r;
			double z = target.getZ() + Math.sin(a) * r;
			for (int dy = 2; dy >= -3; dy--) {
				double y = target.getY() + dy;
				AABB box = warrior.getBoundingBox().move(x - warrior.getX(), y - warrior.getY(), z - warrior.getZ());
				BlockPos below = BlockPos.containing(x, y - 0.5, z);
				if (warrior.level().noCollision(warrior, box) && !warrior.level().getBlockState(below).getCollisionShape(warrior.level(), below).isEmpty()) {
					return new Vec3(x, y, z);
				}
			}
		}
		return null;
	}
}
