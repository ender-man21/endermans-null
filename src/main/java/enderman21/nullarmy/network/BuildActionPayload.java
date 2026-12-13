package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: действие в окне поста стройки. 0 выбрать схему (text), 1 повернуть (value +1/-1), 2..4 сдвиг по x/y/z (value), 5 старт/стоп, 6 группа (value), 7 контур, 8 обновить. */
public record BuildActionPayload(long pos, int action, int value, String text) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<BuildActionPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("build_action"));

	public static final StreamCodec<ByteBuf, BuildActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.LONG, BuildActionPayload::pos,
			ByteBufCodecs.INT, BuildActionPayload::action,
			ByteBufCodecs.INT, BuildActionPayload::value,
			ByteBufCodecs.STRING_UTF8, BuildActionPayload::text,
			BuildActionPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
