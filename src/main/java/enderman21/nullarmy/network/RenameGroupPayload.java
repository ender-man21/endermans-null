package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: новое название подгруппы (пустое возвращает название по умолчанию). */
public record RenameGroupPayload(int group, String name) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<RenameGroupPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("rename_group"));

	public static final StreamCodec<ByteBuf, RenameGroupPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, RenameGroupPayload::group,
			ByteBufCodecs.STRING_UTF8, RenameGroupPayload::name,
			RenameGroupPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
