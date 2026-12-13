package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Сервер → клиент: состояние командира для вкладки «Командир».
 * status: 0 нет командира, 1 в мире рядом, 2 в незагруженном чанке (по реестру); health и distance -1, если неизвестны;
 * options: битовая маска настроек (сопровождение, три вида шёпота).
 */
public record CommanderStatePayload(boolean exists, int mode, boolean paid, int options, int status, int health, int distance)
		implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<CommanderStatePayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("commander_state"));

	public static final StreamCodec<ByteBuf, CommanderStatePayload> CODEC =
			StreamCodec.composite(
					ByteBufCodecs.BOOL, CommanderStatePayload::exists,
					ByteBufCodecs.INT, CommanderStatePayload::mode,
					ByteBufCodecs.BOOL, CommanderStatePayload::paid,
					ByteBufCodecs.INT, CommanderStatePayload::options,
					ByteBufCodecs.INT, CommanderStatePayload::status,
					ByteBufCodecs.INT, CommanderStatePayload::health,
					ByteBufCodecs.INT, CommanderStatePayload::distance,
					CommanderStatePayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
