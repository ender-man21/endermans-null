package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Клиент → сервер: Orbital Wither Cannon.
 * action: 0 запросить состояние, 1 огонь по блоку, на который смотрит игрок (начало и подтверждения, пока кнопка зажата),
 * 2 прекратить огонь, 3 огонь по координатам x, y, z (ручной режим).
 */
public record CannonPayload(int action, int x, int y, int z) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<CannonPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("cannon"));

	public static final StreamCodec<ByteBuf, CannonPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, CannonPayload::action,
			ByteBufCodecs.INT, CannonPayload::x,
			ByteBufCodecs.INT, CannonPayload::y,
			ByteBufCodecs.INT, CannonPayload::z,
			CannonPayload::new);

	public CannonPayload(int action) {
		this(action, 0, 0, 0);
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
