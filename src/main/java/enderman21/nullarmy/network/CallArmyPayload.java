package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: «Позвать Нулл» из меню. count: сколько воинов позвать (самых дальних первыми), 0 или меньше это все; group > 0 зовёт только эту подгруппу. */
public record CallArmyPayload(int count, int group, boolean portals) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<CallArmyPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("call_army"));

	public static final StreamCodec<ByteBuf, CallArmyPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, CallArmyPayload::count,
			ByteBufCodecs.INT, CallArmyPayload::group,
			ByteBufCodecs.BOOL, CallArmyPayload::portals,
			CallArmyPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
