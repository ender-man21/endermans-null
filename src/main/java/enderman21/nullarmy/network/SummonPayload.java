package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: призыв воинов из меню. rank: 0 солдат, 1 генерал; count: сколько призвать. */
public record SummonPayload(int rank, int count) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SummonPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("summon"));

	public static final StreamCodec<ByteBuf, SummonPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, SummonPayload::rank,
			ByteBufCodecs.INT, SummonPayload::count,
			SummonPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
