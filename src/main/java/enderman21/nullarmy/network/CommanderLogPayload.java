package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: строка в терминал командира (ключ перевода и аргументы, склеенные символом \u0001). */
public record CommanderLogPayload(String key, String args) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<CommanderLogPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("commander_log"));

	public static final StreamCodec<ByteBuf, CommanderLogPayload> CODEC =
			StreamCodec.composite(
					ByteBufCodecs.STRING_UTF8, CommanderLogPayload::key,
					ByteBufCodecs.STRING_UTF8, CommanderLogPayload::args,
					CommanderLogPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
