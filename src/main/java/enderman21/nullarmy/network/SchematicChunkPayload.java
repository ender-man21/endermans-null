package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: кусок файла схемы (имя, номер куска, всего кусков, данные). */
public record SchematicChunkPayload(String name, int index, int total, byte[] data) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SchematicChunkPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("schematic_chunk"));

	public static final StreamCodec<ByteBuf, SchematicChunkPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, SchematicChunkPayload::name,
			ByteBufCodecs.INT, SchematicChunkPayload::index,
			ByteBufCodecs.INT, SchematicChunkPayload::total,
			ByteBufCodecs.BYTE_ARRAY, SchematicChunkPayload::data,
			SchematicChunkPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
