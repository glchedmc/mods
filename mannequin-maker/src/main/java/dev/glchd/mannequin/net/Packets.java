package dev.glchd.mannequin.net;

import dev.glchd.mannequin.MannequinMaker;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

public final class Packets {
	private Packets() {
	}

	public record SummonRequest(
		String target,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		int totemStock,
		ItemStack head,
		ItemStack chest,
		ItemStack legs,
		ItemStack feet,
		ItemStack mainhand,
		ItemStack offhand
	) implements CustomPacketPayload {
		public static final Type<SummonRequest> TYPE = new Type<>(MannequinMaker.id("summon"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SummonRequest> CODEC =
			StreamCodec.of(SummonRequest::write, SummonRequest::read);

		private static void write(RegistryFriendlyByteBuf buf, SummonRequest p) {
			ByteBufCodecs.stringUtf8(64).encode(buf, p.target);
			buf.writeBoolean(p.combat);
			buf.writeBoolean(p.nameVisible);
			buf.writeBoolean(p.invulnerable);
			buf.writeBoolean(p.facePlayer);
			buf.writeVarInt(p.totemStock);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.head);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.chest);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.legs);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.feet);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.mainhand);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.offhand);
		}

		private static SummonRequest read(RegistryFriendlyByteBuf buf) {
			return new SummonRequest(
				ByteBufCodecs.stringUtf8(64).decode(buf),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt(),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
			);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record GiveHeadRequest(String target) implements CustomPacketPayload {
		public static final Type<GiveHeadRequest> TYPE = new Type<>(MannequinMaker.id("give_head"));
		public static final StreamCodec<RegistryFriendlyByteBuf, GiveHeadRequest> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), GiveHeadRequest::target,
			GiveHeadRequest::new
		);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record ClearRequest() implements CustomPacketPayload {
		public static final Type<ClearRequest> TYPE = new Type<>(MannequinMaker.id("clear"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ClearRequest> CODEC =
			StreamCodec.unit(new ClearRequest());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record LineRequest(
		String target,
		int count,
		boolean snapEight,
		boolean randomSkins,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		int totemStock,
		ItemStack head,
		ItemStack chest,
		ItemStack legs,
		ItemStack feet,
		ItemStack mainhand,
		ItemStack offhand
	) implements CustomPacketPayload {
		public static final Type<LineRequest> TYPE = new Type<>(MannequinMaker.id("line"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LineRequest> CODEC =
			StreamCodec.of(LineRequest::write, LineRequest::read);

		private static void write(RegistryFriendlyByteBuf buf, LineRequest p) {
			ByteBufCodecs.stringUtf8(64).encode(buf, p.target);
			buf.writeVarInt(p.count);
			buf.writeBoolean(p.snapEight);
			buf.writeBoolean(p.randomSkins);
			buf.writeBoolean(p.combat);
			buf.writeBoolean(p.nameVisible);
			buf.writeBoolean(p.invulnerable);
			buf.writeBoolean(p.facePlayer);
			buf.writeVarInt(p.totemStock);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.head);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.chest);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.legs);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.feet);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.mainhand);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.offhand);
		}

		private static LineRequest read(RegistryFriendlyByteBuf buf) {
			return new LineRequest(
				ByteBufCodecs.stringUtf8(64).decode(buf),
				buf.readVarInt(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt(),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
			);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record GridRequest(
		String target,
		int rows,
		int cols,
		boolean snapEight,
		boolean randomSkins,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		int totemStock,
		ItemStack head,
		ItemStack chest,
		ItemStack legs,
		ItemStack feet,
		ItemStack mainhand,
		ItemStack offhand
	) implements CustomPacketPayload {
		public static final Type<GridRequest> TYPE = new Type<>(MannequinMaker.id("grid"));
		public static final StreamCodec<RegistryFriendlyByteBuf, GridRequest> CODEC =
			StreamCodec.of(GridRequest::write, GridRequest::read);

		private static void write(RegistryFriendlyByteBuf buf, GridRequest p) {
			ByteBufCodecs.stringUtf8(64).encode(buf, p.target);
			buf.writeVarInt(p.rows);
			buf.writeVarInt(p.cols);
			buf.writeBoolean(p.snapEight);
			buf.writeBoolean(p.randomSkins);
			buf.writeBoolean(p.combat);
			buf.writeBoolean(p.nameVisible);
			buf.writeBoolean(p.invulnerable);
			buf.writeBoolean(p.facePlayer);
			buf.writeVarInt(p.totemStock);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.head);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.chest);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.legs);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.feet);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.mainhand);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.offhand);
		}

		private static GridRequest read(RegistryFriendlyByteBuf buf) {
			return new GridRequest(
				ByteBufCodecs.stringUtf8(64).decode(buf),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt(),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
				ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
			);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record ActionStep(String type, double amount) {
		public static final StreamCodec<RegistryFriendlyByteBuf, ActionStep> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(16), ActionStep::type,
			ByteBufCodecs.DOUBLE, ActionStep::amount,
			ActionStep::new
		);
	}

	public record DoRequest(String target, boolean loop, java.util.List<ActionStep> steps) implements CustomPacketPayload {
		public static final Type<DoRequest> TYPE = new Type<>(MannequinMaker.id("do"));
		public static final StreamCodec<RegistryFriendlyByteBuf, DoRequest> CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), DoRequest::target,
			ByteBufCodecs.BOOL, DoRequest::loop,
			ActionStep.CODEC.apply(ByteBufCodecs.list(64)), DoRequest::steps,
			DoRequest::new
		);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SummonRequest.TYPE, SummonRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GiveHeadRequest.TYPE, GiveHeadRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClearRequest.TYPE, ClearRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LineRequest.TYPE, LineRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GridRequest.TYPE, GridRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DoRequest.TYPE, DoRequest.CODEC);
	}
}
