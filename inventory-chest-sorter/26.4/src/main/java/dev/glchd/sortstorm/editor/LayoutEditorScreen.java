package dev.glchd.sortstorm.editor;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.ItemCategory;
import dev.glchd.sortstorm.SlotRules;
import dev.glchd.sortstorm.SortStormConfig;
import dev.glchd.sortstorm.SortStormConfig.EnchantReq;
import dev.glchd.sortstorm.SortStormConfig.GearType;
import dev.glchd.sortstorm.SortStormConfig.Material;
import dev.glchd.sortstorm.SortStormConfig.PresetId;
import dev.glchd.sortstorm.SortStormConfig.SlotRule;
import dev.glchd.sortstorm.ui.Ui;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Full inventory layout editor: every slot (27 main, 9 hotbar, offhand, 4 armor) laid out like the vanilla
 * inventory. Each slot can hold a specific item, a gear type + material, or a group, plus wanted enchantments.
 * Edits are saved into the preset being edited (each preset keeps its own layout).
 */
public class LayoutEditorScreen extends Screen {
	private static final int CELL = 20;
	private static final int[] ARMOR = {39, 38, 37, 36};
	private static final GearType[] ARMOR_TYPES = {GearType.HELMET, GearType.CHESTPLATE, GearType.LEGGINGS, GearType.BOOTS};
	private static final Material[] ARMOR_MATS = {Material.ANY, Material.BEST, Material.LEATHER, Material.CHAINMAIL, Material.GOLD,
		Material.IRON, Material.COPPER, Material.DIAMOND, Material.NETHERITE};
	private static final Material[] TOOL_MATS = {Material.ANY, Material.BEST, Material.WOOD, Material.STONE, Material.COPPER,
		Material.GOLD, Material.IRON, Material.DIAMOND, Material.NETHERITE};

	public enum Tab {
		ITEM("Item"), TYPE("Type"), GROUP("Group"), ENCHANTS("Enchants");

		final String label;

		Tab(String label) {
			this.label = label;
		}
	}

	private static final class Hit {
		int x, y, w, h;
		@Nullable Runnable left;
		@Nullable Runnable right;
		@Nullable String tip;

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private final Map<String, int[]> named = new HashMap<>();
	private int selected = 0;
	private Tab tab = Tab.GROUP;
	private int px, py, pw, ph;
	private int mouseX, mouseY;

	public LayoutEditorScreen(@Nullable Screen parent) {
		super(Component.literal("Inventory layout"));
		this.parent = parent;
		pickTab();
	}

	private SortStormConfig cfg() {
		return SortStormConfig.get();
	}

	private SortStormConfig.PresetLayout layout() {
		return cfg().layout();
	}

	private void save() {
		SortStormConfig.save();
	}

	// ------------------------------------------------------------------ automation hooks (used by the game test)
	public void selectSlot(int inv) {
		selected = inv;
		pickTab();
	}

	public int selectedSlot() {
		return selected;
	}

	public Tab tab() {
		return tab;
	}

	/** Centre of a named control from the last frame ("slot:12", "tab:TYPE", "type:HELMET", "mat:IRON", "search", "add-ench", ...). */
	public int @Nullable [] control(String name) {
		return named.get(name);
	}

	// ------------------------------------------------------------------ layout
	@Override
	protected void init() {
		layoutPanel();
	}

	private void layoutPanel() {
		pw = Math.min(width - 10, 560);
		ph = Math.min(height - 10, 330);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
	}

	private void pickTab() {
		SlotRule r = layout().rule(selected);
		if (r == null) {
			tab = isArmor(selected) ? Tab.TYPE : Tab.ITEM;
		} else if (!r.item.isEmpty()) {
			tab = Tab.ITEM;
		} else if (r.type != null) {
			tab = Tab.TYPE;
		} else {
			tab = Tab.GROUP;
		}
	}

	private static boolean isArmor(int inv) {
		return inv >= 36 && inv <= 39;
	}

	public static String slotName(int inv) {
		if (inv < 9) {
			return "Hotbar " + (inv + 1);
		}
		if (inv < 36) {
			int i = inv - 9;
			return "Inventory row " + (i / 9 + 1) + ", slot " + (i % 9 + 1);
		}
		return switch (inv) {
			case 36 -> "Boots";
			case 37 -> "Leggings";
			case 38 -> "Chestplate";
			case 39 -> "Helmet";
			default -> "Offhand";
		};
	}

