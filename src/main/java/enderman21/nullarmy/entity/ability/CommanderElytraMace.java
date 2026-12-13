package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Дайв-бомбинг командира (режим Lead, Jamato не использует). Настоящее ванильное планирование на элитрах:
 * 1) замашка и «фейерверк» (звук, искры, подброс), 2) набор высоты с ускорением как у фейерверка,
 * 3) пике на цель; за несколько блоков до цели планирование выключается и элитры меняются на нагрудник, как делают игроки
 * (в ванили булава бьёт с бонусом, только если fallDistance больше 1.5 и атакующий не летит на элитрах), 4) Wind Burst подбрасывает, командир
 * выходит из пике и заходит снова (до MAX_DIVES раз), 5) мягкая посадка.
 * Направление полёта задаётся взглядом (LookControl), движение считает сама игра, как у игрока.
 */
public class CommanderElytraMace implements Ability {
	private enum Phase {
		WINDUP, CLIMB, CRUISE, DIVE, PULL, LAND
	}

	private static final double MIN_RANGE = 6.0;
	private static final double MAX_RANGE = 40.0;
	private static final int WINDUP_TICKS = 10;
	private static final double CRUISE_HEIGHT = 22.0;
	private static final double PULL_HEIGHT = 18.0;
	/** За сколько блоков до цели выключаем планирование (чтобы булава била с бонусом, а не в полёте). */
	private static final double UNGLIDE_DIST = 14.0;
	private static final int MAX_DIVES = 3;
	private static final int MAX_TOTAL = 400;

	private final NullWarrior warrior;
	private Phase phase = Phase.WINDUP;
	private int windup;
	private int phaseTicks;
	private int total;
	private int dives;
	private boolean done;
	/** Планирование выключено перед ударом (булава бьёт с бонусом только не в полёте на элитрах). */
	private boolean unglided;
	private boolean lostLogged;
	private double diveStartY;
	private ItemStack savedChest = ItemStack.EMPTY;

	public CommanderElytraMace(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "commander_elytra_mace";
	}

	@Override
	public boolean usable() {
		if (warrior.isWraith()) {
			return warrior.getWraithLoadout() == NullWarrior.WRAITH_MACE_ELYTRA && !warrior.isSurveying();
		}
		return !warrior.isBoss() && warrior.usesMace()
				&& warrior.getBehavior() != NullWarrior.Behavior.PACIFIST;
	}

	@Override
	public float utility() {
		return possible(warrior) ? 2.0F : 0.0F;
	}

