package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Блинк-удар командира (режим Lead). Булава зачарована Wind Burst: после удара с падением от 1.5 блоков его подбрасывает.
 * Короткая «замашка»: командир смотрит вверх с жемчугом в руке, затем телепортируется на 4-9 блоков над целью,
 * падает на неё с самонаведением и бьёт обычной ванильной атакой (бонус булавы и волну считает сама булава,
 * для этого достаточно, чтобы fallDistance был больше 1.5).
 * Одна цель: ударил, подбросило, взял меч и дерётся как обычно. Много целей: булава остаётся в руках,
 * командира подбрасывает и он снова падает на врагов, пока они есть.
 */
public class CommanderBlinkSmash implements Ability {
	private static final double MIN_RANGE = 2.5;
	private static final double MAX_RANGE = 28.0;
	private static final int WINDUP_TICKS = 8;
	private static final int MAX_FALL_TICKS = 60;

	private final NullWarrior warrior;
	private int windup;
	private int fallTicks;
	private boolean falling;
	private boolean done;
	private boolean swapToSword;
	private long lastHit;
	private int cooldown;

	public CommanderBlinkSmash(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "commander_blink_smash";
	}

	@Override
	public boolean usable() {
		return !warrior.isBoss() && warrior.usesMace();
	}

	@Override
	public float utility() {
		if (warrior.isInWater() || warrior.getDeltaMovement().y > 0.2) {
			return 0.0F;
		}
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || target.isInWater() || target.isInLava()) {
			return 0.0F;
		}
		// Блинк только когда дайв невозможен (потолок, слишком близко/далеко); пока дайв на кулдауне, командир бьёт сам
		if (CommanderElytraMace.possible(warrior)) {
			return 0.0F;
		}
		double dist = warrior.distanceTo(target);
		return dist >= MIN_RANGE && dist <= MAX_RANGE && blinkPoint(target) != null ? 0.3F : 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return cooldown;
	}

	@Override
	public boolean canContinue() {
		LivingEntity target = warrior.getTarget();
		if (falling && (target == null || !target.isAlive()) && lastHit > 0L) {
			target = pickFoe();
			if (target != null) {
				warrior.setTarget(target);
			}
		}
		return !done && target != null && target.isAlive() && fallTicks < MAX_FALL_TICKS;
	}

	@Override
	public void start() {
		done = false;
		falling = false;
		fallTicks = 0;
		windup = WINDUP_TICKS;
		cooldown = 20;
		warrior.getNavigation().stop();
		swapToSword = false;
		lastHit = 0L;
		warrior.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.ENDER_PEARL));
		if (warrior.level() instanceof ServerLevel level) {
			level.playSound(null, warrior.getX(), warrior.getY(), warrior.getZ(),
					SoundEvents.ENDER_PEARL_THROW, SoundSource.HOSTILE, 0.8F, 0.8F);
		}
	}

	@Override
	public boolean tick() {
		LivingEntity target = warrior.getTarget();
		if (target == null) {
			return done;
		}
		if (!falling) {
			// Замашка: смотрит вверх, стоит на месте
			warrior.getNavigation().stop();
			warrior.getLookControl().setLookAt(warrior.getX(), warrior.getEyeY() + 10.0, warrior.getZ());
			if (--windup > 0) {
				return false;
			}
			drawMace();
			Vec3 point = blinkPoint(target);
			if (point == null) {
				done = true;
				cooldown = 40;
				return true;
			}
			fx(warrior.position());
			warrior.setPos(point.x, point.y, point.z);
			warrior.setDeltaMovement(0.0, 0.0, 0.0);
			warrior.fallDistance = 0;
			fx(point);
			falling = true;
			return false;
		}

		fallTicks++;
		double dx = target.getX() - warrior.getX();
		double dz = target.getZ() - warrior.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		Vec3 motion = warrior.getDeltaMovement();
		if (dist > 0.4) {
			double speed = Math.min(0.45, dist * 0.5);
			warrior.setDeltaMovement(dx / dist * speed, motion.y, dz / dist * speed);
		}
		warrior.getLookControl().setLookAt(target, 60.0F, 60.0F);

		boolean inReach = warrior.distanceTo(target) < 3.0F;
		long now = warrior.level().getGameTime();
		if (inReach && warrior.fallDistance > 1.5F && now - lastHit > 10L) {
			// Ванильный удар: булава сама добавит урон за падение, устроит волну и подбросит (Wind Burst)
			if (warrior.level() instanceof ServerLevel level) {
				boolean crowd = !warrior.isBoss() && foesNear(target) >= NullConfig.comboMinFoes;
				warrior.doHurtTarget(level, target);
				lastHit = now;
				if (crowd) {
					// Много врагов: продолжаем комбо, цель выбираем заново, если эта пала
					fallTicks = 0;
					return false;
				}
			}
			swapToSword = true;
			finish();
		} else if (fallTicks > 2 && warrior.onGround()) {
			finish();
		}
		return done;
	}

	@Override
	public void stop() {
		if (swapToSword) {
			warrior.setMaceDrawn(false);
		} else {
			drawMace();
		}
		warrior.fallDistance = 0;
		falling = false;
	}

	private void finish() {
		done = true;
		cooldown = (int) (NullConfig.smashCooldownSeconds * 20.0);
	}

	/** Булава обратно в руки (после замашки с жемчугом или комбо). */
	private void drawMace() {
		if (warrior.isMaceDrawn()) {
			NullGear.giveWeapon(warrior);
		} else {
			warrior.setMaceDrawn(true);
		}
	}

	/** Сколько врагов в радиусе 6 блоков от цели (цель включительно). */
	private int foesNear(LivingEntity target) {
		return warrior.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(6.0),
				e -> e.isAlive() && (e == target || (isFoe(e) && warrior.canAttack(e)))).size();
	}

	private boolean isFoe(LivingEntity e) {
		if (e instanceof NullWarrior other && warrior.hostileToPlayers() && other.hostileToPlayers()) {
			return false;
		}
		if (e instanceof NullWarrior mate && !warrior.getArmyId().isEmpty() && warrior.getArmyId().equals(mate.getArmyId())) {
			return false;
		}
		return e instanceof Enemy || (e instanceof Player && !e.getUUID().equals(warrior.getOwnerUuid()));
	}

	/** Ближайший враг в радиусе 12 блоков для следующего падения в комбо. */
	private LivingEntity pickFoe() {
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : warrior.level().getEntitiesOfClass(LivingEntity.class,
				warrior.getBoundingBox().inflate(12.0), x -> x.isAlive() && x != warrior && isFoe(x) && warrior.canAttack(x))) {
			double d = warrior.distanceToSqr(e);
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	/** Точка над целью: самая высокая из 4-9 блоков, где помещается командир. */
	private Vec3 blinkPoint(LivingEntity target) {
		for (int h = 9; h >= 4; h--) {
			AABB box = warrior.getBoundingBox().move(
					target.getX() - warrior.getX(),
					target.getY() + h - warrior.getY(),
					target.getZ() - warrior.getZ());
			if (warrior.level().noCollision(warrior, box)) {
				return new Vec3(target.getX(), target.getY() + h, target.getZ());
			}
		}
		return null;
	}

	private void fx(Vec3 at) {
		if (warrior.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.PORTAL, at.x, at.y + 1.0, at.z, 40, 0.4, 0.9, 0.4, 0.4);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.7F);
		}
	}
}
