package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Работа групп: настройка зон (из окна «Оплот») и поиск целей для рабочих. Цели кешируются на зону,
 * чтобы не сканировать мир на каждого воина. Рубка берёт основания деревьев, шахта снимает карьер слоями сверху вниз.
 */
public final class WorkManager {
	private static final int SCAN_INTERVAL = 100;

	/** Кеш одной зоны. */
	private static final class Cache {
		long scannedAt = -1000;
		List<BlockPos> list = new ArrayList<>();
	}

	private static final Map<String, Cache> CACHES = new HashMap<>();
	/** Цель -> до какого тика пропускаем (не добралась или чужая). */
	private static final Map<Long, Long> SKIPPED = new HashMap<>();
	/** Цель -> {id воина, до какого тика занята}. */
	private static final Map<Long, long[]> CLAIMS = new HashMap<>();

	private WorkManager() {
	}

	public static void invalidate(WorkStore.Zone zone) {
		CACHES.remove(zone.id);
		FARMS.remove(zone.id);
	}

	// ---- цели ----

	public static void skip(BlockPos pos, long now) {
		prune(now);
		SKIPPED.put(pos.asLong(), now + 1200);
	}

	private static long lastPrune;

	/** Раз в минуту выкидывает просроченные записи, чтобы карты не росли бесконечно. */
	private static void prune(long now) {
		if (now - lastPrune < 1200) {
			return;
		}
		lastPrune = now;
		SKIPPED.values().removeIf(until -> until <= now);
		CLAIMS.values().removeIf(claim -> claim[1] <= now);
		BLOCKED.values().removeIf(until -> until <= now);
	}

	private static boolean usable(BlockPos pos, long now, int warriorId) {
		Long until = SKIPPED.get(pos.asLong());
		if (until != null && until > now) {
			return false;
		}
		long[] claim = CLAIMS.get(pos.asLong());
		return claim == null || claim[1] <= now || claim[0] == warriorId;
	}

	/** Рядом (меньше 3 блоков) с блоком, который сейчас занят другим работником: так воины не толпятся в одной точке. */
	private static boolean crowded(BlockPos pos, long now, int warriorId) {
		for (Map.Entry<Long, long[]> e : CLAIMS.entrySet()) {
			long[] claim = e.getValue();
			if (claim[1] > now && claim[0] != warriorId && BlockPos.of(e.getKey()).distSqr(pos) < 9) {
				return true;
			}
		}
		return false;
	}

	public static void claim(BlockPos pos, int warriorId, long now) {
		CLAIMS.put(pos.asLong(), new long[] {warriorId, now + 200});
	}

	/** Зона квадратная: радиус это половина стороны. */
	private static boolean inCircle(WorkStore.Zone zone, BlockPos p) {
		return Math.abs(p.getX() - zone.x) <= zone.radius && Math.abs(p.getZ() - zone.z) <= zone.radius;
	}

	public static boolean inZone(WorkStore.Zone zone, BlockPos p) {
		return inCircle(zone, p);
	}

	/** Следующая цель (созревший посев фермы) для воина или null, если работы нет. */
	public static BlockPos nextTarget(ServerLevel level, String armyId, WorkStore.Zone zone, NullWarrior w) {
		long now = level.getGameTime();
		prune(now);
		Cache cache = CACHES.computeIfAbsent(zone.id, k -> new Cache());
		if (now - cache.scannedAt >= SCAN_INTERVAL || cache.list.isEmpty()) {
			cache.scannedAt = now;
			if (zone.job == WorkStore.JOB_FARM) {
				scanCrops(level, zone, cache);
			}
		}
		BlockPos best = null;
		BlockPos bestAny = null;
		double bestD = Double.MAX_VALUE;
		double bestAnyD = Double.MAX_VALUE;
		for (BlockPos p : cache.list) {
			if (!usable(p, now, w.getId())) {
				continue;
			}
			double d = w.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
			if (d < bestAnyD) {
				bestAnyD = d;
				bestAny = p;
			}
			if (d < bestD && !crowded(p, now, w.getId())) {
				bestD = d;
				best = p;
			}
		}
		// Если свободных от толпы блоков нет, берём ближайший любой
		if (best == null) {
			best = bestAny;
		}
		if (best != null) {
			claim(best, w.getId(), now);
		}
		return best;
	}

	/** Сводка для окна поста: {клетки для посадки, растущие саженцы, брёвна, созревшие посевы}. Сканирует зону заново. */
	public static int[] diagnose(ServerLevel level, WorkStore.Zone zone) {
		if (zone.job == WorkStore.JOB_FARM) {
			Cache cache = new Cache();
			scanCrops(level, zone, cache);
			return new int[] {0, 0, 0, cache.list.size()};
		}
		Farm farm = new Farm();
		scanFarm(level, zone, farm, level.getGameTime());
		return new int[] {farm.plantable.size(), farm.growing.size(), farm.logs.size(), 0};
	}

