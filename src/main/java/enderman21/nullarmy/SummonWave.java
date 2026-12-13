package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Призыв воинов из меню: оплата сразу, сами воины появляются волной (по одному каждые пару тиков вокруг игрока).
 */
public final class SummonWave {
	/** Пауза между воинами в волне, тиков. */
	private static final int STEP_TICKS = 2;
	/** Не больше стольких воинов за один запрос. */
	private static final int MAX_PER_REQUEST = 50;

	private static final class Wave {
		final String armyId;
		final ArrayDeque<NullWarrior.Rank> queue = new ArrayDeque<>();
		int cooldown;

		Wave(String armyId) {
			this.armyId = armyId;
		}
	}

	private static final Map<UUID, Wave> WAVES = new HashMap<>();

	private SummonWave() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SummonWave::tick);
	}

	public static int cost(NullWarrior.Rank rank) {
		return rank == NullWarrior.Rank.GENERAL ? NullConfig.pointsGeneral : NullConfig.pointsWarrior;
	}

	/** Сколько ещё воинов влезает в лимит армии (с учётом тех, кто ещё в очереди волны). */
	public static int freeSlots(String armyId) {
		int queued = 0;
		for (Wave w : WAVES.values()) {
			if (w.armyId.equals(armyId)) {
				queued += w.queue.size();
			}
		}
		return Math.max(0, NullConfig.maxArmy - ArmyRegistry.regularCount(armyId) - queued);
	}

	/** Запрос из меню: count воинов ранга rank. Берётся столько, на сколько хватает поинтов и места в армии. */
	public static void request(ServerPlayer player, NullWarrior.Rank rank, int count) {
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty() || count <= 0) {
			return;
		}
		String armyId = NullArmy.ensureArmyId(totem);
		int want = Math.min(count, MAX_PER_REQUEST);
		int free = freeSlots(armyId);
		if (free <= 0) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.army_full", NullConfig.maxArmy), true);
			return;
		}
		want = Math.min(want, free);
		int price = cost(rank);
		boolean creative = player.isCreative();
		if (!creative && price > 0) {
			int affordable = NullPoints.get(totem) / price;
			if (affordable <= 0) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_points", price), true);
				return;
			}
			want = Math.min(want, affordable);
			NullPoints.spend(player, price * want);
		}
		Wave wave = WAVES.computeIfAbsent(player.getUUID(), k -> new Wave(armyId));
		for (int i = 0; i < want; i++) {
			wave.queue.add(rank);
		}
		NullArmy.sendArmyList(player);
	}

	private static void tick(MinecraftServer server) {
		if (WAVES.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Wave>> it = WAVES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Wave> en = it.next();
			Wave wave = en.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(en.getKey());
			if (player == null || !player.isAlive()) {
				// Игрок вышел или погиб: нераспределённое возвращаем поинтами только если он на связи
				if (player != null) {
					refund(player, wave);
				}
				it.remove();
				continue;
			}
			if (wave.queue.isEmpty()) {
				it.remove();
				continue;
			}
			if (--wave.cooldown > 0) {
				continue;
			}
			wave.cooldown = STEP_TICKS;
			NullWarrior.Rank rank = wave.queue.poll();
			NullWarrior w = NullArmy.summon(player, wave.armyId, rank, true);
			if (w == null) {
				// Не получилось создать: вернём стоимость этого воина
				NullPoints.add(player, player.isCreative() ? 0 : cost(rank));
			}
			if (wave.queue.isEmpty()) {
				NullArmy.sendArmyList(player);
				it.remove();
			}
		}
	}

	private static void refund(ServerPlayer player, Wave wave) {
		if (player.isCreative()) {
			return;
		}
		int back = 0;
		for (NullWarrior.Rank r : wave.queue) {
			back += cost(r);
		}
		if (back > 0) {
			NullPoints.add(player, back);
		}
	}
}
