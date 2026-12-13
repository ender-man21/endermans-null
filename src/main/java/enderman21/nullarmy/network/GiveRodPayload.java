package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: выдать удочку-команду (удержание ЛКМ на команде в меню). kind и arg описывают команду, см. CommandRod. */
public record GiveRodPayload(int kind, int arg, int group, boolean portals) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<GiveRodPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("give_rod"));

	public static final StreamCodec<ByteBuf, GiveRodPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, GiveRodPayload::kind,
			ByteBufCodecs.INT, GiveRodPayload::arg,
			ByteBufCodecs.INT, GiveRodPayload::group,
			ByteBufCodecs.BOOL, GiveRodPayload::portals,
			GiveRodPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
