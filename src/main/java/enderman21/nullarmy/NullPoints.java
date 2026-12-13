package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Нулл-поинты: валюта владельца тотема. Хранятся в данных самого Тотема Нулла, поэтому пропадают вместе с ним
 * (потерял тотем: поинты сброшены) и переходят вместе с ним. Начисляются за убийства враждебных мобов:
 * армией +1, самим игроком +2. Игроки и мирные мобы очков не дают. Потолок и цены в NullConfig.
 */
public final class NullPoints {
	private static final String KEY = "NullPoints";

	private NullPoints() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (!(victim instanceof Enemy) || victim instanceof NullWarrior || victim instanceof Player) {
				return;
			}
			Entity killer = source.getEntity();
			if (killer instanceof ServerPlayer player) {
				add(player, 2);
			} else if (killer instanceof NullWarrior warrior && warrior.getOwnerUuid() != null
					&& warrior.level().getServer() != null) {
				ServerPlayer owner = warrior.level().getServer().getPlayerList().getPlayer(warrior.getOwnerUuid());
				if (owner != null) {
					add(owner, 1);
				}
			}
		});
	}

	public static int get(ItemStack totem) {
		CustomData data = totem.get(DataComponents.CUSTOM_DATA);
		return data == null ? 0 : data.copyTag().getIntOr(KEY, 0);
	}

	/** Поинты первого Тотема Нулла игрока (0, если тотема нет). */
	public static int get(Player player) {
		ItemStack totem = NullArmy.firstTotem(player);
		return totem.isEmpty() ? 0 : get(totem);
	}

	private static void set(ItemStack totem, int value) {
		final int v = Math.max(0, Math.min(NullConfig.pointsCap, value));
		CustomData.update(DataComponents.CUSTOM_DATA, totem, tag -> tag.putInt(KEY, v));
	}

	public static void add(Player player, int amount) {
		ItemStack totem = NullArmy.firstTotem(player);
		if (!totem.isEmpty() && amount > 0) {
			set(totem, get(totem) + amount);
		}
	}

	/** Админская команда: убавляет поинты, не ниже нуля (даже в творческом режиме). Возвращает, сколько реально снято. */
	public static int take(Player player, int amount) {
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty() || amount <= 0) {
			return 0;
		}
		int before = get(totem);
		set(totem, before - amount);
		return before - get(totem);
	}

	/** Списывает поинты; в творческом режиме бесплатно. false, если не хватает. */
	public static boolean spend(Player player, int amount) {
		if (player.isCreative() || amount <= 0) {
			return true;
		}
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty() || get(totem) < amount) {
			return false;
		}
		set(totem, get(totem) - amount);
		return true;
	}
}