	/** Созревшие посевы в зоне поста фермы. */
	private static void scanCrops(ServerLevel level, WorkStore.Zone zone, Cache cache) {
		cache.list.clear();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = zone.x - zone.radius; x <= zone.x + zone.radius; x++) {
			for (int z = zone.z - zone.radius; z <= zone.z + zone.radius; z++) {
				for (int y = zone.y - 3; y <= zone.y + 3; y++) {
					pos.set(x, y, z);
					if (!level.hasChunkAt(pos)) {
						break;
					}
					BlockState st = level.getBlockState(pos);
					if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(st)) {
						cache.list.add(pos.immutable());
					}
				}
			}
		}
	}

	// ---- лесоводство: воины сами сажают, растят и рубят деревья на сетке ----

	public static final int T_PLANT = 1;
	public static final int T_GROW = 2;
	public static final int T_CHOP = 3;
	public static final int T_HARVEST = 5;
	/** Расстояние между саженцами (клетка сетки), чтобы кроны не мешали росту. */
	private static final int GRID = 5;
	private static final java.util.Set<String> FARM_SAPLINGS =
			java.util.Set.of("oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling", "acacia_sapling", "cherry_sapling");

	/** Задача рабочего: что делать с блоком; anchor это основание дерева, куда идти за верхними брёвнами. */
	public static final class Task {
		public final BlockPos pos;
		public final int kind;
		public final BlockPos anchor;

		public Task(BlockPos pos, int kind, BlockPos anchor) {
			this.pos = pos;
			this.kind = kind;
			this.anchor = anchor;
		}
	}

	private static final class Farm {
		long scannedAt = -1000;
		List<BlockPos> plantable = new ArrayList<>();
		List<BlockPos> growing = new ArrayList<>();
		List<BlockPos> logs = new ArrayList<>();
		Map<Long, BlockPos> anchorOf = new HashMap<>();
	}

	private static final Map<String, Farm> FARMS = new HashMap<>();
	/** Саженец (позиция) -> тик, когда он «созреет» (фиксированное время с разбросом). */
	private static final Map<Long, Long> READY = new HashMap<>();
	/** Клетки, где саженец не вырос (например, нет места): до какого тика не трогаем. */
	private static final Map<Long, Long> BLOCKED = new HashMap<>();

	public static boolean isFarmSapling(net.minecraft.world.item.ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id != null && "minecraft".equals(id.getNamespace()) && FARM_SAPLINGS.contains(id.getPath());
	}

	public static void setReady(BlockPos pos, long now) {
		double factor = 0.75 + java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 0.5;
		READY.put(pos.asLong(), now + (long) (NullConfig.treeGrowSeconds * 20.0 * factor));
	}

	public static void clearReady(BlockPos pos) {
		READY.remove(pos.asLong());
	}

	public static void block(BlockPos pos, long until) {
		BLOCKED.put(pos.asLong(), until);
	}

	/** Следующая задача лесоводства: вырастить созревший саженец, рубить брёвна или посадить новый. */
	public static Task nextFarmTask(ServerLevel level, String armyId, WorkStore.Zone zone, NullWarrior w) {
		long now = level.getGameTime();
		prune(now);
		Farm farm = FARMS.computeIfAbsent(zone.id, k -> new Farm());
		if (now - farm.scannedAt >= SCAN_INTERVAL) {
			farm.scannedAt = now;
			scanFarm(level, zone, farm, now);
		}
		// 1. созревший саженец: вызываем рост
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : farm.growing) {
			Long ready = READY.get(p.asLong());
			if (ready == null || ready > now || !usable(p, now, w.getId())) {
				continue;
			}
			double d = w.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		if (best != null) {
			claim(best, w.getId(), now);
			return new Task(best, T_GROW, null);
		}
		// 2. рубка: ближайшее бревно (при равенстве нижнее)
		BlockPos bestLog = null;
		double bestScore = Double.MAX_VALUE;
		for (BlockPos p : farm.logs) {
			if (!usable(p, now, w.getId()) || !level.getBlockState(p).is(BlockTags.LOGS)) {
				continue;
			}
			double score = w.distanceToSqr(p.getX() + 0.5, w.getY(), p.getZ() + 0.5) + p.getY() * 2.0;
			if (score < bestScore) {
				bestScore = score;
				bestLog = p;
			}
		}
		if (bestLog != null) {
			claim(bestLog, w.getId(), now);
			return new Task(bestLog, T_CHOP, farm.anchorOf.get(bestLog.asLong()));
		}
		// 3. посадка нового, если в сундуке есть саженцы
		if (!farm.plantable.isEmpty() && BaseManager.hasFarmSapling(level.getServer(), armyId)) {
			best = null;
			bestD = Double.MAX_VALUE;
			for (BlockPos p : farm.plantable) {
				if (!usable(p, now, w.getId())) {
					continue;
				}
				double d = w.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
				if (d < bestD) {
					bestD = d;
					best = p;
				}
			}
			if (best != null) {
				claim(best, w.getId(), now);
				return new Task(best, T_PLANT, null);
			}
		}
		return null;
	}

	private static void scanFarm(ServerLevel level, WorkStore.Zone zone, Farm farm, long now) {
		farm.plantable.clear();
		farm.growing.clear();
		farm.logs.clear();
		farm.anchorOf.clear();
		int steps = zone.radius / GRID;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int ix = -steps; ix <= steps; ix++) {
			for (int iz = -steps; iz <= steps; iz++) {
				int cx = zone.x + ix * GRID;
				int cz = zone.z + iz * GRID;
				pos.set(cx, zone.y, cz);
				if (!level.hasChunkAt(pos)) {
					continue;
				}
				// Клетка сетки 5x5: сначала ищем в ней любые саженцы (в том числе посаженные не по сетке)
				boolean occupied = false;
				BlockPos plant = null;
				double plantD = Double.MAX_VALUE;
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						int x = cx + dx;
						int z = cz + dz;
						pos.set(x, zone.y, z);
						if (!inCircle(zone, pos)) {
							continue;
						}
						// Поверхность по карте высот: первая клетка над землёй (траву и цветы карта высот не учитывает)
						int h = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
						if (Math.abs(h - zone.y) > 8) {
							continue;
						}
						BlockPos above = new BlockPos(x, h, z);
						BlockState a = level.getBlockState(above);
						BlockState ground = level.getBlockState(above.below());
						if (a.is(BlockTags.SAPLINGS)) {
							farm.growing.add(above);
							READY.computeIfAbsent(above.asLong(), k -> now + (long) (NullConfig.treeGrowSeconds * 20.0
									* (0.75 + java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 0.5)));
							occupied = true;
						} else if (ground.is(BlockTags.LOGS)) {
							occupied = true;
						} else if (plantSpot(a) && canPlantOn(level, above)) {
							Long blockedUntil = BLOCKED.get(above.asLong());
							if ((blockedUntil == null || blockedUntil <= now) && !logAbove(level, above)) {
								double d = dx * dx + dz * dz;
								if (d < plantD) {
									plantD = d;
									plant = above;
								}
							}
						}
					}
				}
				if (!occupied && plant != null) {
					farm.plantable.add(plant);
				}
			}
		}
		// Любые настоящие деревья в зоне: ищем верхушки стволов по карте высот и собираем все связанные брёвна
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (int x = zone.x - zone.radius; x <= zone.x + zone.radius; x++) {
			for (int z = zone.z - zone.radius; z <= zone.z + zone.radius; z++) {
				pos.set(x, 0, z);
				if (!level.hasChunkAt(pos)) {
					continue;
				}
				int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockPos topLog = new BlockPos(x, top - 1, z);
				if (!seen.contains(topLog.asLong()) && level.getBlockState(topLog).is(BlockTags.LOGS)) {
					collectTree(level, topLog, farm, seen);
				}
			}
		}
	}

	/** Саженец может стоять в этой клетке по ванильным правилам (земля, дёрн, подзол и т. д.). */
	public static boolean canPlantOn(ServerLevel level, BlockPos above) {
		return net.minecraft.world.level.block.Blocks.OAK_SAPLING.defaultBlockState().canSurvive(level, above);
	}

	/** В колонке над клеткой (до 12 блоков) есть бревно. */
	private static boolean logAbove(ServerLevel level, BlockPos from) {
		for (int i = 0; i < 12; i++) {
			if (level.getBlockState(from.above(i)).is(BlockTags.LOGS)) {
				return true;
			}
		}
		return false;
	}

	/** Над землёй можно сажать: воздух или заменяемое (трава, цветы, снег), но не саженец и не бревно. */
	public static boolean plantSpot(BlockState a) {
		return a.isAir() || (a.canBeReplaced() && a.getFluidState().isEmpty() && !a.is(BlockTags.SAPLINGS) && !a.is(BlockTags.LOGS));
	}

	/**
	 * Все брёвна одного дерева (связанные по 26 соседям) от верхушки ствола. Дерево берётся в работу только если рядом есть
	 * естественная листва (не поставленная игроком): так брёвна построек не рубятся.
	 */
	private static void collectTree(ServerLevel level, BlockPos start, Farm farm, java.util.Set<Long> seen) {
		java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
		List<BlockPos> logs = new ArrayList<>();
		queue.add(start);
		seen.add(start.asLong());
		boolean natural = false;
		BlockPos lowest = start;
		while (!queue.isEmpty() && logs.size() < 200) {
			BlockPos cur = queue.poll();
			logs.add(cur);
			if (cur.getY() < lowest.getY()) {
				lowest = cur;
			}
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos n = cur.offset(dx, dy, dz);
						if (Math.abs(n.getX() - start.getX()) > 8 || Math.abs(n.getZ() - start.getZ()) > 8
								|| n.getY() < start.getY() - 40 || n.getY() > start.getY() + 3 || !level.hasChunkAt(n)) {
							continue;
						}
						BlockState ns = level.getBlockState(n);
						if (ns.is(BlockTags.LOGS)) {
							if (seen.add(n.asLong())) {
								queue.add(n);
							}
						} else if (!natural && ns.is(BlockTags.LEAVES) && ns.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
								&& !ns.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
							natural = true;
						}
					}
				}
			}
		}
		if (!natural) {
			return;
		}
		for (BlockPos p : logs) {
			farm.logs.add(p);
			farm.anchorOf.put(p.asLong(), lowest);
		}
	}
}
