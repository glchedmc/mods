package dev.glchd.schematicbuilder;

import dev.glchd.schematicbuilder.ui.ThemedScreen;
import dev.glchd.schematicbuilder.ui.Ui;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import org.jspecify.annotations.Nullable;

/** The one menu: actions on the left, the schematic files / materials list on the right. */
public class BuilderScreen extends ThemedScreen {
	public enum Tab { FILES, MATERIALS, SWAPS, PICK }

	public static Tab tab = Tab.FILES;
	public static String search = "";
	/** Rows drawn last frame (tests). */
	public static final List<String> visibleRows = new ArrayList<>();
	public static String saveName = "my_build";

	private EditBox searchBox;
	private int rightScroll, rightContent;
	private List<Path> files = new ArrayList<>();
	private List<Materials.Row> mats = new ArrayList<>();
	private int matsAge = 999;
	/** The block whose replacement is being picked (Tab.PICK). */
	public static @Nullable Block pickFrom;
	private String armed = "";
	private long armedAt;

	public BuilderScreen(@Nullable Screen parent) {
		super("GLCHD Schematic Builder", parent);
	}

	@Override
	protected String subtitle() {
		return "load, line up and build schematics";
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
		return Math.max(200, (int) (panelWidth * 0.42));
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SchematicBuilderMod.OPEN_MENU.matches(event);
	}

	@Override
	protected void save() {
		BuilderConfig.save();
		SchematicBuilderMod.savePlacement();
	}

	@Override
	protected String footerLeft() {
		return SchematicBuilderMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   hold a " + Wand.itemName() + " for the tool   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return SchematicBuilderMod.lastMessage.isEmpty() ? (BuilderConfig.get().enabled ? "on" : "off") : SchematicBuilderMod.lastMessage;
	}

	private static Placement pl() {
		return SchematicBuilderMod.placement;
	}

	private static boolean loaded() {
		return SchematicBuilderMod.placement != null;
	}

	private static String n(long v) {
		return String.format(Locale.ROOT, "%,d", v);
	}

	private boolean confirm(String id) {
		long now = System.currentTimeMillis();
		if (armed.equals(id) && now - armedAt < 5000) {
			armed = "";
			return true;
		}
		armed = id;
		armedAt = now;
		return false;
	}

	private boolean isArmed(String id) {
		return armed.equals(id) && System.currentTimeMillis() - armedAt < 5000;
	}

	private static void moved() {
		SchematicBuilderMod.savePlacement();
	}

