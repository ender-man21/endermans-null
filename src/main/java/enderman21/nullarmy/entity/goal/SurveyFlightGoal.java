package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.EndermanSNull;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.entity.ability.AbilityUtil;
import java.util.EnumSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Воздушная разведка командира в режиме Survey: при открытом небе над ним и владельцем он (уже видимый, в броне и на элитрах)
 * взлетает, кружит над владельцем на высоте ALTITUDE и подсвечивает врагов (подсветка работает как в обычном Survey),
 * изредка подбавляя скорость «фейерверком» (звук и частицы, как у дайва). Если над владельцем появился потолок
 * (пещера, Незер, вошёл в здание) или игрок в воде, садится и возвращается к обычному невидимому разведчику.
 */
public class SurveyFlightGoal extends Goal {
	// Режим сопровождения (escort = true): командир не в Survey поднимается, когда владелец летит на элитрах, и держится рядом
	// (сбоку и чуть позади), пока тот не приземлится. Остальное (взлёт, посадка, элитры, руль) общее с воздушной разведкой.
	private enum Phase { TAKEOFF, CIRCLE, LAND }

	private static final double ALTITUDE = 26.0;
	private static final double MAX_OWNER_DIST = 30.0;
	private static final int COOLDOWN = 100;
	/** Минимум свободных блоков над владельцем и над командиром для взлёта и полёта. */
	private static final int MIN_HEADROOM = 12;
	private static final double MAX_SPEED = 1.3;

	private final NullWarrior warrior;
	private Phase phase = Phase.TAKEOFF;
	private int phaseTicks;
	private int launchWait;
	private boolean launched;
	private double angle;
	private int spin = 1;
	private long nextAllowed;
	private int skyCheck;
	private boolean sky = true;
	private double altitude = ALTITUDE;
	private double radius = 16.0;
	private double leash = 60.0;

	private final boolean escort;
	private int lostOwner;

	public SurveyFlightGoal(NullWarrior warrior) {
		this(warrior, false);
	}

	public SurveyFlightGoal(NullWarrior warrior, boolean escort) {
		this.escort = escort;
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	private Player owner() {
		return warrior.getOwner() instanceof Player p ? p : null;
	}

	/** Сколько свободных блоков над сущностью (до max; незагруженный чанк считается свободным). */
	private int freeAbove(net.minecraft.world.entity.Entity e, int max) {
		net.minecraft.world.level.Level level = warrior.level();
		net.minecraft.core.BlockPos base = e.blockPosition();
		for (int i = 0; i < max; i++) {
			net.minecraft.core.BlockPos pos = base.offset(0, i + 2, 0);
			if (!level.hasChunkAt(pos)) {
				return max;
			}
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return i;
			}
		}
		return max;
	}

