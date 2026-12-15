package dev.glchd.structureprinter.net;

import dev.glchd.structureprinter.ModRegistry;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class Payloads {
	private Payloads() {}

	// ---- client -> server
	/** A button in the printer menu. */
	public record Action(BlockPos pos, int action, int arg, String text) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(ModRegistry.id("action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC, Action::pos,
				ByteBufCodecs.VAR_INT, Action::action,
				ByteBufCodecs.VAR_INT, Action::arg,
				ByteBufCodecs.stringUtf8(512), Action::text,
				Action::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The menu was closed: stop sending updates. */
	public record Close(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Close> TYPE = new Type<>(ModRegistry.id("close"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Close::pos, Close::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	// ---- server -> client
	public record MatRow(String item, int total, int left, int have) {}

	public record FileRow(String name, long size) {}

	/** Everything the printer menu shows. Sent when it opens and twice a second while it is open. */
	public record View(BlockPos pos, boolean open, int status, String message, boolean bad, String name, String file,
			int sx, int sy, int sz, int total, int cursor, int orderLength, int placed, int already, int obstructed, int unprintable, int unprintableAhead,
			int layer, int rotation, int offX, int offY, int offZ, BlockPos origin, int speed, int maxSpeed, boolean freeMode, boolean canFree,
			int cardState, String cardName, int containers, int slots, List<MatRow> mats, boolean filesIncluded, List<FileRow> files, String folder, boolean spaceClear)
			implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(ModRegistry.id("view"));
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = CustomPacketPayload.codec(View::write, View::read);

		private static View read(RegistryFriendlyByteBuf b) {
			BlockPos pos = b.readBlockPos();
			boolean open = b.readBoolean();
			int status = b.readVarInt();
			String message = b.readUtf(2048);
			boolean bad = b.readBoolean();
			String name = b.readUtf(256);
			String file = b.readUtf(512);
			int sx = b.readVarInt(), sy = b.readVarInt(), sz = b.readVarInt(), total = b.readVarInt(), cursor = b.readVarInt(), orderLength = b.readVarInt();
			int placed = b.readVarInt(), already = b.readVarInt(), obstructed = b.readVarInt(), unprintable = b.readVarInt(), ahead = b.readVarInt();
			int layer = b.readVarInt(), rotation = b.readVarInt(), offX = b.readVarInt(), offY = b.readVarInt(), offZ = b.readVarInt();
			BlockPos origin = b.readBlockPos();
			int speed = b.readVarInt(), maxSpeed = b.readVarInt();
			boolean free = b.readBoolean(), canFree = b.readBoolean();
			int cardState = b.readVarInt();
			String cardName = b.readUtf(256);
			int containers = b.readVarInt(), slots = b.readVarInt();
			int nm = Math.min(4096, b.readVarInt());
			List<MatRow> mats = new ArrayList<>(nm);
			for (int i = 0; i < nm; i++) {
				mats.add(new MatRow(b.readUtf(256), b.readVarInt(), b.readVarInt(), b.readVarInt()));
			}
			boolean fi = b.readBoolean();
			int nf = Math.min(4096, b.readVarInt());
			List<FileRow> files = new ArrayList<>(nf);
			for (int i = 0; i < nf; i++) {
				files.add(new FileRow(b.readUtf(512), b.readVarLong()));
			}
			String folder = b.readUtf(1024);
			boolean spaceClear = b.readBoolean();
			return new View(pos, open, status, message, bad, name, file, sx, sy, sz, total, cursor, orderLength, placed, already, obstructed, unprintable, ahead,
					layer, rotation, offX, offY, offZ, origin, speed, maxSpeed, free, canFree, cardState, cardName, containers, slots, mats, fi, files, folder, spaceClear);
		}

		private void write(RegistryFriendlyByteBuf b) {
			b.writeBlockPos(pos);
			b.writeBoolean(open);
			b.writeVarInt(status);
			b.writeUtf(cut(message, 2048), 2048);
			b.writeBoolean(bad);
			b.writeUtf(cut(name, 256), 256);
			b.writeUtf(cut(file, 512), 512);
			for (int v : new int[]{sx, sy, sz, total, cursor, orderLength, placed, already, obstructed, unprintable, unprintableAhead, layer, rotation, offX, offY, offZ}) {
				b.writeVarInt(v);
			}
			b.writeBlockPos(origin);
			b.writeVarInt(speed);
			b.writeVarInt(maxSpeed);
			b.writeBoolean(freeMode);
			b.writeBoolean(canFree);
			b.writeVarInt(cardState);
			b.writeUtf(cut(cardName, 256), 256);
			b.writeVarInt(containers);
			b.writeVarInt(slots);
			int nm = Math.min(4096, mats.size());
			b.writeVarInt(nm);
			for (int i = 0; i < nm; i++) {
				MatRow r = mats.get(i);
				b.writeUtf(cut(r.item, 256), 256);
				b.writeVarInt(r.total);
				b.writeVarInt(r.left);
				b.writeVarInt(r.have);
			}
			b.writeBoolean(filesIncluded);
			int nf = Math.min(4096, files.size());
			b.writeVarInt(nf);
			for (int i = 0; i < nf; i++) {
				b.writeUtf(cut(files.get(i).name, 512), 512);
				b.writeVarLong(files.get(i).size);
			}
			b.writeUtf(cut(folder, 1024), 1024);
			b.writeBoolean(spaceClear);
		}

		private static String cut(String s, int n) {
			return s == null ? "" : s.length() > n ? s.substring(0, n) : s;
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	@SuppressWarnings("unused")
	private static FriendlyByteBuf unused(FriendlyByteBuf b) {
		return b;
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Close.TYPE, Close.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
	}
}
