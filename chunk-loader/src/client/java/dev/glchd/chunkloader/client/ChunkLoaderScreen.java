package dev.glchd.chunkloader.client;

import dev.glchd.chunkloader.Ops;
import dev.glchd.chunkloader.client.ui.ThemedScreen;
import dev.glchd.chunkloader.client.ui.Ui;
import dev.glchd.chunkloader.net.Payloads;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

public class ChunkLoaderScreen extends ThemedScreen {
	private static final int LIST_SHOWN = 60;
	/** 0 = nothing pending, 1 = confirm "add all in render distance", 2 = confirm "clear all". */
	private int pending;
	private int seenVersion = -1;
	private int ticks;

	public ChunkLoaderScreen(@Nullable Screen parent) {
		super("Chunk Loader", parent);
	}

	@Override
	protected String subtitle() {
		return "keep chunks loaded and ticking";
	}

	private static ClientCfg cfg() {
		return ClientCfg.get();
	}

	private static String here() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return "?";
		}
		ChunkPos p = mc.player.chunkPosition();
		return p.x() + ", " + p.z();
	}

	private static int renderDistance() {
		return Math.max(2, Minecraft.getInstance().options.getEffectiveRenderDistance());
	}

	/** How many chunks "add all in my render distance" would add that are not in the list yet. */
	private static int[] areaCount(Payloads.State st) {
		Minecraft mc = Minecraft.getInstance();
		int r = renderDistance();
		int side = 2 * r + 1;
		int total = side * side;
		LongOpenHashSet have = new LongOpenHashSet(st.chunks());
		ChunkPos c = mc.player.chunkPosition();
		int fresh = 0;
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (!have.contains(ChunkPos.pack(c.x() + dx, c.z() + dz))) {
					fresh++;
				}
			}
		}
		return new int[]{r, side, total, fresh};
	}

	@Override
	protected void build() {
		ClientCfg c = cfg();
		master(() -> c.enabled, on -> c.enabled = on, "Master switch: off hides the outline and turns the menu key off. Chunks that are already kept loaded stay loaded (use Clear all to stop that)");
		Minecraft mc = Minecraft.getInstance();
		Link.Mode mode = Link.mode();

		var where = section("STATUS");
		info(where, "Where", () -> switch (Link.mode()) {
			case LOCAL -> mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished() ? "LAN world you host" : "Singleplayer world";
			case REMOTE -> "Server with Chunk Loader";
			case NONE -> "No Chunk Loader here";
		});
		if (mode == Link.Mode.NONE) {
			note(where, "Chunk Loader only works in singleplayer, on a LAN world you host, or on a server that has Chunk Loader installed. This server does not have it, so nothing can be kept loaded from here, and this menu sends nothing to it.");
			footerKeys();
			return;
		}
		Payloads.State st = Link.state;
		String dim = mc.level == null ? "" : mc.level.dimension().identifier().toString();
		if (st == null || !st.dimension().equals(dim)) {
			info(where, "List", () -> "loading...");
			Link.refresh();
			footerKeys();
			return;
		}
		boolean canEdit = st.canEdit();
		info(where, "Dimension", () -> pretty(dim.contains(":") ? dim.substring(dim.indexOf(':') + 1) : dim));
		info(where, "Your chunk", ChunkLoaderScreen::here);
		info(where, "Kept loaded", () -> {
			Payloads.State s = Link.state;
			return s == null ? "?" : s.chunks().length + (s.chunks().length == 0 ? "" : "  (" + s.ticking() + " ticking)");
		});
		if (st.otherForced() > 0) {
			info(where, "Other forceloaded", () -> st.otherForced() + " (from /forceload, not touched)");
		}
		if (!st.note().isEmpty()) {
			note(where, st.note());
		}
		if (!canEdit) {
			note(where, "Read only: you need to be an operator on this server to change the list.");
		}

		var act = section("ADD");
		int[] ac = areaCount(st);
		bigButtons(act, new Btn("add_here", () -> "Add chunk I'm standing in", () -> {
			pending = 0;
			Link.act(Ops.ADD_HERE, 0, 0, 0);
		}, () -> canEdit, null, "Keeps the chunk you are in loaded and ticking"));
		bigButtons(act, new Btn("add_area", () -> "Add all chunks in my render distance", () -> {
			pending = 1;
			rebuildWidgets();
		}, () -> canEdit && pending != 1, null, "Asks first, then shows how many chunks it will add"));
		if (pending == 1) {
			note(act, "Add every chunk in your render distance? Render distance " + ac[0] + " = " + ac[1] + " × " + ac[1] + " = " + ac[2] + " chunks, " + ac[3] + " of them new."
				+ (st.chunks().length + ac[3] > st.max() ? " The limit is " + st.max() + " chunks per dimension, so only some will be added." : "")
				+ (ac[3] > 1000 ? " That is a lot: it can slow the game down." : ""));
			bigButtons(act,
				new Btn("confirm_add_area", () -> "Yes, add " + ac[3] + " chunks", () -> {
					pending = 0;
					Link.act(Ops.ADD_AREA, ac[0], 0, 0);
				}, () -> ac[3] > 0, null, "Adds them now"),
				Btn.of("cancel", "Cancel", () -> {
					pending = 0;
					rebuildWidgets();
				}, null));
		}

		var list = section("KEPT LOADED (" + st.chunks().length + ")");
		if (st.chunks().length == 0) {
			note(list, "Nothing yet. Stand in a chunk and press \"Add chunk I'm standing in\".");
		} else {
			ChunkPos pc = mc.player.chunkPosition();
			List<long[]> rows = new ArrayList<>();
			for (long l : st.chunks()) {
				ChunkPos p = ChunkPos.unpack(l);
				long d = Math.max(Math.abs(p.x() - pc.x()), Math.abs(p.z() - pc.z()));
				rows.add(new long[]{d, l});
			}
			rows.sort((a, b) -> Long.compare(a[0], b[0]));
			for (int i = 0; i < Math.min(LIST_SHOWN, rows.size()); i++) {
				ChunkPos p = ChunkPos.unpack(rows.get(i)[1]);
				long d = rows.get(i)[0];
				String label = p.x() + ", " + p.z();
				String where2 = d == 0 ? "you are here" : d + " away";
				String blocks = "blocks " + p.getMinBlockX() + " to " + p.getMaxBlockX() + ", " + p.getMinBlockZ() + " to " + p.getMaxBlockZ();
				row(list, 19, (g, x, y, w) -> {
					g.text(font, label, x + 8, y + 5, Ui.C_TEXT, false);
					g.text(font, where2, x + 8 + 70, y + 5, d == 0 ? Ui.C_GOOD : Ui.C_SUB, false);
					bigButton(g, x + w - 66, y + 1, 58, 17, new Btn("remove:" + p.x() + "," + p.z(), () -> "Remove", () -> {
						Link.act(Ops.REMOVE, 0, p.x(), p.z());
					}, () -> canEdit, null, "Stop keeping " + label + " loaded (" + blocks + ")"));
				});
			}
			if (rows.size() > LIST_SHOWN) {
				note(list, "+" + (rows.size() - LIST_SHOWN) + " more. The " + LIST_SHOWN + " nearest are shown.");
			}
			if (pending == 2) {
				note(list, "Remove all " + st.chunks().length + " chunks from the list? They will unload when nobody is near them.");
				bigButtons(list,
					Btn.of("confirm_clear", "Yes, clear all", () -> {
						pending = 0;
						Link.act(Ops.CLEAR, 0, 0, 0);
					}, null),
					Btn.of("cancel_clear", "Cancel", () -> {
						pending = 0;
						rebuildWidgets();
					}, null));
			} else {
				bigButtons(list, new Btn("clear", () -> "Clear all", () -> {
					pending = 2;
					rebuildWidgets();
				}, () -> canEdit, null, "Stops keeping every chunk in this dimension loaded"));
			}
		}

		var ov = section("OUTLINE");
		toggle(ov, "Show an outline of kept chunks", () -> c.outline, on -> {
			c.outline = on;
			if (on) {
				Link.refresh();
			}
		}, "A faint green outline around the edge of the kept chunks near you");

		var how = section("GOOD TO KNOW");
		note(how, "Kept chunks stay loaded and ticking, so machines, crops, villagers and redstone keep running while you are far away or in another dimension. Mobs still only spawn naturally near a player.");
		note(how, "The list is saved with the world, one list per dimension.");
		footerKeys();
	}

	private void footerKeys() {
		var keys = section("KEYS");
		keyInfo(keys, "Open this menu", ChunkLoaderClient.MENU);
		note(keys, "Also in Mod Hub (F8, Fn+F8 on a Mac) and Mod Menu.");
	}

	@Override
	public void tick() {
		super.tick();
		if (seenVersion != Link.version) {
			seenVersion = Link.version;
			rebuildWidgets();
		}
		if (++ticks % 20 == 0 && Link.mode() != Link.Mode.NONE) {
			Link.refresh();
		}
	}

	@Override
	protected void init() {
		super.init();
		seenVersion = Link.version;
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ChunkLoaderClient.MENU.matches(event);
	}

	@Override
	protected void save() {
		ClientCfg.save();
	}

	@Override
	protected String footerLeft() {
		return ChunkLoaderClient.MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return switch (Link.mode()) {
			case LOCAL -> "saved with this world";
			case REMOTE -> "saved on the server";
			case NONE -> "not available here";
		};
	}
}
