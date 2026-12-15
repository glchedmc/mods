package dev.glchd.structureprinter.net;

import dev.glchd.structureprinter.InputStorage;
import dev.glchd.structureprinter.ModRegistry;
import dev.glchd.structureprinter.PrinterConfig;
import dev.glchd.structureprinter.SchematicStore;
import dev.glchd.structureprinter.block.Actions;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Server side of the printer menu: who has it open, what they see, and the buttons they press. */
public final class PrinterNet {
	private PrinterNet() {}

	private record Viewer(ResourceKey<Level> dim, BlockPos pos) {}

	private static final Map<UUID, Viewer> VIEWERS = new ConcurrentHashMap<>();
	public static final double REACH = 10.0;

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Action.TYPE, (p, ctx) -> handleAction(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Close.TYPE, (p, ctx) -> VIEWERS.remove(ctx.player().getUUID()));
	}

	public static void clear() {
		VIEWERS.clear();
	}

	public static void onDisconnect(ServerPlayer player) {
		VIEWERS.remove(player.getUUID());
	}

	private static PrinterBlockEntity printerFor(ServerPlayer player, BlockPos pos) {
		if (player.isSpectator() || !player.level().isLoaded(pos)) {
			return null;
		}
		if (player.position().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH * REACH) {
			return null;
		}
		return player.level().getBlockEntity(pos) instanceof PrinterBlockEntity be ? be : null;
	}

	/** Right-click: open the menu on the client (only when the client has the mod too). */
	public static void open(ServerPlayer player, PrinterBlockEntity be) {
		if (!ServerPlayNetworking.canSend(player, Payloads.View.TYPE)) {
			player.sendSystemMessage(Component.literal("Structure 3D Printer: install the mod on your game too to use the printer menu."));
			return;
		}
		VIEWERS.put(player.getUUID(), new Viewer(player.level().dimension(), be.getBlockPos()));
		ServerPlayNetworking.send(player, view(player, be, true, true));
	}

	private static void handleAction(ServerPlayer player, Payloads.Action a) {
		PrinterBlockEntity be = printerFor(player, a.pos());
		if (be == null) {
			return;
		}
		if (a.action() != Actions.REFRESH_FILES) {
			be.action(player, a.action(), a.arg(), a.text());
		}
		VIEWERS.put(player.getUUID(), new Viewer(player.level().dimension(), be.getBlockPos()));
		boolean files = a.action() == Actions.REFRESH_FILES || a.action() == Actions.LOAD_FILE || a.action() == Actions.LOAD_FILE_TO_CARD;
		ServerPlayNetworking.send(player, view(player, be, false, files));
	}

	/** Twice a second: refresh everyone who has a printer menu open. */
	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0 || VIEWERS.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Viewer> e : VIEWERS.entrySet()) {
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || !p.level().dimension().equals(e.getValue().dim())) {
				VIEWERS.remove(e.getKey());
				continue;
			}
			PrinterBlockEntity be = printerFor(p, e.getValue().pos());
			if (be == null) {
				VIEWERS.remove(e.getKey());
				continue;
			}
			ServerPlayNetworking.send(p, view(p, be, false, false));
		}
	}

	public static Payloads.View view(ServerPlayer player, PrinterBlockEntity be, boolean open, boolean withFiles) {
		InputStorage storage = be.storage();
		Map<Item, Integer> have = storage.totals();
		Map<Item, int[]> needs = be.needs();
		List<Payloads.MatRow> rows = new ArrayList<>(needs.size());
		for (Map.Entry<Item, int[]> e : needs.entrySet()) {
			rows.add(new Payloads.MatRow(BuiltInRegistries.ITEM.getKey(e.getKey()).toString(), e.getValue()[0], e.getValue()[1], have.getOrDefault(e.getKey(), 0)));
		}
		rows.sort((x, y) -> {
			int mx = Math.max(0, x.left() - x.have()), my = Math.max(0, y.left() - y.have());
			if ((mx > 0) != (my > 0)) {
				return mx > 0 ? -1 : 1;
			}
			if (x.left() != y.left()) {
				return Integer.compare(y.left(), x.left());
			}
			return Integer.compare(y.total(), x.total());
		});
		List<Payloads.FileRow> files = new ArrayList<>();
		String folder = "";
		MinecraftServer server = player.level().getServer();
		if (withFiles && server != null) {
			for (SchematicStore.FileEntry f : SchematicStore.listFiles(server)) {
				files.add(new Payloads.FileRow(f.name(), f.size()));
			}
		}
		if (server != null) {
			folder = server.isDedicatedServer() ? "<server>/" + PrinterConfig.get().schematicsFolder : ".minecraft/" + PrinterConfig.get().schematicsFolder;
		}
		var card = be.card();
		var cd = card.isEmpty() ? null : card.get(ModRegistry.CARD_DATA);
		int cardState = card.isEmpty() ? 0 : cd == null ? 1 : 2;
		return new Payloads.View(be.getBlockPos(), open, be.status().ordinal(), be.message(), be.messageBad(), be.schematicName(), be.sourceFile(),
				be.sizeX(), be.sizeY(), be.sizeZ(), be.totalBlocks(), be.cursor(), be.orderLength(), be.placed(), be.alreadyThere(), be.obstructed(), be.unprintable(),
				be.unprintableAhead(), be.layer(), be.rotationIndex(), be.offX(), be.offY(), be.offZ(), be.origin(), be.speed(), PrinterConfig.get().maxBlocksPerSecond,
				be.freeMode(), PrinterBlockEntity.canUseFreeMode(player), cardState, cd == null ? "" : cd.name(), storage.containers.size(), storage.slots(),
				rows, withFiles, files, folder, be.spaceClear());
	}
}
