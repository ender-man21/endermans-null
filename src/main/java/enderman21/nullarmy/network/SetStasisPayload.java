package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: включить или отменить тотем-стазис воину (id сущности). */
public record SetStasisPayload(int warriorId, boolean on) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SetStasisPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("set_stasis"));

	public static final StreamCodec<ByteBuf, SetStasisPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, SetStasisPayload::warriorId,
			ByteBufCodecs.BOOL, SetStasisPayload::on,
			SetStasisPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
