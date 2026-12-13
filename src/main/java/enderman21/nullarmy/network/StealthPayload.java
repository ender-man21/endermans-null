package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: режим скрытности армии (0 раскрыться, 1 красться, 2 засада, 3 полная) и подгруппа (0 вся армия). */
public record StealthPayload(int level, int group) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<StealthPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("stealth"));

	public static final StreamCodec<ByteBuf, StealthPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, StealthPayload::level,
			ByteBufCodecs.INT, StealthPayload::group,
			StealthPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
