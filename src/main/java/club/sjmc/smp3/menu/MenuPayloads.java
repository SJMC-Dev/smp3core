package club.sjmc.smp3.menu;

import java.util.List;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class MenuPayloads {
	private MenuPayloads() {}

	public record Partners(List<String> names) implements CustomPacketPayload {
		public static final Type<Partners> TYPE = new Type<>(Identifier.fromNamespaceAndPath("smp3", "partners"));
		public static final StreamCodec<ByteBuf, Partners> CODEC =
		    ByteBufCodecs.stringUtf8(16).apply(ByteBufCodecs.list()).map(Partners::new, Partners::names);
		@Override
		public Type<Partners> type() {
			return TYPE;
		}
	}

	public record Open() implements CustomPacketPayload {
		public static final Open INSTANCE = new Open();
		public static final Type<Open> TYPE = new Type<>(Identifier.fromNamespaceAndPath("smp3", "menu_open"));
		public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** 客户端请求菜单数据（不重新打开界面）。 */
	public record Request() implements CustomPacketPayload {
		public static final Request INSTANCE = new Request();
		public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("smp3", "menu_request"));
		public static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Request> type() {
			return TYPE;
		}
	}
}
