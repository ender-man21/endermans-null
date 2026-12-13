package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Комбо Джамато: имитация ветрового заряда под ногами (звук, порыв, подброс), в воздухе берёт булаву с Breach
 * и падает на цель обычным ванильным ударом булавой (бонус за падение считает сама булава).
 * Против цели со щитом не применяется: там работает топор.
 */
public class BossWindCombo implements Ability {
	private static final int WINDUP = 6;
	private static final int MAX_AIR = 55;

	private final NullWarrior boss;
	private int windup;
	private int air;
	private boolean launched;
	private boolean done;

	public BossWindCombo(NullWarrior boss) {
		this.boss = boss;
	}

	@Override
	public String id() {
		return "boss_wind_combo";
	}

	@Override
	public boolean usable() {
		return boss.isBoss();
	}

	@Override
	public float utility() {
		if (boss.isShielded() || !boss.onGround() || boss.isInWater()) {
			return 0.0F;
		}
		LivingEntity target = boss.getTarget();
		if (target == null || !target.isAlive() || target.isBlocking()) {
			return 0.0F;
		}
		double d = boss.distanceTo(target);
		// как раньше: в подходящей дистанции комбо срабатывает примерно раз в три проверки
		return d >= 3.0 && d <= 18.0 && boss.getRandom().nextInt(3) == 0 ? 0.6F : 0.0F;
	}

	@Override
	public int initialDelay() {
		return 40;
	}

	@Override
	public int cooldownAfter() {
		return 50 + boss.getRandom().nextInt(50);
	}

	@Override
	public boolean canContinue() {
		LivingEntity target = boss.getTarget();
		return !done && target != null && target.isAlive() && air < MAX_AIR;
	}

	@Override
	public void start() {
		done = false;
		launched = false;
		air = 0;
		windup = WINDUP;
		boss.bossCombo = true;
		boss.getNavigation().stop();
		NullGear.giveBossWeapon(boss, 2);
		if (boss.level() instanceof ServerLevel level) {
			level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.ENDER_PEARL_THROW,
					SoundSource.HOSTILE, 0.8F, 1.6F);
		}
	}

	@Override
	public boolean tick() {
		LivingEntity target = boss.getTarget();
		if (target == null) {
			return done;
		}
		boss.getLookControl().setLookAt(target, 60.0F, 60.0F);
		if (!launched) {
			boss.getNavigation().stop();
			if (--windup > 0) {
				return false;
			}
			launch(target);
			return false;
		}
		air++;
		Vec3 tv = target.getDeltaMovement();
		double dx = target.getX() + tv.x * 4.0 - boss.getX();
		double dz = target.getZ() + tv.z * 4.0 - boss.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		Vec3 m = boss.getDeltaMovement();
		if (dist > 0.4) {
			double speed = Math.min(0.6, dist * 0.4);
			boss.setDeltaMovement(dx / dist * speed, m.y, dz / dist * speed);
		}
		if (m.y < 0.0 && boss.fallDistance > 1.5F && boss.distanceTo(target) < 4.2F
				&& boss.level() instanceof ServerLevel level) {
			boss.doHurtTarget(level, target);
			done = true;
		} else if (air > 4 && boss.onGround()) {
			done = true;
		}
		return done;
	}

	private void launch(LivingEntity target) {
		Vec3 tv = target.getDeltaMovement();
		double dx = target.getX() + tv.x * 12.0 - boss.getX();
		double dz = target.getZ() + tv.z * 12.0 - boss.getZ();
		double dist = Math.max(0.5, Math.sqrt(dx * dx + dz * dz));
		double speed = Math.min(0.6, dist * 0.1);
		boss.setDeltaMovement(dx / dist * speed, 1.3, dz / dist * speed);
		boss.fallDistance = 0.0F;
		launched = true;
		if (boss.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, boss.getX(), boss.getY() + 0.1, boss.getZ(), 1, 0, 0, 0, 0);
			level.sendParticles(ParticleTypes.CLOUD, boss.getX(), boss.getY() + 0.1, boss.getZ(), 25, 0.4, 0.05, 0.4, 0.15);
			level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.ENDER_DRAGON_FLAP,
					SoundSource.HOSTILE, 1.2F, 1.5F);
		}
	}

	@Override
	public void stop() {
		boss.bossCombo = false;
		boss.fallDistance = 0.0F;
		NullGear.giveBossWeapon(boss, 0);
	}
}
