package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: действие над выбранными воинами. kind 0 = назначить группу (value), kind 1 = стазис (value 1/0). */
public record SetSelectionPayload(List<Integer> ids, int kind, int value) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SetSelectionPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("set_selection"));

	public static final StreamCodec<ByteBuf, SetSelectionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT.apply(ByteBufCodecs.list()), SetSelectionPayload::ids,
			ByteBufCodecs.INT, SetSelectionPayload::kind,
			ByteBufCodecs.INT, SetSelectionPayload::value,
			SetSelectionPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
