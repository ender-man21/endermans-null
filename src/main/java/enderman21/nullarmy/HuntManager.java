package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.network.HuntStatePayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Охоты по цели-игроку. Один скрипт для двух пресетов: Hunters (генералы армии владельца тотема) и Wraiths
 * (отдельные невидимые наёмники без владельца). Охота кончается смертью цели или ручной остановкой.
 * Охоты живут только в памяти: после перезапуска сервера Wraiths исчезают, а Hunters возвращаются к службе.
 */
public final class HuntManager {
	/** Отряд появляется у края дальности симуляции цели (дальше воины замерзают в незагруженных чанках). */
	private static final double MAX_SPAWN_RADIUS = 72.0;
	private static final double MIN_SPAWN_RADIUS = 28.0;
	/** Радиус, на котором кольцо останавливается перед атакой, и на каком расстоянии ближайшего охотника начинается атака. */
	private static final double RING_MIN = 9.0;
	private static final double STRIKE_DISTANCE = 12.0;
	/** Сколько тиков отряд скрытно сближается, прежде чем атаковать в любом случае. */
	private static final long STALK_LIMIT = 1800L;
	/** Пауза между переносами одного воина, тиков. */
	private static final long RELOCATE_COOLDOWN = 100L;
	/** Сколько тиков охота ждёт цель, вышедшую из игры. */
	private static final long OFFLINE_LIMIT = 6000L;
	public static final int DEFAULT_WRAITHS = 3;

	private static final class Hunt {
		final UUID target;
		/** Владелец тотема для Hunters, null для Wraiths. */
		@Nullable
		final UUID owner;
		final boolean wraith;
		final List<UUID> members = new ArrayList<>();
		long offlineSince = -1L;
		int wraithSeq;
		boolean attack;
		long startedAt = -1L;

		Hunt(UUID target, @Nullable UUID owner, boolean wraith) {
			this.target = target;
			this.owner = owner;
			this.wraith = wraith;
		}
	}

	private static final List<Hunt> HUNTS = new ArrayList<>();
	private static final Map<UUID, Long> LAST_MOVE = new HashMap<>();

