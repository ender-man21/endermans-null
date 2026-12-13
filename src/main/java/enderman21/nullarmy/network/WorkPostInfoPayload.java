package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: данные окна рабочего поста (позиция в виде long, профессия, радиус, маска групп, названия групп). */
public record WorkPostInfoPayload(long pos, int job, int radius, int groups, int maxRadius, List<String> groupNames, int status, int workers) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<WorkPostInfoPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("work_post_info"));

	public static final StreamCodec<ByteBuf, WorkPostInfoPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.LONG, WorkPostInfoPayload::pos,
			ByteBufCodecs.INT, WorkPostInfoPayload::job,
			ByteBufCodecs.INT, WorkPostInfoPayload::radius,
			ByteBufCodecs.INT, WorkPostInfoPayload::groups,
			ByteBufCodecs.INT, WorkPostInfoPayload::maxRadius,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), WorkPostInfoPayload::groupNames,
			ByteBufCodecs.INT, WorkPostInfoPayload::status,
			ByteBufCodecs.INT, WorkPostInfoPayload::workers,
			WorkPostInfoPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