	/** Можно ли сейчас начать дайв (без учёта кулдауна): нужна цель на расстоянии и свободная колонна над головой. Блинк-удар пользуется этим, чтобы не мешать. */
	public static boolean possible(NullWarrior warrior) {
		if (!warrior.onGround() || warrior.isInWater()) {
			return false;
		}
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || target.isInWater() || target.isInLava()) {
			return false;
		}
		double d = warrior.distanceTo(target);
		if (d < MIN_RANGE || d > MAX_RANGE) {
			return false;
		}
		// над головой должно быть свободно до высоты захода (иначе в пещере или под деревьями не взлетает)
		return warrior.level().noCollision(warrior, warrior.getBoundingBox().expandTowards(0.0, CRUISE_HEIGHT + 2.0, 0.0));
	}

	@Override
	public int initialDelay() {
		return 60;
	}

	@Override
	public int cooldownAfter() {
		return 200 + warrior.getRandom().nextInt(100);
	}

	@Override
	public boolean canContinue() {
		return !done && total < MAX_TOTAL;
	}

	@Override
	public void start() {
		done = false;
		phase = Phase.WINDUP;
		windup = WINDUP_TICKS;
		phaseTicks = 0;
		total = 0;
		dives = 0;
		unglided = false;
		lostLogged = false;
		warrior.getNavigation().stop();
		savedChest = warrior.getItemBySlot(EquipmentSlot.CHEST).copy();
		warrior.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
		warrior.setMaceDrawn(true);
	}

	@Override
	public boolean tick() {
		if (!(warrior.level() instanceof ServerLevel level)) {
			return true;
		}
		total++;
		LivingEntity target = warrior.getTarget();
		boolean hasTarget = target != null && target.isAlive();
		if (!hasTarget) {
			if (!lostLogged) {
				lostLogged = true;
				enderman21.nullarmy.EndermanSNull.LOGGER.info("[dive] цель потеряна на этапе {} (тик {})", phase, total);
			}
			if (phase == Phase.WINDUP) {
				done = true;
				return true;
			}
			phase = Phase.LAND;
		}

		// В воздухе элитры должны быть «включены»: игра сама выключает планирование на земле
		if (phase != Phase.WINDUP && !unglided && !warrior.onGround() && !warrior.isFallFlying() && phaseTicks >= 2) {
			warrior.startGliding();
		}
		phaseTicks++;

		switch (phase) {
			case WINDUP -> {
				warrior.getNavigation().stop();
				warrior.getLookControl().setLookAt(target, 60.0F, 60.0F);
				level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 0.2, warrior.getZ(), 2, 0.2, 0.05, 0.2, 0.02);
				if (--windup <= 0) {
					Vec3 h = horizontal(target);
					warrior.setDeltaMovement(h.x * 0.3, 1.3, h.z * 0.3);
					warrior.fallDistance = 0.0F;
					level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 0.1, warrior.getZ(), 30, 0.3, 0.1, 0.3, 0.1);
					AbilityUtil.sound(warrior, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.5F, 1.0F);
					AbilityUtil.sound(warrior, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F, 1.2F);
					switchTo(Phase.CLIMB);
				}
			}
			case CLIMB -> {
				// Взгляд почти ровный (иначе он «смотрит в небо»), а набор высоты идёт ускорением фейерверка по крутой траектории
				aim(climbDir(target, 12.0));
				if (warrior.isFallFlying()) {
					boost(climbDir(target, 50.0));
					trail(level, phaseTicks % 6 == 0);
				}
				if (warrior.getY() >= target.getY() + CRUISE_HEIGHT || phaseTicks >= 28) {
					switchTo(Phase.CRUISE);
				}
			}
			case CRUISE -> {
				// Заход: ровный полёт к точке над целью, пока пике не станет достаточно крутым (горизонталь не больше высоты)
				Vec3 level6 = climbDir(target, -6.0);
				aim(level6);
				if (warrior.isFallFlying() && warrior.getDeltaMovement().horizontalDistance() < 1.2) {
					boost(level6);
				}
				double dx = target.getX() - warrior.getX();
				double dz = target.getZ() - warrior.getZ();
				double horizontal = Math.sqrt(dx * dx + dz * dz);
				if (horizontal <= Math.max(6.0, warrior.getY() - target.getY()) || phaseTicks >= 40) {
					switchTo(Phase.DIVE);
				}
			}
			case PULL -> {
				aim(climbDir(target, 10.0));
				if (phaseTicks < 25 && warrior.isFallFlying()) {
					boost(climbDir(target, 45.0));
					trail(level, phaseTicks % 6 == 0);
				}
				if (warrior.getY() >= target.getY() + PULL_HEIGHT || phaseTicks >= 40) {
					switchTo(Phase.CRUISE);
				}
			}
			case DIVE -> diveTick(level, target);
			case LAND -> {
				Vec3 look = warrior.getLookAngle();
				Vec3 flat = new Vec3(look.x, 0.0, look.z);
				flat = flat.lengthSqr() < 1.0e-4 ? new Vec3(1.0, 0.0, 0.0) : flat.normalize();
				aim(new Vec3(flat.x, -0.15, flat.z).normalize());
				// Земля близко: выключаем планирование и просто опускаемся (иначе он скользит над землёй и не садится)
				if (!warrior.level().noCollision(warrior, warrior.getBoundingBox().move(0.0, -2.0, 0.0))) {
					if (warrior.isFallFlying()) {
						warrior.stopFallFlying();
					}
					unglided = true;
				}
				if (warrior.onGround() || phaseTicks > 60) {
					done = true;
				}
			}
		}
		return done;
	}

	private void diveTick(ServerLevel level, LivingEntity target) {
		Vec3 tv = target.getDeltaMovement();
		Vec3 aimPoint = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0).add(tv.x * 2.0, 0.0, tv.z * 2.0);
		Vec3 to = aimPoint.subtract(warrior.position());
		double d = to.length();
		if (d < 1.0e-3) {
			return;
		}
		Vec3 dir = to.scale(1.0 / d);
		aim(dir);
		// Лёгкая подстройка скорости к цели: физика планирования сама поворачивает не мгновенно
		Vec3 m = warrior.getDeltaMovement();
		double speed = Math.min(2.6, Math.max(m.length(), 1.3));
		warrior.setDeltaMovement(m.lerp(dir.scale(speed), 0.2));
		trail(level, false);

		if (!unglided && d < UNGLIDE_DIST) {
			unglide();
		}
		if (d < 3.6 && warrior.getDeltaMovement().y < -0.2) {
			// Ванильный удар булавой: бонус за падение, волна и Wind Burst (подбрасывает командира вверх).
			// fallDistance в планировании сбрасывается игрой, поэтому берём честную высоту пике.
			warrior.fallDistance = (float) Math.max(warrior.fallDistance, diveStartY - warrior.getY());
			warrior.doHurtTarget(level, target);
			level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 1.0, warrior.getZ(), 40, 0.8, 0.5, 0.8, 0.15);
			AbilityUtil.sound(warrior, SoundEvents.FIREWORK_ROCKET_BLAST, 1.2F, 1.0F);
			dives++;
			switchTo(dives < MAX_DIVES && target.isAlive() ? Phase.PULL : Phase.LAND);
		} else if (warrior.onGround() || warrior.horizontalCollision || phaseTicks > 80) {
			switchTo(Phase.LAND);
		}
	}

	private void switchTo(Phase next) {
		// Диагностика полёта: по этим строкам в latest.log видно, где командир застревает
		enderman21.nullarmy.EndermanSNull.LOGGER.info("[dive] {} -> {}: y={} pitch={} flying={} onGround={} vy={}",
				phase, next, String.format("%.1f", warrior.getY()), String.format("%.0f", warrior.getXRot()),
				warrior.isFallFlying(), warrior.onGround(), String.format("%.2f", warrior.getDeltaMovement().y));
		if (next == Phase.DIVE) {
			diveStartY = warrior.getY();
		} else if (unglided) {
			reglide();
		}
		phase = next;
		phaseTicks = 0;
	}

	/** Перед ударом: выключает планирование и надевает обычный нагрудник вместо элитр. */
	private void unglide() {
		unglided = true;
		if (warrior.isFallFlying()) {
			warrior.stopFallFlying();
		}
		if (!savedChest.isEmpty()) {
			warrior.setItemSlot(EquipmentSlot.CHEST, savedChest.copy());
		}
	}

	/** После удара: элитры обратно для выхода из пике и посадки. */
	private void reglide() {
		unglided = false;
		warrior.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
	}

	/** Горизонтальное направление на цель. */
	private Vec3 horizontal(LivingEntity target) {
		double dx = target.getX() - warrior.getX();
		double dz = target.getZ() - warrior.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		return len < 1.0e-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(dx / len, 0.0, dz / len);
	}

	/** Направление набора высоты: к цели, с наклоном вверх на pitch градусов. */
	private Vec3 climbDir(LivingEntity target, double pitchDeg) {
		Vec3 h = horizontal(target);
		double p = Math.toRadians(pitchDeg);
		return new Vec3(h.x * Math.cos(p), Math.sin(p), h.z * Math.cos(p));
	}

	/** Поворачивает командира взглядом (угол наклона определяет планирование). */
	private void aim(Vec3 dir) {
		Vec3 p = warrior.getEyePosition().add(dir.scale(16.0));
		warrior.getLookControl().setLookAt(p.x, p.y, p.z, 180.0F, 180.0F);
		warrior.steerYaw(dir, 20.0F);
	}

	/** Ускорение фейерверка (формула из ванили). */
	private void boost(Vec3 dir) {
		Vec3 m = warrior.getDeltaMovement();
		warrior.setDeltaMovement(m.add(
				dir.x * 0.1 + (dir.x * 1.5 - m.x) * 0.5,
				dir.y * 0.1 + (dir.y * 1.5 - m.y) * 0.5,
				dir.z * 0.1 + (dir.z * 1.5 - m.z) * 0.5));
	}

	private void trail(ServerLevel level, boolean sound) {
		level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 0.3, warrior.getZ(), 2, 0.1, 0.1, 0.1, 0.02);
		if (sound) {
			AbilityUtil.sound(warrior, SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.6F, 1.0F);
		}
	}

	@Override
	public void stop() {
		enderman21.nullarmy.EndermanSNull.LOGGER.info("[dive] stop: этап={} тиков={} done={} y={} onGround={}",
				phase, total, done, String.format("%.1f", warrior.getY()), warrior.onGround());
		if (warrior.isFallFlying()) {
			warrior.stopFallFlying();
		}
		if (savedChest.isEmpty()) {
			NullGear.refresh(warrior);
		} else {
			warrior.setItemSlot(EquipmentSlot.CHEST, savedChest);
		}
		savedChest = ItemStack.EMPTY;
		warrior.setMaceDrawn(false);
		warrior.fallDistance = 0.0F;
	}
}
