package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Вся серверная логика армии игрока: тотем, учёт, призыв, приказы, передача. */
public final class NullArmy {
	/** Цена призыва командира (уровни опыта). */
	/** Каждый десятый воин армии вместо рядового призывается генералом. */
	/** Границы дистанции, на которой воины держатся от владельца (блоки). */
	public static final int MIN_DISTANCE = 3;
	public static final int MAX_DISTANCE = 64;
	public static final int DEFAULT_DISTANCE = 6;
	/** Режим «За курсором»: максимальная дальность точки, куда смотрит владелец (блоки). */

	/** Точка, на которую смотрит владелец, не дальше NullConfig.cursorRange; null, если взгляд в небо или пустоту. */
	public static Vec3 cursorPoint(Player owner) {
		Vec3 eye = owner.getEyePosition();
		Vec3 look = owner.getLookAngle();
		BlockHitResult hit = owner.level().clip(new ClipContext(eye, eye.add(look.scale(NullConfig.cursorRange)),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		if (hit.getType() == HitResult.Type.MISS) {
			return null;
		}
		return hit.getLocation().subtract(look.scale(0.6));
	}

	private static final String TOTEM_KEY = "NullArmy";

	private NullArmy() {
	}

	// ---- тотем: обычный Тотем бессмертия с проклятьем утраты (канон) ----

	public static boolean isNullTotem(ItemStack stack) {
		if (!stack.is(Items.TOTEM_OF_UNDYING)) {
			return false;
		}
		for (Holder<Enchantment> enchantment : stack.getEnchantments().keySet()) {
			if (enchantment.is(Enchantments.VANISHING_CURSE)) {
				return true;
			}
		}
		return false;
	}

	public static ItemStack createTotem(RegistryAccess registries) {
		ItemStack stack = new ItemStack(Items.TOTEM_OF_UNDYING);
		stack.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
		applyName(stack);
		return stack;
	}

	/** Официальное название тотема (старым тотемам проставляется при первом использовании). */
	public static void applyName(ItemStack stack) {
		stack.set(DataComponents.ITEM_NAME, Component.translatable("item.endermans-null.totem"));
	}

	/** Тотем, привязанный к уже существующей армии (для тотема, который несёт восставший командир). */
	public static ItemStack createTotemFor(RegistryAccess registries, String armyId) {
		ItemStack stack = createTotem(registries);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.EMPTY.update(tag -> tag.putString(TOTEM_KEY, armyId)));
		return stack;
	}

	/** Скрытый id армии на тотеме ("" если ещё не привязан). */
	public static String armyIdOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return "";
		}
		return data.copyTag().getStringOr(TOTEM_KEY, "");
	}

	/** Привязывает тотем к новой армии, если он ещё не привязан; возвращает id. */
	public static String ensureArmyId(ItemStack stack) {
		if (!stack.has(DataComponents.ITEM_NAME) && isNullTotem(stack)) {
			applyName(stack);
		}
		String id = armyIdOf(stack);
		if (id.isEmpty()) {
			final String fresh = UUID.randomUUID().toString();
			stack.set(DataComponents.CUSTOM_DATA, CustomData.EMPTY.update(tag -> tag.putString(TOTEM_KEY, fresh)));
			id = fresh;
		}
		return id;
	}

	/** Первый Тотем Нулла в инвентаре (или пустой стек). */
	public static ItemStack firstTotem(Player player) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (isNullTotem(stack)) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Тотем где угодно в инвентаре даёт право командовать. */
	public static boolean hasTotem(Player player) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (isNullTotem(inv.getItem(i))) {
				return true;
			}
		}
		return false;
	}

	// ---- учёт ----

	/** Все загруженные воины игрока во всех измерениях. */
	public static List<NullWarrior> warriorsOf(MinecraftServer server, UUID owner) {
		List<NullWarrior> result = new ArrayList<>();
		for (NullWarrior w : WarriorIndex.all()) {
			if (owner.equals(w.getOwnerUuid())) {
				result.add(w);
			}
		}
		return result;
	}

	/** Все загруженные воины одной армии (по id тотема). */
	public static List<NullWarrior> warriorsOfArmy(MinecraftServer server, String armyId) {
		List<NullWarrior> result = new ArrayList<>();
		for (NullWarrior w : WarriorIndex.all()) {
			if (armyId.equals(w.getArmyId())) {
				result.add(w);
			}
		}
		return result;
	}

	// ---- призыв ----

	/** Призыв командира: отдельная кнопка меню знамени, один на тотем, цена NullConfig.pointsCommander нулл-поинтов. */
	public static boolean summonCommander(ServerPlayer player) {
		ItemStack totem = firstTotem(player);
		if (totem.isEmpty()) {
			return false;
		}
		String armyId = ensureArmyId(totem);
		boolean farCall = false;
		if (CommanderStore.isActive(armyId)) {
			// Командир уже есть: кнопка «Призвать» зовёт его к владельцу
			NullWarrior existing = findCommander(player.level().getServer(), player);
			if (existing != null && existing.isAlive() && existing.level() == player.level()) {
				if (existing.distanceTo(player) > 6.0F) {
					// Загруженный командир просто телепортируется (звук жемчуга), прилёт только из незагруженных чанков
					existing.getNavigation().stop();
					if (existing.isAirSurvey()) {
						existing.stopFallFlying();
					}
					ServerLevel callLevel = (ServerLevel) player.level();
					callLevel.sendParticles(ParticleTypes.PORTAL, existing.getX(), existing.getY() + 1.0, existing.getZ(), 30, 0.4, 0.9, 0.4, 0.4);
					callLevel.playSound(null, existing.getX(), existing.getY(), existing.getZ(), SoundEvents.PLAYER_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
					existing.setPos(player.getX() + 2.0, player.getY(), player.getZ() + 2.0);
					existing.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
					existing.fallDistance = 0.0F;
					callLevel.sendParticles(ParticleTypes.PORTAL, existing.getX(), existing.getY() + 1.0, existing.getZ(), 30, 0.4, 0.9, 0.4, 0.4);
					callLevel.playSound(null, existing.getX(), existing.getY(), existing.getZ(), SoundEvents.PLAYER_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
					if (existing.getCommanderMode() == NullWarrior.CommanderMode.LEAD) {
						existing.guardHere(player.blockPosition());
					}
					CommanderLog.send(player, "terminal.endermans-null.called");
				}
				return false;
			}
			// Не загружен (или в другом измерении): отзываем и призываем заново, оплата не нужна, здоровье сохраняется
			dismissCommander(player);
			farCall = true;
			if (CommanderStore.isActive(armyId)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.commander_exists"), true);
				return false;
			}
		}
		// Первый призыв стоит уровни, дальше включение бесплатно (пока командир жив)
		boolean charge = !CommanderStore.isPaid(armyId) && !player.isCreative();
		if (charge && NullPoints.get(totem) < NullConfig.pointsCommander) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.need_points", NullConfig.pointsCommander), true);
			return false;
		}
		NullWarrior commander = summon(player, armyId, NullWarrior.Rank.COMMANDER);
		if (commander == null) {
			return false;
		}
		if (charge) {
			NullPoints.spend(player, NullConfig.pointsCommander);
		}
		// Раненый командир возвращается раненым (нельзя восстановить здоровье, выключив и включив его)
		float savedHealth = CommanderStore.savedHealth(armyId);
		if (savedHealth > 0.0F && savedHealth < commander.getMaxHealth()) {
			commander.setHealth(savedHealth);
		}
		CommanderStore.activate(armyId, commander.getUUID());
		NullWarrior.CommanderMode saved = NullWarrior.CommanderMode.byId(CommanderStore.mode(armyId));
		commander.setCommanderMode(saved);
		if (saved == NullWarrior.CommanderMode.LEAD) {
			commander.guardHere(player.blockPosition());
		}
		CommanderArrival.begin(player, commander, farCall ? 100 : NullConfig.commanderArrivalDistance);
		if (farCall) {
			CommanderLog.send(player, "terminal.endermans-null.called");
		}
		CommanderLog.send(player, "terminal.endermans-null.online");
		CommanderLog.send(player, "terminal.endermans-null.behavior",
				Component.translatable(NullWarrior.COMMANDER_BEHAVIORS[CommanderStore.behaviorIndex(armyId)].translationKey()));
		player.sendSystemMessage(Component.translatable("message.endermans-null.commander_summoned"), true);
		sendCommanderState(player);
		return true;
	}

	/** Отзывает командира где бы он ни был, без трат: загруженный исчезает сразу, из незагруженного чанка при загрузке. */
	public static void dismissCommander(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		ItemStack totem = firstTotem(player);
		String armyId = totem.isEmpty() ? "" : armyIdOf(totem);
		if (armyId.isEmpty() || !CommanderStore.isActive(armyId)) {
			sendCommanderState(player);
			return;
		}
		// Запоминаем здоровье перед отзывом
		for (NullWarrior w : warriorsOfArmy(server, armyId)) {
			if (w.isCommander() && !w.isBoss()) {
				CommanderStore.rememberHealth(armyId, w.getHealth());
			}
		}
		CommanderStore.deactivate(armyId);
		for (java.util.Map.Entry<String, ArmyRegistry.Entry> e : ArmyRegistry.entries(armyId).entrySet()) {
			if (e.getValue().commander) {
				try {
					ArmyRegistry.remove(armyId, UUID.fromString(e.getKey()));
				} catch (IllegalArgumentException ignored) {
				}
			}
		}
		for (NullWarrior w : warriorsOfArmy(server, armyId)) {
			if (w.isCommander() && w.level() instanceof ServerLevel level) {
				vanish(w, level);
			}
		}
		player.sendSystemMessage(Component.translatable("message.endermans-null.commander_dismissed"), true);
		sendCommanderState(player);
	}

	/** Загруженный командир игрока, если есть. */
	public static NullWarrior findCommander(MinecraftServer server, ServerPlayer owner) {
		for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
			if (w.isCommander()) {
				return w;
			}
		}
		return null;
	}

	/** Переключает режим командира (Lead, Survey, Protect), если он загружен. */
	public static void setCommanderMode(ServerPlayer player, int modeId) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		NullWarrior commander = findCommander(server, player);
		if (commander == null) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.commander_missing"), true);
			return;
		}
		NullWarrior.CommanderMode mode = NullWarrior.CommanderMode.byId(modeId);
		CommanderArrival.cancel(player);
		commander.setCommanderMode(mode);
		if (mode == NullWarrior.CommanderMode.LEAD) {
			commander.guardHere(player.blockPosition());
			CommanderLog.send(player, "terminal.endermans-null.point", (int) player.getX(), (int) player.getZ());
		} else {
			CommanderLog.send(player, "terminal.endermans-null.mode", Component.translatable(mode.translationKey()));
		}
		if (!commander.getArmyId().isEmpty()) {
			CommanderStore.setMode(commander.getArmyId(), mode.ordinal());
		}
		player.sendSystemMessage(Component.translatable("message.endermans-null.commander_mode",
				Component.translatable(mode.translationKey())), true);
		sendCommanderState(player);
	}

	/** Меняет поведение командира (pacifist, passive, aggressive, raid): сохраняется, действует в режиме охраны точки. */
	public static void setCommanderBehavior(ServerPlayer player, int index) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		String armyId = armyIdOf(firstTotem(player));
		if (armyId.isEmpty()) {
			return;
		}
		int idx = Math.max(0, Math.min(NullWarrior.COMMANDER_BEHAVIORS.length - 1, index));
		CommanderStore.setBehaviorIndex(armyId, idx);
		NullWarrior commander = findCommander(server, player);
		if (commander != null && commander.getCommanderMode() == NullWarrior.CommanderMode.LEAD) {
			commander.setBehavior(NullWarrior.COMMANDER_BEHAVIORS[idx]);
			commander.setTarget(null);
		}
		CommanderLog.send(player, "terminal.endermans-null.behavior",
				Component.translatable(NullWarrior.COMMANDER_BEHAVIORS[idx].translationKey()));
		sendCommanderState(player);
	}

	/** Отправляет клиенту меню: есть ли у армии командир и в каком он режиме. */
	public static void sendCommanderState(ServerPlayer player) {
		ItemStack totem = firstTotem(player);
		if (totem.isEmpty()) {
			return;
		}
		String armyId = armyIdOf(totem);
		boolean exists = !armyId.isEmpty() && CommanderStore.isActive(armyId);
		boolean paid = !armyId.isEmpty() && CommanderStore.isPaid(armyId);
		int mode = !exists ? 0 : (ArmyRegistry.commanderCount(armyId) > 0
				? ArmyRegistry.commanderMode(armyId) : CommanderStore.mode(armyId));
		int status = 0;
		int health = -1;
		int distance = -1;
		MinecraftServer server = player.level().getServer();
		if (exists && server != null) {
			NullWarrior commander = findCommander(server, player);
			if (commander != null) {
				status = 1;
				health = (int) Math.ceil(commander.getHealth());
				if (commander.level() == player.level()) {
					distance = (int) Math.sqrt(commander.distanceToSqr(player));
				}
			} else {
				status = 2;
			}
		}
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
				new enderman21.nullarmy.network.CommanderStatePayload(exists, mode, paid,
						CommanderStore.optionMask(armyId), status, health, distance));
	}

	/** Количество подгрупп. */
	public static final int GROUPS = 8;

	/** Назначает воина (warriorId = id сущности) в подгруппу; warriorId = -1 назначает всех (group 0 снимает группы со всех). */
	public static void setGroup(ServerPlayer player, int warriorId, int group) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		int g = Math.max(0, Math.min(GROUPS, group));
		for (NullWarrior w : warriorsOf(server, player.getUUID())) {
			// warriorId: -1 все, -2 только воины без группы, иначе один воин
			if (w.getRank() == NullWarrior.Rank.COMMANDER || (warriorId >= 0 && w.getId() != warriorId)
					|| (warriorId == -2 && w.getGroup() != 0)) {
				continue;
			}
			w.setGroup(g);
			ArmyRegistry.update(w);
		}
		sendArmyList(player);
	}

	/** Отправляет меню список воинов (для подгрупп), статистику и данные о складе. */
	public static void sendArmyList(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		List<enderman21.nullarmy.network.ArmyListPayload.WarriorInfo> list = new ArrayList<>();
		for (NullWarrior w : warriorsOf(server, player.getUUID())) {
			if (w.getRank() == NullWarrior.Rank.COMMANDER) {
				continue;
			}
			int dist = w.level() == player.level() ? (int) Math.sqrt(w.distanceToSqr(player)) : -1;
			list.add(new enderman21.nullarmy.network.ArmyListPayload.WarriorInfo(
					w.getId(), w.getRank().ordinal(), w.getGroup(), dist, w.getMode().ordinal(), w.hasStasis(), w.isWraith()));
		}
		// Порядок постоянный (звание, потом id), чтобы номера в списке не прыгали, пока воины двигаются
		list.sort((a, b) -> a.rank() != b.rank() ? Integer.compare(b.rank(), a.rank()) : Integer.compare(a.id(), b.id()));
		if (list.size() > 120) {
			list = new ArrayList<>(list.subList(0, 120));
		}
		String armyId = armyIdOf(firstTotem(player));
		boolean has = BaseManager.hasBase(armyId);
		net.minecraft.core.BlockPos c = has ? BaseManager.center(armyId) : null;
		boolean here = has && BaseManager.dimOf(armyId).equals(player.level().dimension().toString());
		sendGroupNames(player);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
				new enderman21.nullarmy.network.ArmyListPayload(list, has && c != null, here,
						c == null ? 0 : c.getX(), c == null ? 0 : c.getY(), c == null ? 0 : c.getZ(),
						NullPoints.get(player), NullConfig.pointsStasis, armyStats(server, player, armyId)));
	}

	/**
	 * Статистика всей армии, включая воинов в незагруженных чанках (по реестру); загруженные берутся вживую.
	 * Порядок: всего, воинов, генералов, отдыхают, группа 1, 2, 3, без группы, не загружено, цена солдата, цена генерала, свободных мест.
	 */
	private static List<Integer> armyStats(MinecraftServer server, ServerPlayer player, String armyId) {
		java.util.Map<String, int[]> all = new java.util.HashMap<>(); // uuid -> {rank, mode, group}
		java.util.Set<String> live = new java.util.HashSet<>();
		if (!armyId.isEmpty()) {
			for (java.util.Map.Entry<String, ArmyRegistry.Entry> en : ArmyRegistry.entries(armyId).entrySet()) {
				ArmyRegistry.Entry e = en.getValue();
				if (!e.commander) {
					all.put(en.getKey(), new int[] {e.rank < 0 ? NullWarrior.Rank.SOLDIER.ordinal() : e.rank, e.mode, e.group});
				}
			}
		}
		for (NullWarrior w : warriorsOf(server, player.getUUID())) {
			if (w.getRank() != NullWarrior.Rank.COMMANDER) {
				all.put(w.getUUID().toString(), new int[] {w.getRank().ordinal(), w.getMode().ordinal(), w.getGroup()});
				live.add(w.getUUID().toString());
			}
		}
		int soldiers = 0;
		int generals = 0;
		int resting = 0;
		int[] groups = new int[GROUPS + 1];
		for (int[] v : all.values()) {
			soldiers += v[0] == NullWarrior.Rank.SOLDIER.ordinal() ? 1 : 0;
			generals += v[0] == NullWarrior.Rank.GENERAL.ordinal() ? 1 : 0;
			resting += v[1] == NullWarrior.Mode.REST.ordinal() ? 1 : 0;
			groups[Math.max(0, Math.min(GROUPS, v[2]))]++;
		}
		List<Integer> stats = new ArrayList<>(List.of(all.size(), soldiers, generals, resting, groups[1], groups[2], groups[3], groups[0],
				Math.max(0, all.size() - live.size()), NullConfig.pointsWarrior, NullConfig.pointsGeneral,
				armyId.isEmpty() ? 0 : SummonWave.freeSlots(armyId)));
		// Индексы 12..16: число воинов в группах 4..8
		for (int g = 4; g <= GROUPS; g++) {
			stats.add(groups[g]);
		}
		return stats;
	}

	/** Тотем-стазис: за поинты воин меняет щит на тотем; после срабатывания телепортируется на склад. Повторное нажатие отменяет с возвратом поинтов. */
	public static void setStasis(ServerPlayer player, int warriorId, boolean on) {
		setSelection(player, java.util.List.of(warriorId), 1, on ? 1 : 0);
	}

	/** Действие над выбранными воинами одним пакетом: kind 0 группа, kind 1 стазис. Список клиенту отправляется один раз. */
	public static void setSelection(ServerPlayer player, java.util.List<Integer> ids, int kind, int value) {
		MinecraftServer server = player.level().getServer();
		if (server == null || ids.isEmpty() || ids.size() > 200) {
			return;
		}
		java.util.Set<Integer> set = new java.util.HashSet<>(ids);
		String armyId = armyIdOf(firstTotem(player));
		boolean noBaseWarned = false;
		for (NullWarrior w : warriorsOf(server, player.getUUID())) {
			if (!set.contains(w.getId()) || w.getRank() == NullWarrior.Rank.COMMANDER) {
				continue;
			}
			if (kind == 0) {
				w.setGroup(Math.max(0, Math.min(GROUPS, value)));
				ArmyRegistry.update(w);
				continue;
			}
			boolean on = value != 0;
			if (w.isBoss() || w.isSurveying() || !armyId.equals(w.getArmyId()) || on == w.hasStasis()) {
				continue;
			}
			if (on) {
				if (!BaseManager.hasBase(armyId)) {
					if (!noBaseWarned) {
						player.sendSystemMessage(Component.translatable("message.endermans-null.stasis_no_base"), true);
						noBaseWarned = true;
					}
					continue;
				}
				if (!NullPoints.spend(player, NullConfig.pointsStasis)) {
					player.sendSystemMessage(Component.translatable("message.endermans-null.need_points", NullConfig.pointsStasis), true);
					break;
				}
				w.setStasis(true);
			} else {
				w.setStasis(false);
				NullPoints.add(player, player.isCreative() ? 0 : NullConfig.pointsStasis);
			}
		}
		sendArmyList(player);
	}

	/** Отправляет клиенту названия подгрупп. */
	public static void sendGroupNames(ServerPlayer player) {
		String armyId = armyIdOf(firstTotem(player));
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
				new enderman21.nullarmy.network.GroupNamesPayload(GroupStore.names(armyId)));
	}

	/** Отправляет клиенту текущие настройки армии (режим, формация, поведение, дистанция) для меню. */
	public static void sendArmyState(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (server == null) {
			return;
		}
		for (NullWarrior w : warriorsOf(server, player.getUUID())) {
			if (w.obeysArmy()) {
				net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
						new enderman21.nullarmy.network.ArmyStatePayload(w.getMode().ordinal(),
								w.getFormation().ordinal(), w.getBehavior().ordinal(), w.getFollowDistance()));
				return;
			}
		}
	}

	/** Обычный призыв: по квоте каждый NullConfig.generalEvery-й воин армии становится генералом. */
	public static NullWarrior summon(ServerPlayer player, String armyId) {
		int next = ArmyRegistry.regularCount(armyId) + 1;
		return summon(player, armyId, next % NullConfig.generalEvery == 0
				? NullWarrior.Rank.GENERAL : NullWarrior.Rank.SOLDIER);
	}

	/** Создаёт воина перед игроком и отдаёт ему во владение (без оплаты). */
	public static NullWarrior summon(ServerPlayer player, String armyId, NullWarrior.Rank rank) {
		return summon(player, armyId, rank, false);
	}

	/** Призванный Wraith (командой): воин армии с экипировкой и невидимостью Wraith, изумрудная отделка. */
	public static NullWarrior summonWraith(ServerPlayer player, String armyId, int index) {
		NullWarrior w = summon(player, armyId, NullWarrior.Rank.SOLDIER, true);
		if (w != null) {
			w.makeSummonedWraith(index);
			ArmyRegistry.update(w);
		}
		return w;
	}

	/** scatter = true: воин появляется в случайной точке кольца вокруг игрока (для волны призыва из меню). */
	public static NullWarrior summon(ServerPlayer player, String armyId, NullWarrior.Rank rank, boolean scatter) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		NullWarrior warrior = ModEntities.NULL_WARRIOR.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (warrior == null) {
			return null;
		}
		Vec3 look = player.getLookAngle();
		double x = player.getX() + look.x * 2.0;
		double z = player.getZ() + look.z * 2.0;
		if (scatter) {
			double ang = player.getRandom().nextDouble() * Math.PI * 2.0;
			double rad = 2.0 + player.getRandom().nextDouble() * 2.5;
			x = player.getX() + Math.cos(ang) * rad;
			z = player.getZ() + Math.sin(ang) * rad;
		}
		double y = player.getY();

		warrior.setPos(x, y, z);
		warrior.setYRot(player.getYRot() + 180.0F);
		warrior.setOwner(player);
		warrior.setArmyId(armyId);
		NullGear.equip(warrior, rank);
		level.addFreshEntity(warrior);
		ArmyRegistry.update(warrior);

		level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0, z, 60, 0.4, 0.9, 0.4, 0.4);
		level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2F, 0.6F);
		return warrior;
	}

	// ---- приказы ----

	/**
	 * Приказ армии. REST отправляет армию на склад: если склада ещё нет (или relocate = true), он строится там, где смотрит
	 * владелец, и прежний склад исчезает.
	 */
	public static void setMode(ServerPlayer owner, NullWarrior.Mode mode, boolean relocate, int group) {
		MinecraftServer server = owner.level().getServer();
		if (server == null) {
			return;
		}
		net.minecraft.core.BlockPos base = null;
		if (mode == NullWarrior.Mode.REST) {
			String armyId = armyIdOf(firstTotem(owner));
			if (armyId.isEmpty()) {
				return;
			}
			if (!BaseManager.hasBase(armyId)) {
				owner.sendSystemMessage(Component.translatable("message.endermans-null.base_need_chest"), true);
				return;
			}
			if (!BaseManager.dimOf(armyId).equals(owner.level().dimension().toString())) {
				owner.sendSystemMessage(Component.translatable("message.endermans-null.base_other_dim"), true);
				return;
			}
			base = BaseManager.center(armyId);
			owner.sendSystemMessage(Component.translatable("message.endermans-null.base_resting"), true);
		}
		for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
			if (!w.obeysArmy() || (group > 0 && w.getGroup() != group)) {
				continue;
			}
			if (base != null) {
				w.restHere(base);
			} else {
				w.setMode(mode);
			}
		}
	}

	/** Скрытность армии: 0 раскрыться, 1 красться, 2 засада (невидимость), 3 полная (невидимость без брони). Wraiths и командир не затрагиваются. */
	public static void setStealth(ServerPlayer owner, int level, int group) {
		MinecraftServer server = owner.level().getServer();
		if (server == null) {
			return;
		}
		int lvl = Math.max(0, Math.min(3, level));
		for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
			if (w.obeysArmy() && !w.isWraith() && (group <= 0 || w.getGroup() == group)) {
				w.setStealth(lvl);
			}
		}
		owner.sendSystemMessage(Component.translatable("message.endermans-null.stealth." + lvl), true);
	}

	public static void setFormation(ServerPlayer owner, NullWarrior.Formation formation, int group) {
		MinecraftServer server = owner.level().getServer();
		if (server != null) {
			for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
				if (w.obeysArmy() && (group <= 0 || w.getGroup() == group)) {
					w.setFormation(formation);
				}
			}
		}
	}

	public static void setBehavior(ServerPlayer owner, NullWarrior.Behavior behavior, int group) {
		MinecraftServer server = owner.level().getServer();
		if (server != null) {
			for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
				if (w.obeysArmy() && (group <= 0 || w.getGroup() == group)) {
					w.setBehavior(behavior);
				}
			}
		}
	}

	public static void setDistance(ServerPlayer owner, int distance, int group) {
		MinecraftServer server = owner.level().getServer();
		if (server == null) {
			return;
		}
		int clamped = Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, distance));
		for (NullWarrior w : warriorsOf(server, owner.getUUID())) {
			if (w.obeysArmy() && (group <= 0 || w.getGroup() == group)) {
				w.setFollowDistance(clamped);
			}
		}
	}

	// ---- исчезновение ----

	/** Воин телепортируется прочь: частицы, звук, ничего не выпадает. */
	public static void vanish(NullWarrior warrior, ServerLevel level) {
		double x = warrior.getX();
		double y = warrior.getY();
		double z = warrior.getZ();
		level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0, z, 60, 0.5, 1.0, 0.5, 0.5);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1.0, z, 30, 0.4, 1.0, 0.4, 0.08);
		level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.4F, 0.6F);
		warrior.discard();
	}
}