	// ============================================================================================ left side
	@Override
	protected void build() {
		BuilderConfig c = BuilderConfig.get();
		Minecraft mc = Minecraft.getInstance();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (also in Mod Hub, F8)");
		files = SchematicBuilderMod.listFiles();
		matsAge = 999;

		var sch = section("SCHEMATIC");
		info(sch, "Loaded", () -> loaded() ? pl().s.name : "nothing yet: click a file on the right");
		info(sch, "Size", () -> loaded() ? pl().sizeX() + " × " + pl().sizeY() + " × " + pl().sizeZ() + "  (" + n(pl().s.solid.length) + " blocks)" : "-");
		info(sch, "Built", () -> {
			if (!loaded()) {
				return "-";
			}
			Placement p = pl();
			int ok = p.count(Placement.CORRECT);
			return n(ok) + " / " + n(p.s.solid.length) + "  (" + (p.s.solid.length == 0 ? 100 : ok * 100 / p.s.solid.length) + "%)";
		});
		info(sch, "Corner at", () -> loaded() ? Selection.pos(pl().origin()) : "-");
		bigButtons(sch,
			new Btn("move_feet", () -> "Move to my feet", () -> {
				if (mc.player != null) {
					pl().setOrigin(mc.player.blockPosition());
					moved();
				}
			}, ThemedScreen_loaded(), null, "Put the schematic's corner where you are standing"),
			new Btn("show", () -> loaded() && !pl().visible ? "Show ghost" : "Hide ghost", () -> {
				pl().visible = !pl().visible;
				moved();
			}, ThemedScreen_loaded(), null, "Show or hide the ghost (the placement stays)"),
			new Btn("unload", () -> isArmed("unload") ? "Click to confirm" : "Unload", () -> {
				if (confirm("unload")) {
					SchematicBuilderMod.unload();
					rebuildWidgets();
				}
			}, ThemedScreen_loaded(), null, "Remove the schematic from this world"));

		var sw = section("BLOCK SWAPS (BUILD WITH A DIFFERENT BLOCK)");
		info(sw, "Active swaps", () -> !loaded() ? "-" : pl().swaps.isEmpty() ? "none" : pl().swaps.size() + " (see the Swaps tab)");
		info(sw, "Swap to block", () -> swapToName());
		bigButtons(sw,
			new Btn("swapto_hand", () -> "Use block in my hand", () -> {
				if (mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem bi) {
					c.swapTo = BlockSwaps.id(bi.getBlock());
					SchematicBuilderMod.message("Swap to: " + BlockSwaps.name(bi.getBlock()), 0x4FC3F7);
					BuilderConfig.save();
				}
			}, () -> mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem, null, "Remember the block in your hand as the block to swap to (used by the tool's Swap mode)"),
			new Btn("open_swaps", () -> "Open Swaps list", () -> {
				tab = Tab.SWAPS;
				rightScroll = 0;
			}, ThemedScreen_loaded(), null, "Every active swap, with Remove, Undo and Reset"));
		toggle(sw, "Swap the whole family (stairs, slabs, walls)", () -> c.swapFamily, v -> c.swapFamily = v, "On: swapping bricks also swaps brick stairs, slabs and walls to the same new material");
		toggle(sw, "Ignore block type (any solid block is OK)", () -> loaded() && pl().ignoreType, v -> {
			if (loaded()) {
				pl().setIgnoreType(v);
				SchematicBuilderMod.afterSwapChange();
			}
		}, "For rough builds: a position counts as done when any solid block is there, whatever block it is");
		bigButtons(sw, new Btn("export_swaps", () -> "Export with swaps (.litematic)", () -> {
			try {
				Path f = SchematicBuilderMod.exportWithSwaps();
				SchematicBuilderMod.message("Exported " + f.getFileName() + " with your swaps applied", 0x7DDC9A);
				files = SchematicBuilderMod.listFiles();
			} catch (Exception e) {
				SchematicBuilderMod.message("Could not export: " + e.getMessage(), 0xFF6B6B);
			}
		}, ThemedScreen_loaded(), null, "Saves a copy of the loaded schematic into the schematics folder with every swap built in"));
		keyInfo(sw, "Swap key: look at a block, hold the one you want", SchematicBuilderMod.SWAP_KEY);
		note(sw, "Easiest: Materials tab, click a block, pick what to use instead. Or hold the new block, look at a ghost or red block and press the swap key. Or use the tool's Swap mode.");

		var mv = section("MOVE AND TURN");
		axisRow(mv, "X", 0);
		axisRow(mv, "Y", 1);
		axisRow(mv, "Z", 2);
		bigButtons(mv,
			new Btn("rotate", () -> "Rotate 90° (" + rotLabel() + ")", () -> {
				pl().rotateCW();
				moved();
			}, ThemedScreen_loaded(), null, "Turn it a quarter turn clockwise around its corner"),
			new Btn("mirror", () -> "Mirror: " + mirrorLabel(), () -> {
				pl().cycleMirror();
				moved();
			}, ThemedScreen_loaded(), null, "Flip it: off, left-right, front-back"));

		bigButtons(mv, new Btn("snap", () -> "Smart snap: " + (SmartSnap.on ? "ON" : "off"), () -> {
			SmartSnap.toggle();
			if (SmartSnap.on) {
				Minecraft.getInstance().gui.setScreen(null);
			}
		}, ThemedScreen_loaded(), () -> SmartSnap.on, "The ghost follows your crosshair and sits on the floor, wall or ceiling you look at. Scroll or [ ] turn it, click locks it"));
		keyInfo(mv, "Smart snap key", SchematicBuilderMod.SNAP_KEY);

		var lay = section("LAYERS (BUILD FLOOR BY FLOOR)");
		segmented(lay, "Show", new String[]{"All layers", "One layer", "Up to layer"}, () -> loaded() ? pl().layerMode.ordinal() : 0, v -> {
			if (loaded()) {
				pl().layerMode = Placement.LayerMode.values()[v];
				moved();
			}
		}, "One layer: only the layer you pick. Up to layer: that layer and everything below it.");
		row(lay, 24, (g, x, y, w) -> {
			String val = loaded() ? "Layer " + (pl().layer + 1) + " of " + pl().s.sy + "   (Y " + (pl().origin().getY() + pl().layer) + ")" : "Layer -";
			int bw = 44;
			bigButton(g, x + 8, y + 2, bw, 20, new Btn("layer_down", () -> "▼ Down", () -> {
				pl().layer = Math.max(0, pl().layer - 1);
				if (pl().layerMode == Placement.LayerMode.ALL) {
					pl().layerMode = Placement.LayerMode.SINGLE;
				}
				moved();
			}, ThemedScreen_loaded(), null, "One layer down"));
			bigButton(g, x + w - 8 - bw, y + 2, bw, 20, new Btn("layer_up", () -> "▲ Up", () -> {
				pl().layer = Math.min(pl().s.sy - 1, pl().layer + 1);
				if (pl().layerMode == Placement.LayerMode.ALL) {
					pl().layerMode = Placement.LayerMode.SINGLE;
				}
				moved();
			}, ThemedScreen_loaded(), null, "One layer up"));
			g.text(font, val, x + (w - font.width(val)) / 2, y + 8, Ui.C_TEXT, false);
		});
		slider(lay, "Hide bottom layers (landscaping)", 0, loaded() ? Math.max(1, pl().s.sy - 1) : 100, 1, () -> loaded() ? pl().hideBelow : 0, v -> {
			if (loaded()) {
				pl().hideBelow = (int) Math.min(v, pl().s.sy - 1);
				moved();
			}
		}, "", "Hides this many layers from the bottom, e.g. a dirt and grass base you don't want to build. 0 shows everything.");
		info(lay, "Hidden below", () -> loaded() && pl().hideBelow > 0 ? "Y " + (pl().origin().getY() + pl().hideBelow) : "nothing hidden");

		var sel = section("SELECTION BOX");
		info(sel, "Corner 1", () -> Selection.pos(Selection.c1));
		info(sel, "Corner 2", () -> Selection.pos(Selection.c2));
		info(sel, "Box", Selection::sizeText);
		bigButtons(sel,
			Btn.of("c1_feet", "Corner 1 at my feet", () -> cornerAtFeet(1), "Set corner 1 to the block you are standing in"),
			Btn.of("c1_look", "Corner 1 at block I look at", () -> cornerAtLook(1), "Set corner 1 to the block under your crosshair (up to the tool reach)"));
		bigButtons(sel,
			Btn.of("c2_feet", "Corner 2 at my feet", () -> cornerAtFeet(2), "Set corner 2 to the block you are standing in"),
			Btn.of("c2_look", "Corner 2 at block I look at", () -> cornerAtLook(2), "Set corner 2 to the block under your crosshair"));
		bigButtons(sel,
			new Btn("sel_schematic", () -> "Select the schematic's box", () -> {
				Selection.c1 = pl().origin();
				Selection.c2 = pl().maxCorner();
			}, ThemedScreen_loaded(), null, "Corners = the loaded schematic's box (handy to clear the ground first)"),
			Btn.of("sel_clear", "Clear corners", Selection::clear, null));
		textField(sel, "File name for Save", () -> saveName, v -> saveName = v, "my_build", 64, "Saved into .minecraft/schematics as <name>.litematic");
		bigButtons(sel, new Btn("save", () -> "Save box as .litematic", () -> {
			try {
				Path f = Selection.save(mc.level, saveName, mc.player == null ? "GLCHD" : mc.player.getName().getString());
				SchematicBuilderMod.message("Saved " + f.getFileName() + " (" + Selection.sizeText() + ")", 0x7DDC9A);
				files = SchematicBuilderMod.listFiles();
			} catch (Exception e) {
				SchematicBuilderMod.message("Could not save: " + e.getMessage(), 0xFF6B6B);
			}
		}, () -> Selection.complete() && mc.level != null, null, "Copies the blocks in the box (as you see them) into a schematic file"));

		var ed = section("DELETE / FILL (SINGLEPLAYER OR OP)");
		info(ed, "Allowed here", () -> Selection.canEdit() ? "yes" : "no (needs cheats or op)");
		textField(ed, "Fill block", () -> c.fillBlock, v -> c.fillBlock = v, "stone", 80, "Block id or name, e.g. stone, deepslate_bricks, minecraft:glass");
		bigButtons(ed, new Btn("fill_held", () -> "Use the block in my hand", () -> {
			if (mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem bi) {
				c.fillBlock = BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString();
				rebuildWidgets();
			}
		}, () -> mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem, null, "Copy the block you are holding into Fill block"));
		bigButtons(ed,
			new Btn("delete", () -> isArmed("delete") ? "Click again: delete " + n(Selection.volume()) : "Delete box (air)", () -> {
				if (confirm("delete")) {
					int k = Selection.queueDelete();
					SchematicBuilderMod.message("Deleting in " + k + " /fill command" + (k == 1 ? "" : "s"), 0x7DDC9A);
				}
			}, () -> Selection.complete() && Selection.canEdit(), null, "Turns every block in the box into air with /fill (split into 32,768-block pieces)"),
			new Btn("fill", () -> isArmed("fill") ? "Click again: fill " + n(Selection.volume()) : "Fill box", () -> {
				if (Selection.parseBlock(c.fillBlock) == null) {
					SchematicBuilderMod.message("Unknown block: " + c.fillBlock, 0xFF6B6B);
					return;
				}
				if (confirm("fill")) {
					int k = Selection.queueFill(Selection.parseBlock(c.fillBlock));
					SchematicBuilderMod.message("Filling in " + k + " /fill command" + (k == 1 ? "" : "s"), 0x7DDC9A);
				}
			}, () -> Selection.complete() && Selection.canEdit(), null, "Fills the box with the Fill block using /fill"));
		info(ed, "Commands", () -> Selection.pending() > 0 ? Selection.pending() + " waiting" : "idle");

		var tool = section("SELECTION TOOL");
		toggle(tool, "Use the tool", () -> c.wandEnabled, v -> c.wandEnabled = v, "Hold the tool item: left-click sets corner 1, right-click sets corner 2. It never breaks or uses anything.");
		info(tool, "Tool item", () -> Wand.itemName() + (c.wandItem.isBlank() ? " (automatic)" : ""));
		textField(tool, "Tool item id (blank = automatic)", () -> c.wandItem, v -> c.wandItem = v, Wand.litematicaLoaded() ? "golden_hoe" : "stick", 64,
			"Any vanilla item, e.g. stick, golden_hoe, blaze_rod. Automatic = stick, or golden hoe when Litematica is installed (Litematica uses the stick).");
		segmented(tool, "Mode", new String[]{"Select", "Move placement", "Delete / Fill", "Swap blocks"}, () -> Wand.mode.ordinal(), v -> {
			Wand.Mode m = Wand.Mode.values()[v];
			if (m != Wand.Mode.EDIT || Selection.canEdit()) {
				Wand.mode = m;
			}
		}, "While holding the tool: Shift + scroll or " + SchematicBuilderMod.TOOL_MODE.getTranslatedKeyMessage().getString() + " changes the mode");
		slider(tool, "Reach", 4, 128, 1, () -> c.wandReach, v -> c.wandReach = (int) v, " blocks", "How far away the tool can pick a block");
		note(tool, "Select: left-click = corner 1, right-click (two-finger tap) = corner 2, sneak + click = at your feet. Move: left = push away, right = pull closer. Delete / Fill: click twice to confirm.");

		var look = section("GHOST LOOK");
		slider(look, "Opacity", 5, 100, 5, () -> c.opacity, v -> c.opacity = (int) v, " %", null);
		toggleColor(look, "Missing blocks", () -> c.showMissing, v -> c.showMissing = v, () -> c.missingColor, v -> c.missingColor = v, 0x4FC3F7, "Blocks you still have to place");
		toggle(look, "Missing blocks use the block's own color", () -> c.missingBlockColors, v -> c.missingBlockColors = v, "Off: every missing block uses the color above");
		toggleColor(look, "Wrong block", () -> c.showWrong, v -> c.showWrong = v, () -> c.wrongColor, v -> c.wrongColor = v, 0xFF4040, "A different block is there");
		toggleColor(look, "Right block, wrong direction", () -> c.showWrongState, v -> c.showWrongState = v, () -> c.wrongStateColor, v -> c.wrongStateColor = v, 0xFFA040, "Same block but turned or flipped differently");
		toggleColor(look, "Correct", () -> c.showCorrect, v -> c.showCorrect = v, () -> c.correctColor, v -> c.correctColor = v, 0x50E070, "Already placed right (faint)");
		toggleColor(look, "Extra blocks", () -> c.showExtra, v -> c.showExtra = v, () -> c.extraColor, v -> c.extraColor = v, 0xE040FB, "Blocks in the box where the schematic has air");
		toggle(look, "Ignore connections (fences, stairs shape...)", () -> c.lenientStates, v -> {
			c.lenientStates = v;
			if (loaded()) {
				pl().invalidate();
			}
		}, "Fence and wall sides, stair corner shapes, leaf distance and waterlogging are not counted as wrong");
		toggle(look, "Show the schematic's outline box", () -> c.showBox, v -> c.showBox = v, null);
		slider(look, "Ghost distance", 8, 256, 8, () -> c.renderDistance, v -> c.renderDistance = (int) v, " blocks", "Only blocks this close to you are drawn");

		var hud = section("HUD AND KEYS");
		toggle(hud, "Progress card on screen", () -> c.hud, v -> c.hud = v, "Shows % built and what goes where you are looking");
		keyInfo(hud, "Open this menu", SchematicBuilderMod.OPEN_MENU);
		keyInfo(hud, "Tool: next mode", SchematicBuilderMod.TOOL_MODE);
		keyInfo(hud, "Show / hide ghost", SchematicBuilderMod.TOGGLE_GHOST);
		note(hud, "Also in Mod Hub (F8) and Mod Menu. This mod never places blocks for you; the only thing it sends is /fill when you press Delete or Fill.");
	}

