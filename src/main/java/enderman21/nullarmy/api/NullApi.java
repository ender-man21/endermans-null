package enderman21.nullarmy.api;

import enderman21.nullarmy.BaseManager;
import enderman21.nullarmy.CommanderStore;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.WarriorIndex;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Небольшой API Enderman's Null для других модов. EXPERIMENTAL: сигнатуры могут меняться между версиями.
 *
 * <p>Всё вызывается на сервере в основном потоке. Армия задаётся её id (см. {@link #armyIdOf}), воин UUID.
 * Приказ отклоняется, если воин не из этой армии, это Командир, Страж или Босс. Отключается в конфиге
 * ({@code apiEnabled}); число вызовов приказов ограничено на армию ({@code apiOrdersPerSecond}).
 */
public final class NullApi {
	/** Результат приказа. */
	public enum Result {
		OK, DISABLED, RATE_LIMITED, NOT_FOUND, FORBIDDEN, INVALID
	}

	private static final int MAX_BATCH = 200;
	private static final Map<String, long[]> RATE = new HashMap<>();

	private NullApi() {
	}

	// ---- чтение ----

	/** Id армии игрока (по Тотему Нулла у него в инвентаре) или "" если Тотема нет. */
	public static String armyIdOf(Player player) {
		return NullArmy.hasTotem(player) ? NullArmy.armyIdOf(NullArmy.firstTotem(player)) : "";
	}

	/** Снимки всех загруженных воинов армии. */
	public static List<WarriorInfo> getWarriors(String armyId) {
		List<WarriorInfo> out = new ArrayList<>();
		if (!NullConfig.apiEnabled || armyId == null || armyId.isEmpty()) {
			return out;
		}
		for (NullWarrior w : WarriorIndex.all()) {
			if (armyId.equals(w.getArmyId())) {
				out.add(info(w));
			}
		}
		return out;
	}

	/** Снимок одного воина или null (не загружен, мёртв, не из этой армии). */
	@Nullable
	public static WarriorInfo getWarrior(String armyId, UUID id) {
		NullWarrior w = find(armyId, id);
		return w == null || !NullConfig.apiEnabled ? null : info(w);
	}

	/** Позиция Сундука Нулла (базы) армии или null. */
	@Nullable
	public static BlockPos getBase(String armyId) {
		return NullConfig.apiEnabled && BaseManager.hasBase(armyId) ? BaseManager.center(armyId) : null;
	}

	/** Ключ измерения базы или "" если базы нет. */
	public static String getBaseDimension(String armyId) {
		return NullConfig.apiEnabled ? BaseManager.dimOf(armyId) : "";
	}

	/** Восстала ли армия. */
	public static boolean isRebel(String armyId) {
		return !armyId.isEmpty() && CommanderStore.isRebel(armyId);
	}

	// ---- приказы ----

	/** Идти за владельцем. */
	public static Result follow(String armyId, Collection<UUID> warriors) {
		return order(armyId, warriors, w -> w.setMode(NullWarrior.Mode.FOLLOW));
	}

	/** Стоять на месте. */
	public static Result hold(String armyId, Collection<UUID> warriors) {
		return order(armyId, warriors, w -> w.setMode(NullWarrior.Mode.HOLD));
	}

	/** Рассредоточиться вокруг владельца. */
	public static Result scatter(String armyId, Collection<UUID> warriors) {
		return order(armyId, warriors, w -> w.setMode(NullWarrior.Mode.SCATTER));
	}

	/** Отправить на склад (отдых у базы); без базы в том же измерении приказ отклоняется. */
	public static Result rest(String armyId, Collection<UUID> warriors) {
		BlockPos base = getBase(armyId);
		if (base == null) {
			return Result.INVALID;
		}
		return order(armyId, warriors, w -> {
			if (w.level().dimension().toString().equals(BaseManager.dimOf(armyId))) {
				w.restHere(base);
			}
		});
	}

	/** Охранять точку (бродить рядом); точка в измерении воина. */
	public static Result guardAt(String armyId, Collection<UUID> warriors, BlockPos pos) {
		if (pos == null) {
			return Result.INVALID;
		}
		return order(armyId, warriors, w -> {
			if (w.level() instanceof ServerLevel level && level.isInWorldBounds(pos)) {
				w.guardHere(pos);
			}
		});
	}

	/** Поведение (PASSIVE, NEUTRAL, AGGRESSIVE, RAID, PACIFIST). */
	public static Result setBehavior(String armyId, Collection<UUID> warriors, NullWarrior.Behavior behavior) {
		return behavior == null ? Result.INVALID : order(armyId, warriors, w -> w.setBehavior(behavior));
	}

	/** Подгруппа игрока: 0 нет, 1..8. */
	public static Result setGroup(String armyId, Collection<UUID> warriors, int group) {
		return order(armyId, warriors, w -> {
			w.setGroup(group);
			enderman21.nullarmy.ArmyRegistry.update(w);
		});
	}

	/** Приказ атаковать живую сущность (не воин той же армии и не владелец). Пацифисты приказ игнорируют. */
	public static Result attack(String armyId, Collection<UUID> warriors, UUID target) {
		if (!NullConfig.apiEnabled) {
			return Result.DISABLED;
		}
		LivingEntity victim = null;
		Set<UUID> owners = new HashSet<>();
		for (NullWarrior w : WarriorIndex.all()) {
			if (armyId.equals(w.getArmyId()) && w.getOwnerUuid() != null) {
				owners.add(w.getOwnerUuid());
			}
		}
		if (target == null || owners.contains(target)) {
			return Result.INVALID;
		}
		for (ServerLevel level : serverLevels()) {
			if (level.getEntity(target) instanceof LivingEntity living && living.isAlive()) {
				victim = living;
				break;
			}
		}
		if (victim == null) {
			return Result.NOT_FOUND;
		}
		if (victim instanceof NullWarrior other && armyId.equals(other.getArmyId())) {
			return Result.INVALID;
		}
		final LivingEntity foe = victim;
		return order(armyId, warriors, w -> {
			if (w.level() == foe.level() && w.canAttack(foe)) {
				w.setTarget(foe);
			}
		});
	}

	// ---- внутреннее ----

	private static MinecraftServer server;

	/** Вызывается при старте мода: запоминает сервер для поиска целей. */
	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
			server = null;
			RATE.clear();
		});
	}

	private static Iterable<ServerLevel> serverLevels() {
		return server == null ? List.of() : server.getAllLevels();
	}

	@Nullable
	private static NullWarrior find(String armyId, UUID id) {
		if (armyId == null || armyId.isEmpty() || id == null) {
			return null;
		}
		for (NullWarrior w : WarriorIndex.all()) {
			if (w.getUUID().equals(id) && armyId.equals(w.getArmyId())) {
				return w;
			}
		}
		return null;
	}

	private static boolean limited(String armyId) {
		long now = System.nanoTime();
		long[] slot = RATE.computeIfAbsent(armyId, k -> new long[] {now, 0});
		if (now - slot[0] >= 1_000_000_000L) {
			slot[0] = now;
			slot[1] = 0;
		}
		return ++slot[1] > Math.max(1, NullConfig.apiOrdersPerSecond);
	}

	private static Result order(String armyId, Collection<UUID> ids, java.util.function.Consumer<NullWarrior> action) {
		if (!NullConfig.apiEnabled) {
			return Result.DISABLED;
		}
		if (armyId == null || armyId.isEmpty() || ids == null || ids.isEmpty() || ids.size() > MAX_BATCH) {
			return Result.INVALID;
		}
		if (limited(armyId)) {
			return Result.RATE_LIMITED;
		}
		Set<UUID> want = new HashSet<>(ids);
		boolean any = false;
		boolean denied = false;
		for (NullWarrior w : WarriorIndex.all()) {
			if (!want.contains(w.getUUID()) || !armyId.equals(w.getArmyId())) {
				continue;
			}
			if (w.isCommander() || w.isBoss() || w.isGuard() || w.isSurveying()) {
				denied = true;
				continue;
			}
			action.accept(w);
			any = true;
		}
		return any ? Result.OK : (denied ? Result.FORBIDDEN : Result.NOT_FOUND);
	}

	private static WarriorInfo info(NullWarrior w) {
		LivingEntity t = w.getTarget();
		return new WarriorInfo(w.getUUID(), w.getArmyId(), w.getRank().name(), w.isWraith(), w.isRebel(), w.getGroup(), w.getMode().name(),
				w.getBehavior().name(), w.level().dimension().toString(), w.getX(), w.getY(), w.getZ(), w.getHealth(), w.getMaxHealth(),
				t == null ? null : t.getUUID());
	}
}
