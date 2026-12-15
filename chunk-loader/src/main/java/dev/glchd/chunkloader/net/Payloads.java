package dev.glchd.chunkloader.net;

import dev.glchd.chunkloader.ChunkLoaderMod;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The only two packets. They are only ever sent to a server that announced it has Chunk Loader. */
public final class Payloads {
	private Payloads() {
	}

	/** Client to server: one button in the menu. */
	public record Action(int op, int radius, int x, int z) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(ChunkLoaderMod.id("action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = CustomPacketPayload.codec(Action::write, Action::read);

		private static Action read(RegistryFriendlyByteBuf b) {
			return new Action(b.readVarInt(), b.readVarInt(), b.readInt(), b.readInt());
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeVarInt(op);
			b.writeVarInt(radius);
			b.writeInt(x);
			b.writeInt(z);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to client: the list for the dimension the player is in. */
	public record State(String dimension, int playerX, int playerZ, long[] chunks, int ticking, int otherForced, boolean canEdit, int max, String note) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(ChunkLoaderMod.id("state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec(State::write, State::read);

		private static State read(RegistryFriendlyByteBuf b) {
			String dim = b.readUtf(128);
			int px = b.readInt(), pz = b.readInt();
			int n = b.readVarInt();
			if (n < 0 || n > 100_000) {
				throw new IllegalArgumentException("bad chunk count " + n);
			}
			long[] c = new long[n];
			for (int i = 0; i < n; i++) {
				c[i] = b.readLong();
			}
			return new State(dim, px, pz, c, b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readUtf(256));
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeUtf(dimension, 128);
			b.writeInt(playerX);
			b.writeInt(playerZ);
			b.writeVarInt(chunks.length);
			for (long l : chunks) {
				b.writeLong(l);
			}
			b.writeVarInt(ticking);
			b.writeVarInt(otherForced);
			b.writeBoolean(canEdit);
			b.writeVarInt(max);
			b.writeUtf(note, 256);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
	}
}
