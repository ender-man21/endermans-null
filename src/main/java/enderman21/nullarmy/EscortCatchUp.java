package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Помощь сопровождению в полёте: когда владелец летит на элитрах, а командир далеко (стоит на земле дальше 45 блоков,
 * отстал в воздухе дальше 90 блоков или вообще остался в незагруженном чанке), он переносится к владельцу и сразу
 * летит рядом. Незагруженного командира сперва «будят»: на пару секунд принудительно грузится чанок из реестра.
 */
public final class EscortCatchUp {
	private static final double GROUND_RANGE = 45.0;
	private static final double AIR_RANGE = 90.0;
	/** Сколько проверок (каждые 5 тиков) ждём, пока загрузится чанок командира. */
	private static final int WAIT_CHECKS = 20;

	private static final class Pending {
		final ServerLevel level;
		final int cx;
		final int cz;
		int checks;

		Pending(ServerLevel level, int cx, int cz) {
			this.level = level;
			this.cx = cx;
			this.cz = cz;
		}
	}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private EscortCatchUp() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(EscortCatchUp::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		for (ServerPlayer owner : server.getPlayerList().getPlayers()) {
			Pending pending = PENDING.get(owner.getUUID());
			if (!owner.isAlive() || !owner.isFallFlying()) {
				release(owner.getUUID());
				continue;
			}
			String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(owner));
			if (armyId.isEmpty() || !CommanderStore.isActive(armyId)
					|| !CommanderStore.option(armyId, CommanderStore.OPT_ESCORT)
					|| CommanderStore.mode(armyId) == NullWarrior.CommanderMode.SURVEY.ordinal()) {
				release(owner.getUUID());
				continue;
			}
			NullWarrior commander = NullArmy.findCommander(server, owner);
			if (commander != null && commander.isAlive()) {
				release(owner.getUUID());
				if (commander.level() != owner.level() || commander.isSurveying() || commander.getMode() == NullWarrior.Mode.REST
						|| (commander.usesMace() && commander.getTarget() != null)) {
					continue;
				}
				double d = commander.distanceTo(owner);
				boolean airborne = !commander.onGround() && commander.isFallFlying();
				if ((!airborne && d > GROUND_RANGE) || (airborne && d > AIR_RANGE)) {
					bring(owner, commander);
				}
				continue;
			}
			// Командир не загружен: будим по реестру
			if (pending == null) {
				ArmyRegistry.Entry e = commanderEntry(armyId);
				if (e == null) {
					continue;
				}
				ServerLevel level = levelOf(server, e.dim);
				if (level == null || level != owner.level()) {
					continue;
				}
				int cx = ((int) Math.floor(e.x)) >> 4;
				int cz = ((int) Math.floor(e.z)) >> 4;
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						level.setChunkForced(cx + dx, cz + dz, true);
					}
				}
				PENDING.put(owner.getUUID(), new Pending(level, cx, cz));
			} else if (++pending.checks > WAIT_CHECKS) {
				release(owner.getUUID());
			}
		}
	}

	private static void release(UUID owner) {
		Pending p = PENDING.remove(owner);
		if (p == null) {
			return;
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				p.level.setChunkForced(p.cx + dx, p.cz + dz, false);
			}
		}
	}

	private static ArmyRegistry.Entry commanderEntry(String armyId) {
		for (ArmyRegistry.Entry e : ArmyRegistry.entries(armyId).values()) {
			if (e.commander) {
				return e;
			}
		}
		return null;
	}

	private static ServerLevel levelOf(MinecraftServer server, String dim) {
		for (ServerLevel level : server.getAllLevels()) {
			if (ArmyRegistry.dimKey(level).equals(dim)) {
				return level;
			}
		}
		return null;
	}

	/** Переносит командира к владельцу (чуть позади, в воздухе) и пускает в полёт с его скоростью. */
	private static void bring(ServerPlayer owner, NullWarrior commander) {
		if (!(owner.level() instanceof ServerLevel level)) {
			return;
		}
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
		Vec3[] candidates = {
				owner.position().add(fwd.scale(-5.0)).add(right.scale(4.0)).add(0.0, 1.0, 0.0),
				owner.position().add(fwd.scale(-5.0)).add(right.scale(-4.0)).add(0.0, 1.0, 0.0),
				owner.position().add(0.0, 3.0, 0.0)
		};
		Vec3 spot = null;
		for (Vec3 c : candidates) {
			if (level.noCollision(commander, commander.getBoundingBox().move(c.x - commander.getX(), c.y - commander.getY(), c.z - commander.getZ()))) {
				spot = c;
				break;
			}
		}
		if (spot == null) {
			return;
		}
		level.sendParticles(ParticleTypes.PORTAL, commander.getX(), commander.getY() + 1.0, commander.getZ(), 30, 0.4, 0.9, 0.4, 0.4);
		commander.getNavigation().stop();
		commander.setPos(spot.x, spot.y, spot.z);
		commander.setDeltaMovement(ov);
		commander.fallDistance = 0.0F;
		commander.setAirSurvey(true);
		commander.startGliding();
		level.sendParticles(ParticleTypes.PORTAL, spot.x, spot.y + 1.0, spot.z, 30, 0.4, 0.9, 0.4, 0.4);
	}
}
