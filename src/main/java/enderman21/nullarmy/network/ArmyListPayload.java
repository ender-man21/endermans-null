package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: воины игрока (для подгрупп и статистики) и склад армии. dist = -1 если воин в другом измерении. */
public record ArmyListPayload(List<WarriorInfo> warriors, boolean baseExists, boolean baseHere, int bx, int by, int bz,
		int points, int stasisCost, List<Integer> stats)
		implements CustomPacketPayload {
	public record WarriorInfo(int id, int rank, int group, int dist, int mode, boolean stasis, boolean wraith) {
		public static final StreamCodec<ByteBuf, WarriorInfo> CODEC = StreamCodec.composite(
				ByteBufCodecs.INT, WarriorInfo::id,
				ByteBufCodecs.INT, WarriorInfo::rank,
				ByteBufCodecs.INT, WarriorInfo::group,
				ByteBufCodecs.INT, WarriorInfo::dist,
				ByteBufCodecs.INT, WarriorInfo::mode,
				ByteBufCodecs.BOOL, WarriorInfo::stasis,
				ByteBufCodecs.BOOL, WarriorInfo::wraith,
				WarriorInfo::new);
	}

	public static final CustomPacketPayload.Type<ArmyListPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("army_list"));

	public static final StreamCodec<ByteBuf, ArmyListPayload> CODEC = StreamCodec.composite(
			WarriorInfo.CODEC.apply(ByteBufCodecs.list()), ArmyListPayload::warriors,
			ByteBufCodecs.BOOL, ArmyListPayload::baseExists,
			ByteBufCodecs.BOOL, ArmyListPayload::baseHere,
			ByteBufCodecs.INT, ArmyListPayload::bx,
			ByteBufCodecs.INT, ArmyListPayload::by,
			ByteBufCodecs.INT, ArmyListPayload::bz,
			ByteBufCodecs.INT, ArmyListPayload::points,
			ByteBufCodecs.INT, ArmyListPayload::stasisCost,
			ByteBufCodecs.INT.apply(ByteBufCodecs.list()), ArmyListPayload::stats,
			ArmyListPayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
