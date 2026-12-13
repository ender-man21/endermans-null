package enderman21.nullarmy;

import enderman21.nullarmy.block.WorkPostBlock;
import enderman21.nullarmy.network.StorageRadiusPayload;
import enderman21.nullarmy.network.WorkPostActionPayload;
import enderman21.nullarmy.network.WorkPostInfoPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/** Рабочие посты: выдача предметов, регистрация при установке, окно настройки и подсветка границы зоны. */
public final class WorkPosts {
	private static final String[] NAMES = {"lumber_post", "", "farm_post", "build_post"};
	private static final int HIGHLIGHT_TICKS = 60;

	/** Активная подсветка: уровень, зона и тик окончания. */
	private static final class Highlight {
		ServerLevel level;
		String key;
		int x;
		int z;
		int radius;
		long until;
	}

	private static final List<Highlight> HIGHLIGHTS = new ArrayList<>();

	private WorkPosts() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(WorkPostInfoPayload.TYPE, WorkPostInfoPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(WorkPostActionPayload.TYPE, WorkPostActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(WorkPostActionPayload.TYPE, (payload, context) ->
				handle(context.player(), BlockPos.of(payload.pos()), payload.action(), payload.value()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (HIGHLIGHTS.isEmpty() || server.getTickCount() % 8 != 0) {
				return;
			}
			HIGHLIGHTS.removeIf(h -> h.level.getGameTime() > h.until);
			for (Highlight h : HIGHLIGHTS) {
				drawBorder(h.level, h.x, h.z, h.radius);
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(StorageRadiusPayload.TYPE, StorageRadiusPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StorageRadiusPayload.TYPE, (payload, context) -> setStorageRadius(context.player(), payload.radius()));
	}

	/** Предмет рабочего поста для профессии job (1 дерево, 2 шахта, 3 ферма). */
	public static ItemStack item(int job) {
		int i = Math.max(1, Math.min(4, job)) - 1;
		ItemStack stack = new ItemStack(ModBlocks.POST_ITEMS[i]);
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("block.endermans-null." + NAMES[i])
				.withStyle(style -> style.withItalic(false).withColor(0xB45CFF)));
		stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	/** Блок поста поставлен: регистрируем его за армией игрока (если есть тотем). */
	public static void onPlaced(ServerPlayer player, BlockPos pos, int job) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		if (armyId.isEmpty()) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
			return;
		}
		String dim = ArmyRegistry.dimKey(level);
		WorkStore.Zone zone = WorkStore.at(dim, pos);
		if (zone != null) {
			WorkStore.remove(zone);
		}
		zone = WorkStore.add(armyId, job, dim, pos);
		highlight(level, zone);
	}

	/** Правый клик по посту: окно настройки владельцу. */
	public static void open(ServerPlayer player, BlockPos pos, int job) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		if (armyId.isEmpty()) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
			return;
		}
		String dim = ArmyRegistry.dimKey(level);
		WorkStore.Zone zone = WorkStore.at(dim, pos);
		if (zone == null) {
			// Пост без владельца (поставлен без тотема): забирает тот, кто открыл его с тотемом
			zone = WorkStore.add(armyId, job, dim, pos);
		}
		if (!zone.army.equals(armyId)) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.post_not_yours"), true);
			return;
		}
		if (zone.job == WorkStore.JOB_BUILD) {
			BuildPosts.sendInfo(player, zone);
			return;
		}
		sendInfo(player, zone);
	}

	private static void sendInfo(ServerPlayer player, WorkStore.Zone zone) {
		int workers = 0;
		for (enderman21.nullarmy.entity.NullWarrior w : WarriorIndex.all()) {
			if (zone.army.equals(w.getArmyId()) && zone.hasGroup(w.getGroup())) {
				workers++;
			}
		}
		ServerPlayNetworking.send(player, new WorkPostInfoPayload(zone.pos().asLong(), zone.job, zone.radius, zone.groups,
				NullConfig.workMaxRadius, GroupStore.names(zone.army), status(player, zone, workers), workers));
	}

	/** Почему пост может простаивать: 0 работа есть, 1 нет групп, 2 нет склада, 3 нет саженцев, 4 нет подходящей земли, 5 нет работников, 6 нет созревшего урожая. */
	private static int status(ServerPlayer player, WorkStore.Zone zone, int workers) {
		if (!(player.level() instanceof ServerLevel level)) {
			return 0;
		}
		if (zone.groups == 0) {
			return 1;
		}
		if (!BaseManager.isHq(zone.army) || !BaseManager.dimOf(zone.army).equals(zone.dim)) {
			return 2;
		}
		if (workers == 0) {
			return 5;
		}
		int[] counts = WorkManager.diagnose(level, zone);
		if (zone.job == WorkStore.JOB_WOOD) {
			if (counts[1] > 0 || counts[2] > 0) {
				return 0;
			}
			if (counts[0] == 0) {
				return 4;
			}
			return BaseManager.hasFarmSapling(level.getServer(), zone.army) ? 0 : 3;
		}
		return counts[3] > 0 ? 0 : 6;
	}

	private static void handle(ServerPlayer player, BlockPos pos, int action, int value) {
		if (!(player.level() instanceof ServerLevel level) || !NullArmy.hasTotem(player)
				|| player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 400.0) {
			return;
		}
		WorkStore.Zone zone = WorkStore.at(ArmyRegistry.dimKey(level), pos);
		if (zone == null || !zone.army.equals(NullArmy.armyIdOf(NullArmy.firstTotem(player)))) {
			return;
		}
		if (action == 0) {
			zone.radius = Math.max(WorkStore.MIN_RADIUS, Math.min(NullConfig.workMaxRadius, value));
			highlight(level, zone);
		} else if (action == 1 && value >= 1 && value <= NullArmy.GROUPS) {
			zone.groups ^= 1 << (value - 1);
		} else {
			return;
		}
		WorkManager.invalidate(zone);
		WorkStore.changed();
		sendInfo(player, zone);
	}

	/** Подсвечивает границу зоны поста на пару секунд. */
	public static void highlight(ServerLevel level, WorkStore.Zone zone) {
		highlightSquare(level, zone.id, zone.x, zone.z, zone.radius);
	}

	/** Подсвечивает квадрат со стороной 2 * radius + 1 вокруг (x, z). */
	public static void highlightSquare(ServerLevel level, String key, int x, int z, int radius) {
		HIGHLIGHTS.removeIf(h -> h.key.equals(key));
		Highlight h = new Highlight();
		h.level = level;
		h.key = key;
		h.x = x;
		h.z = z;
		h.radius = radius;
		h.until = level.getGameTime() + HIGHLIGHT_TICKS;
		HIGHLIGHTS.add(h);
		drawBorder(level, x, z, radius);
	}

	/** Кнопка радиуса хранилища в окне Сундука Нулла. */
	private static void setStorageRadius(ServerPlayer player, int radius) {
		if (!(player.level() instanceof ServerLevel level) || !NullArmy.hasTotem(player)) {
			return;
		}
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		BlockPos hq = BaseManager.isHq(armyId) ? BaseManager.center(armyId) : null;
		if (hq == null || !BaseManager.dimOf(armyId).equals(ArmyRegistry.dimKey(level))) {
			return;
		}
		BaseManager.setStorageRadius(armyId, radius);
		int r = BaseManager.storageRadius(armyId);
		if (r > 0) {
			highlightSquare(level, "storage:" + armyId, hq.getX(), hq.getZ(), r);
		}
		HqMenu.sendInfo(player);
	}

	private static void drawBorder(ServerLevel level, int cx, int cz, int r) {
		int step = r <= 16 ? 1 : 2;
		for (int t = -r; t <= r; t += step) {
			particle(level, cx + t, cz - r);
			particle(level, cx + t, cz + r);
			particle(level, cx - r, cz + t);
			particle(level, cx + r, cz + t);
		}
	}

	private static void particle(ServerLevel level, int x, int z) {
		if (!level.hasChunkAt(new BlockPos(x, 0, z))) {
			return;
		}
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		level.sendParticles(ParticleTypes.END_ROD, x + 0.5, y + 0.4, z + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
	}

	/** Блок на месте поста всё ещё рабочий пост. */
	public static boolean blockPresent(ServerLevel level, WorkStore.Zone zone) {
		return level.getBlockState(zone.pos()).getBlock() instanceof WorkPostBlock;
	}
}