	/** Draws this screen as a backdrop for the pickers. */
	public void drawBehind(GuiGraphicsExtractor g, int w, int h, float a) {
		if (w != width || h != height) {
			this.width = w;
			this.height = h;
			layoutPanel();
		}
		drawAll(g, -1000, -1000);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, Ui.C_DIM);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		mouseX = mx;
		mouseY = my;
		drawAll(g, mx, my);
		Hit over = find(mx, my);
		if (over != null && over.tip != null) {
			g.nextStratum();
			int w = font.width(over.tip) + 8;
			int x = Math.max(2, Math.min(mx + 10, width - w - 4));
			int y = Math.min(my + 10, height - 18);
			Ui.rrb(g, x, y, w, 14, 4, 0xF0101018, 0xFF3A3A50);
			g.text(font, over.tip, x + 4, y + 3, 0xFFFFFFFF, false);
		}
	}

	private void drawAll(GuiGraphicsExtractor g, int mx, int my) {
		hits.clear();
		named.clear();
		SortStormConfig c = cfg();
		SortStormConfig.PresetLayout lay = layout();
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		g.text(font, Component.literal("Inventory layout").withStyle(ChatFormatting.BOLD), px + 16, py + 10, Ui.C_TEXT, false);

		// preset chips + close
		int cx = px + pw - 22;
		boolean closeHover = inside(mx, my, cx, py + 6, 14, 14);
		Ui.rr(g, cx, py + 6, 14, 14, 4, closeHover ? 0xFF5A2D35 : 0xFF23232F);
		g.text(font, "×", cx + 4, py + 9, closeHover ? 0xFFFF8080 : Ui.C_SUB, false);
		hit(cx, py + 6, 14, 14, this::onClose, null, "Close", "close");
		int tx = cx - 6;
		PresetId[] ids = PresetId.values();
		for (int i = ids.length - 1; i >= 0; i--) {
			PresetId id = ids[i];
			int tw = font.width(id.label) + 12;
			tx -= tw;
			chip(g, tx, py + 6, tw, 14, id.label, c.preset == id, mx, my, () -> {
				c.preset = id;
				save();
				pickTab();
			}, "Edit and use the " + id.label + " layout", "preset:" + id.name());
			tx -= 3;
		}
		g.fill(px + 8, py + 25, px + pw - 8, py + 26, 0xFF23232F);

		// ---- inventory grid, vanilla arrangement: armor column top-left, offhand beside the boots, 3x9 main, hotbar below
		int x0 = px + 12, y0 = py + 34;
		for (int i = 0; i < 4; i++) {
			drawSlot(g, ARMOR[i], x0, y0 + i * CELL, mx, my);
		}
		drawSlot(g, 40, x0 + 3 * CELL + 10, y0 + 3 * CELL, mx, my);
		g.text(font, "Offhand", x0 + 3 * CELL + 10 + CELL + 4, y0 + 3 * CELL + 6, Ui.C_SUB, false);
		int set = 0;
		for (SlotRule r : lay.slots) {
			if (r != null && !r.isEmpty()) {
				set++;
			}
		}
		g.text(font, c.preset.label + " layout", x0 + CELL + 10, y0 + 4, Ui.C_TEXT, false);
		g.text(font, set + (set == 1 ? " slot set" : " slots set"), x0 + CELL + 10, y0 + 16, Ui.C_SUB, false);
		int gx = x0;
		int gy = y0 + 4 * CELL + 8;
		for (int r = 0; r < 3; r++) {
			for (int col = 0; col < 9; col++) {
				drawSlot(g, 9 + r * 9 + col, gx + col * CELL, gy + r * CELL, mx, my);
			}
		}
		int hy = gy + 3 * CELL + 6;
		for (int col = 0; col < 9; col++) {
			drawSlot(g, col, gx + col * CELL, hy, mx, my);
			g.text(font, String.valueOf(col + 1), gx + col * CELL + 7, hy + CELL + 1, 0xFF6C6C84, false);
		}

		// left-side actions and help
		int ly = hy + CELL + 12;
		int lw = 9 * CELL - 1;
		button(g, x0, ly, (lw - 6) / 3, 16, "Clear slot", mx, my, () -> {
			lay.slots[selected] = null;
			save();
		}, "Remove the rule from " + slotName(selected), "clear-slot");
		button(g, x0 + (lw - 6) / 3 + 3, ly, (lw - 6) / 3, 16, "Clear all", mx, my, () -> {
			for (int i = 0; i < lay.slots.length; i++) {
				lay.slots[i] = null;
			}
			save();
		}, "Remove every slot rule in " + c.preset.label, "clear-all");
		button(g, x0 + 2 * ((lw - 6) / 3 + 3), ly, (lw - 6) / 3, 16, "Reset", mx, my, () -> {
			c.resetPreset(c.preset);
			save();
			pickTab();
		}, "Restore the factory layout of " + c.preset.label, "reset");
		int ty2 = ly + 24;
		for (String line : wrap("Click a slot, then choose what goes there. Right-click clears it. Organize (Numpad 7) puts the best match in each slot. Each preset keeps its own layout.", lw)) {
			g.text(font, line, x0, ty2, Ui.C_SUB, false);
			ty2 += 10;
		}

		// ---- rule editor
		int rx = x0 + lw + 14, ry = y0, rw = px + pw - 12 - rx, rh = py + ph - 22 - ry;
		Ui.rrb(g, rx, ry, rw, rh, 6, Ui.C_CARD, Ui.C_CARD_BORDER);
		SlotRule rule = lay.rule(selected);
		g.text(font, slotName(selected), rx + 8, ry + 7, Ui.C_ACCENT, false);
		String desc = SlotRules.describe(rule);
		g.text(font, clip(desc, rw - 40 - font.width(slotName(selected))), rx + rw - 8 - Math.min(font.width(desc), rw - 40 - font.width(slotName(selected))), ry + 7, rule == null ? Ui.C_SUB : Ui.C_TEXT, false);
		int ttx = rx + 8, tty = ry + 20;
		for (Tab t : Tab.values()) {
			if (t == Tab.GROUP && isArmor(selected)) {
				continue;
			}
			int tw = font.width(t.label) + 14;
			chip(g, ttx, tty, tw, 14, t.label, tab == t, mx, my, () -> tab = t, null, "tab:" + t.name());
			ttx += tw + 3;
		}
		int iy = tty + 22;
		int ix = rx + 8, iw = rw - 16;
		switch (tab) {
			case ITEM -> drawItemTab(g, ix, iy, iw, mx, my);
			case TYPE -> drawTypeTab(g, ix, iy, iw, mx, my);
			case GROUP -> drawGroupTab(g, ix, iy, iw, mx, my);
			case ENCHANTS -> drawEnchantTab(g, ix, iy, iw, mx, my);
		}

		// footer
		int fy = py + ph - 14;
		g.fill(px + 8, fy - 3, px + pw - 8, fy - 2, 0xFF23232F);
		g.text(font, "Editing " + c.preset.label + " · saved automatically · Esc back", px + 10, fy + 2, 0xFF6C6C84, false);
	}

