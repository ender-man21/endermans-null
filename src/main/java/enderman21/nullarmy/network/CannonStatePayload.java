package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Сервер → клиент: заряд пушки в тысячных (0..1000), ведётся ли огонь, разрешена ли пушка на сервере, идёт ли зарядка (игрок у базы), заряд бомбардировки вагонетками в тысячных. */
public record CannonStatePayload(int charge, boolean firing, boolean enabled, boolean atBase, int bombCharge) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<CannonStatePayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("cannon_state"));

	public static final StreamCodec<ByteBuf, CannonStatePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, CannonStatePayload::charge,
			ByteBufCodecs.BOOL, CannonStatePayload::firing,
			ByteBufCodecs.BOOL, CannonStatePayload::enabled,
			ByteBufCodecs.BOOL, CannonStatePayload::atBase,
			ByteBufCodecs.INT, CannonStatePayload::bombCharge,
			CannonStatePayload::new);

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
