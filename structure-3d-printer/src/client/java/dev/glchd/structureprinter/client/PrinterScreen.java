package dev.glchd.structureprinter.client;

import dev.glchd.structureprinter.PrinterFrame;
import dev.glchd.structureprinter.block.Actions;
import dev.glchd.structureprinter.block.PrinterBlockEntity.Status;
import dev.glchd.structureprinter.client.ui.ThemedScreen;
import dev.glchd.structureprinter.client.ui.Ui;
import dev.glchd.structureprinter.net.Payloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The printer menu: controls on the left, schematic files / materials on the right. */
public class PrinterScreen extends ThemedScreen {
	public enum Tab { FILES, MATERIALS }

	public static Tab tab = Tab.FILES;
	/** Rows drawn last frame (tests). */
	public static final List<String> visibleRows = new ArrayList<>();
	private final BlockPos pos;
	private int rightScroll, rightContent;
	private int speedDraft = -1;

	public PrinterScreen(BlockPos pos) {
		super("Structure 3D Printer", null);
		this.pos = pos;
	}

	public BlockPos pos() {
		return pos;
	}

	private static Payloads.View v() {
		return PrinterClient.view;
	}

	private Status status() {
		Payloads.View v = v();
		return v == null ? Status.EMPTY : Status.values()[Math.max(0, Math.min(Status.values().length - 1, v.status()))];
	}

	private boolean loaded() {
		return v() != null && v().sx() > 0 && !v().name().isEmpty();
	}

	private boolean busy() {
		Status s = status();
		return s == Status.PRINTING || s == Status.PAUSED || s == Status.WAITING || s == Status.LOADING;
	}

	private void act(int action, int arg, String text) {
		PrinterClient.send(new Payloads.Action(pos, action, arg, text));
	}

	private static String n(long x) {
		return String.format(Locale.ROOT, "%,d", x);
	}

	@Override
	protected String subtitle() {
		return "load a schematic, feed it blocks, watch it print";
	}

	@Override
	protected int preferredWidth() {
		return 660;
	}

	@Override
	protected int preferredHeight() {
		return 420;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return Math.max(210, (int) (panelWidth * 0.44));
	}

	@Override
	protected String footerLeft() {
		Payloads.View v = v();
		return v == null ? "Esc close" : "Input: " + v.containers() + " container" + (v.containers() == 1 ? "" : "s") + " (" + v.slots() + " slots)   ·   Esc close";
	}

	@Override
	protected String footerRight() {
		return status().name().toLowerCase(Locale.ROOT);
	}

	@Override
	protected void save() {
		if (speedDraft > 0 && v() != null && speedDraft != v().speed()) {
			act(Actions.SET_SPEED, speedDraft, "");
		}
	}

