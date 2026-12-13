package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Сервер → клиент: данные окна Сундука Нулла. stats: 0 воинов, 1 в стазисе, 2 занято слотов, 3 всего слотов,
 * 4..12 число воинов в группах 0 (без группы)..8. items: ключи перевода предметов и их количество (по убыванию).
 */
public record HqInfoPayload(int x, int y, int z, int points, boolean totemInside, List<Integer> stats,
		List<String> groupNames, List<String> itemKeys, List<Integer> itemCounts) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<HqInfoPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("hq_info"));

	public static final StreamCodec<ByteBuf, HqInfoPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, HqInfoPayload::x,
			ByteBufCodecs.INT, HqInfoPayload::y,
			ByteBufCodecs.INT, HqInfoPayload::z,
			ByteBufCodecs.INT, HqInfoPayload::points,
			ByteBufCodecs.BOOL, HqInfoPayload::totemInside,
			ByteBufCodecs.INT.apply(ByteBufCodecs.list()), HqInfoPayload::stats,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HqInfoPayload::groupNames,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), HqInfoPayload::itemKeys,
			ByteBufCodecs.INT.apply(ByteBufCodecs.list()), HqInfoPayload::itemCounts,
			HqInfoPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
