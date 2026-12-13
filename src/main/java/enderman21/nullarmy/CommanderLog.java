package enderman21.nullarmy;

import enderman21.nullarmy.network.CommanderLogPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Терминал командира: сообщения приходят строками в окно вкладки «Командир» (в чат только по конфигу). */
public final class CommanderLog {
	private CommanderLog() {
	}

	public static void send(ServerPlayer player, String key, Object... args) {
		StringBuilder joined = new StringBuilder();
		for (int i = 0; i < args.length; i++) {
			if (i > 0) {
				joined.append('\u0001');
			}
			Object a = args[i];
			joined.append(a instanceof Component c ? c.getString() : String.valueOf(a));
		}
		ServerPlayNetworking.send(player, new CommanderLogPayload(key, joined.toString()));
		String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(player));
		if (NullConfig.commanderChatWhispers || (!armyId.isEmpty() && CommanderStore.option(armyId, CommanderStore.OPT_WHISPER_CHAT))) {
			// Как ванильный /msg: «<имя> whispers to you: <текст>» серым курсивом
			Component text = Component.translatable(key, (Object[]) joined.toString().split("\u0001"));
			player.sendSystemMessage(Component.translatable("commands.message.display.incoming",
					Component.literal(enderman21.nullarmy.entity.NullGear.COMMANDER_NAME), text)
					.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}
	}
}
