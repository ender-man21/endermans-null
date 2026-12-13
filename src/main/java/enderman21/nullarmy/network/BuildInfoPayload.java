package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Сервер → клиент: окно поста стройки. nums: 0 поворот, 1..3 смещение x y z, 4 идёт стройка, 5 маска групп, 6 рабочих,
 * 7..9 размер (ширина, высота, длина) с учётом поворота, 10 всего блоков, 11 уже стоит, 12 пропущено, 13 статус, 14 дальность.
 * matNums: пары {нужно, есть} в порядке matIds.
 */
public record BuildInfoPayload(long pos, String schem, List<Integer> nums, List<String> groupNames, List<String> serverNames,
		List<String> matIds, List<Integer> matNums) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<BuildInfoPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("build_info"));

	public static final StreamCodec<ByteBuf, BuildInfoPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.LONG, BuildInfoPayload::pos,
			ByteBufCodecs.STRING_UTF8, BuildInfoPayload::schem,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), BuildInfoPayload::nums,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), BuildInfoPayload::groupNames,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), BuildInfoPayload::serverNames,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), BuildInfoPayload::matIds,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), BuildInfoPayload::matNums,
			BuildInfoPayload::new);

	public int num(int i) {
		return i < nums.size() ? nums.get(i) : 0;
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
