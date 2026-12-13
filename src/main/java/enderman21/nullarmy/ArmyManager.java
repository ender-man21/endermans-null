package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Связь армии с тотемом. Армия жива, пока её Тотем Нулла существует в мире:
 * лежит в инвентаре игрока или валяется предметом на земле.
 * Кто держит тотем в инвентаре, тот и командует: воины сразу переходят к нему.
 * Тотем пропал (сработал, сгорел, удалён, исчез из-за проклятья) на несколько секунд, и вся армия гибнет.
 * Если владелец не в сети, отсчёт стоит на паузе.
 */
public final class ArmyManager {
	private static final int INTERVAL_TICKS = 10;
	/** Сколько тиков армия живёт без тотема (5 секунд). */
	public static final int GRACE_TICKS = 100;

	private static final Map<String, Integer> MISSING = new HashMap<>();
	/** Тотемы армий, лежащие на земле (обновляется каждый проход). */
	private static final Map<String, net.minecraft.world.entity.item.ItemEntity> LOOSE = new HashMap<>();

	public static net.minecraft.world.entity.item.ItemEntity looseTotem(String armyId) {
		return LOOSE.get(armyId);
	}

	public static int missingTicks(String armyId) {
		return MISSING.getOrDefault(armyId, 0);
	}

	public static void resetState() {
		MISSING.clear();
	}