	private HuntManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HuntManager::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (victim instanceof ServerPlayer player) {
				endAgainst(player.getUUID(), "message.endermans-null.hunt_target_dead");
			}
		});
	}

	/** Входит ли воин в какую-то идущую охоту. */
	public static boolean isMember(UUID warrior) {
		for (Hunt h : HUNTS) {
			if (h.members.contains(warrior)) {
				return true;
			}
		}
		return false;
	}

	/** Радиус появления: у края дальности симуляции цели, но не дальше MAX_SPAWN_RADIUS. */
	private static double spawnRadius(MinecraftServer server) {
		double edge = (server.getPlayerList().getSimulationDistance() - 1) * 16.0 - 8.0;
		return Math.max(MIN_SPAWN_RADIUS, Math.min(MAX_SPAWN_RADIUS, edge));
	}

	/** Дальше этого от цели воин считается потерянным и переносится заново. */
	private static double loseRadius(MinecraftServer server) {
		return spawnRadius(server) + 10.0;
	}

	// ---- запуск ----

	/** Hunters: до count генералов армии owner идут за target. Возвращает, сколько отправлено. */
	public static int startHunters(ServerPlayer owner, ServerPlayer target, int count) {
		MinecraftServer server = owner.level().getServer();
		if (server == null || owner == target) {
			return 0;
		}
		stopOwner(owner, false);
		List<NullWarrior> generals = new ArrayList<>();
		for (NullWarrior w : NullArmy.warriorsOf(server, owner.getUUID())) {
			if (w.getRank() == NullWarrior.Rank.GENERAL && w.getHuntTarget() == null && !w.isSurveying()) {
				generals.add(w);
			}
		}
		generals.sort(Comparator.comparingInt(Entity::getId));
		Hunt hunt = new Hunt(target.getUUID(), owner.getUUID(), false);
		ServerLevel dest = target.level();
		int sent = 0;
		int total = Math.min(count, generals.size());
		double base = target.getRandom().nextDouble() * Math.PI * 2.0;
		for (NullWarrior w : generals) {
			if (sent >= count) {
				break;
			}
			if (w.getBehavior() == NullWarrior.Behavior.PACIFIST) {
				w.setBehavior(NullWarrior.Behavior.NEUTRAL);
			}
			w.setMode(NullWarrior.Mode.FOLLOW);
			hunt.members.add(w.getUUID());
			NullWarrior placed = place(dest, target, w, base + sent * (Math.PI * 2.0 / Math.max(1, total)));
			(placed == null ? w : placed).setHuntTarget(target.getUUID());
			sent++;
		}
		if (sent > 0) {
			hunt.startedAt = server.getTickCount();
			HUNTS.add(hunt);
			updateStalk(server, hunt, target);
		}
		return sent;
	}

	/** Wraiths: count наёмников появляются вокруг target (на горизонте). Возвращает, сколько появилось. */
	public static int startWraiths(ServerPlayer target, int count) {
		Hunt hunt = new Hunt(target.getUUID(), null, true);
		int made = 0;
		double base = target.getRandom().nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < count; i++) {
			if (spawnWraith(hunt, target, base + i * (Math.PI * 2.0 / Math.max(1, count)))) {
				made++;
			}
		}
		if (made > 0) {
			MinecraftServer server = target.level().getServer();
			hunt.startedAt = server == null ? 0L : server.getTickCount();
			HUNTS.add(hunt);
			if (server != null) {
				updateStalk(server, hunt, target);
			}
		}
		return made;
	}

	private static boolean spawnWraith(Hunt hunt, ServerPlayer target, double angle) {
		ServerLevel level = target.level();
		NullWarrior w = ModEntities.NULL_WARRIOR.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (w == null) {
			return false;
		}
		Vec3 spot = spot(level, w, target.position(), spawnRadius(level.getServer()) - 10.0, spawnRadius(level.getServer()), target.getRandom(), angle);
		if (spot == null) {
			return false;
		}
		w.setPos(spot.x, spot.y, spot.z);
		hunt.wraithSeq++;
		w.makeWraith(hunt.wraithSeq);
		w.setHuntTarget(target.getUUID());
		hunt.members.add(w.getUUID());
		level.addFreshEntity(w);
		puff(level, spot);
		return true;
	}

	// ---- остановка ----

	/** Останавливает охоту Hunters, начатую владельцем. */
	public static boolean stopOwner(ServerPlayer owner, boolean notify) {
		boolean any = false;
		Iterator<Hunt> it = HUNTS.iterator();
		while (it.hasNext()) {
			Hunt h = it.next();
			if (!h.wraith && owner.getUUID().equals(h.owner)) {
				release(owner.level().getServer(), h);
				it.remove();
				any = true;
			}
		}
		if (any && notify) {
			owner.sendSystemMessage(Component.translatable("message.endermans-null.hunt_stopped"), true);
		}
		return any;
	}

	/** Останавливает все охоты (Hunters и Wraiths) на игрока. */
	public static boolean stopTarget(MinecraftServer server, UUID target) {
		boolean any = false;
		Iterator<Hunt> it = HUNTS.iterator();
		while (it.hasNext()) {
			Hunt h = it.next();
			if (h.target.equals(target)) {
				release(server, h);
				it.remove();
				any = true;
			}
		}
		return any;
	}

	private static void endAgainst(UUID target, String messageKey) {
		MinecraftServer server = null;
		Iterator<Hunt> it = HUNTS.iterator();
		while (it.hasNext()) {
			Hunt h = it.next();
			if (!h.target.equals(target)) {
				continue;
			}
			if (server == null) {
				server = SERVER;
			}
			if (server != null) {
				release(server, h);
				if (h.owner != null) {
					ServerPlayer owner = server.getPlayerList().getPlayer(h.owner);
					if (owner != null) {
						owner.sendSystemMessage(Component.translatable(messageKey), true);
						sendStatus(owner);
					}
				}
			}
			it.remove();
		}
	}

	@Nullable
	private static MinecraftServer SERVER;

	/** Освобождает участников: Wraiths исчезают, Hunters возвращаются к армии. */
	private static void release(@Nullable MinecraftServer server, Hunt h) {
		if (server == null) {
			return;
		}
		for (UUID id : h.members) {
			NullWarrior w = find(server, id);
			if (w == null) {
				continue;
			}
			LAST_MOVE.remove(id);
			if (w.isWraith()) {
				if (w.level() instanceof ServerLevel level) {
					NullArmy.vanish(w, level);
				}
			} else {
				w.setHuntTarget(null);
				w.getNavigation().stop();
			}
		}
		h.members.clear();
	}

	// ---- тик ----

	private static void tick(MinecraftServer server) {
		SERVER = server;
		if (HUNTS.isEmpty() || server.getTickCount() % 10 != 0) {
			return;
		}
		Iterator<Hunt> it = HUNTS.iterator();
		while (it.hasNext()) {
			Hunt h = it.next();
			ServerPlayer target = server.getPlayerList().getPlayer(h.target);
			if (target == null || !target.isAlive()) {
				if (h.offlineSince < 0) {
					h.offlineSince = server.getTickCount();
				} else if (server.getTickCount() - h.offlineSince > OFFLINE_LIMIT) {
					release(server, h);
					it.remove();
				}
				continue;
			}
			h.offlineSince = -1L;
			// Живые участники и переносы
			List<UUID> gone = new ArrayList<>();
			int respawn = 0;
			for (UUID id : new ArrayList<>(h.members)) {
				NullWarrior w = find(server, id);
				if (w == null || !w.isAlive()) {
					gone.add(id);
					continue;
				}
				if (w.level() == target.level()) {
					if (w.distanceToSqr(target) > loseRadius(server) * loseRadius(server)) {
						relocate(server, target, w);
					}
				} else if (w.isWraith()) {
					// Цель сменила измерение: Wraith появляется там заново
					if (w.level() instanceof ServerLevel level) {
						NullArmy.vanish(w, level);
					}
					gone.add(id);
					respawn++;
				}
			}
			h.members.removeAll(gone);
			for (int i = 0; i < respawn; i++) {
				spawnWraith(h, target, Double.NaN);
			}
			if (!h.members.isEmpty()) {
				if (!h.attack) {
					if (shouldStrike(server, h, target)) {
						h.attack = true;
						for (UUID id : h.members) {
							NullWarrior w = find(server, id);
							if (w != null) {
								w.setHuntAttack(true);
								w.setTarget(target);
							}
						}
					} else {
						updateStalk(server, h, target);
					}
				}
			}
			// пустой отряд = охота закончена
			if (h.members.isEmpty()) {
				if (h.owner != null) {
					ServerPlayer owner = server.getPlayerList().getPlayer(h.owner);
					if (owner != null) {
						owner.sendSystemMessage(Component.translatable("message.endermans-null.hunt_no_hunters"), true);
						sendStatus(owner);
					}
				}
				it.remove();
			}
		}
	}

	/** Атака начинается, когда кто-то подошёл на дистанцию удара, кого-то ударили или время сближения вышло. */
	private static boolean shouldStrike(MinecraftServer server, Hunt h, ServerPlayer target) {
		if (server.getTickCount() - h.startedAt > STALK_LIMIT) {
			return true;
		}
		for (UUID id : h.members) {
			NullWarrior w = find(server, id);
			if (w == null) {
				continue;
			}
			if (w.hurtTime > 0) {
				return true;
			}
			if (w.level() == target.level() && w.distanceToSqr(target) <= STRIKE_DISTANCE * STRIKE_DISTANCE) {
				return true;
			}
		}
		return false;
	}

	/** Каждому охотнику задаётся точка чуть ближе к цели по спирали: кольцо сжимается, не показываясь на прямой. */
	private static void updateStalk(MinecraftServer server, Hunt h, ServerPlayer target) {
		ServerLevel level = target.level();
		boolean surface = level.dimension() == Level.OVERWORLD || level.dimension() == Level.END;
		for (UUID id : h.members) {
			NullWarrior w = find(server, id);
			if (w == null || w.level() != level) {
				continue;
			}
			double dx = w.getX() - target.getX();
			double dz = w.getZ() - target.getZ();
			double d = Math.sqrt(dx * dx + dz * dz);
			double ang = Math.atan2(dz, dx) + 0.12;
			double r = Math.max(RING_MIN, d - 5.0);
			double x = target.getX() + Math.cos(ang) * r;
			double z = target.getZ() + Math.sin(ang) * r;
			double y = w.getY();
			int bx = (int) Math.floor(x);
			int bz = (int) Math.floor(z);
			if (surface && level.hasChunk(bx >> 4, bz >> 4)) {
				y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
			}
			w.setStalkPos(new Vec3(x, y, z));
		}
	}

	private static void relocate(MinecraftServer server, ServerPlayer target, NullWarrior w) {
		long now = server.getTickCount();
		Long last = LAST_MOVE.get(w.getUUID());
		if (last != null && now - last < RELOCATE_COOLDOWN) {
			return;
		}
		LAST_MOVE.put(w.getUUID(), now);
		place(target.level(), target, w, Double.NaN);
	}

	/** Переносит воина на горизонт вокруг цели. Возвращает перенесённую сущность или null, если места не нашлось. */
	@Nullable
	private static NullWarrior place(ServerLevel dest, ServerPlayer target, NullWarrior w, double angle) {
		double r = spawnRadius(dest.getServer());
		Vec3 spot = spot(dest, w, target.position(), r - 10.0, r, target.getRandom(), angle);
		if (spot == null) {
			return null;
		}
		puff(w.level() instanceof ServerLevel src ? src : dest, w.position());
		NullWarrior result = w;
		if (w.level() == dest) {
			w.setPos(spot.x, spot.y, spot.z);
		} else {
			Entity moved = w.teleport(new TeleportTransition(dest, spot, Vec3.ZERO,
					w.getYRot(), w.getXRot(), TeleportTransition.DO_NOTHING));
			if (moved instanceof NullWarrior nw) {
				result = nw;
			} else {
				return null;
			}
		}
		result.getNavigation().stop();
		puff(dest, spot);
		return result;
	}

	/** Свободная точка с опорой под ногами в кольце вокруг center; null, если не нашлось. */
	@Nullable
	private static Vec3 spot(ServerLevel level, NullWarrior w, Vec3 center, double minR, double maxR, RandomSource rnd, double angle) {
		boolean surface = level.dimension() == Level.OVERWORLD || level.dimension() == Level.END;
		for (int attempt = 0; attempt < 14; attempt++) {
			double shrink = attempt < 7 ? 1.0 : 0.6;
			// первые попытки держат заданный угол кольца, потом любой
			double ang = (Double.isNaN(angle) || attempt >= 4) ? rnd.nextDouble() * Math.PI * 2.0 : angle + (rnd.nextDouble() - 0.5) * 0.3;
			double r = (minR + rnd.nextDouble() * (maxR - minR)) * shrink;
			double x = center.x + Math.cos(ang) * r;
			double z = center.z + Math.sin(ang) * r;
			int bx = (int) Math.floor(x);
			int bz = (int) Math.floor(z);
			if (!level.hasChunk(bx >> 4, bz >> 4)) {
				continue;
			}
			double y = surface ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) : center.y;
			for (int k = 0; k < 24; k++) {
				int dy = (k % 2 == 0) ? k / 2 : -((k + 1) / 2);
				double yy = Math.floor(y) + dy;
				AABB here = w.getBoundingBox().move(x - w.getX(), yy - w.getY(), z - w.getZ());
				AABB below = here.move(0.0, -0.5, 0.0);
				if (level.noCollision(w, here) && !level.noCollision(w, below)) {
					return new Vec3(x, yy, z);
				}
			}
		}
		return null;
	}

	private static void puff(ServerLevel level, Vec3 pos) {
		level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 1.0, pos.z, 40, 0.4, 0.9, 0.4, 0.5);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y + 1.0, pos.z, 15, 0.3, 0.9, 0.3, 0.1);
		level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.7F);
	}

	@Nullable
	private static NullWarrior find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof NullWarrior w) {
				return w;
			}
		}
		return null;
	}

	// ---- состояние для меню ----

	/** Отправляет меню: ники игроков онлайн и состояние охоты Hunters владельца (цель, сколько живых, расстояние). */
	public static void sendStatus(ServerPlayer owner) {
		MinecraftServer server = owner.level().getServer();
		if (server == null) {
			return;
		}
		List<String> names = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p != owner) {
				names.add(p.getName().getString());
			}
		}
		boolean active = false;
		String targetName = "";
		int alive = 0;
		int distance = -1;
		for (Hunt h : HUNTS) {
			if (h.wraith || !owner.getUUID().equals(h.owner)) {
				continue;
			}
			active = true;
			ServerPlayer target = server.getPlayerList().getPlayer(h.target);
			if (target != null) {
				targetName = target.getName().getString();
			}
			double best = Double.MAX_VALUE;
			for (UUID id : h.members) {
				NullWarrior w = find(server, id);
				if (w == null || !w.isAlive()) {
					continue;
				}
				alive++;
				if (target != null && w.level() == target.level()) {
					best = Math.min(best, Math.sqrt(w.distanceToSqr(target)));
				}
			}
			distance = best == Double.MAX_VALUE ? -1 : (int) best;
		}
		ServerPlayNetworking.send(owner, new HuntStatePayload(names, active, targetName, alive, distance));
	}
}
