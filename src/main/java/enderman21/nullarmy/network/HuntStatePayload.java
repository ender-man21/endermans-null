package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: ники игроков онлайн (для выбора цели) и состояние охоты Hunters (цель, живых, расстояние до цели, -1 неизвестно). */
public record HuntStatePayload(List<String> names, boolean active, String target, int alive, int distance)
		implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<HuntStatePayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("hunt_state"));

	public static final StreamCodec<ByteBuf, HuntStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HuntStatePayload::names,
			ByteBufCodecs.BOOL, HuntStatePayload::active,
			ByteBufCodecs.STRING_UTF8, HuntStatePayload::target,
			ByteBufCodecs.INT, HuntStatePayload::alive,
			ByteBufCodecs.INT, HuntStatePayload::distance,
			HuntStatePayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