	private void drawSlot(GuiGraphicsExtractor g, int inv, int x, int y, int mx, int my) {
		SlotRule r = layout().rule(inv);
		boolean sel = inv == selected;
		boolean hov = inside(mx, my, x, y, CELL - 1, CELL - 1);
		int fill = sel ? 0xFF22304A : hov ? 0xFF2B2B3B : Ui.C_CARD;
		int border = sel ? Ui.C_ACCENT : hov ? 0xFF4A4A62 : Ui.C_CARD_BORDER;
		Ui.rrb(g, x, y, CELL - 1, CELL - 1, 3, fill, border);
		if (r != null) {
			g.item(SlotRules.icon(r), x + 2, y + 2);
			if (!r.enchants.isEmpty()) {
				Ui.rr(g, x + 13, y + 1, 5, 5, 2, 0xFFB57CFF);
			}
		} else if (isArmor(inv) || inv == 40) {
			String ghost = switch (inv) {
				case 39 -> "H";
				case 38 -> "C";
				case 37 -> "L";
				case 36 -> "B";
				default -> "O";
			};
			g.text(font, ghost, x + 7, y + 6, 0xFF4A4A62, false);
		}
		hit(x, y, CELL - 1, CELL - 1, () -> {
			selected = inv;
			pickTab();
		}, () -> {
			layout().slots[inv] = null;
			save();
		}, slotName(inv) + ": " + SlotRules.describe(r), "slot:" + inv);
	}

