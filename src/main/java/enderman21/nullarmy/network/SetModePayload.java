package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: приказ армии из меню (порядковый номер NullWarrior.Mode, -1 если не менять),
 * дистанция, на которой воины держатся от владельца (-1 если не менять), формация и поведение (-1 если не менять).
 * flags: бит 0 это «перенести склад» (Rest со Shift), биты 1-2 это подгруппа-получатель (0 вся армия, 1..3 подгруппа). */
public record SetModePayload(int mode, int distance, int formation, int behavior, int flags) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<SetModePayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("set_mode"));

	public static final StreamCodec<ByteBuf, SetModePayload> CODEC =
			StreamCodec.composite(
					ByteBufCodecs.INT, SetModePayload::mode,
					ByteBufCodecs.INT, SetModePayload::distance,
					ByteBufCodecs.INT, SetModePayload::formation,
					ByteBufCodecs.INT, SetModePayload::behavior,
					ByteBufCodecs.INT, SetModePayload::flags,
					SetModePayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
