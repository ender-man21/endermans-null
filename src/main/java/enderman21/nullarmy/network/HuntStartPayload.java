package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: охота Hunters из меню. count > 0 начать на игрока target, 0 остановить, -1 только обновить состояние. */
public record HuntStartPayload(String target, int count) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<HuntStartPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("hunt_start"));

	public static final StreamCodec<ByteBuf, HuntStartPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, HuntStartPayload::target,
			ByteBufCodecs.INT, HuntStartPayload::count,
			HuntStartPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
