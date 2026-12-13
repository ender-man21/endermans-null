package enderman21.nullarmy.network;

import enderman21.nullarmy.EndermanSNull;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Клиент → сервер: игрок без Тотема Нулла нажал кнопку меню; сервер отвечает сообщением «требования не выполнены». */
public record MenuDeniedPayload() implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<MenuDeniedPayload> TYPE =
			new CustomPacketPayload.Type<>(EndermanSNull.id("menu_denied"));

	public static final StreamCodec<ByteBuf, MenuDeniedPayload> CODEC = StreamCodec.unit(new MenuDeniedPayload());

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
