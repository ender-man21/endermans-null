package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.network.HqInfoPayload;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Серверная часть окна Сундука Нулла: сбор данных для экрана и открытие обычного сундука по кнопке. */
public final class HqMenu {
	private static final int MAX_ITEM_ROWS = 80;

	private HqMenu() {
	}

	/** Этот игрок хозяин Сундука Нулла в этой точке. */
	public static boolean isOwnerOf(ServerPlayer player, ServerLevel level, BlockPos pos) {
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		return !armyId.isEmpty() && BaseManager.isHq(armyId) && BaseManager.dimOf(armyId).equals(ArmyRegistry.dimKey(level))
				&& pos.equals(BaseManager.center(armyId));
	}

	/** Отправляет игроку данные окна (клиент открывает или обновляет экран). */
	public static void sendInfo(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		if (server == null || armyId.isEmpty() || !BaseManager.isHq(armyId)) {
			return;
		}
		BlockPos pos = BaseManager.center(armyId);
		if (pos == null) {
			return;
		}
		List<Integer> stats = new ArrayList<>();
		int units = 0;
		int stasis = 0;
		int[] groups = new int[NullArmy.GROUPS + 1];
		for (NullWarrior w : NullArmy.warriorsOf(server, player.getUUID())) {
			if (w.getRank() == NullWarrior.Rank.COMMANDER) {
				continue;
			}
			units++;
			if (w.hasStasis()) {
				stasis++;
			}
			groups[Math.max(0, Math.min(NullArmy.GROUPS, w.getGroup()))]++;
		}
		Map<String, Integer> totals = new LinkedHashMap<>();
		int used = 0;
		int slots = 0;
		for (Container c : BaseManager.containersOf(server, armyId)) {
			slots += c.getContainerSize();
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (!st.isEmpty()) {
					used++;
					totals.merge(st.getItem().getDescriptionId(), st.getCount(), Integer::sum);
				}
			}
		}
		List<Map.Entry<String, Integer>> sorted = new ArrayList<>(totals.entrySet());
		sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		List<String> keys = new ArrayList<>();
		List<Integer> counts = new ArrayList<>();
		for (Map.Entry<String, Integer> e : sorted) {
			if (keys.size() >= MAX_ITEM_ROWS) {
				break;
			}
			keys.add(e.getKey());
			counts.add(e.getValue());
		}
		stats.add(units);
		stats.add(stasis);
		stats.add(used);
		stats.add(slots);
		for (int g = 0; g <= NullArmy.GROUPS; g++) {
			stats.add(groups[g]);
		}
		// Радиус дополнительного хранилища (последний элемент)
		stats.add(BaseManager.storageRadius(armyId));
		// Сколько контейнеров сейчас подключено к складу (включая сам Сундук Нулла)
		stats.add(BaseManager.containersOf(server, armyId).size());
		ServerPlayNetworking.send(player, new HqInfoPayload(pos.getX(), pos.getY(), pos.getZ(), NullPoints.get(player),
				BaseManager.hasTotemInChest(server, armyId), stats, GroupStore.names(armyId), keys, counts));
	}

	/** Кнопка «Открыть сундук»: обычное окно сундука (если игрок рядом). */
	public static void openChest(ServerPlayer player) {
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		BlockPos pos = BaseManager.isHq(armyId) ? BaseManager.center(armyId) : null;
		if (pos == null || !(player.level() instanceof ServerLevel level)
				|| !BaseManager.dimOf(armyId).equals(ArmyRegistry.dimKey(level))) {
			return;
		}
		if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0 || !level.hasChunkAt(pos)) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.hq_too_far"), true);
			return;
		}
		BlockState state = level.getBlockState(pos);
		MenuProvider provider = state.is(ModBlocks.NULL_CHEST)
				? (level.getBlockEntity(pos) instanceof MenuProvider own ? own : null)
				: state.getMenuProvider(level, pos);
		if (provider != null) {
			player.openMenu(provider);
			if (state.is(ModBlocks.NULL_CHEST)) {
				enderman21.nullarmy.block.NullChestBlock.markOpened(level, pos);
			} else {
				level.playSound(null, pos, net.minecraft.sounds.SoundEvents.CHEST_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 0.5F, 0.9F);
			}
		}
	}
}
