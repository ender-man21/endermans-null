package enderman21.nullarmy.network;

import enderman21.nullarmy.ArmyCall;
import enderman21.nullarmy.BaseManager;
import enderman21.nullarmy.GroupStore;
import enderman21.nullarmy.HuntManager;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.SummonWave;
import enderman21.nullarmy.entity.NullWarrior;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class NullNetworking {
	private NullNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SetModePayload.TYPE, SetModePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CallArmyPayload.TYPE, CallArmyPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CannonPayload.TYPE, CannonPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CannonStatePayload.TYPE, CannonStatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SummonPayload.TYPE, SummonPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetCommanderOptionPayload.TYPE, SetCommanderOptionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(HuntStartPayload.TYPE, HuntStartPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HuntStatePayload.TYPE, HuntStatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SummonCommanderPayload.TYPE, SummonCommanderPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CommanderRequestPayload.TYPE, CommanderRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DismissCommanderPayload.TYPE, DismissCommanderPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetCommanderModePayload.TYPE, SetCommanderModePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CommanderStatePayload.TYPE, CommanderStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CommanderLogPayload.TYPE, CommanderLogPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SurveyPayload.TYPE, SurveyPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetGroupPayload.TYPE, SetGroupPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(BaseActionPayload.TYPE, BaseActionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GiveRodPayload.TYPE, GiveRodPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetStasisPayload.TYPE, SetStasisPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetSelectionPayload.TYPE, SetSelectionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(StealthPayload.TYPE, StealthPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(MenuDeniedPayload.TYPE, MenuDeniedPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(RenameGroupPayload.TYPE, RenameGroupPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GroupNamesPayload.TYPE, GroupNamesPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HqInfoPayload.TYPE, HqInfoPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ArmyListPayload.TYPE, ArmyListPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ArmyStatePayload.TYPE, ArmyStatePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(CommanderRequestPayload.TYPE, (payload, context) -> {
			NullArmy.sendCommanderState(context.player());
			NullArmy.sendArmyState(context.player());
			NullArmy.sendArmyList(context.player());
			HuntManager.sendStatus(context.player());
		});

		ServerPlayNetworking.registerGlobalReceiver(HuntStartPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			if (payload.count() == 0) {
				HuntManager.stopOwner(player, true);
			} else if (payload.count() > 0) {
				ServerPlayer target = player.level().getServer() == null ? null
						: player.level().getServer().getPlayerList().getPlayerByName(payload.target());
				if (target == null || target == player) {
					player.sendSystemMessage(Component.translatable("message.endermans-null.hunt_bad_target"), true);
				} else {
					int sent = HuntManager.startHunters(player, target, Math.min(payload.count(), 50));
					player.sendSystemMessage(Component.translatable(sent > 0
							? "message.endermans-null.hunt_started" : "message.endermans-null.hunt_no_generals",
							target.getName(), sent), true);
				}
			}
			HuntManager.sendStatus(player);
		});

		ServerPlayNetworking.registerGlobalReceiver(SetGroupPayload.TYPE, (payload, context) -> {
			if (NullArmy.hasTotem(context.player())) {
				NullArmy.setGroup(context.player(), payload.warriorId(), payload.group());
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(RenameGroupPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
			if (NullArmy.hasTotem(player) && !armyId.isEmpty()) {
				GroupStore.set(armyId, payload.group(), payload.name());
				NullArmy.sendGroupNames(player);
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(MenuDeniedPayload.TYPE, (payload, context) -> {
			// Проверяем на сервере: сообщение только тем, у кого правда нет тотема
			if (!NullArmy.hasTotem(context.player())) {
				context.player().sendSystemMessage(Component.translatable("message.endermans-null.menu_denied"), true);
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(StealthPayload.TYPE, (payload, context) -> {
			if (NullArmy.hasTotem(context.player())) {
				NullArmy.setStealth(context.player(), payload.level(), Math.max(0, Math.min(NullArmy.GROUPS, payload.group())));
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(SetStasisPayload.TYPE, (payload, context) -> {
			if (NullArmy.hasTotem(context.player())) {
				NullArmy.setStasis(context.player(), payload.warriorId(), payload.on());
			}
		});


		ServerPlayNetworking.registerGlobalReceiver(SetSelectionPayload.TYPE, (payload, context) -> {
			if (NullArmy.hasTotem(context.player())) {
				NullArmy.setSelection(context.player(), payload.ids(), payload.kind(), payload.value());
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(BaseActionPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player) || (payload.action() < 0 || payload.action() > 7) || player.level().getServer() == null) {
				return;
			}
			if (payload.action() >= 4) {
				// Получить рабочий пост: 4 лесорубка, 5 шахта, 6 ферма
				if (payload.action() != 6 && payload.action() != 7) {
					return;
				}
				ItemStack post = enderman21.nullarmy.WorkPosts.item(payload.action() == 6 ? 3 : 4);
				if (!player.getInventory().add(post)) {
					net.minecraft.world.Containers.dropItemStack(player.level(), player.getX(), player.getY(), player.getZ(), post);
				}
				return;
			}
			if (payload.action() == 2) {
				enderman21.nullarmy.HqMenu.openChest(player);
				return;
			}
			if (payload.action() == 3) {
				enderman21.nullarmy.HqMenu.sendInfo(player);
				return;
			}
			if (payload.action() == 1) {
				// Получить Сундук Нулла: только один (не выдаём, пока он в инвентаре или уже стоит)
				String hqArmy = NullArmy.armyIdOf(NullArmy.firstTotem(player));
				if (BaseManager.hasHqItem(player) || BaseManager.isHq(hqArmy)) {
					player.sendSystemMessage(Component.translatable("message.endermans-null.hq_have"), true);
					return;
				}
				ItemStack chest = BaseManager.hqChestItem();
				if (!player.getInventory().add(chest)) {
					net.minecraft.world.Containers.dropItemStack(player.level(), player.getX(), player.getY(), player.getZ(), chest);
				}
				player.sendSystemMessage(Component.translatable("message.endermans-null.hq_given"), true);
				return;
			}
			String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
			if (BaseManager.hasBase(armyId)) {
				BaseManager.removeBase(player.level().getServer(), armyId);
				player.sendSystemMessage(Component.translatable("message.endermans-null.base_removed"), true);
			}
			NullArmy.sendArmyList(player);
		});

		ServerPlayNetworking.registerGlobalReceiver(SetCommanderModePayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				return;
			}
			NullArmy.setCommanderMode(player, payload.mode());
		});

		ServerPlayNetworking.registerGlobalReceiver(SummonCommanderPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			NullArmy.summonCommander(player);
		});

		ServerPlayNetworking.registerGlobalReceiver(DismissCommanderPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				return;
			}
			NullArmy.dismissCommander(player);
		});

		ServerPlayNetworking.registerGlobalReceiver(SetCommanderOptionPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				return;
			}
			String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
			if (payload.option() == 20) {
				if (!armyId.isEmpty()) {
					enderman21.nullarmy.CommanderStore.setGeneralCrossbow(armyId, payload.value());
				}
				return;
			}
			if (payload.option() >= 10) {
				NullArmy.setCommanderBehavior(player, payload.option() - 10);
				return;
			}
			if (!armyId.isEmpty()) {
				enderman21.nullarmy.CommanderStore.setOption(armyId, payload.option(), payload.value());
			}
			NullArmy.sendCommanderState(player);
		});

		ServerPlayNetworking.registerGlobalReceiver(SummonPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			SummonWave.request(player, payload.rank() == 1 ? NullWarrior.Rank.GENERAL : NullWarrior.Rank.SOLDIER, payload.count());
		});

		ServerPlayNetworking.registerGlobalReceiver(CannonPayload.TYPE, (payload, context) ->
				enderman21.nullarmy.WitherCannon.handle(context.player(), payload.action(), payload.x(), payload.y(), payload.z()));

		ServerPlayNetworking.registerGlobalReceiver(CallArmyPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			ArmyCall.request(player, payload.count(), Math.max(0, Math.min(NullArmy.GROUPS, payload.group())), payload.portals());
		});

		ServerPlayNetworking.registerGlobalReceiver(SetModePayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			// Сервер не доверяет клиенту: проверяем тотем
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			int group = Math.max(0, Math.min(NullArmy.GROUPS, (payload.flags() >> 1) & 15));
			if (payload.distance() > 0) {
				NullArmy.setDistance(player, payload.distance(), group);
				player.sendSystemMessage(Component.translatable("message.endermans-null.distance",
						Math.max(NullArmy.MIN_DISTANCE, Math.min(NullArmy.MAX_DISTANCE, payload.distance()))), true);
			}
			if (payload.formation() >= 0) {
				NullWarrior.Formation formation = NullWarrior.Formation.byId(payload.formation());
				NullArmy.setFormation(player, formation, group);
				player.sendSystemMessage(Component.translatable("message.endermans-null.formation",
						Component.translatable(formation.translationKey())), true);
			}
			if (payload.behavior() >= 0) {
				NullWarrior.Behavior behavior = NullWarrior.Behavior.byId(payload.behavior());
				NullArmy.setBehavior(player, behavior, group);
				player.sendSystemMessage(Component.translatable("message.endermans-null.behavior",
						Component.translatable(behavior.translationKey())), true);
			}
			if (payload.mode() < 0) {
				return;
			}
			NullWarrior.Mode mode = NullWarrior.Mode.byId(payload.mode());
			// ATTACK больше не используется, GUARD это пост NPC: клиент их выбрать не может
			if (mode == NullWarrior.Mode.ATTACK || mode == NullWarrior.Mode.GUARD) {
				return;
			}
			NullArmy.setMode(player, mode, (payload.flags() & 1) != 0, group);
			if (mode != NullWarrior.Mode.REST) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.mode",
						Component.translatable(mode.translationKey())), true);
			}
		});
	}
}