	private static java.util.function.BooleanSupplier ThemedScreen_loaded() {
		return BuilderScreen::loaded;
	}

	private static String swapToName() {
		Block b = SchematicBuilderMod.swapToBlock();
		return b == null ? "none yet (pick one in Materials, or hold a block)" : BlockSwaps.name(b);
	}

	private void openPicker(Block b) {
		pickFrom = b;
		tab = Tab.PICK;
		search = "";
		if (searchBox != null) {
			searchBox.setValue("");
		}
		rightScroll = 0;
	}

	private static String rotLabel() {
		if (!loaded()) {
			return "0°";
		}
		return switch (pl().rotation()) {
			case NONE -> "0°";
			case CLOCKWISE_90 -> "90°";
			case CLOCKWISE_180 -> "180°";
			case COUNTERCLOCKWISE_90 -> "270°";
		};
	}

	private static String mirrorLabel() {
		if (!loaded()) {
			return "off";
		}
		return pl().mirror() == Mirror.NONE ? "off" : pl().mirror() == Mirror.LEFT_RIGHT ? "left-right" : "front-back";
	}

	private void cornerAtFeet(int which) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			Wand.setCorner(which, mc.player.blockPosition());
		}
	}

	private void cornerAtLook(int which) {
		BlockPos p = Wand.lookedAt(BuilderConfig.get().wandReach);
		if (p == null) {
			SchematicBuilderMod.message("You are not looking at a block (close the menu, aim, and reopen)", 0xFFD24A);
			return;
		}
		Wand.setCorner(which, p);
	}

	private void axisRow(Section s, String axis, int a) {
		row(s, 24, (g, x, y, w) -> {
			g.text(font, axis, x + 10, y + 8, Ui.C_ACCENT, false);
			int bw = 34;
			int[] steps = {-10, -1, 1, 10};
			int left = x + 24;
			int valW = w - 24 - 8 - 4 * bw - 3 * 4;
			for (int i = 0; i < 4; i++) {
				int st = steps[i];
				int bx = i < 2 ? left + i * (bw + 4) : left + 2 * (bw + 4) + valW - 4 + (i - 2) * (bw + 4);
				bigButton(g, bx, y + 2, bw, 20, new Btn("move_" + axis.toLowerCase(Locale.ROOT) + (st > 0 ? "+" : "") + st, () -> (st > 0 ? "+" : "") + st, () -> {
					pl().move(a == 0 ? st : 0, a == 1 ? st : 0, a == 2 ? st : 0);
					moved();
				}, BuilderScreen::loaded, null, "Move " + Math.abs(st) + " block" + (Math.abs(st) == 1 ? "" : "s") + " along " + axis));
			}
			String v = loaded() ? String.valueOf(a == 0 ? pl().origin().getX() : a == 1 ? pl().origin().getY() : pl().origin().getZ()) : "-";
			int vx = left + 2 * (bw + 4);
			g.text(font, v, vx + (valW - 8 - font.width(v)) / 2, y + 8, Ui.C_TEXT, false);
		});
	}

	// ============================================================================================ right side
	@Override
	protected void initRightPane() {
		searchBox = new EditBox(font, 0, 0, 100, 10, Component.literal("Search"));
		searchBox.setBordered(false);
		searchBox.setMaxLength(64);
		searchBox.setHint(Component.literal("Search…").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setValue(search);
		searchBox.setResponder(v -> {
			search = v;
			rightScroll = 0;
		});
		addRenderableWidget(searchBox);
	}

	public EditBox searchBox() {
		return searchBox;
	}

	@Override
	protected boolean scrollRightPane(double x, double y, double amount) {
		rightScroll = Math.max(0, Math.min(Math.max(0, rightContent), rightScroll + (int) Math.round(-amount * 22)));
		return true;
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		Ui.rrb(g, rx, ry, rw, rh, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		int tw = (rw - 24) / 3;
		bigButton(g, rx + 8, ry + 6, tw, 20, new Btn("tab_files", () -> "Files", () -> {
			tab = Tab.FILES;
			rightScroll = 0;
			files = SchematicBuilderMod.listFiles();
		}, null, () -> tab == Tab.FILES, "Schematic files in .minecraft/schematics"));
		bigButton(g, rx + 12 + tw, ry + 6, tw, 20, new Btn("tab_materials", () -> "Materials", () -> {
			tab = Tab.MATERIALS;
			rightScroll = 0;
			matsAge = 999;
		}, null, () -> tab == Tab.MATERIALS || tab == Tab.PICK, "What you need, what you have, what is missing. Click a block to swap it"));
		bigButton(g, rx + 16 + 2 * tw, ry + 6, tw, 20, new Btn("tab_swaps", () -> "Swaps", () -> {
			tab = Tab.SWAPS;
			rightScroll = 0;
		}, null, () -> tab == Tab.SWAPS, "Every active block swap, with Undo, Remove and Reset all"));
		int fy = ry + 31;
		Ui.rrb(g, rx + 8, fy, rw - 16, 16, 5, 0xFF14141C, searchBox.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		searchBox.setX(rx + 13);
		searchBox.setY(fy + 4);
		searchBox.setWidth(rw - 26 - (searchBox.getValue().isEmpty() ? 0 : 10));
		searchBox.setVisible(true);
		rect("search", rx + 8, fy, rw - 16, 16);
		if (!searchBox.getValue().isEmpty()) {
			g.text(font, "×", rx + rw - 18, fy + 4, Ui.C_SUB, false);
			Hit c = hit(rx + rw - 20, fy, 12, 16);
			if (c != null) {
				c.left = () -> searchBox.setValue("");
			}
		}
		int top = fy + 20;
		if (tab == Tab.MATERIALS) {
			top = drawMaterialOptions(g, top);
		} else if (tab == Tab.SWAPS) {
			top = drawSwapOptions(g, top);
		} else if (tab == Tab.PICK) {
			top = drawPickOptions(g, top);
		}
		int listH = ry + rh - 6 - top;
		g.enableScissor(rx + 4, top, rx + rw - 4, top + listH);
		setClip(rx + 4, top, rx + rw - 4, top + listH);
		visibleRows.clear();
		int total = switch (tab) {
			case FILES -> drawFiles(g, top);
			case MATERIALS -> drawMaterials(g, top);
			case SWAPS -> drawSwaps(g, top);
			case PICK -> drawPick(g, top);
		};
		g.disableScissor();
		setClip(rx, ry, rx + rw, ry + rh);
		rightContent = Math.max(0, total - listH);
		rightScroll = Math.min(rightScroll, rightContent);
		scrollbar(g, rx + rw - 6, top, listH, total, rightScroll);
	}

	private String q() {
		return search.trim().toLowerCase(Locale.ROOT);
	}

	private int drawFiles(GuiGraphicsExtractor g, int top) {
		Path dir = SchematicBuilderMod.schematicsDir();
		List<Path> shown = new ArrayList<>();
		for (Path p : files) {
			if (q().isEmpty() || p.getFileName().toString().toLowerCase(Locale.ROOT).contains(q())) {
				shown.add(p);
			}
		}
		int y = top - rightScroll;
		if (shown.isEmpty()) {
			String t = files.isEmpty() ? "No schematics yet. Put .litematic or .schem files in" : "Nothing matches \"" + search + "\"";
			g.text(font, clip(t, rw - 20), rx + 10, top + 4, Ui.C_SUB, false);
			if (files.isEmpty()) {
				g.text(font, clip(dir.toString(), rw - 20), rx + 10, top + 16, 0xFF6C6C84, false);
			}
			return 30;
		}
		int rowH = 26;
		for (Path p : shown) {
			String name = p.getFileName().toString();
			visibleRows.add(name);
			if (y + rowH >= top - 2 && y <= ry + rh) {
				boolean cur = loaded() && pl().s.file.equals(p);
				Hit h = hit(rx + 8, y, rw - 22, rowH - 2);
				boolean hov = h != null && h.contains(mouseX, mouseY);
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, cur ? 0xFF1F2B45 : hov ? 0xFF24243A : 0xFF1A1A24, cur ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				g.text(font, clip(SchematicIOName(name), rw - 40), rx + 14, y + 3, Ui.C_TEXT, false);
				String sub = kb(p) + (p.getParent().equals(dir) ? "" : "  ·  " + dir.relativize(p.getParent())) + (cur ? "  ·  loaded" : "  ·  click to load");
				g.text(font, clip(sub, rw - 40), rx + 14, y + 13, cur ? 0xFF7FAAFF : Ui.C_SUB, false);
				if (h != null) {
					h.left = () -> {
						SchematicBuilderMod.load(p);
						matsAge = 999;
						rebuildWidgets();
					};
					h.tip = List.of("Load " + name, "It appears with its corner at your feet");
					rect("file:" + name, h.x, h.y, h.w, h.h);
				}
			}
			y += rowH;
		}
		return shown.size() * rowH;
	}

	private static String SchematicIOName(String n) {
		int d = n.lastIndexOf('.');
		return d > 0 ? n.substring(0, d) + "  (" + n.substring(d + 1) + ")" : n;
	}

	private static String kb(Path p) {
		try {
			long b = Files.size(p);
			return b < 1024 ? b + " B" : b < 1024 * 1024 ? (b / 1024) + " KB" : String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
		} catch (Exception e) {
			return "?";
		}
	}

	private int drawMaterialOptions(GuiGraphicsExtractor g, int top) {
		BuilderConfig c = BuilderConfig.get();
		int bw = (rw - 24) / 3;
		bigButton(g, rx + 8, top, bw, 16, new Btn("mat_hide_done", () -> "Hide done", () -> {
			c.hideDoneMaterials = !c.hideDoneMaterials;
		}, null, () -> c.hideDoneMaterials, "Hide blocks that are already all placed"));
		bigButton(g, rx + 12 + bw, top, bw, 16, new Btn("mat_shulkers", () -> "Count shulkers", () -> {
			c.countShulkers = !c.countShulkers;
			matsAge = 999;
		}, null, () -> c.countShulkers, "Also count items inside shulker boxes in your inventory"));
		bigButton(g, rx + 16 + 2 * bw, top, bw, 16, new Btn("mat_layers", () -> "Shown layers", () -> {
			c.materialsVisibleLayersOnly = !c.materialsVisibleLayersOnly;
			matsAge = 999;
		}, null, () -> c.materialsVisibleLayersOnly, "Only count the layers you are showing"));
		return top + 20;
	}

	private int drawMaterials(GuiGraphicsExtractor g, int top) {
		BuilderConfig c = BuilderConfig.get();
		if (!loaded()) {
			g.text(font, "Load a schematic first (Schematic files tab)", rx + 10, top + 4, Ui.C_SUB, false);
			return 20;
		}
		if (++matsAge > 20) {
			mats = Materials.compute(pl(), Minecraft.getInstance().player, c.countShulkers, c.materialsVisibleLayersOnly);
			matsAge = 0;
		}
		int y = top - rightScroll;
		int rowH = 24;
		int left = 0, miss = 0;
		for (Materials.Row r : mats) {
			left += r.left;
			miss += r.missing();
		}
		String head = "Still to place " + n(left) + "   ·   missing " + n(miss);
		g.text(font, clip(head, rw - 24), rx + 10, y + 2, Ui.C_ACCENT, false);
		g.text(font, clip("Click a block to build with a different one", rw - 24), rx + 10, y + 13, Ui.C_SUB, false);
		y += 26;
		int count = 1;
		for (Materials.Row r : mats) {
			if (c.hideDoneMaterials && r.left == 0) {
				continue;
			}
			if (!q().isEmpty() && !r.name.toLowerCase(Locale.ROOT).contains(q())) {
				continue;
			}
			visibleRows.add(r.name + "|" + r.blocks + "|" + r.total + "|" + r.left + "|" + r.have + "|" + r.missing());
			count++;
			if (y + rowH >= top - 2 && y <= ry + rh) {
				Hit mh = hit(rx + 8, y, rw - 22, rowH - 2);
				boolean mhov = mh != null && mh.contains(mouseX, mouseY);
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, mhov ? 0xFF24243A : 0xFF1A1A24, Ui.C_CARD_BORDER);
				if (mh != null) {
					Block rb = r.block;
					mh.left = () -> openPicker(rb);
					mh.tip = List.of("Swap " + r.name + " to another block", "Pick a block, or use the one in your hand");
					rect("mat:" + r.name, mh.x, mh.y, mh.w, mh.h);
				}
				if (r.item != net.minecraft.world.item.Items.AIR) {
					g.item(new ItemStack(r.item), rx + 11, y + 3);
				}
				int tx = rx + 31;
				int need = r.left;
				int st = r.stackSize();
				String right = r.missing() > 0 ? "missing " + n(r.missing()) : (need == 0 ? "done" : "have enough");
				int rc = r.missing() > 0 ? Ui.C_BAD : Ui.C_GOOD;
				g.text(font, right, rx + rw - 18 - font.width(right), y + 3, rc, false);
				g.text(font, clip(r.name, rw - 60 - font.width(right)), tx, y + 3, Ui.C_TEXT, false);
				String sub = "need " + n(need) + (need != r.total ? " of " + n(r.total) : "") + "  ·  have " + n(r.have)
					+ (r.missing() > 0 ? "  ·  " + Materials.breakdown(r.missing(), st) : "  ·  " + Materials.breakdown(need, st));
				g.text(font, clip(sub, rw - 40), tx, y + 13, Ui.C_SUB, false);
			}
			y += rowH;
		}
		return count * rowH + 4;
	}

	// ============================================================================================ swaps tab and picker
	private int drawSwapOptions(GuiGraphicsExtractor g, int top) {
		int bw = (rw - 20) / 2;
		bigButton(g, rx + 8, top, bw, 16, new Btn("swap_undo", () -> "Undo last swap", () -> {
			if (loaded() && pl().undoSwap()) {
				SchematicBuilderMod.afterSwapChange();
				SchematicBuilderMod.message("Took back the last swap", 0x4F8CFF);
				matsAge = 999;
			}
		}, ThemedScreen_loaded(), null, "Takes back the most recent swap (a family swap goes back together)"));
		bigButton(g, rx + 12 + bw, top, bw, 16, new Btn("swap_reset", () -> isArmed("reset") ? "Click again: reset all" : "Reset all swaps", () -> {
			if (loaded() && !pl().swaps.isEmpty() && confirm("reset")) {
				pl().resetSwaps();
				SchematicBuilderMod.afterSwapChange();
				SchematicBuilderMod.message("All swaps removed", 0x4F8CFF);
				matsAge = 999;
			}
		}, () -> loaded() && !pl().swaps.isEmpty(), null, "Removes every swap: the schematic is exactly as in the file again"));
		return top + 20;
	}

	private int drawSwaps(GuiGraphicsExtractor g, int top) {
		if (!loaded()) {
			g.text(font, "Load a schematic first (Files tab)", rx + 10, top + 4, Ui.C_SUB, false);
			return 20;
		}
		Placement p = pl();
		if (p.swaps.isEmpty()) {
			g.text(font, clip("No swaps yet. In Materials, click a block to build", rw - 20), rx + 10, top + 4, Ui.C_SUB, false);
			g.text(font, clip("with a different one. Or hold a block, look at a ghost", rw - 20), rx + 10, top + 15, Ui.C_SUB, false);
			g.text(font, clip("or red block and press the swap key.", rw - 20), rx + 10, top + 26, Ui.C_SUB, false);
			return 44;
		}
		int y = top - rightScroll;
		int rowH = 28;
		int i = 0;
		for (java.util.Map.Entry<Block, Block> e : new ArrayList<>(p.swaps.entrySet())) {
			Block from = e.getKey(), to = e.getValue();
			int cnt = p.s.blockCounts.getOrDefault(from, 0);
			visibleRows.add(BlockSwaps.name(from) + " -> " + BlockSwaps.name(to) + "|" + cnt);
			if (y + rowH >= top - 2 && y <= ry + rh) {
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, 0xFF1A1A24, Ui.C_CARD_BORDER);
				if (from.asItem() != net.minecraft.world.item.Items.AIR) {
					g.item(new ItemStack(from.asItem()), rx + 11, y + 4);
				}
				if (to.asItem() != net.minecraft.world.item.Items.AIR) {
					g.item(new ItemStack(to.asItem()), rx + 29, y + 4);
				}
				g.text(font, clip(BlockSwaps.name(from), rw - 132), rx + 50, y + 3, Ui.C_TEXT, false);
				g.text(font, clip("→ " + BlockSwaps.name(to) + "  ·  " + n(cnt), rw - 132), rx + 50, y + 14, Ui.C_SUB, false);
				bigButton(g, rx + rw - 22 - 56, y + 3, 54, 20, new Btn("swap_remove:" + i, () -> "Remove", () -> {
					if (pl().removeSwap(from)) {
						SchematicBuilderMod.afterSwapChange();
						SchematicBuilderMod.message("Removed the swap of " + BlockSwaps.name(from), 0x4F8CFF);
						matsAge = 999;
					}
				}, null, null, "Put " + BlockSwaps.name(from) + " back the way the file has it"));
			}
			y += rowH;
			i++;
		}
		return p.swaps.size() * rowH;
	}

	private int drawPickOptions(GuiGraphicsExtractor g, int top) {
		BuilderConfig c = BuilderConfig.get();
		Minecraft mc = Minecraft.getInstance();
		int bw = (rw - 24) / 3;
		bigButton(g, rx + 8, top, bw, 16, new Btn("pick_hand", () -> "Block in my hand", () -> {
			if (mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem bi && pickFrom != null) {
				finishPick(bi.getBlock());
			}
		}, () -> mc.player != null && mc.player.getMainHandItem().getItem() instanceof BlockItem, null, "Swap to the block you are holding"));
		bigButton(g, rx + 12 + bw, top, bw, 16, new Btn("pick_family", () -> "Whole family", () -> c.swapFamily = !c.swapFamily, null, () -> c.swapFamily,
			"On: also swap the stairs, slabs and walls of this material"));
		bigButton(g, rx + 16 + 2 * bw, top, bw, 16, new Btn("pick_cancel", () -> "Cancel", () -> {
			tab = Tab.MATERIALS;
			pickFrom = null;
			rightScroll = 0;
			matsAge = 999;
		}, null, null, null));
		String head = "Swap " + (pickFrom == null ? "?" : BlockSwaps.name(pickFrom)) + " to...  (type to search)";
		g.text(font, clip(head, rw - 24), rx + 10, top + 21, Ui.C_ACCENT, false);
		return top + 34;
	}

	private void finishPick(Block to) {
		if (pickFrom != null && SchematicBuilderMod.swapBlock(pickFrom, to, BuilderConfig.get().swapFamily)) {
			tab = Tab.SWAPS;
			pickFrom = null;
			search = "";
			if (searchBox != null) {
				searchBox.setValue("");
			}
			rightScroll = 0;
			matsAge = 999;
		}
	}

	private String pickKey = "";
	private List<Block> pickRes = new ArrayList<>();

	private int drawPick(GuiGraphicsExtractor g, int top) {
		if (!loaded() || pickFrom == null) {
			g.text(font, "Pick a block in the Materials tab first", rx + 10, top + 4, Ui.C_SUB, false);
			return 20;
		}
		String qq = q().replace('_', ' ');
		String key = qq + "|" + BlockSwaps.id(pickFrom);
		if (!key.equals(pickKey)) {
			pickKey = key;
			List<Block> res = new ArrayList<>();
			int[] rank = new int[BlockSwaps.pickList().size()];
			List<Integer> ranks = new ArrayList<>();
			for (Block b : BlockSwaps.pickList()) {
				if (b == pickFrom) {
					continue;
				}
				String nm = BlockSwaps.name(b).toLowerCase(Locale.ROOT);
				String pp = BlockSwaps.path(b).replace('_', ' ');
				int r;
				if (qq.isEmpty()) {
					r = 3;
				} else if (nm.equals(qq) || pp.equals(qq)) {
					r = 0;
				} else if (nm.startsWith(qq) || pp.startsWith(qq)) {
					r = 1;
				} else if (nm.contains(qq) || pp.contains(qq)) {
					r = 2;
				} else {
					continue;
				}
				res.add(b);
				ranks.add(r);
			}
			Integer[] order = new Integer[res.size()];
			for (int k = 0; k < order.length; k++) {
				order[k] = k;
			}
			java.util.Arrays.sort(order, java.util.Comparator.comparingInt(ranks::get));
			pickRes = new ArrayList<>();
			for (Integer k : order) {
				pickRes.add(res.get(k));
			}
			if (rank.length < 0) {
				return 0;
			}
		}
		int y = top - rightScroll;
		int rowH = 22;
		if (pickRes.isEmpty()) {
			g.text(font, clip("Nothing matches \"" + search + "\"", rw - 20), rx + 10, top + 4, Ui.C_SUB, false);
			return 20;
		}
		for (Block b : pickRes) {
			if (y + rowH >= top - 2 && y <= ry + rh) {
				if (visibleRows.size() < 40) {
					visibleRows.add(BlockSwaps.name(b));
				}
				Hit h = hit(rx + 8, y, rw - 22, rowH - 2);
				boolean hov = h != null && h.contains(mouseX, mouseY);
				Ui.rrb(g, rx + 8, y, rw - 22, rowH - 2, 4, hov ? 0xFF24243A : 0xFF1A1A24, Ui.C_CARD_BORDER);
				g.item(new ItemStack(b.asItem()), rx + 11, y + 1);
				g.text(font, clip(BlockSwaps.name(b), rw - 60), rx + 31, y + 6, Ui.C_TEXT, false);
				if (h != null) {
					h.left = () -> finishPick(b);
					h.tip = List.of("Swap " + BlockSwaps.name(pickFrom) + " to " + BlockSwaps.name(b), BuilderConfig.get().swapFamily ? "Stairs, slabs and walls follow" : "Only this block");
					rect("pick:" + BlockSwaps.path(b), h.x, h.y, h.w, h.h);
				}
			}
			y += rowH;
		}
		return pickRes.size() * rowH;
	}
}
