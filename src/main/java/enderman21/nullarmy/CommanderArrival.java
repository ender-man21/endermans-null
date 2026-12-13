package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Прилёт командира после призыва: он появляется в воздухе на заданном расстоянии (commanderArrivalDistance), летит к владельцу
 * на элитрах и приземляется рядом. Чанки вдоль маршрута (3x3 вокруг него) принудительно загружаются и отпускаются по мере полёта.
 * Если за 30 секунд не долетел (пещера, препятствия, смена измерения), переносится к владельцу.
 */
public final class CommanderArrival {
	private static final int MAX_TICKS = 600;
	private static final double CRUISE_ABOVE = 14.0;

	private static final class Flight {
		final ServerLevel level;
		final UUID owner;
		final NullWarrior commander;
		final Set<Long> forced = new HashSet<>();
		int ticks;
		boolean landing;

		Flight(ServerLevel level, UUID owner, NullWarrior commander) {
			this.level = level;
			this.owner = owner;
			this.commander = commander;
		}
	}

	private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();

	private CommanderArrival() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CommanderArrival::tick);
	}

	/** Ставит уже созданного командира в точку на расстоянии и запускает полёт к владельцу. Возвращает false, если не вышло (останется рядом). */
	public static boolean begin(ServerPlayer owner, NullWarrior commander) {
		return begin(owner, commander, NullConfig.commanderArrivalDistance);
	}

	public static boolean begin(ServerPlayer owner, NullWarrior commander, int dist) {
		if (dist <= 0 || !(owner.level() instanceof ServerLevel level)) {
			return false;
		}
		// Под землёй (пещера, Незер) пролететь невозможно: командир появляется сразу рядом
		if (!level.canSeeSky(owner.blockPosition())) {
			return false;
		}
		double ang = owner.getRandom().nextDouble() * Math.PI * 2.0;
		double x = owner.getX() + Math.cos(ang) * dist;
		double z = owner.getZ() + Math.sin(ang) * dist;
		level.getChunk(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4);
		double ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		double y = Math.max(ground, owner.getY()) + CRUISE_ABOVE + 6.0;
		commander.getNavigation().stop();
		commander.setPos(x, y, z);
		// Защита на время полёта: поглощение вместо неуязвимости
		commander.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, MAX_TICKS + 100, 9));
		commander.setAirSurvey(true);
		commander.startGliding();
		commander.fallDistance = 0.0F;
		Vec3 toOwner = owner.position().subtract(x, y, z);
		commander.setDeltaMovement(toOwner.normalize().scale(1.0));
		FLIGHTS.put(owner.getUUID(), new Flight(level, owner.getUUID(), commander));
		CommanderLog.send(owner, "terminal.endermans-null.arrival", dist);
		return true;
	}

	/** Прерывает прилёт (смена режима, отзыв): командир сразу оказывается рядом с владельцем. */
	public static void cancel(ServerPlayer owner) {
		Flight f = FLIGHTS.remove(owner.getUUID());
		if (f != null) {
			finish(f, owner, true);
		}
	}

	private static void tick(MinecraftServer server) {
		if (FLIGHTS.isEmpty()) {
			return;
		}
		Iterator<Flight> it = FLIGHTS.values().iterator();
		while (it.hasNext()) {
			Flight f = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(f.owner);
			if (owner == null || !f.commander.isAlive() || f.commander.level() != f.level) {
				finish(f, owner, false);
				it.remove();
				continue;
			}
			f.ticks++;
			if (owner.level() != f.level || f.ticks > MAX_TICKS) {
				finish(f, owner, true);
				it.remove();
				continue;
			}
			if (step(f, owner)) {
				finish(f, owner, false);
				it.remove();
			}
		}
	}

	/** Один тик полёта; true, когда командир приземлился. */
	private static boolean step(Flight f, ServerPlayer owner) {
		NullWarrior c = f.commander;
		c.setTarget(null);
		if (c.getY() < owner.getY() - 120.0) {
			// Страховка от падения в пустоту: сразу к владельцу
			f.ticks = MAX_TICKS + 1;
			c.setPos(owner.getX(), owner.getY() + 2.0, owner.getZ());
			c.setDeltaMovement(Vec3.ZERO);
			c.fallDistance = 0.0F;
			return false;
		}
		holdChunks(f);
		double dx = owner.getX() - c.getX();
		double dz = owner.getZ() - c.getZ();
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal < 10.0) {
			f.landing = true;
		}
		Vec3 aim = f.landing
				? owner.position().add(0.0, 0.5, 0.0)
				: new Vec3(owner.getX(), Math.max(owner.getY() + CRUISE_ABOVE, c.getY() - 1.0), owner.getZ());
		Vec3 to = aim.subtract(c.position());
		if (to.lengthSqr() < 1.0e-4) {
			return false;
		}
		Vec3 dir = to.normalize();
		if (c.onGround()) {
			if (!f.landing && f.ticks > 40) {
				f.ticks = MAX_TICKS + 1; // застрял на земле далеко от владельца: перенос
			}
			return f.landing;
		}
		if (f.landing && c.getY() - owner.getY() < 4.0) {
			// Почти на земле: гасим планирование, мягкое падение
			if (c.isFallFlying()) {
				c.stopFallFlying();
			}
			c.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0));
			return false;
		}
		if (!c.isFallFlying()) {
			c.startGliding();
		}
		// Тело строго по курсу полёта: поворот и наклон выставляются напрямую (иначе летит боком или ногами вперёд)
		c.steerYaw(dir, 180.0F);
		float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, dir.y))));
		c.setXRot(pitch);
		Vec3 m = c.getDeltaMovement();
		double speed = f.landing ? 0.9 : 1.7;
		c.setDeltaMovement(m.lerp(dir.scale(speed), 0.12));
		c.fallDistance = 0.0F;
		f.level.sendParticles(ParticleTypes.FIREWORK, c.getX(), c.getY() + 0.3, c.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
		return false;
	}

	/** Держит загруженными чанки 3x3 вокруг командира, остальные отпускает. */
	private static void holdChunks(Flight f) {
		int cx = ((int) Math.floor(f.commander.getX())) >> 4;
		int cz = ((int) Math.floor(f.commander.getZ())) >> 4;
		Set<Long> want = new HashSet<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				want.add(key(cx + dx, cz + dz));
			}
		}
		for (long k : want) {
			if (f.forced.add(k)) {
				f.level.setChunkForced((int) (k >> 32), (int) k, true);
			}
		}
		Iterator<Long> it = f.forced.iterator();
		while (it.hasNext()) {
			long k = it.next();
			if (!want.contains(k)) {
				f.level.setChunkForced((int) (k >> 32), (int) k, false);
				it.remove();
			}
		}
	}

	private static long key(int cx, int cz) {
		return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
	}

	private static void finish(Flight f, ServerPlayer owner, boolean teleport) {
		for (long k : f.forced) {
			f.level.setChunkForced((int) (k >> 32), (int) k, false);
		}
		f.forced.clear();
		NullWarrior c = f.commander;
		if (!c.isAlive()) {
			return;
		}
		c.removeEffect(MobEffects.ABSORPTION);
		if (c.isFallFlying()) {
			c.stopFallFlying();
		}
		if (teleport && owner != null && owner.level() == c.level()) {
			f.level.sendParticles(ParticleTypes.PORTAL, c.getX(), c.getY() + 1.0, c.getZ(), 30, 0.4, 0.9, 0.4, 0.4);
			c.setPos(owner.getX() + 2.0, owner.getY(), owner.getZ() + 2.0);
			c.setDeltaMovement(Vec3.ZERO);
		}
		c.fallDistance = 0.0F;
		c.setAirSurvey(false);
		if (owner != null) {
			f.level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8F, 1.2F);
			CommanderLog.send(owner, "terminal.endermans-null.arrived");
		}
	}
}
