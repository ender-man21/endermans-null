package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: названия подгрупп армии (индекс = номер группы, 0 не используется, пусто = по умолчанию). */
public record GroupNamesPayload(List<String> names) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<GroupNamesPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("group_names"));

	public static final StreamCodec<ByteBuf, GroupNamesPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), GroupNamesPayload::names,
			GroupNamesPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