	/** Сколько блоков до земли под сущностью (до max). */
	private int groundDistance(net.minecraft.world.entity.Entity e, int max) {
		net.minecraft.world.level.Level level = warrior.level();
		net.minecraft.core.BlockPos base = e.blockPosition();
		for (int i = 1; i <= max; i++) {
			net.minecraft.core.BlockPos pos = base.below(i);
			if (!level.hasChunkAt(pos)) {
				return max;
			}
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return i;
			}
		}
		return max;
	}

	/** Высота круга над владельцем: не выше ALTITUDE и не ближе 4 блоков к потолку (близко к крыше он кружит ниже). */
	private double altitudeFor(Player owner) {
		return Math.max(6.0, Math.min(ALTITUDE, freeAbove(owner, (int) ALTITUDE + 4) - 4.0));
	}

	private boolean escortCanUse() {
		Player owner = owner();
		boolean airborne = !warrior.onGround() && (warrior.isFallFlying() || warrior.isAirSurvey());
		if (!warrior.isCommander() || warrior.isBoss() || warrior.isSurveying() || warrior.isInWater()
				|| !(warrior.onGround() || airborne) || warrior.getMode() == NullWarrior.Mode.REST) {
			return false;
		}
		if (owner == null || !owner.isAlive() || !owner.isFallFlying() || warrior.level().getGameTime() < nextAllowed) {
			return false;
		}
		if (warrior.usesMace() && warrior.getTarget() != null) {
			return false;
		}
		if (!enderman21.nullarmy.CommanderStore.option(warrior.getArmyId(), enderman21.nullarmy.CommanderStore.OPT_ESCORT)) {
			return false;
		}
		return airborne || (warrior.distanceTo(owner) <= 40.0 && freeAbove(warrior, 10) >= 8);
	}

	@Override
	public boolean canUse() {
		if (escort) {
			return escortCanUse();
		}
		if (!warrior.isSurveying() || warrior.isInWater() || !warrior.onGround()) {
			return false;
		}
		Player owner = owner();
		if (owner == null || !owner.isAlive() || owner.isInWater() || warrior.level().getGameTime() < nextAllowed) {
			return false;
		}
		if (warrior.distanceTo(owner) > MAX_OWNER_DIST) {
			return false;
		}
		return freeAbove(warrior, 16) >= MIN_HEADROOM && freeAbove(owner, 16) >= MIN_HEADROOM;
	}

	@Override
	public boolean canContinueToUse() {
		// Режим сменили в полёте: продолжаем до посадки (tick переводит в LAND)
		return warrior.isAirSurvey() && !done();
	}

	private boolean landed;

	private boolean done() {
		return landed;
	}

	@Override
	public void start() {
		phase = Phase.TAKEOFF;
		phaseTicks = 0;
		launchWait = 8;
		launched = false;
		landed = false;
		sky = true;
		skyCheck = 0;
		lostOwner = 0;
		if (escort) {
			altitude = 0.0;
			launchWait = 2;
			if (warrior.isFallFlying() || !warrior.onGround()) {
				// Уже в воздухе (догнал владельца): сразу летим рядом
				launched = true;
				phase = Phase.CIRCLE;
			}
		}
		spin = warrior.getRandom().nextBoolean() ? 1 : -1;
		warrior.getNavigation().stop();
		warrior.setAirSurvey(true);
		Player owner = owner();
		angle = owner == null ? 0.0 : Math.atan2(warrior.getZ() - owner.getZ(), warrior.getX() - owner.getX());
	}

	@Override
	public void stop() {
		if (warrior.isFallFlying()) {
			warrior.stopFallFlying();
		}
		warrior.fallDistance = 0.0F;
		warrior.setAirSurvey(false);
		if (!warrior.isSurveying()) {
			// Не разведка: снимаем элитры, возвращаем боевую экипировку
			enderman21.nullarmy.entity.NullGear.refresh(warrior);
		}
		nextAllowed = warrior.level().getGameTime() + COOLDOWN;
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		Player owner = owner();
		if (!(warrior.level() instanceof ServerLevel level)) {
			landed = true;
			return;
		}
		if (owner == null || !owner.isAlive()) {
			// Владельца нет: просто идём на посадку, не снимая элитры в воздухе
			if (phase != Phase.LAND) {
				switchTo(Phase.LAND);
			}
			phaseTicks++;
			land(null);
			return;
		}
		phaseTicks++;
		if (!escort && !warrior.isSurveying() && phase != Phase.LAND) {
			// Режим сменили с Survey прямо в полёте: плавно садимся
			switchTo(Phase.LAND);
		}
		if (escort) {
			escortTick(level, owner);
			return;
		}
		altitude = altitudeFor(owner);
		radius = net.minecraft.util.Mth.clamp(NullConfig.surveyAirRadius, 6.0, 64.0);
		// Не дальше прорисовки (минус два чанка запаса) и не дальше настройки
		int view = level.getServer() == null ? 8 : level.getServer().getPlayerList().getViewDistance();
		leash = Math.max(radius + 8.0, Math.min(NullConfig.surveyAirLeash, (view - 2) * 16.0));
		keepElytra();
		// Небо над владельцем и над собой: проверяем раз в секунду
		if (++skyCheck >= 20) {
			skyCheck = 0;
			sky = freeAbove(owner, (int) ALTITUDE + 4) >= MIN_HEADROOM && !owner.isInWater();
		}
		// Поддерживаем планирование (элитры надеты в setAirSurvey)
		if (launched && !warrior.onGround() && !warrior.isFallFlying() && phase != Phase.LAND && phaseTicks >= 2) {
			warrior.startGliding();
		}
		switch (phase) {
			case TAKEOFF -> takeoff(level, owner);
			case CIRCLE -> circle(level, owner);
			case LAND -> land(owner);
		}
	}

	/** Элитры ломаются от полёта (1 прочность за 10 тиков), и через пару минут полёт «выключался»: чиним каждый тик и возвращаем, если слетели. */
	private void keepElytra() {
		net.minecraft.world.item.ItemStack chest = warrior.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
		if (!chest.is(net.minecraft.world.item.Items.ELYTRA)) {
			warrior.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA));
		} else if (chest.getDamageValue() > 0) {
			chest.setDamageValue(0);
		}
	}

	private void switchTo(Phase next) {
		EndermanSNull.LOGGER.debug("[survey-air] {} -> {}", phase, next);
		phase = next;
		phaseTicks = 0;
	}

	private void takeoff(ServerLevel level, Player owner) {
		if (!launched) {
			warrior.getNavigation().stop();
			level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 0.2, warrior.getZ(), 2, 0.2, 0.05, 0.2, 0.02);
			warrior.getLookControl().setLookAt(owner, 60.0F, 60.0F);
			if (--launchWait <= 0) {
				Vec3 h = horizontal(owner);
				warrior.setDeltaMovement(h.x * 0.3, 1.3, h.z * 0.3);
				warrior.fallDistance = 0.0F;
				launched = true;
				level.sendParticles(ParticleTypes.FIREWORK, warrior.getX(), warrior.getY() + 0.1, warrior.getZ(), 30, 0.3, 0.1, 0.3, 0.1);
				AbilityUtil.sound(warrior, SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.5F, 1.0F);
				phaseTicks = 0;
			}
			return;
		}
		Vec3 up = climb(owner, 50.0);
		aim(climb(owner, 12.0));
		if (warrior.isFallFlying()) {
			boost(up);
			if (phaseTicks % 6 == 0) {
				trail(level, true);
			} else {
				trail(level, false);
			}
		}
		double target = owner.getY() + altitude;
		if (warrior.getY() >= target - 3.0 || phaseTicks > 50) {
			switchTo(Phase.CIRCLE);
		} else if (!sky) {
			switchTo(Phase.LAND);
		}
	}

	private void circle(ServerLevel level, Player owner) {
		if (!sky) {
			switchTo(Phase.LAND);
			return;
		}
		double cx = owner.getX();
		double cz = owner.getZ();
		double current = Math.atan2(warrior.getZ() - cz, warrior.getX() - cx);
		angle = current + spin * 0.45;
		double r = Math.hypot(warrior.getX() - cx, warrior.getZ() - cz);
		// Планер поворачивает по большой дуге и расползается наружу: чем дальше от круга, тем ближе к центру целимся
		double targetR = r > radius ? Math.max(0.0, radius - (r - radius) * 1.2) : radius;
		// Дальше от владельца или в сторону незагруженных чанков не уходим: прямо к центру
		Vec3 m0 = warrior.getDeltaMovement();
		net.minecraft.core.BlockPos ahead = net.minecraft.core.BlockPos.containing(warrior.position().add(m0.scale(12.0)));
		if (r > leash || !level.hasChunkAt(ahead)) {
			targetR = 0.0;
		}
		Vec3 point = new Vec3(cx + Math.cos(angle) * targetR, owner.getY() + altitude, cz + Math.sin(angle) * targetR);
		Vec3 dir = point.subtract(warrior.position());
		if (dir.lengthSqr() < 1.0e-4) {
			dir = new Vec3(1.0, 0.0, 0.0);
		}
		dir = dir.normalize();
		// Не слишком круто вверх и вниз: планирование держим пологим
		double y = Math.max(-0.30, Math.min(0.40, dir.y));
		double flat = Math.sqrt(Math.max(0.0, 1.0 - y * y));
		double hl = Math.hypot(dir.x, dir.z);
		Vec3 aimDir = hl < 1.0e-4 ? new Vec3(1.0, y, 0.0) : new Vec3(dir.x / hl * flat, y, dir.z / hl * flat);
		aim(aimDir);
		Vec3 m = warrior.getDeltaMovement();
		double speed = Math.hypot(m.x, m.z);
		boolean low = warrior.getY() < owner.getY() + altitude - 5.0;
		// Скорость ограничена: на большой скорости радиус поворота растёт
		if (speed > MAX_SPEED) {
			warrior.setDeltaMovement(m.x * MAX_SPEED / speed, m.y, m.z * MAX_SPEED / speed);
		}
		if (warrior.isFallFlying() && (speed < 0.9 || low)) {
			boost(low ? new Vec3(aimDir.x, Math.max(aimDir.y, 0.15), aimDir.z).normalize() : aimDir);
			trail(level, phaseTicks % 20 < 2);
		} else if (!warrior.isFallFlying() && !warrior.onGround()) {
			// Сорвался с планирования: заходим на посадку
			switchTo(Phase.LAND);
		}
	}

	private void escortTick(ServerLevel level, Player owner) {
		altitude = 0.0;
		keepElytra();
		if (launched && !warrior.onGround() && !warrior.isFallFlying() && phase != Phase.LAND && phaseTicks >= 2) {
			warrior.startGliding();
		}
		lostOwner = owner.isFallFlying() ? 0 : lostOwner + 1;
		if (phase != Phase.LAND && (lostOwner > 40 || warrior.distanceTo(owner) > 110.0 || owner.isInWater())) {
			switchTo(Phase.LAND);
		}
		switch (phase) {
			case TAKEOFF -> takeoff(level, owner);
			case CIRCLE -> escortFollow(level, owner);
			case LAND -> land(owner);
		}
	}

	/** Держимся сбоку и чуть позади владельца, подгоняя скорость под его скорость. */
	private void escortFollow(ServerLevel level, Player owner) {
		Vec3 ov = owner.getDeltaMovement();
		double os = Math.hypot(ov.x, ov.z);
		Vec3 fwd;
		if (os > 0.05) {
			fwd = new Vec3(ov.x / os, 0.0, ov.z / os);
		} else {
			Vec3 look = owner.getLookAngle();
			double l = Math.hypot(look.x, look.z);
			fwd = l < 1.0e-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(look.x / l, 0.0, look.z / l);
		}
		Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
		double side = (warrior.getId() % 2 == 0 ? 1.0 : -1.0) * 5.0;
		Vec3 point = owner.position().add(fwd.scale(-6.0)).add(right.scale(side)).add(0.0, 1.5, 0.0);
		Vec3 dir = point.subtract(warrior.position());
		double d = dir.length();
		if (d < 1.0e-4) {
			dir = fwd;
		} else {
			dir = dir.scale(1.0 / d);
		}
		double y = Math.max(-0.5, Math.min(0.5, dir.y));
		double flat = Math.sqrt(Math.max(0.0, 1.0 - y * y));
		double hl = Math.hypot(dir.x, dir.z);
		Vec3 aimDir = hl < 1.0e-4 ? new Vec3(fwd.x * flat, y, fwd.z * flat) : new Vec3(dir.x / hl * flat, y, dir.z / hl * flat);
		aim(aimDir);
		Vec3 m = warrior.getDeltaMovement();
		double speed = Math.hypot(m.x, m.z);
		double maxSpeed = Math.max(MAX_SPEED, os * 1.15 + 0.3);
		if (speed > maxSpeed) {
			warrior.setDeltaMovement(m.x * maxSpeed / speed, m.y, m.z * maxSpeed / speed);
		}
		if (warrior.isFallFlying() && (speed < 0.9 || (d > 12.0 && speed < os + 0.6) || d > 28.0)) {
			boost(aimDir);
			trail(level, phaseTicks % 20 < 2);
		} else if (!warrior.isFallFlying() && !warrior.onGround()) {
			switchTo(Phase.LAND);
		}
	}

	private void land(Player owner) {
		Vec3 toOwner = owner == null ? warrior.getLookAngle()
				: new Vec3(owner.getX() - warrior.getX(), 0.0, owner.getZ() - warrior.getZ());
		toOwner = new Vec3(toOwner.x, 0.0, toOwner.z);
		Vec3 flat = toOwner.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : toOwner.normalize();
		// Высоко над землёй снижаемся круче (планирование выключится у самой земли)
		double dive = groundDistance(warrior, 64) > 30 ? -0.5 : -0.2;
		aim(new Vec3(flat.x, dive, flat.z).normalize());
		if (!warrior.level().noCollision(warrior, warrior.getBoundingBox().move(0.0, -2.0, 0.0)) && warrior.isFallFlying()) {
			warrior.stopFallFlying();
		}
		if (warrior.onGround() || phaseTicks > 900) {
			landed = true;
		}
	}

	private Vec3 horizontal(Player owner) {
		double dx = owner.getX() - warrior.getX();
		double dz = owner.getZ() - warrior.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		return len < 1.0e-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(dx / len, 0.0, dz / len);
	}

	private Vec3 climb(Player owner, double pitchDeg) {
		Vec3 h = horizontal(owner);
		double p = Math.toRadians(pitchDeg);
		return new Vec3(h.x * Math.cos(p), Math.sin(p), h.z * Math.cos(p));
	}

	private void aim(Vec3 dir) {
		Vec3 p = warrior.getEyePosition().add(dir.scale(16.0));
		warrior.getLookControl().setLookAt(p.x, p.y, p.z, 180.0F, 180.0F);
		warrior.steerYaw(dir, 9.0F);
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
}
