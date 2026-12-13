package enderman21.nullarmy;

import enderman21.nullarmy.block.WorkPostBlock;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Стройка по схеме: план слоями снизу вверх, воины ставят блоки на расстоянии, материалы берутся из хранилища армии. */
public final class BuildManager {
	public static final int PLACED = 0;
	public static final int WAITING = 1;
	public static final int FINISHED = 2;
	public static final int NO_PLAN = 3;

	/** План стройки поста. */
	public static final class Plan {
		String schem;
		int rot;
		long stamp;
		public Schematic.Built built;
		BitSet done;
		int cursor;
		long waitUntil;
		/** Чего не хватило в последний раз (null, если всё было). */
		public Item missing;
		long missingAt = -100000;
	}

	/** Сводка для окна поста. */
	public static final class Stats {
		public int total;
		public int placed;
		public int skipped;
		public final Map<Item, Integer> need = new LinkedHashMap<>();
	}

	private static final Map<String, Plan> PLANS = new HashMap<>();

	private BuildManager() {
	}

	public static void invalidate(WorkStore.Zone zone) {
		PLANS.remove(zone.id);
	}

	public static BlockPos origin(WorkStore.Zone zone) {
		return new BlockPos(zone.x + zone.ox, zone.y + zone.oy, zone.z + zone.oz);
	}

	/** План для поста или null, если схема не выбрана или не читается. */
	public static Plan plan(WorkStore.Zone zone) {
		if (zone.schem == null || zone.schem.isEmpty()) {
			return null;
		}
		Plan p = PLANS.get(zone.id);
		long stamp = SchematicStore.stamp(zone.army, zone.schem);
		if (p != null && p.schem.equals(zone.schem) && p.rot == zone.rot && p.stamp == stamp && stamp != -1) {
			return p;
		}
		Schematic s = SchematicStore.get(zone.army, zone.schem);
		if (s == null) {
			PLANS.remove(zone.id);
			return null;
		}
		p = new Plan();
		p.schem = zone.schem;
		p.rot = zone.rot;
		p.stamp = SchematicStore.stamp(zone.army, zone.schem);
		p.built = s.build(zone.rot);
		p.done = new BitSet(p.built.size());
		PLANS.put(zone.id, p);
		return p;
	}

