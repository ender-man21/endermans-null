package enderman21.nullarmy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import enderman21.nullarmy.entity.NullWarrior;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/**
 * База армии: либо Сундук Нулла (обычный сундук с меткой в предмете; его ставит владелец, открывается как любой сундук,
 * ломается как обычный и не удаляет содержимое), либо склад из шести бочек (старый вариант).
 * Склад Нулл: куча из шести бочек, точка базы для режима Rest. Одна база на армию (ключ: id тотема), новая заменяет старую.
 * Бочки обычные, но открыть их нельзя, а сломать можно только все сразу (сломал одну: пропал весь склад, дропа нет).
 * Если любая бочка исчезла другим путём (взрыв, команда), оставшиеся убираются при ближайшей проверке.
 * Бочки в незагруженных чанках, которые пора убрать, запоминаются и убираются, как только чанк загрузится.
 */
public final class BaseManager {
	/** Смещения (x, y, z) бочек от опорной точки: пять на земле и одна сверху. */
	private static final int[][] LAYOUT = {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {0, 0, 1}, {1, 0, 1}, {1, 1, 0}};
	/** Какой по счёту блок раскладки считается центром базы (к нему ходят воины). */
	private static final int CENTER_INDEX = 4;
	/** Насколько далеко от точки прицела ищем свободное место (блоки). */
	private static final int SEARCH_RADIUS = 4;
	/** Имя стойки старого стоячего флага (прежний механизм «Гулять»). */
	private static final String OLD_FLAG_PREFIX = "endermans_null_flag:";
	/** Как часто (тики) проверяем целостность складов. */
	private static final int CHECK_INTERVAL = 40;
	/** Метка в данных предмета «Сундук Нулла». */
	private static final String HQ_TAG = "NullHQ";

	/** Один склад: измерение и координаты бочек (плоский список x, y, z). */
	public static final class Base {
		public String dim = "";
		public int[] blocks = new int[0];
		/** true: база это Сундук Нулла (один блок, обычный сундук); false: куча из бочек. */
		public boolean hq;
		/** Радиус дополнительного хранилища вокруг Сундука Нулла (0: выключено). */
		public int storageRadius;
	}

	private static final class Rec {
		Map<String, Base> bases = new HashMap<>();
		/** Бочки, которые нужно убрать, когда загрузится чанк: "измерение|x|y|z". */
		List<String> pending = new ArrayList<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Rec data = new Rec();
	private static Path file;

	private BaseManager() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(BaseManager::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			for (Base b : data.bases.values()) {
				forceChunk(server, b, true);
			}
		});

