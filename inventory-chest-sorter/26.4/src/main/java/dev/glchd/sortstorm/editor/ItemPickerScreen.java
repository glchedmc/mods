package dev.glchd.sortstorm.editor;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.ItemCategory;
import dev.glchd.sortstorm.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Dark searchable item picker. Same look and layout as Mannequin Maker's item picker
 * (search bar, category chips, 9-column grid of 20px cells, bottom buttons).
 */
public class ItemPickerScreen extends Screen {
	private static final int COLS = 9;
	private static final int CELL = 20;

	public enum Category {
		ALL("All"),
		COMBAT("Combat"),
		ARMOR("Armor"),
		TOOLS("Tools"),
		BLOCKS("Blocks"),
		FOOD("Food"),
		MISC("Misc");

		public final String label;

		Category(String label) {
			this.label = label;
		}
	}

	private record Entry(Item item, ItemStack stack, String name, String path, Category category) {
	}

	private static @Nullable List<Entry> ALL;

	private final @Nullable Screen parent;
	private final String what;
	private final Consumer<Item> onPick;
	private final @Nullable Runnable onClear;
	private final List<Entry> shown = new ArrayList<>();
	private Category category = Category.ALL;
	private String query = "";
	private EditBox search;
	private int scroll;
	private int px, py, pw, ph;
	private int gridX, gridY, gridW, gridH;

	public ItemPickerScreen(@Nullable Screen parent, String what, Consumer<Item> onPick, @Nullable Runnable onClear) {
		super(Component.literal("Pick item"));
		this.parent = parent;
		this.what = what;
		this.onPick = onPick;
		this.onClear = onClear;
		filter();
	}

	private static List<Entry> all() {
		if (ALL == null) {
			List<Entry> list = new ArrayList<>();
			for (Item item : BuiltInRegistries.ITEM) {
				if (item == Items.AIR) {
					continue;
				}
				ItemStack stack = new ItemStack(item);
				Identifier id = BuiltInRegistries.ITEM.getKey(item);
				list.add(new Entry(item, stack, stack.getHoverName().getString().toLowerCase(Locale.ROOT),
					id == null ? "" : id.getPath(), categoryOf(item, stack)));
			}
			ALL = list;
		}
		return ALL;
	}

	public static Category categoryOf(Item item, ItemStack stack) {
		if (item instanceof BlockItem) {
			return Category.BLOCKS;
		}
		if (stack.has(DataComponents.FOOD)) {
			return Category.FOOD;
		}
		if (ItemCategory.isArmor(stack) && item != Items.SHIELD) {
			return Category.ARMOR;
		}
		String path = item.builtInRegistryHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (item == Items.SHIELD || item == Items.TOTEM_OF_UNDYING || item == Items.BOW || item == Items.CROSSBOW
			|| item == Items.TRIDENT || item == Items.MACE || path.contains("sword") || path.endsWith("_axe") || path.endsWith("_spear")) {
			return Category.COMBAT;
		}
		if (path.contains("pickaxe") || path.contains("shovel") || path.contains("hoe")
			|| item == Items.SHEARS || item == Items.FLINT_AND_STEEL || item == Items.FISHING_ROD
			|| item == Items.BRUSH || path.contains("hammer")) {
			return Category.TOOLS;
		}
		return Category.MISC;
	}

	@Override
	protected void init() {
		pw = Math.min(width - 10, 420);
		ph = Math.min(height - 10, 300);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		search = new EditBox(font, 0, 0, 100, 10, Component.literal("Search"));
		search.setBordered(false);
		search.setMaxLength(64);
		search.setHint(Component.literal("Search items").withStyle(ChatFormatting.DARK_GRAY));
		search.setValue(query);
		search.setResponder(v -> {
			query = v;
			scroll = 0;
			filter();
		});
		addRenderableWidget(search);
		setFocused(search);
		search.setFocused(true);
	}

	private void filter() {
		shown.clear();
		String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
		for (Entry e : all()) {
			if (category != Category.ALL && e.category != category) {
				continue;
			}
			if (!q.isEmpty() && !e.name.contains(q) && !e.path.contains(q)) {
				continue;
			}
			shown.add(e);
		}
	}

	// ---- test / automation hooks
	public int shownCount() {
		return shown.size();
	}

	public @Nullable Item shownItem(int index) {
		return index >= 0 && index < shown.size() ? shown.get(index).item : null;
	}

	public String query() {
		return query;
	}

