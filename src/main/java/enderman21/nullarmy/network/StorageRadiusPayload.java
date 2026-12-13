package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: задать радиус дополнительного хранилища вокруг Сундука Нулла (0 выключает). */
public record StorageRadiusPayload(int radius) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<StorageRadiusPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("storage_radius"));

	public static final StreamCodec<ByteBuf, StorageRadiusPayload> CODEC =
			StreamCodec.composite(ByteBufCodecs.INT, StorageRadiusPayload::radius, StorageRadiusPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
