package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: включить или выключить настройку командира (0 сопровождение, 1-3 шёпот про врагов, чужаков, армию). */
public record SetCommanderOptionPayload(int option, boolean value) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SetCommanderOptionPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("commander_option"));

	public static final StreamCodec<ByteBuf, SetCommanderOptionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, SetCommanderOptionPayload::option,
			ByteBufCodecs.BOOL, SetCommanderOptionPayload::value,
			SetCommanderOptionPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