	/** GUI position of the center of grid cell {@code index} (first visible row = scroll 0). */
	public int[] cellCenter(int index) {
		int col = index % COLS;
		int row = index / COLS - scroll;
		return new int[] {gridX + col * CELL + CELL / 2, gridY + row * CELL + CELL / 2};
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		if (parent instanceof LayoutEditorScreen editor) {
			// keep the layout editor visible behind the picker
			editor.drawBehind(g, width, height, a);
			g.nextStratum();
		}
		g.fill(0, 0, width, height, Ui.C_DIM);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		g.text(font, "Pick " + what, px + 14, py + 10, Ui.C_TEXT, false);
		g.text(font, "Esc back", px + pw - 14 - font.width("Esc back"), py + 10, Ui.C_SUB, false);

		int fx = px + 12, fy = py + 24, fw = pw - 24;
		Ui.rrb(g, fx, fy, fw, 16, 5, 0xFF14141C, search.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		search.setX(fx + 5);
		search.setY(fy + 4);
		search.setWidth(fw - 10);

		int tx = px + 12, ty = py + 46;
		for (Category cat : Category.values()) {
			int tw = font.width(cat.label) + 10;
			boolean sel = cat == category;
			boolean hov = inside(mx, my, tx, ty, tw, 14);
			Ui.rrb(g, tx, ty, tw, 14, 4, sel ? Ui.C_ACCENT : (hov ? 0xFF2B2B3B : 0xFF1E1E2A),
				sel ? 0xFF7FAAFF : Ui.C_CARD_BORDER);
			g.text(font, cat.label, tx + 5, ty + 3, sel || hov ? 0xFFFFFFFF : Ui.C_TEXT, false);
			tx += tw + 4;
		}

		gridX = px + 12;
		gridY = py + 66;
		gridW = COLS * CELL;
		gridH = ph - 66 - 40;
		int rowsVisible = Math.max(1, gridH / CELL);
		int totalRows = (shown.size() + COLS - 1) / COLS;
		int maxScroll = Math.max(0, totalRows - rowsVisible);
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		Entry hovered = null;
		g.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
		int i = scroll * COLS;
		for (int row = 0; row < rowsVisible + 1 && i < shown.size(); row++) {
			for (int col = 0; col < COLS && i < shown.size(); col++, i++) {
				int x = gridX + col * CELL;
				int y = gridY + row * CELL;
				Entry e = shown.get(i);
				boolean hov = inside(mx, my, x, y, CELL - 1, CELL - 1) && my < gridY + gridH;
				if (hov) {
					hovered = e;
				}
				Ui.rrb(g, x, y, CELL - 1, CELL - 1, 3, hov ? 0xFF2B2B3B : Ui.C_CARD, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				g.item(e.stack, x + 2, y + 2);
			}
		}
		g.disableScissor();
		if (totalRows > rowsVisible) {
			int sx = gridX + gridW + 4;
			Ui.rr(g, sx, gridY, 3, gridH, 1, 0xFF1D1D28);
			int bh = Math.max(14, gridH * rowsVisible / totalRows);
			int by = gridY + (int) ((long) (gridH - bh) * scroll / Math.max(1, maxScroll));
			Ui.rr(g, sx, by, 3, bh, 1, 0xFF5A5A72);
		}

		// details of the hovered item, to the right of the grid
		int dx = gridX + gridW + 14, dw = px + pw - 12 - dx;
		if (hovered != null && dw > 40) {
			Ui.rrb(g, dx, gridY, dw, 44, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.item(hovered.stack, dx + 6, gridY + 6);
			g.text(font, clip(hovered.stack.getHoverName().getString(), dw - 32), dx + 26, gridY + 10, Ui.C_TEXT, false);
			g.text(font, clip(hovered.path, dw - 12), dx + 6, gridY + 28, Ui.C_SUB, false);
		} else if (dw > 40) {
			g.text(font, clip("Click an item to put it", dw), dx, gridY + 4, Ui.C_SUB, false);
			g.text(font, clip("in this slot.", dw), dx, gridY + 14, Ui.C_SUB, false);
		}

		int by = py + ph - 28;
		drawBtn(g, px + 12, by, 90, 18, "Use held item", mx, my);
		if (onClear != null) {
			drawBtn(g, px + 108, by, 70, 18, "Clear slot", mx, my);
		}
		g.text(font, shown.size() + " items", px + pw - 14 - font.width(shown.size() + " items"), by + 5, Ui.C_SUB, false);
		super.extractRenderState(g);
	}

	private String clip(String s, int maxW) {
		if (font.width(s) <= maxW) {
			return s;
		}
		while (s.length() > 1 && font.width(s + "…") > maxW) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}

	private void drawBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my) {
		boolean hov = inside(mx, my, x, y, w, h);
		Ui.rrb(g, x, y, w, h, 4, hov ? 0xFF2B2B3B : 0xFF1E1E2A, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String t = clip(label, w - 6);
		g.text(font, t, x + (w - font.width(t)) / 2, y + 5, Ui.C_TEXT, false);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int) event.x();
		int my = (int) event.y();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		int tx = px + 12, ty = py + 46;
		for (Category cat : Category.values()) {
			int tw = font.width(cat.label) + 10;
			if (inside(mx, my, tx, ty, tw, 14)) {
				category = cat;
				scroll = 0;
				filter();
				return true;
			}
			tx += tw + 4;
		}
		if (inside(mx, my, gridX, gridY, gridW, gridH)) {
			int col = (mx - gridX) / CELL;
			int row = (my - gridY) / CELL;
			int idx = (scroll + row) * COLS + col;
			if (col >= 0 && col < COLS && idx >= 0 && idx < shown.size()) {
				pick(shown.get(idx).item);
				return true;
			}
		}
		int by = py + ph - 28;
		if (inside(mx, my, px + 12, by, 90, 18)) {
			if (minecraft != null && minecraft.player != null && !minecraft.player.getMainHandItem().isEmpty()) {
				pick(minecraft.player.getMainHandItem().getItem());
			}
			return true;
		}
		if (onClear != null && inside(mx, my, px + 108, by, 70, 18)) {
			onClear.run();
			onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (inside(x, y, gridX, gridY, gridW, gridH) || inside(x, y, px, py, pw, ph)) {
			scroll -= (int) Math.signum(scrollY);
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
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
	public void onClose() {
		net.minecraft.client.Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private void pick(Item item) {
		onPick.accept(item);
		onClose();
	}

	private static boolean inside(double x, double y, int rx, int ry, int rw, int rh) {
		return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
	}
}