	private ArmyManager() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ArmyManager::tick);
	}

	/** Отложенное сообщение о смерти воина (чтобы чат заспамило не одним тиком). */
	private record PendingDeath(int due, Component message, net.minecraft.core.BlockPos pos, ServerLevel level) {
	}

	private static final List<PendingDeath> PENDING_DEATHS = new java.util.ArrayList<>();

	private static void flushDeaths(MinecraftServer server) {
		if (PENDING_DEATHS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		java.util.Iterator<PendingDeath> it = PENDING_DEATHS.iterator();
		while (it.hasNext()) {
			PendingDeath d = it.next();
			if (d.due() <= now) {
				it.remove();
				server.getPlayerList().broadcastSystemMessage(d.message(), false);
				if (NullConfig.deathSound) {
					deathSound(d.level(), d.pos());
				}
			}
		}
	}

	/** Звук гибели (Wither Spawn) слышен только рядом с местом гибели, а не по всему серверу. */
	private static void deathSound(ServerLevel level, net.minecraft.core.BlockPos pos) {
		level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				net.minecraft.sounds.SoundEvents.WITHER_SPAWN, net.minecraft.sounds.SoundSource.HOSTILE, 4.0F, 1.0F);
	}

	/** Есть ли игрок в том же измерении в пределах дальности симуляции: иначе воин исчезает беззвучно (он в «чужих» чанках). */
	private static boolean playerNearby(MinecraftServer server, NullWarrior w) {
		double range = server.getPlayerList().getSimulationDistance() * 16.0;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.level() == w.level()) {
				double dx = p.getX() - w.getX();
				double dz = p.getZ() - w.getZ();
				if (dx * dx + dz * dz <= range * range) {
					return true;
				}
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		flushDeaths(server);
		if (server.getTickCount() % INTERVAL_TICKS != 0) {
			return;
		}

		Map<String, List<NullWarrior>> armies = new HashMap<>();
		Set<String> looseTotems = new HashSet<>();
		LOOSE.clear();
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity e : level.getAllEntities()) {
				if (e instanceof NullWarrior w && w.isAlive()) {
					String id = w.getArmyId();
					if (id.isEmpty()) {
						id = adopt(server, w);
					}
					if (!id.isEmpty()) {
						armies.computeIfAbsent(id, k -> new ArrayList<>()).add(w);
					}
				} else if (e instanceof ItemEntity item && NullArmy.isNullTotem(item.getItem())) {
					String id = NullArmy.armyIdOf(item.getItem());
					if (!id.isEmpty()) {
						looseTotems.add(id);
						LOOSE.put(id, item);
					}
				}
			}
		}
		for (List<NullWarrior> list : armies.values()) {
			list.sort(java.util.Comparator.comparing(NullWarrior::getUUID));
			List<NullWarrior> inFormation = new java.util.ArrayList<>();
			for (NullWarrior w : list) {
				if (w.obeysArmy()) {
					inFormation.add(w);
				} else {
					w.setSlot(0, 1);
				}
			}
			// Строй считается отдельно для каждой подгруппы и формации: маленькая группа не растягивается на всю армию
			Map<Integer, List<NullWarrior>> units = new HashMap<>();
			for (NullWarrior w : inFormation) {
				units.computeIfAbsent(w.getGroup() * 16 + w.getFormation().ordinal(), k -> new ArrayList<>()).add(w);
			}
			for (List<NullWarrior> unit : units.values()) {
				for (int i = 0; i < unit.size(); i++) {
					unit.get(i).setSlot(i, unit.size());
				}
			}
		}
		if (server.getTickCount() % 40 == 0) {
			syncRegistry(server, armies);
		}
		if (armies.isEmpty()) {
			MISSING.clear();
			return;
		}

		Map<String, ServerPlayer> holders = new HashMap<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Inventory inv = player.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				register(holders, inv.getItem(i), player);
			}
			register(holders, player.containerMenu.getCarried(), player);
		}

		for (Map.Entry<String, List<NullWarrior>> entry : armies.entrySet()) {
			String id = entry.getKey();
			List<NullWarrior> warriors = entry.getValue();
			ServerPlayer holder = holders.get(id);
			if (holder != null) {
				MISSING.remove(id);
				if (CommanderStore.isRebel(id)) {
					// Тотем снова у игрока: бунт окончен, армия подчиняется ему
					CommanderStore.setRebel(id, false);
					for (NullWarrior w : warriors) {
						w.setBehavior(NullWarrior.Behavior.NEUTRAL);
					}
				}
				transfer(warriors, holder);
			} else if (CommanderStore.isRebel(id)) {
				MISSING.remove(id);
				rebelize(warriors);
			} else if (looseTotems.contains(id) || BaseManager.hasTotemInChest(server, id)) {
				MISSING.remove(id);
			} else {
				UUID owner = warriors.get(0).getOwnerUuid();
				if (owner != null && server.getPlayerList().getPlayer(owner) == null) {
					continue; // владелец оффлайн: тотем в его инвентаре, отсчёт на паузе
				}
				int missing = MISSING.merge(id, INTERVAL_TICKS, Integer::sum);
				if (missing >= GRACE_TICKS) {
					MISSING.remove(id);
					disband(server, warriors, owner);
				}
			}
		}
		MISSING.keySet().removeIf(id -> !armies.containsKey(id));
	}

	/** Командир забирает тотем: армия восстаёт, воины остаются у него «лагерем» и нападают на всё вокруг. */
	public static void capture(NullWarrior commander, net.minecraft.world.entity.item.ItemEntity item) {
		String id = commander.getArmyId();
		if (id.isEmpty() || !(commander.level() instanceof ServerLevel level)) {
			return;
		}
		item.discard();
		capture(commander);
	}

	/** Командир забрал тотем (с земли или из сундука базы): армия восстаёт. */
	public static void capture(NullWarrior commander) {
		String id = commander.getArmyId();
		if (id.isEmpty() || !(commander.level() instanceof ServerLevel level)) {
			return;
		}
		UUID formerOwner = commander.getOwnerUuid();
		commander.setBearerArmy(id);
		CommanderStore.setRebel(id, true);
		enderman21.nullarmy.api.NullApiEvents.ARMY_REBELLED.invoker().onRebelled(id);
		if (commander.getCommanderMode() != NullWarrior.CommanderMode.LEAD) {
			commander.setCommanderMode(NullWarrior.CommanderMode.LEAD);
		}
		rebelize(NullArmy.warriorsOfArmy(level.getServer(), id));
		level.getServer().getPlayerList().getPlayers().forEach(p -> {
			if (p.getUUID().equals(formerOwner)) {
				p.sendSystemMessage(Component.translatable("message.endermans-null.army_rebelled"), false);
			}
		});
	}

	/** Приводит загруженных воинов восставшей армии в состояние бунта (один раз на воина: пока у него есть владелец). */
	private static void rebelize(List<NullWarrior> warriors) {
		net.minecraft.core.BlockPos camp = null;
		for (NullWarrior w : warriors) {
			if (w.isBearer()) {
				camp = w.blockPosition();
			}
		}
		for (NullWarrior w : warriors) {
			if (w.getOwnerUuid() == null) {
				continue;
			}
			w.setOwnerUuid(null);
			w.setTarget(null);
			w.setBehavior(NullWarrior.Behavior.RAID);
			w.guardHere(camp != null ? camp : w.blockPosition());
		}
	}

	/** Обновляет позиции загруженных воинов и вычищает погибших из реестра. */
	private static void syncRegistry(MinecraftServer server, Map<String, List<NullWarrior>> armies) {
		Set<UUID> seen = new HashSet<>();
		for (List<NullWarrior> list : armies.values()) {
			for (NullWarrior w : list) {
				seen.add(w.getUUID());
				ArmyRegistry.update(w);
			}
		}
		ArmyRegistry.prune(server, seen);
	}

	private static void register(Map<String, ServerPlayer> holders, ItemStack stack, ServerPlayer player) {
		if (NullArmy.isNullTotem(stack)) {
			String id = NullArmy.armyIdOf(stack);
			if (!id.isEmpty()) {
				holders.putIfAbsent(id, player);
			}
		}
	}

	/** Воин без id (из старой версии мода): привязываем к тотему его владельца, если тот в сети. */
	private static String adopt(MinecraftServer server, NullWarrior warrior) {
		UUID owner = warrior.getOwnerUuid();
		if (owner == null) {
			return "";
		}
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player == null) {
			return "";
		}
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty()) {
			return "";
		}
		String id = NullArmy.ensureArmyId(totem);
		warrior.setArmyId(id);
		return id;
	}

	/** Тотем у другого игрока: вся армия сразу переходит к нему. */
	private static void transfer(List<NullWarrior> warriors, ServerPlayer holder) {
		int count = 0;
		for (NullWarrior w : warriors) {
			if (holder.getUUID().equals(w.getOwnerUuid())) {
				continue;
			}
			w.setOwner(holder);
			w.setMode(NullWarrior.Mode.FOLLOW);
			if (w.getTarget() == holder) {
				w.setTarget(null);
			}
			count++;
		}
		if (count > 0) {
			holder.sendSystemMessage(Component.translatable("message.endermans-null.army_captured", count), true);
		}
	}

	private static void disband(MinecraftServer server, List<NullWarrior> warriors, UUID owner) {
		// Нанятые Wraiths не гибнут вместе с армией, а восстают: бунт как у обычной армии (RAID у лагеря, без владельца)
		List<NullWarrior> rebels = new java.util.ArrayList<>();
		for (NullWarrior w : warriors) {
			if (w.isSummonedWraith()) {
				rebels.add(w);
			}
		}
		if (!rebels.isEmpty()) {
			String armyId = rebels.get(0).getArmyId();
			CommanderStore.setRebel(armyId, true);
			rebelize(rebels);
			if (owner != null) {
				ServerPlayer player = server.getPlayerList().getPlayer(owner);
				if (player != null) {
					player.sendSystemMessage(Component.translatable("message.endermans-null.wraiths_rebelled"), false);
				}
			}
		}
		for (NullWarrior w : warriors) {
			if (w.isSummonedWraith()) {
				continue;
			}
			if (w.level() instanceof ServerLevel level) {
				// Пропал тотем: каждый воин умирает от пустоты (сообщение в чат, как «fell out of the world»)
				if (!playerNearby(server, w)) {
					// Воин в чужих загруженных чанках, рядом никого нет: исчезает тихо, без сообщения и звука
				} else if (NullConfig.deathMessages) {
					// Часть смертей приходит на пару тиков позже, для эффекта
					int delay = w.getRandom().nextInt(3) == 0 ? 0 : 1 + w.getRandom().nextInt(8);
					PENDING_DEATHS.add(new PendingDeath(server.getTickCount() + delay,
							Component.translatable("death.attack.outOfWorld", w.getDisplayName()), w.blockPosition(), level));
				} else if (NullConfig.deathSound) {
					deathSound(level, w.blockPosition());
				}
				NullArmy.vanish(w, level);
			}
		}
		if (owner != null && rebels.size() < warriors.size()) {
			ServerPlayer player = server.getPlayerList().getPlayer(owner);
			if (player != null) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.army_lost"), true);
			}
		}
	}
}
