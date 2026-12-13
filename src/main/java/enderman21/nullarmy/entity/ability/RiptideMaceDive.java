package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Wraith с трезубцем и булавой: трезубец служит только для взлёта. В воде он просто выстреливает вверх, на суше на полсекунды
 * под ногами появляется блок воды (воин смотрит вверх), после взлёта вода исчезает. Дальше воин достаёт булаву и падает на цель.
 */
public class RiptideMaceDive implements Ability {
	private enum Phase {
		WINDUP, LAUNCH, DIVE
	}

	private static final int WINDUP = 6;
	private static final int WATER_TICKS = 10;
	private static final int MAX_TOTAL = 140;

	private final NullWarrior warrior;
	private Phase phase = Phase.WINDUP;
	private int ticks;
	private int total;
	private boolean done;
	private BlockPos waterPos;
	private double diveStartY;

	public RiptideMaceDive(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "riptide_mace_dive";
	}

	@Override
	public boolean usable() {
		return warrior.isWraith() && warrior.getWraithLoadout() == NullWarrior.WRAITH_TRIDENT_MACE
				&& warrior.getOffhandItem().is(Items.TRIDENT) && !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || warrior.isFallFlying() || (!warrior.onGround() && !warrior.isInWater())) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		if (d < 5.0 || d > 30.0 || target.isInWater() || target.isInLava()) {
			return 0.0F;
		}
		boolean headroom = warrior.level().noCollision(warrior, warrior.getBoundingBox().expandTowards(0.0, 14.0, 0.0));
		return headroom ? 1.2F : 0.0F;
	}

	@Override
	public int initialDelay() {
		return 40;
	}

	@Override
	public int cooldownAfter() {
		return 160 + warrior.getRandom().nextInt(60);
	}

	@Override
	public boolean canContinue() {
		return !done && total < MAX_TOTAL;
	}

	@Override
	public void start() {
		done = false;
		phase = Phase.WINDUP;
		ticks = WINDUP;
		total = 0;
		waterPos = null;
		warrior.getNavigation().stop();
		warrior.setMaceDrawn(false);
	}

	@Override
	public boolean tick() {
		if (!(warrior.level() instanceof ServerLevel level)) {
			return true;
		}
		total++;
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive()) {
			if (phase == Phase.WINDUP) {
				done = true;
				return true;
			}
			removeWater(level);
			phase = Phase.DIVE;
		}
		switch (phase) {
			case WINDUP -> {
				warrior.getNavigation().stop();
				Vec3 up = warrior.getEyePosition().add(0.0, 10.0, 0.0);
				warrior.getLookControl().setLookAt(up.x, up.y, up.z, 180.0F, 180.0F);
				if (warrior.getTarget() != null && ticks == WINDUP && !warrior.isInWater()) {
					placeWater(level);
				}
				if (--ticks <= 0) {
					launch(level, target);
					phase = Phase.LAUNCH;
					ticks = WATER_TICKS;
				}
			}
			case LAUNCH -> {
				level.sendParticles(ParticleTypes.BUBBLE, warrior.getX(), warrior.getY() + 0.5, warrior.getZ(), 4, 0.3, 0.3, 0.3, 0.05);
				if (--ticks <= 0) {
					removeWater(level);
				}
				if (warrior.getDeltaMovement().y < 0.0 || total > 30) {
					removeWater(level);
					AbilityUtil.setSpinFlag(warrior, false);
					warrior.setMaceDrawn(true);
					diveStartY = warrior.getY();
					phase = Phase.DIVE;
				}
			}
			case DIVE -> diveTick(level, target);
		}
		return done;
	}

	private void placeWater(ServerLevel level) {
		BlockPos pos = warrior.blockPosition();
		if (level.getBlockState(pos).isAir()) {
			level.setBlock(pos, Blocks.WATER.defaultBlockState(), 3);
			waterPos = pos;
			AbilityUtil.sound(warrior, SoundEvents.BUCKET_EMPTY, 1.0F, 1.0F);
		}
	}

	private void removeWater(ServerLevel level) {
		if (waterPos != null) {
			if (level.getBlockState(waterPos).is(Blocks.WATER)) {
				level.setBlock(waterPos, Blocks.AIR.defaultBlockState(), 3);
			}
			waterPos = null;
		}
	}

	private void launch(ServerLevel level, LivingEntity target) {
		double power = 3.0;
		Vec3 dir = new Vec3(0.0, 1.0, 0.0);
		if (target != null) {
			Vec3 h = new Vec3(target.getX() - warrior.getX(), 0.0, target.getZ() - warrior.getZ());
			if (h.lengthSqr() > 1.0e-4) {
				dir = new Vec3(0.0, 1.0, 0.0).add(h.normalize().scale(0.25)).normalize();
			}
		}
		warrior.setDeltaMovement(warrior.getDeltaMovement().add(dir.scale(power)));
		if (warrior.onGround()) {
			warrior.move(MoverType.SELF, new Vec3(0.0, 1.2, 0.0));
		}
		AbilityUtil.startSpin(warrior, 20, 0.0F, warrior.getOffhandItem());
		AbilityUtil.sound(warrior, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SPLASH, warrior.getX(), warrior.getY() + 0.3, warrior.getZ(), 30, 0.4, 0.2, 0.4, 0.2);
	}

	private void diveTick(ServerLevel level, LivingEntity target) {
		if (target == null || !target.isAlive()) {
			// Цели нет: мягко садимся
			warrior.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0));
			if (warrior.onGround() || total > MAX_TOTAL - 5) {
				done = true;
			}
			return;
		}
		Vec3 m = warrior.getDeltaMovement();
		// Булава достаётся, когда подъём кончился; держим курс на цель, пока падаем
		Vec3 h = new Vec3(target.getX() - warrior.getX(), 0.0, target.getZ() - warrior.getZ());
		double hl = h.length();
		if (hl > 0.5) {
			Vec3 step = h.scale(1.0 / hl).scale(Math.min(0.5, hl * 0.15 + 0.1));
			warrior.setDeltaMovement(m.x * 0.6 + step.x * 0.5, Math.min(m.y, -0.2) - 0.05, m.z * 0.6 + step.z * 0.5);
		}
		warrior.getLookControl().setLookAt(target, 60.0F, 60.0F);
		double d = warrior.distanceTo(target);
		if (d < 3.6 && warrior.getDeltaMovement().y < -0.2) {
			warrior.fallDistance = (float) Math.max(warrior.fallDistance, diveStartY - warrior.getY());
			warrior.doHurtTarget(level, target);
			level.sendParticles(ParticleTypes.POOF, warrior.getX(), warrior.getY() + 0.5, warrior.getZ(), 20, 0.6, 0.3, 0.6, 0.1);
			done = true;
		} else if (warrior.onGround()) {
			done = true;
		}
	}

	@Override
	public void stop() {
		AbilityUtil.setSpinFlag(warrior, false);
		removeWater((ServerLevel) warrior.level());
		warrior.setMaceDrawn(false);
		if (!warrior.onGround() && !warrior.isInWater()) {
			warrior.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 80, 0));
		}
		warrior.fallDistance = 0.0F;
	}
}