	@Override
	public void removed() {
		super.removed();
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new Payloads.Close(pos));
	}

	private static String statusText(Status s) {
		return switch (s) {
			case EMPTY -> "No schematic";
			case LOADING -> "Loading...";
			case READY -> "Ready (preview)";
			case PRINTING -> "PRINTING";
			case PAUSED -> "Paused";
			case WAITING -> "Waiting for materials";
			case DONE -> "Done";
			case ERROR -> "Problem";
		};
	}

	private static int statusColor(Status s) {
		return switch (s) {
			case PRINTING, DONE -> Ui.C_GOOD;
			case WAITING, ERROR -> Ui.C_BAD;
			case PAUSED, LOADING -> Ui.C_WARN;
			default -> Ui.C_ACCENT;
		};
	}

	// ============================================================================================ left
	@Override
	protected void build() {
		var st = section("STATUS");
		row(st, 22, (g, x, y, w) -> {
			Status s = status();
			g.text(font, statusText(s), x + 8, y + 3, statusColor(s), false);
			Payloads.View v = v();
			if (v != null && v.orderLength() > 0) {
				int pct = (int) (100L * v.cursor() / Math.max(1, v.orderLength()));
				String p = pct + "%  ·  layer " + (Math.min(v.layer(), Math.max(0, v.sy() - 1)) + 1) + " / " + v.sy();
				g.text(font, p, x + w - 8 - font.width(p), y + 3, Ui.C_TEXT, false);
				Ui.rr(g, x + 8, y + 14, w - 16, 5, 2, Ui.C_TRACK);
				Ui.rr(g, x + 8, y + 14, Math.max(2, (w - 16) * pct / 100), 5, 2, statusColor(s));
			}
		});
		row(st, 30, (g, x, y, w) -> {
			Payloads.View v = v();
			String msg = v == null ? "" : v.message();
			List<String> lines = wrap(msg, w - 16);
			for (int i = 0; i < Math.min(3, lines.size()); i++) {
				g.text(font, lines.get(i), x + 8, y + 1 + i * 10, v != null && v.bad() ? Ui.C_BAD : Ui.C_SUB, false);
			}
		});
		info(st, "Printed", () -> v() == null || v().orderLength() == 0 ? "-" : n(v().placed()) + " placed  ·  " + n(v().cursor()) + " / " + n(v().orderLength()) + " done");
		info(st, "Skipped", () -> v() == null ? "-" : n(v().already()) + " already there  ·  " + n(v().obstructed()) + " blocked  ·  " + n(v().unprintable()) + " not printable");
		bigButtons(st,
				new Btn("start", () -> status() == Status.DONE ? "Print again" : "Start", () -> act(Actions.START, 0, ""),
						() -> loaded() && (status() == Status.DONE || ((status() == Status.READY || status() == Status.ERROR) && v().spaceClear())), null, "Start printing from the bottom layer"),
				new Btn("pause", () -> status() == Status.PAUSED ? "Resume" : "Pause", () -> act(status() == Status.PAUSED ? Actions.RESUME : Actions.PAUSE, 0, ""),
						() -> status() == Status.PRINTING || status() == Status.WAITING || status() == Status.PAUSED, null, "Pause or carry on"),
				new Btn("cancel", () -> "Cancel", () -> act(Actions.CANCEL, 0, ""),
						() -> busy() && status() != Status.LOADING || status() == Status.DONE, null, "Stop and start over (printed blocks stay)"));
		slider(st, "Speed", 1, v() == null ? 200 : v().maxSpeed(), 1, () -> speedDraft > 0 ? speedDraft : v() == null ? 20 : v().speed(),
				val -> speedDraft = (int) val, " blocks/s", "How many blocks per second it prints");
		toggle(st, "Free mode (creative, no materials)", () -> v() != null && v().freeMode(), on -> {
			if (v() != null && (v().canFree() || !on)) {
				act(Actions.SET_FREE, on ? 1 : 0, "");
			}
		}, "Singleplayer owner or operators only. Prints without using any blocks.");

		var sch = section("SCHEMATIC");
		info(sch, "Loaded", () -> loaded() ? v().name() : "nothing: pick a file on the right");
		info(sch, "Size", () -> loaded() ? v().sx() + " × " + v().sy() + " × " + v().sz() + "  (" + n(v().total()) + " blocks)" : "-");
		info(sch, "Printer size", () -> loaded() ? PrinterFrame.frameW(v().sx(), v().sz()) + " × " + PrinterFrame.frameH(v().sx(), v().sy(), v().sz()) + " × " + PrinterFrame.frameD(v().sx(), v().sz())
				+ (v().spaceClear() ? "  (grows with the schematic)" : "  (space blocked!)") : "grows to fit the schematic");
		info(sch, "SD card", () -> v() == null || v().cardState() == 0 ? "none (right-click the printer with a card)" : v().cardState() == 1 ? "blank card" : v().cardName());
		bigButtons(sch,
				new Btn("write_card", () -> "Write to card", () -> act(Actions.WRITE_CARD, 0, ""), () -> loaded() && v().cardState() > 0, null, "Save the loaded schematic onto the inserted card"),
				new Btn("load_card", () -> "Load card", () -> act(Actions.LOAD_CARD, 0, ""), () -> v() != null && v().cardState() == 2 && !busy(), null, "Load the schematic on the card"),
				new Btn("eject_card", () -> "Eject card", () -> act(Actions.EJECT_CARD, 0, ""), () -> v() != null && v().cardState() > 0, null, "Give the card back"));
		bigButtons(sch, new Btn("unload", () -> "Unload schematic", () -> act(Actions.UNLOAD, 0, ""), () -> loaded() && !busy(), null, null));

		var pl = section("BUILD AREA (PREVIEW)");
		info(pl, "Corner at", () -> v() == null || !loaded() ? "-" : v().origin().toShortString());
		axisRow(pl, "X", Actions.MOVE_X);
		axisRow(pl, "Y", Actions.MOVE_Y);
		axisRow(pl, "Z", Actions.MOVE_Z);
		bigButtons(pl,
				new Btn("rotate", () -> "Rotate 90° (" + (v() == null ? 0 : v().rotation() * 90) + "°)", () -> act(Actions.ROTATE, 1, ""), () -> loaded() && !busy(), null, "Turn the build a quarter turn"),
				new Btn("reset_pos", () -> "Reset position", () -> act(Actions.RESET_POSITION, 0, ""), () -> loaded() && !busy(), null, "Back to right behind the printer"));
		note(pl, "The blue box is where it will print; the machine around it is sized to fit (red means something is in the way, nothing is ever removed). Put chests, barrels or hoppers right next to the printer (a wall of touching chests works) and fill them with the blocks on the Materials tab.");
	}

	private void axisRow(Section s, String axis, int action) {
		row(s, 24, (g, x, y, w) -> {
			g.text(font, axis, x + 10, y + 8, Ui.C_ACCENT, false);
			int bw = 34;
			int[] steps = {-10, -1, 1, 10};
			int left = x + 24;
			int valW = w - 24 - 8 - 4 * bw - 3 * 4;
			for (int i = 0; i < 4; i++) {
				int stp = steps[i];
				int bx = i < 2 ? left + i * (bw + 4) : left + 2 * (bw + 4) + valW - 4 + (i - 2) * (bw + 4);
				bigButton(g, bx, y + 2, bw, 20, new Btn("move_" + axis.toLowerCase(Locale.ROOT) + (stp > 0 ? "+" : "") + stp, () -> (stp > 0 ? "+" : "") + stp,
						() -> act(action, stp, ""), () -> loaded() && !busy(), null, "Move the build area " + Math.abs(stp) + " along " + axis));
			}
			Payloads.View v = v();
			String val = v == null ? "-" : String.valueOf(action == Actions.MOVE_X ? v.offX() : action == Actions.MOVE_Y ? v.offY() : v.offZ());
			int vx = left + 2 * (bw + 4);
			g.text(font, "offset " + val, vx + (valW - 8 - font.width("offset " + val)) / 2, y + 8, Ui.C_TEXT, false);
		});
	}

	// ============================================================================================ right
	@Override
	protected boolean scrollRightPane(double x, double y, double amount) {
		rightScroll = Math.max(0, Math.min(rightContent, rightScroll + (int) Math.round(-amount * 22)));
		return true;
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		Ui.rrb(g, rx, ry, rw, rh, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		int tw = (rw - 20) / 2;
		bigButton(g, rx + 8, ry + 6, tw, 20, new Btn("tab_files", () -> "Load file", () -> {
			tab = Tab.FILES;
			rightScroll = 0;
			act(Actions.REFRESH_FILES, 0, "");
		}, null, () -> tab == Tab.FILES, "Schematic files on the server (singleplayer: .minecraft/schematics)"));
		bigButton(g, rx + 12 + tw, ry + 6, tw, 20, new Btn("tab_materials", () -> "Materials", () -> {
			tab = Tab.MATERIALS;
			rightScroll = 0;
		}, null, () -> tab == Tab.MATERIALS, "Need / have / missing"));
		int top = ry + 32;
		int listH = ry + rh - 6 - top;
		g.enableScissor(rx + 4, top, rx + rw - 4, top + listH);
		setClip(rx + 4, top, rx + rw - 4, top + listH);
		visibleRows.clear();
		int total = tab == Tab.FILES ? drawFiles(g, top) : drawMaterials(g, top);
		g.disableScissor();
		setClip(rx, ry, rx + rw, ry + rh);
		rightContent = Math.max(0, total - listH);
		rightScroll = Math.min(rightScroll, rightContent);
		scrollbar(g, rx + rw - 6, top, listH, total, rightScroll);
	}

	private int drawFiles(GuiGraphicsExtractor g, int top) {
		Payloads.View v = v();
		if (v == null || v.files().isEmpty()) {
			g.text(font, clip("No schematics found. Put .litematic / .schem / .nbt files in", rw - 20), rx + 10, top + 4, Ui.C_SUB, false);
			g.text(font, clip(v == null ? "the schematics folder" : v.folder(), rw - 20), rx + 10, top + 16, 0xFF6C6C84, false);
			return 30;
		}
		int y = top - rightScroll;
		int rowH = 26;
		for (Payloads.FileRow f : v.files()) {
			visibleRows.add(f.name());
			if (y + rowH >= top - 2 && y <= ry + rh) {
				boolean cur = f.name().equals(v.file()) && loaded();
				Hit h = busy() ? null : hit(rx + 8, y, rw - 22, rowH - 2);
				boolean hov = h != null && h.contains(mouseX, mouseY);
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, cur ? 0xFF1F2B45 : hov ? 0xFF24243A : 0xFF1A1A24, cur ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				g.text(font, clip(f.name(), rw - 40), rx + 14, y + 3, Ui.C_TEXT, false);
				long b = f.size();
				String size = b < 1024 * 1024 ? (b / 1024) + " KB" : String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
				g.text(font, clip(size + (cur ? "  ·  loaded" : busy() ? "  ·  cancel the print to load" : "  ·  click to load into the printer"), rw - 40), rx + 14, y + 13,
						cur ? 0xFF7FAAFF : Ui.C_SUB, false);
				if (h != null) {
					String name = f.name();
					h.left = () -> act(Actions.LOAD_FILE, 0, name);
					h.right = () -> act(Actions.LOAD_FILE_TO_CARD, 0, name);
					h.tip = List.of("Load " + name, "Right-click: load and write it to the inserted SD card");
					rect("file:" + name, h.x, h.y, h.w, h.h);
				}
			}
			y += rowH;
		}
		return v.files().size() * rowH;
	}

	private int drawMaterials(GuiGraphicsExtractor g, int top) {
		Payloads.View v = v();
		if (v == null || !loaded()) {
			g.text(font, "Load a schematic first", rx + 10, top + 4, Ui.C_SUB, false);
			return 20;
		}
		int y = top - rightScroll;
		int left = 0, miss = 0;
		for (Payloads.MatRow r : v.mats()) {
			left += r.left();
			miss += Math.max(0, r.left() - r.have());
		}
		String head = v.freeMode() ? "Free mode: no materials used" : "Still needed " + n(left) + "  ·  missing " + n(miss);
		g.text(font, clip(head, rw - 24), rx + 10, y + 2, miss > 0 && !v.freeMode() ? Ui.C_BAD : Ui.C_GOOD, false);
		y += 13;
		if (v.unprintableAhead() > 0) {
			g.text(font, clip(n(v.unprintableAhead()) + " blocks (water, lava, fire...) are skipped in survival", rw - 24), rx + 10, y + 1, Ui.C_SUB, false);
			y += 12;
		}
		int rowH = 24;
		int count = 2;
		for (Payloads.MatRow r : v.mats()) {
			Identifier id = Identifier.tryParse(r.item());
			Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
			int missing = Math.max(0, r.left() - r.have());
			String name = new ItemStack(item).getHoverName().getString();
			visibleRows.add(name + "|" + r.total() + "|" + r.left() + "|" + r.have() + "|" + missing);
			count++;
			if (y + rowH >= top - 2 && y <= ry + rh) {
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, 0xFF1A1A24, Ui.C_CARD_BORDER);
				g.item(new ItemStack(item), rx + 11, y + 3);
				String right = r.left() == 0 ? "done" : missing > 0 ? "missing " + n(missing) : "have enough";
				int rc = r.left() == 0 ? Ui.C_SUB : missing > 0 ? Ui.C_BAD : Ui.C_GOOD;
				g.text(font, right, rx + rw - 18 - font.width(right), y + 3, rc, false);
				g.text(font, clip(name, rw - 60 - font.width(right)), rx + 31, y + 3, Ui.C_TEXT, false);
				String sub = "need " + n(r.left()) + (r.left() != r.total() ? " of " + n(r.total()) : "") + "  ·  have " + n(r.have());
				g.text(font, clip(sub, rw - 40), rx + 31, y + 13, Ui.C_SUB, false);
			}
			y += rowH;
		}
		return count * rowH + 12;
	}
}
