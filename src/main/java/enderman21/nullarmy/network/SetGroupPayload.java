package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: назначить воина (id сущности, -1 это все) в подгруппу (0 снимает группу). */
public record SetGroupPayload(int warriorId, int group) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SetGroupPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("set_group"));

	public static final StreamCodec<ByteBuf, SetGroupPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, SetGroupPayload::warriorId,
			ByteBufCodecs.INT, SetGroupPayload::group,
			SetGroupPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
