package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: текущие настройки армии, чтобы меню показывало настоящий выбор. */
public record ArmyStatePayload(int mode, int formation, int behavior, int distance) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<ArmyStatePayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("army_state"));

	public static final StreamCodec<ByteBuf, ArmyStatePayload> CODEC =
			StreamCodec.composite(
					ByteBufCodecs.INT, ArmyStatePayload::mode,
					ByteBufCodecs.INT, ArmyStatePayload::formation,
					ByteBufCodecs.INT, ArmyStatePayload::behavior,
					ByteBufCodecs.INT, ArmyStatePayload::distance,
					ArmyStatePayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