	/** Сколько предметов блока нужно: полублок целиком даёт 2, верхние половины дверей и изголовья кроватей бесплатны. */
	public static int cost(BlockState s) {
		if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
			return 0;
		}
		if (s.hasProperty(BlockStateProperties.BED_PART) && s.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
			return 0;
		}
		if (s.hasProperty(BlockStateProperties.SLAB_TYPE) && s.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
			return 2;
		}
		return 1;
	}

	/** Предмет блока или Items.AIR, если блок нельзя положить в склад (вода, огонь и т. п.). */
	public static Item itemOf(BlockState s) {
		return s.getBlock().asItem();
	}

	/** Можно ли поставить блок поверх того, что стоит в мире. */
	private static boolean replaceable(ServerLevel level, WorkStore.Zone zone, BlockPos pos, BlockState cur) {
		if (pos.equals(zone.pos()) || cur.getBlock() instanceof WorkPostBlock || BaseManager.isHqBlock(cur)) {
			return false;
		}
		if (cur.isAir() || cur.canBeReplaced() || cur.is(BlockTags.LEAVES)) {
			return true;
		}
		return false;
	}

	/** Ставит следующий блок. Возвращает PLACED, WAITING (нет материалов или чанк не загружен), FINISHED или NO_PLAN. */
	public static int placeNext(ServerLevel level, String armyId, WorkStore.Zone zone, NullWarrior warrior) {
		Plan p = plan(zone);
		if (p == null) {
			return NO_PLAN;
		}
		long now = level.getGameTime();
		if (now < p.waitUntil) {
			return WAITING;
		}
		Schematic.Built b = p.built;
		int n = b.size();
		BlockPos o = origin(zone);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		while (true) {
			while (p.cursor < n && p.done.get(p.cursor)) {
				p.cursor++;
			}
			if (p.cursor >= n) {
				return FINISHED;
			}
			int layer = b.y[p.cursor];
			boolean pending = false;
			for (int i = p.cursor; i < n && b.y[i] == layer; i++) {
				if (p.done.get(i)) {
					continue;
				}
				BlockState target = b.st[i];
				pos.set(o.getX() + b.x[i], o.getY() + b.y[i], o.getZ() + b.z[i]);
				if (!level.hasChunkAt(pos)) {
					pending = true;
					continue;
				}
				BlockState cur = level.getBlockState(pos);
				if (cur.equals(target)) {
					p.done.set(i);
					continue;
				}
				Item item = itemOf(target);
				if (item == Items.AIR || !replaceable(level, zone, pos, cur)) {
					p.done.set(i);
					continue;
				}
				int cost = cost(target);
				if (cost > 0 && !BaseManager.takeItems(level.getServer(), armyId, item, cost)) {
					p.missing = item;
					p.missingAt = now;
					pending = true;
					continue;
				}
				BlockPos at = pos.immutable();
				if (!cur.isAir() && !cur.canBeReplaced()) {
					level.destroyBlock(at, false);
				}
				level.setBlock(at, target, 2);
				level.playSound(null, at, target.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6F, 0.9F);
				p.done.set(i);
				warrior.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
				warrior.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
				p.missing = null;
				return PLACED;
			}
			if (pending) {
				p.waitUntil = now + 40;
				return WAITING;
			}
		}
	}

	/** Полная сводка: сколько блоков стоит, сколько пропущено и каких материалов не хватает. Обходит весь план. */
	public static Stats stats(ServerLevel level, WorkStore.Zone zone) {
		Stats st = new Stats();
		Plan p = plan(zone);
		if (p == null) {
			return st;
		}
		Schematic.Built b = p.built;
		BlockPos o = origin(zone);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		st.total = b.size();
		for (int i = 0; i < b.size(); i++) {
			BlockState target = b.st[i];
			pos.set(o.getX() + b.x[i], o.getY() + b.y[i], o.getZ() + b.z[i]);
			Item item = itemOf(target);
			if (!level.hasChunkAt(pos)) {
				addNeed(st, item, target);
				continue;
			}
			BlockState cur = level.getBlockState(pos);
			if (cur.equals(target)) {
				st.placed++;
			} else if (item == Items.AIR || !replaceable(level, zone, pos, cur)) {
				st.skipped++;
			} else {
				addNeed(st, item, target);
			}
		}
		return st;
	}

	private static void addNeed(Stats st, Item item, BlockState target) {
		int cost = cost(target);
		if (item != Items.AIR && cost > 0) {
			st.need.merge(item, cost, Integer::sum);
		}
	}

	/** Мировая позиция ближайшего ещё не поставленного блока (или null, если строить нечего). */
	public static BlockPos nextTarget(WorkStore.Zone zone) {
		Plan p = plan(zone);
		if (p == null) {
			return null;
		}
		while (p.cursor < p.built.size() && p.done.get(p.cursor)) {
			p.cursor++;
		}
		if (p.cursor >= p.built.size()) {
			return null;
		}
		BlockPos o = origin(zone);
		return new BlockPos(o.getX() + p.built.x[p.cursor], o.getY() + p.built.y[p.cursor], o.getZ() + p.built.z[p.cursor]);
	}

	/** Есть ли что строить: план есть и не закончен. */
	public static boolean hasWork(WorkStore.Zone zone) {
		Plan p = plan(zone);
		if (p == null) {
			return false;
		}
		while (p.cursor < p.built.size() && p.done.get(p.cursor)) {
			p.cursor++;
		}
		return p.cursor < p.built.size();
	}

	/** Названия материалов отсортированы: сначала те, чего не хватает. */
	public static List<Map.Entry<Item, Integer>> sortedNeed(Stats st, java.util.function.ToIntFunction<Item> have) {
		List<Map.Entry<Item, Integer>> list = new ArrayList<>(st.need.entrySet());
		list.sort((a, c) -> Integer.compare(c.getValue() - have.applyAsInt(c.getKey()), a.getValue() - have.applyAsInt(a.getKey())));
		return list;
	}
}
