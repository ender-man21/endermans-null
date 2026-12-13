package enderman21.nullarmy.client;

import com.mojang.blaze3d.platform.InputConstants;
import enderman21.nullarmy.EndermanSNull;
import enderman21.nullarmy.ModEntities;
import enderman21.nullarmy.client.render.NullWarriorRenderer;
import enderman21.nullarmy.client.screen.NullMenuScreen;
import enderman21.nullarmy.network.ArmyListPayload;
import enderman21.nullarmy.network.ArmyStatePayload;
import enderman21.nullarmy.network.CommanderStatePayload;
import enderman21.nullarmy.network.SurveyPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderers;

public class EndermanSNullClient implements ClientModInitializer {
	/** Кейбинд меню армии (по умолчанию G, меняется в настройках управления). */
	private static KeyMapping openMenu;
	/** Горячие клавиши без бинда по умолчанию: позвать всех / 1 / 5 / 10, следующее поведение, позвать командира. */
	private static KeyMapping callAll;
	private static KeyMapping call1;
	private static KeyMapping call5;
	private static KeyMapping call10;
	private static KeyMapping nextBehavior;
	private static KeyMapping callCommander;

	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.NULL_WARRIOR, NullWarriorRenderer::new);
		EntityRenderers.register(ModEntities.NULL_GUARD, NullWarriorRenderer::new);
		EntityRenderers.register(ModEntities.NULL_BOSS, enderman21.nullarmy.client.render.NullBossRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(CommanderStatePayload.TYPE, (payload, context) -> {
			ClientCommanderState.exists = payload.exists();
			ClientCommanderState.mode = payload.mode();
			ClientCommanderState.paid = payload.paid();
			ClientCommanderState.options = payload.options();
			ClientCommanderState.status = payload.status();
			ClientCommanderState.health = payload.health();
			ClientCommanderState.distance = payload.distance();
		});
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.CommanderLogPayload.TYPE, (payload, context) -> {
			Object[] args = payload.args().isEmpty() ? new Object[0] : payload.args().split("\u0001");
			ClientCommanderState.addLog(net.minecraft.network.chat.Component.translatable(payload.key(), args).getString());
		});
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.CannonStatePayload.TYPE,
				(payload, context) -> NullMenuScreen.applyCannon(payload.charge(), payload.firing(), payload.enabled(), payload.atBase(), payload.bombCharge()));
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.HuntStatePayload.TYPE, (payload, context) -> NullMenuScreen.applyHunt(payload));
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.GroupNamesPayload.TYPE,
				(payload, context) -> NullMenuScreen.applyGroupNames(payload.names()));
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.HqInfoPayload.TYPE,
				(payload, context) -> enderman21.nullarmy.client.screen.HqScreen.show(payload));
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.WorkPostInfoPayload.TYPE,
				(payload, context) -> enderman21.nullarmy.client.screen.WorkPostScreen.show(payload));
		ClientPlayNetworking.registerGlobalReceiver(enderman21.nullarmy.network.BuildInfoPayload.TYPE,
				(payload, context) -> enderman21.nullarmy.client.screen.BuildPostScreen.show(payload));
		ClientPlayNetworking.registerGlobalReceiver(ArmyListPayload.TYPE, (payload, context) -> NullMenuScreen.applyList(payload));
		ClientPlayNetworking.registerGlobalReceiver(ArmyStatePayload.TYPE, (payload, context) ->
				NullMenuScreen.applyState(payload.mode(), payload.formation(), payload.behavior(), payload.distance()));
		ClientPlayNetworking.registerGlobalReceiver(SurveyPayload.TYPE, (payload, context) ->
				ClientCommanderState.setSurvey(payload.ids()));
		ClientTickEvents.END_CLIENT_TICK.register(ClientCommanderState::tickGlow);

		KeyMapping.Category category = KeyMapping.Category.register(EndermanSNull.id("main"));
		openMenu = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.endermans-null.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, category));

		callAll = unbound("call_all", category);
		call1 = unbound("call_1", category);
		call5 = unbound("call_5", category);
		call10 = unbound("call_10", category);
		nextBehavior = unbound("next_behavior", category);
		callCommander = unbound("call_commander", category);

		// Меню армии открывается по кейбинду; тотем в инвентаре проверяет сервер при каждом приказе
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Minecraft mc = client;
			if (mc.player != null && mc.gui.screen() == null) {
				while (callAll.consumeClick()) {
					NullMenuScreen.hotkeyCall(0);
				}
				while (call1.consumeClick()) {
					NullMenuScreen.hotkeyCall(1);
				}
				while (call5.consumeClick()) {
					NullMenuScreen.hotkeyCall(5);
				}
				while (call10.consumeClick()) {
					NullMenuScreen.hotkeyCall(10);
				}
				while (nextBehavior.consumeClick()) {
					mc.player.sendSystemMessage(NullMenuScreen.hotkeyNextBehavior());
				}
				while (callCommander.consumeClick()) {
					ClientPlayNetworking.send(new enderman21.nullarmy.network.SummonCommanderPayload());
				}
			}
			while (openMenu.consumeClick()) {
				if (mc.player != null && mc.gui.screen() == null) {
					if (enderman21.nullarmy.NullArmy.hasTotem(mc.player)) {
						mc.gui.setScreen(new NullMenuScreen());
					} else {
						// Без Тотема Нулла меню не открывается: сервер пишет «требования не выполнены»
						net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
								new enderman21.nullarmy.network.MenuDeniedPayload());
					}
				}
			}
		});
	}

	private static KeyMapping unbound(String name, KeyMapping.Category category) {
		return KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.endermans-null." + name, InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), category));
	}
}
