package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: действие со складом армии (0 это снести склад). */
public record BaseActionPayload(int action) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<BaseActionPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("base_action"));

	public static final StreamCodec<ByteBuf, BaseActionPayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.INT, BaseActionPayload::action, BaseActionPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
