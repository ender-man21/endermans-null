package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: действие в окне рабочего поста. action: 0 задать радиус (value), 1 переключить группу value (1..8). */
public record WorkPostActionPayload(long pos, int action, int value) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<WorkPostActionPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("work_post_action"));

	public static final StreamCodec<ByteBuf, WorkPostActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.LONG, WorkPostActionPayload::pos,
			ByteBufCodecs.INT, WorkPostActionPayload::action,
			ByteBufCodecs.INT, WorkPostActionPayload::value,
			WorkPostActionPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