	private void drawItemTab(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		SlotRule r = layout().rule(selected);
		Ui.rrb(g, x, y, w, 26, 5, 0xFF14141C, Ui.C_CARD_BORDER);
		if (r != null && !r.item.isEmpty()) {
			ItemStack icon = SlotRules.icon(r);
			g.item(icon, x + 5, y + 5);
			g.text(font, clip(icon.getHoverName().getString(), w - 34), x + 26, y + 5, Ui.C_TEXT, false);
			g.text(font, clip(r.item, w - 34), x + 26, y + 15, Ui.C_SUB, false);
		} else {
			g.text(font, "No specific item", x + 8, y + 9, Ui.C_SUB, false);
		}
		int by = y + 34;
		button(g, x, by, 100, 18, "Search items…", mx, my, this::openItemPicker, "Search every item and block", "search");
		button(g, x + 106, by, 90, 18, "Use held item", mx, my, () -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null && !mc.player.getMainHandItem().isEmpty()) {
				setItem(BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()).toString());
			}
		}, "Put the item in your hand in this slot", "held");
		int ty = by + 28;
		for (String line : wrap("A specific item wins over the type and group tabs. Enchantments from the Enchants tab still apply, so you can ask for a diamond sword with Sharpness V.", w)) {
			g.text(font, line, x, ty, Ui.C_SUB, false);
			ty += 10;
		}
	}

	public void openItemPicker() {
		Minecraft.getInstance().gui.setScreen(new ItemPickerScreen(this, slotName(selected).toLowerCase(java.util.Locale.ROOT),
			item -> setItem(BuiltInRegistries.ITEM.getKey(item).toString()),
			() -> {
				layout().slots[selected] = null;
				save();
			}));
	}

	public void openEnchantPicker() {
		SlotRule r = layout().ruleForEdit(selected);
		List<String> have = new ArrayList<>();
		for (EnchantReq q : r.enchants) {
			have.add(q.id);
		}
		Minecraft.getInstance().gui.setScreen(new EnchantPickerScreen(this, slotName(selected).toLowerCase(java.util.Locale.ROOT), have, (id, max) -> {
			SlotRule rr = layout().ruleForEdit(selected);
			rr.enchants.removeIf(e -> e.id.equals(id));
			rr.enchants.add(new EnchantReq(id, max));
			if (rr.isEmpty()) {
				// enchantments need something to apply to: default to "best" of the slot's natural type
				applyDefaultTarget(rr);
			}
			save();
			tab = Tab.ENCHANTS;
		}));
	}

	private void applyDefaultTarget(SlotRule rr) {
		if (isArmor(selected)) {
			rr.type = ARMOR_TYPES[39 - selected];
			rr.material = Material.BEST;
		} else {
			rr.category = ItemCategory.WEAPONS;
		}
	}

	private void setItem(String id) {
		SlotRule r = layout().ruleForEdit(selected);
		r.clearTarget();
		r.item = id;
		save();
		tab = Tab.ITEM;
	}

	private void drawTypeTab(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		SlotRule cur = layout().rule(selected);
		GearType[] types = isArmor(selected)
			? (selected == 38 ? new GearType[] {GearType.CHESTPLATE, GearType.ELYTRA} : new GearType[] {ARMOR_TYPES[39 - selected]})
			: GearType.values();
		g.text(font, "Type", x, y, Ui.C_TEXT, false);
		int cy = wrapChips(g, x, y + 11, w, types.length, i -> types[i].label, i -> cur != null && cur.item.isEmpty() && cur.type == types[i], i -> {
			SlotRule r = layout().ruleForEdit(selected);
			if (r.item.isEmpty() && r.type == types[i]) {
				r.type = null;
			} else {
				r.clearTarget();
				r.type = types[i];
				if (!hasMaterial(r.type)) {
					r.material = Material.ANY;
				}
			}
			save();
		}, i -> "type:" + types[i].name(), mx, my);
		if (cur != null && cur.type != null && cur.item.isEmpty() && hasMaterial(cur.type)) {
			Material[] mats = materialsFor(cur.type);
			g.text(font, "Material", x, cy + 6, Ui.C_TEXT, false);
			cy = wrapChips(g, x, cy + 17, w, mats.length, i -> mats[i].label, i -> cur.material == mats[i], i -> {
				cur.material = mats[i];
				save();
			}, i -> "mat:" + mats[i].name(), mx, my);
			String help = cur.material == Material.ANY ? "Any material: items with your enchantments win, then better material."
				: cur.material == Material.BEST ? "Best: the highest material you carry, then enchantments."
				: "Only " + cur.material.label.toLowerCase() + " counts.";
			g.text(font, clip(help, w), x, cy + 4, Ui.C_SUB, false);
			cy += 14;
		}
		if (isArmor(selected) && cur != null) {
			cy += 4;
			chip(g, x, cy, w, 14, cur.replaceBetter ? "Replace better armor: ON" : "Replace better armor: OFF", cur.replaceBetter, mx, my, () -> {
				cur.replaceBetter = !cur.replaceBetter;
				save();
			}, "Off: if what you wear is better than this rule, it stays on", "replace-better");
		} else if (cur == null) {
			g.text(font, clip("Pick a type, then a material.", w), x, cy + 6, Ui.C_SUB, false);
		}
	}

	private static boolean hasMaterial(GearType t) {
		return switch (t) {
			case HELMET, CHESTPLATE, LEGGINGS, BOOTS, SWORD, AXE, PICKAXE, SHOVEL, HOE, SPEAR -> true;
			default -> false;
		};
	}

	private static Material[] materialsFor(GearType t) {
		return switch (t) {
			case HELMET -> {
				Material[] m = java.util.Arrays.copyOf(ARMOR_MATS, ARMOR_MATS.length + 1);
				m[m.length - 1] = Material.TURTLE;
				yield m;
			}
			case CHESTPLATE, LEGGINGS, BOOTS -> ARMOR_MATS;
			default -> TOOL_MATS;
		};
	}

	private void drawGroupTab(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		SlotRule cur = layout().rule(selected);
		ItemCategory[] cats = java.util.Arrays.stream(ItemCategory.HOTBAR_OPTIONS).filter(cc -> cc != ItemCategory.NONE).toArray(ItemCategory[]::new);
		g.text(font, "Group", x, y, Ui.C_TEXT, false);
		int cy = wrapChips(g, x, y + 11, w, cats.length, i -> cats[i].label,
			i -> cur != null && cur.item.isEmpty() && cur.type == null && cur.category == cats[i], i -> {
				SlotRule r = layout().ruleForEdit(selected);
				r.clearTarget();
				r.category = cats[i];
				save();
			}, i -> "group:" + cats[i].name(), mx, my);
		g.text(font, clip("Best of the group goes here (best sword, any food, blocks...).", w), x, cy + 6, Ui.C_SUB, false);
	}

	private void drawEnchantTab(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		SlotRule cur = layout().rule(selected);
		List<EnchantReq> list = cur == null ? List.of() : cur.enchants;
		g.text(font, "Wanted enchantments", x, y, Ui.C_TEXT, false);
		int ry = y + 12;
		if (list.isEmpty()) {
			g.text(font, "None yet", x + 2, ry + 3, Ui.C_SUB, false);
			ry += 16;
		}
		for (EnchantReq q : new ArrayList<>(list)) {
			Ui.rrb(g, x, ry, w, 16, 4, 0xFF14141C, Ui.C_CARD_BORDER);
			g.text(font, clip(EnchantPickerScreen.nameOf(q.id), w - 90), x + 6, ry + 4, Ui.C_TEXT, false);
			int bx = x + w - 70;
			button(g, bx, ry + 1, 14, 14, "-", mx, my, () -> {
				q.level = Math.max(1, q.level - 1);
				save();
			}, "Lower the minimum level", "ench-minus:" + q.id);
			String lv = EnchantPickerScreen.roman(q.level) + "+";
			g.text(font, lv, bx + 16 + (22 - font.width(lv)) / 2, ry + 4, Ui.C_ACCENT, false);
			button(g, bx + 40, ry + 1, 14, 14, "+", mx, my, () -> {
				q.level = Math.min(EnchantPickerScreen.maxOf(q.id), q.level + 1);
				save();
			}, "Raise the minimum level", "ench-plus:" + q.id);
			button(g, bx + 56, ry + 1, 14, 14, "×", mx, my, () -> {
				cur.enchants.remove(q);
				save();
			}, "Remove", "ench-remove:" + q.id);
			ry += 18;
		}
		button(g, x, ry + 2, 130, 18, "+ Add enchantment…", mx, my, this::openEnchantPicker, "Search every enchantment", "add-ench");
		if (cur != null && !cur.enchants.isEmpty()) {
			chip(g, x + 136, ry + 2, w - 136, 18, cur.requireEnchants ? "Required" : "Preferred", cur.requireEnchants, mx, my, () -> {
				cur.requireEnchants = !cur.requireEnchants;
				save();
			}, cur.requireEnchants ? "Only items with all of these go here" : "Items with these win; others still fill the slot", "require");
		}
		int ty = ry + 28;
		for (String line : wrap("Items that have every listed enchantment at the minimum level are picked first, then better material and more enchantments.", w)) {
			g.text(font, line, x, ty, Ui.C_SUB, false);
			ty += 10;
		}
	}

	// ------------------------------------------------------------------ small widgets
	private interface IntStr {
		String get(int i);
	}

	private interface IntBool {
		boolean get(int i);
	}

	private interface IntRun {
		void run(int i);
	}

	private int wrapChips(GuiGraphicsExtractor g, int x, int y, int w, int n, IntStr label, IntBool sel, IntRun click, IntStr name, int mx, int my) {
		int cx = x, cy = y;
		for (int i = 0; i < n; i++) {
			String lab = label.get(i);
			int cw = font.width(lab) + 10;
			if (cx + cw > x + w) {
				cx = x;
				cy += 17;
			}
			final int idx = i;
			chip(g, cx, cy, cw, 14, lab, sel.get(i), mx, my, () -> click.run(idx), null, name.get(i));
			cx += cw + 3;
		}
		return cy + 14;
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean sel, int mx, int my, Runnable onClick, @Nullable String tip, String name) {
		boolean hov = inside(mx, my, x, y, w, h);
		Ui.rrb(g, x, y, w, h, 4, sel ? Ui.C_ACCENT : (hov ? 0xFF2B2B3B : 0xFF1E1E2A), sel ? 0xFF7FAAFF : (hov ? 0xFF4A4A62 : Ui.C_CARD_BORDER));
		String t = clip(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, sel || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
		hit(x, y, w, h, onClick, null, tip, name);
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my, Runnable onClick, @Nullable String tip, String name) {
		boolean hov = inside(mx, my, x, y, w, h);
		Ui.rrb(g, x, y, w, h, 4, hov ? 0xFF2B2B3B : 0xFF1E1E2A, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String t = clip(label, w - 4);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, Ui.C_TEXT, false);
		hit(x, y, w, h, onClick, null, tip, name);
	}

	private void hit(int x, int y, int w, int h, @Nullable Runnable left, @Nullable Runnable right, @Nullable String tip, String name) {
		Hit hh = new Hit();
		hh.x = x;
		hh.y = y;
		hh.w = w;
		hh.h = h;
		hh.left = left;
		hh.right = right;
		hh.tip = tip;
		hits.add(hh);
		named.put(name, new int[] {x + w / 2, y + h / 2});
	}

	private @Nullable Hit find(double mx, double my) {
		for (int i = hits.size() - 1; i >= 0; i--) {
			if (hits.get(i).contains(mx, my)) {
				return hits.get(i);
			}
		}
		return null;
	}

	private String clip(String s, int maxW) {
		if (maxW <= 0) {
			return "";
		}
		if (font.width(s) <= maxW) {
			return s;
		}
		while (s.length() > 1 && font.width(s + "…") > maxW) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}

	private List<String> wrap(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (font.width(test) > maxW && !line.isEmpty()) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (!line.isEmpty()) {
			out.add(line.toString());
		}
		return out;
	}

	private static boolean inside(double x, double y, int rx, int ry, int rw, int rh) {
		return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Hit h = find(event.x(), event.y());
		if (h != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && h.left != null) {
				h.left.run();
			} else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && h.right != null) {
				h.right.run();
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		save();
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