		// Открыть бочки склада нельзя. Блок в руке пропускаем: так можно строить рядом (поставленный блок бочку не открывает).
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			// Сундук Нулла в руке: ставим его как базу армии
			InteractionResult placed = tryPlaceHq(player, level, hand, hit);
			if (placed != null) {
				return placed;
			}
			// Правый клик по своему Сундуку Нулла: окно базы (с Shift открывается обычный сундук)
			if (!level.isClientSide() && player instanceof ServerPlayer hqPlayer && level instanceof ServerLevel hqLevel
					&& !hqPlayer.isShiftKeyDown() && HqMenu.isOwnerOf(hqPlayer, hqLevel, hit.getBlockPos())) {
				HqMenu.sendInfo(hqPlayer);
				return InteractionResult.SUCCESS;
			}
			if (!level.isClientSide() && isBarrelBase(level, hit.getBlockPos())
					&& !(player.getItemInHand(hand).getItem() instanceof BlockItem)) {
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		// Сломал любую бочку: пропадает весь склад, без дропа
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (level.isClientSide() || !isBaseBlock(level, pos)) {
				return true;
			}
			MinecraftServer server = level.getServer();
			String armyId = ownerOf(level, pos);
			if (server != null && armyId != null && data.bases.get(armyId).hq) {
				if (state.is(ModBlocks.NULL_CHEST) && blockEntity instanceof net.minecraft.world.Container cont) {
					// Содержимое выпадает при поломке (потом очищаем, чтобы ничего не задвоилось)
					net.minecraft.world.Containers.dropContents(level, pos, cont);
					cont.clearContent();
				}
				// Сундук Нулла ломается как обычный сундук (с дропом содержимого), база просто снимается
				removeBase(server, armyId);
				return true;
			}
			if (server != null && armyId != null) {
				removeBase(server, armyId);
				level.playSound(null, pos, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1.0F, 0.6F);
			}
			return false;
		});

		// Старые стоячие флаги (невидимые стойки из версий со Знаменем) больше не нужны: убираем при загрузке
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ArmorStand && entity.getCustomName() != null
					&& entity.getCustomName().getString().startsWith(OLD_FLAG_PREFIX)) {
				level.getServer().execute(entity::discard);
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_INTERVAL == 0) {
				check(server);
			}
		});
	}

	// ---- запросы ----

	public static boolean hasBase(String armyId) {
		return !armyId.isEmpty() && data.bases.containsKey(armyId);
	}

	public static int count() {
		return data.bases.size();
	}

	/** Ключ измерения, в котором стоит склад армии, или "" если склада нет. */
	public static String dimOf(String armyId) {
		Base base = data.bases.get(armyId);
		return base == null ? "" : base.dim;
	}

	/** Центр склада (к нему ходят воины) или null. */
	public static BlockPos center(String armyId) {
		Base base = data.bases.get(armyId);
		if (base != null && base.hq && base.blocks.length >= 3) {
			return new BlockPos(base.blocks[0], base.blocks[1], base.blocks[2]);
		}
		if (base == null || base.blocks.length < (CENTER_INDEX + 1) * 3) {
			return null;
		}
		int i = CENTER_INDEX * 3;
		return new BlockPos(base.blocks[i], base.blocks[i + 1], base.blocks[i + 2]);
	}

	/** База армии это Сундук Нулла (а не бочки). */
	public static boolean isHq(String armyId) {
		Base base = data.bases.get(armyId);
		return base != null && base.hq;
	}

	/** Предмет «Сундук Нулла»: обычный сундук с меткой, фиолетовым именем и свечением. */
	public static ItemStack hqChestItem() {
		ItemStack chest = new ItemStack(ModBlocks.NULL_CHEST_ITEM);
		chest.set(DataComponents.CUSTOM_NAME, Component.translatable("item.endermans-null.hq_chest")
				.withStyle(style -> style.withItalic(false).withColor(0xB45CFF)));
		chest.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return chest;
	}

	/** Есть ли у игрока в инвентаре Сундук Нулла. */
	public static boolean hasHqItem(Player player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (isHqItem(player.getInventory().getItem(i))) {
				return true;
			}
		}
		return false;
	}

	public static boolean isHqItem(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(ModBlocks.NULL_CHEST_ITEM)) {
			return true;
		}
		if (!stack.is(Items.CHEST)) {
			return false;
		}
		// Старый Сундук Нулла из v1.60-v1.65: обычный сундук с меткой
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(HQ_TAG, false);
	}

	/** Блок это Сундук Нулла (новый блок или старый обычный сундук с базой). */
	public static boolean isHqBlock(BlockState state) {
		return state.is(ModBlocks.NULL_CHEST) || state.is(Blocks.CHEST);
	}

	/**
	 * Правый клик Сундуком Нулла: ставит сундук и делает его базой армии (прежняя база снимается).
	 * Возвращает null, если в руке не Сундук Нулла.
	 */
	private static InteractionResult tryPlaceHq(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		if (!isHqItem(stack)) {
			return null;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl) || sl.getServer() == null) {
			return InteractionResult.FAIL;
		}
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(sp));
		if (armyId.isEmpty()) {
			sp.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
			return InteractionResult.FAIL;
		}
		BlockPos clicked = hit.getBlockPos();
		BlockPos pos = sl.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
		if (!sl.hasChunkAt(pos) || !replaceable(sl.getBlockState(pos))) {
			sp.sendSystemMessage(Component.translatable("message.endermans-null.hq_no_space"), true);
			return InteractionResult.FAIL;
		}
		// Один Сундук Нулла на армию: пока прежний стоит в загруженном чанке, второй не ставится
		BlockPos old = isHq(armyId) ? center(armyId) : null;
		if (old != null) {
			ServerLevel oldLevel = levelByKey(sl.getServer(), data.bases.get(armyId).dim);
			if (oldLevel != null && oldLevel.hasChunkAt(old) && isHqBlock(oldLevel.getBlockState(old))) {
				sp.sendSystemMessage(Component.translatable("message.endermans-null.hq_exists",
						old.getX(), old.getY(), old.getZ()), true);
				return InteractionResult.FAIL;
			}
		}
		if (hasBase(armyId)) {
			removeBase(sl.getServer(), armyId);
		}
		sl.setBlock(pos, ModBlocks.NULL_CHEST.defaultBlockState()
				.setValue(enderman21.nullarmy.block.NullChestBlock.FACING, sp.getDirection().getOpposite()), 3);
		Base base = new Base();
		base.dim = ArmyRegistry.dimKey(sl);
		base.hq = true;
		base.blocks = new int[] {pos.getX(), pos.getY(), pos.getZ()};
		data.bases.put(armyId, base);
		forceChunk(sl.getServer(), base, true);
		save();
		if (!sp.isCreative()) {
			stack.shrink(1);
		}
		Vec3 c = Vec3.atCenterOf(pos);
		sl.sendParticles(ParticleTypes.PORTAL, c.x, c.y, c.z, 40, 0.5, 0.5, 0.5, 0.3);
		sl.playSound(null, c.x, c.y, c.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 0.8F, 1.0F);
		sp.sendSystemMessage(Component.translatable("message.endermans-null.hq_placed"), true);
		NullArmy.sendArmyList(sp);
		return InteractionResult.SUCCESS;
	}

	/** Бочки старого склада (Сундук Нулла открывать можно, бочки нет). */
	private static boolean isBarrelBase(Level level, BlockPos pos) {
		String owner = ownerOf(level, pos);
		return owner != null && !data.bases.get(owner).hq;
	}

	private static String ownerOf(Level level, BlockPos pos) {
		String dim = level.dimension().toString();
		for (Map.Entry<String, Base> e : data.bases.entrySet()) {
			if (e.getValue().dim.equals(dim) && contains(e.getValue(), pos)) {
				return e.getKey();
			}
		}
		return null;
	}

	private static boolean isBaseBlock(Level level, BlockPos pos) {
		return ownerOf(level, pos) != null;
	}

	private static boolean contains(Base base, BlockPos pos) {
		for (int i = 0; i + 2 < base.blocks.length; i += 3) {
			if (base.blocks[i] == pos.getX() && base.blocks[i + 1] == pos.getY() && base.blocks[i + 2] == pos.getZ()) {
				return true;
			}
		}
		return false;
	}

	// ---- постройка ----

	private static boolean replaceable(BlockState state) {
		return state.isAir() || state.canBeReplaced();
	}

	/** Держит чанк с Сундуком Нулла загруженным (чтобы тотем в сундуке не «пропадал» в незагруженном чанке). */
	private static void forceChunk(MinecraftServer server, Base base, boolean add) {
		if (!base.hq || base.blocks.length < 3) {
			return;
		}
		ServerLevel level = levelByKey(server, base.dim);
		if (level == null) {
			return;
		}
		int cx = base.blocks[0] >> 4;
		int cz = base.blocks[2] >> 4;
		if (!add) {
			// Чанк нужен ещё чьей-то базе: не снимаем
			for (Base other : data.bases.values()) {
				if (other != base && other.hq && other.blocks.length >= 3 && other.dim.equals(base.dim)
						&& (other.blocks[0] >> 4) == cx && (other.blocks[2] >> 4) == cz) {
					return;
				}
			}
		}
		level.setChunkForced(cx, cz, add);
	}

	/** Контейнеры Сундука Нулла (сам сундук и соседние половинки двойного). Пусто, если чанк не загружен. */
	public static List<net.minecraft.world.Container> containersOf(MinecraftServer server, String armyId) {
		return chestContainers(server, armyId);
	}

	/** Позиции дополнительных сундуков и бочек: армия -> {тик обновления, позиции}. */
	private static final Map<String, List<BlockPos>> EXTRA = new HashMap<>();
	private static final Map<String, Long> EXTRA_AT = new HashMap<>();

	public static int storageRadius(String armyId) {
		Base base = data.bases.get(armyId);
		return base == null || !base.hq ? 0 : base.storageRadius;
	}

	public static void setStorageRadius(String armyId, int radius) {
		Base base = data.bases.get(armyId);
		if (base == null || !base.hq) {
			return;
		}
		base.storageRadius = Math.max(0, Math.min(NullConfig.storageMaxRadius, radius));
		EXTRA_AT.remove(armyId);
		save();
	}

	/** Обычные сундуки и бочки в радиусе хранилища (список обновляется раз в пять секунд). */
	private static List<BlockPos> extraStorage(MinecraftServer server, ServerLevel level, String armyId, BlockPos hq, int radius) {
		long now = server.getTickCount();
		Long at = EXTRA_AT.get(armyId);
		if (at != null && now - at < 100) {
			return EXTRA.getOrDefault(armyId, List.of());
		}
		List<BlockPos> found = new ArrayList<>();
		int vertical = Math.min(radius, 8);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = hq.getX() - radius; x <= hq.getX() + radius; x++) {
			for (int z = hq.getZ() - radius; z <= hq.getZ() + radius; z++) {
				for (int y = hq.getY() - vertical; y <= hq.getY() + vertical; y++) {
					pos.set(x, y, z);
					if (!level.hasChunkAt(pos) || pos.equals(hq)) {
						continue;
					}
					net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
					if (st.is(Blocks.CHEST) || st.is(Blocks.TRAPPED_CHEST) || st.is(Blocks.BARREL)) {
						found.add(pos.immutable());
					}
				}
			}
		}
		EXTRA.put(armyId, found);
		EXTRA_AT.put(armyId, now);
		return found;
	}

	private static List<net.minecraft.world.Container> chestContainers(MinecraftServer server, String armyId) {
		List<net.minecraft.world.Container> out = new ArrayList<>();
		Base base = data.bases.get(armyId);
		if (base == null || !base.hq || base.blocks.length < 3) {
			return out;
		}
		ServerLevel level = levelByKey(server, base.dim);
		BlockPos pos = new BlockPos(base.blocks[0], base.blocks[1], base.blocks[2]);
		if (level == null || !level.hasChunkAt(pos)) {
			return out;
		}
		List<BlockPos> all = new ArrayList<>();
		all.add(pos);
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(pos.relative(d)).is(Blocks.CHEST) || level.getBlockState(pos.relative(d)).is(Blocks.BARREL)) {
				all.add(pos.relative(d));
			}
		}
		if (base.storageRadius > 0) {
			for (BlockPos extra : extraStorage(server, level, armyId, pos, base.storageRadius)) {
				if (!all.contains(extra)) {
					all.add(extra);
				}
			}
		}
		for (BlockPos p : all) {
			if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c) {
				out.add(c);
			}
		}
		return out;
	}

	/** Сколько предметов этого вида лежит в хранилище армии. */
	public static int countItem(MinecraftServer server, String armyId, net.minecraft.world.item.Item item) {
		int n = 0;
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty() && s.is(item)) {
					n += s.getCount();
				}
			}
		}
		return n;
	}

	/** Забирает count предметов из хранилища армии; всё или ничего. */
	public static boolean takeItems(MinecraftServer server, String armyId, net.minecraft.world.item.Item item, int count) {
		if (count <= 0) {
			return true;
		}
		List<net.minecraft.world.Container> list = chestContainers(server, armyId);
		int have = 0;
		for (net.minecraft.world.Container c : list) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty() && s.is(item)) {
					have += s.getCount();
				}
			}
		}
		if (have < count) {
			return false;
		}
		int need = count;
		for (net.minecraft.world.Container c : list) {
			for (int i = 0; i < c.getContainerSize() && need > 0; i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty() && s.is(item)) {
					int take = Math.min(need, s.getCount());
					s.shrink(take);
					need -= take;
					if (s.isEmpty()) {
						c.setItem(i, ItemStack.EMPTY);
					}
				}
			}
			c.setChanged();
			if (need <= 0) {
				break;
			}
		}
		return true;
	}

	/** Кладёт стак в сундук базы армии; возвращает остаток (пустой стак, если всё влезло). */
	public static ItemStack depositToChest(MinecraftServer server, String armyId, ItemStack stack) {
		ItemStack rest = stack.copy();
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize() && !rest.isEmpty(); i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, rest) && s.getCount() < s.getMaxStackSize()) {
					int move = Math.min(rest.getCount(), s.getMaxStackSize() - s.getCount());
					s.grow(move);
					rest.shrink(move);
				}
			}
			for (int i = 0; i < c.getContainerSize() && !rest.isEmpty(); i++) {
				if (c.getItem(i).isEmpty() && c.canPlaceItem(i, rest)) {
					c.setItem(i, rest.split(Math.min(rest.getCount(), rest.getMaxStackSize())));
				}
			}
			c.setChanged();
			if (rest.isEmpty()) {
				break;
			}
		}
		return rest;
	}

	/** Есть ли в сундуке базы саженец, который воины могут сажать. */
	public static boolean hasFarmSapling(MinecraftServer server, String armyId) {
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				if (WorkManager.isFarmSapling(c.getItem(i))) {
					return true;
				}
			}
		}
		return false;
	}

	/** Берёт один саженец для посадки из сундука базы; пустой стак, если нет. */
	public static ItemStack takeFarmSapling(MinecraftServer server, String armyId) {
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				if (WorkManager.isFarmSapling(c.getItem(i))) {
					ItemStack one = c.getItem(i).split(1);
					c.setChanged();
					return one;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/** Берёт один предмет нужного вида из сундука базы (например саженец); пустой стак, если нет. */
	public static ItemStack takeFromChest(MinecraftServer server, String armyId, net.minecraft.world.item.Item item) {
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack s = c.getItem(i);
				if (!s.isEmpty() && s.is(item)) {
					ItemStack one = s.split(1);
					c.setChanged();
					return one;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	/** Лежит ли тотем этой армии в её Сундуке Нулла. */
	public static boolean hasTotemInChest(MinecraftServer server, String armyId) {
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (NullArmy.isNullTotem(st) && armyId.equals(NullArmy.armyIdOf(st))) {
					return true;
				}
			}
		}
		return false;
	}

	/** Забирает тотем армии из её сундука; true, если он там был. */
	public static boolean takeTotemFromChest(MinecraftServer server, String armyId) {
		for (net.minecraft.world.Container c : chestContainers(server, armyId)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (NullArmy.isNullTotem(st) && armyId.equals(NullArmy.armyIdOf(st))) {
					c.setItem(i, ItemStack.EMPTY);
					c.setChanged();
					return true;
				}
			}
		}
		return false;
	}

	/** Убирает склад армии без дропа; воины в режиме Rest возвращаются к владельцу. */
	public static void removeBase(MinecraftServer server, String armyId) {
		Base base = data.bases.remove(armyId);
		if (base == null) {
			return;
		}
		forceChunk(server, base, false);
		for (int i = 0; i + 2 < base.blocks.length && !base.hq; i += 3) {
			BlockPos pos = new BlockPos(base.blocks[i], base.blocks[i + 1], base.blocks[i + 2]);
			ServerLevel level = levelByKey(server, base.dim);
			if (level != null && level.hasChunkAt(pos)) {
				if (level.getBlockState(pos).is(Blocks.BARREL)) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				}
			} else {
				data.pending.add(base.dim + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ());
			}
		}
		save();
		for (NullWarrior w : NullArmy.warriorsOfArmy(server, armyId)) {
			if (w.getMode() == NullWarrior.Mode.REST) {
				w.setMode(NullWarrior.Mode.FOLLOW);
			}
		}
	}

	/** Убирает все склады (команда /null debug reset); возвращает число складов. */
	public static int clearAll(MinecraftServer server) {
		int removed = data.bases.size();
		for (String id : new ArrayList<>(data.bases.keySet())) {
			removeBase(server, id);
		}
		return removed;
	}

	private static ServerLevel levelByKey(MinecraftServer server, String key) {
		for (ServerLevel level : server.getAllLevels()) {
			if (ArmyRegistry.dimKey(level).equals(key)) {
				return level;
			}
		}
		return null;
	}

	/** Проверка целостности: если пропала любая бочка загруженного склада, убираем весь; и догоняем отложенные удаления. */
	private static void check(MinecraftServer server) {
		for (String armyId : new ArrayList<>(data.bases.keySet())) {
			Base base = data.bases.get(armyId);
			ServerLevel level = base == null ? null : levelByKey(server, base.dim);
			if (level == null) {
				continue;
			}
			for (int i = 0; i + 2 < base.blocks.length; i += 3) {
				BlockPos pos = new BlockPos(base.blocks[i], base.blocks[i + 1], base.blocks[i + 2]);
				if (level.hasChunkAt(pos) && !(base.hq ? isHqBlock(level.getBlockState(pos)) : level.getBlockState(pos).is(Blocks.BARREL))) {
					removeBase(server, armyId);
					break;
				}
			}
		}
		Iterator<String> it = data.pending.iterator();
		boolean changed = false;
		while (it.hasNext()) {
			String[] p = it.next().split("\\|");
			if (p.length != 4) {
				it.remove();
				changed = true;
				continue;
			}
			ServerLevel level = levelByKey(server, p[0]);
			if (level == null) {
				continue;
			}
			try {
				BlockPos pos = new BlockPos(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
				if (level.hasChunkAt(pos)) {
					if (level.getBlockState(pos).is(Blocks.BARREL)) {
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
					}
					it.remove();
					changed = true;
				}
			} catch (NumberFormatException e) {
				it.remove();
				changed = true;
			}
		}
		if (changed) {
			save();
		}
	}

	// ---- файл мира ----

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-bases.json");
		data = new Rec();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Rec loaded = GSON.fromJson(reader, Rec.class);
				if (loaded != null) {
					data = loaded;
					if (data.bases == null) {
						data.bases = new HashMap<>();
					}
					if (data.pending == null) {
						data.pending = new ArrayList<>();
					}
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read base registry", e);
			}
		}
		// Старые базы из бочек больше не поддерживаются: бочки уберутся при загрузке чанка, остаётся только Сундук Нулла
		java.util.Iterator<Map.Entry<String, Base>> it = data.bases.entrySet().iterator();
		while (it.hasNext()) {
			Base old = it.next().getValue();
			if (!old.hq) {
				for (int i = 0; i + 2 < old.blocks.length; i += 3) {
					data.pending.add(old.dim + "|" + old.blocks[i] + "|" + old.blocks[i + 1] + "|" + old.blocks[i + 2]);
				}
				it.remove();
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(data, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save base registry", e);
		}
	}
}
