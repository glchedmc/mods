package dev.glchd.debtcalc.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Packets between an admin's client and a server that has Debt Calculator. Read-only: nothing here changes items. */
public final class DebtPayloads {
	private DebtPayloads() {
	}

	/** Client -> server: ask for the list of online players (name empty), or for one player's inventory and ender chest. */
	public record Request(String name) implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("debt_calculator", "request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), Request::name, Request::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server -> client: kind 0 = player list, 1 = contents, 2 = error (message in name). */
	public record Response(int kind, String name, boolean offline, List<String> players, List<ItemStack> inventory,
			List<ItemStack> ender) implements CustomPacketPayload {
		public static final Type<Response> TYPE = new Type<>(Identifier.fromNamespaceAndPath("debt_calculator", "response"));
		private static final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> STACKS =
			ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(4096));
		public static final StreamCodec<RegistryFriendlyByteBuf, Response> CODEC = StreamCodec.of(Response::write, Response::read);

		private static void write(RegistryFriendlyByteBuf buf, Response r) {
			buf.writeVarInt(r.kind);
			buf.writeUtf(r.name, 256);
			buf.writeBoolean(r.offline);
			buf.writeVarInt(r.players.size());
			for (String p : r.players) {
				buf.writeUtf(p, 64);
			}
			STACKS.encode(buf, r.inventory);
			STACKS.encode(buf, r.ender);
		}

		private static Response read(RegistryFriendlyByteBuf buf) {
			int kind = buf.readVarInt();
			String name = buf.readUtf(256);
			boolean offline = buf.readBoolean();
			int n = Math.min(buf.readVarInt(), 4096);
			List<String> players = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				players.add(buf.readUtf(64));
			}
			List<ItemStack> inv = STACKS.decode(buf);
			List<ItemStack> ender = STACKS.decode(buf);
			return new Response(kind, name, offline, players, inv, ender);
		}

		public static Response error(String message) {
			return new Response(2, message, false, List.of(), List.of(), List.of());
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
