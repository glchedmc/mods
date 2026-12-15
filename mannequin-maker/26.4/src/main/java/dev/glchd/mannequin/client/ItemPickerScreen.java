package dev.glchd.mannequin.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mannequin.Gear;
import dev.glchd.mannequin.Loadout;
import dev.glchd.mannequin.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Dark searchable item picker for one equipment slot. */
public class ItemPickerScreen extends Screen {
	private static final int COLS = 9;
	private static final int CELL = 20;

	private final MannequinScreen parent;
	private final EquipmentSlot slot;
	private final Loadout loadout;
	private final List<Item> all = new ArrayList<>();
	private final List<Item> shown = new ArrayList<>();
	private Gear.Category category = Gear.Category.ALL;
	private String query = "";
	private boolean maxEnchants = true;
	private EditBox search;
	private int scroll;
	private int px, py, pw, ph;
	private int gridX, gridY, gridW, gridH;
	private int mouseX, mouseY;

	public ItemPickerScreen(MannequinScreen parent, EquipmentSlot slot, Loadout loadout) {
		super(Component.literal("Pick item"));
		this.parent = parent;
		this.slot = slot;
		this.loadout = loadout;
		for (Item item : BuiltInRegistries.ITEM) {
			if (item != Items.AIR) {
				all.add(item);
			}
		}
		filter();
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
		for (Item item : all) {
			if (!Gear.inCategory(item, category)) {
				continue;
			}
			if (!q.isEmpty()) {
				String name = new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT);
				Identifier id = BuiltInRegistries.ITEM.getKey(item);
				String path = id == null ? "" : id.getPath();
				if (!name.contains(q) && !path.contains(q)) {
					continue;
				}
			}
			shown.add(item);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, Ui.C_DIM);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		this.mouseX = mx;
		this.mouseY = my;
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		g.text(font, "Pick " + slotLabel(slot), px + 14, py + 10, Ui.C_TEXT, false);
		g.text(font, "Esc back", px + pw - 14 - font.width("Esc back"), py + 10, Ui.C_SUB, false);

		int fx = px + 12, fy = py + 24, fw = pw - 24;
		Ui.rrb(g, fx, fy, fw, 16, 5, 0xFF14141C, search.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		search.setX(fx + 5);
		search.setY(fy + 4);
		search.setWidth(fw - 10);

		int tx = px + 12, ty = py + 46;
		for (Gear.Category cat : Gear.Category.values()) {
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

		g.enableScissor(gridX, gridY, gridX + gridW, gridY + gridH);
		int i = scroll * COLS;
		for (int row = 0; row < rowsVisible + 1 && i < shown.size(); row++) {
			for (int col = 0; col < COLS && i < shown.size(); col++, i++) {
				int x = gridX + col * CELL;
				int y = gridY + row * CELL;
				ItemStack stack = new ItemStack(shown.get(i));
				boolean hov = inside(mx, my, x, y, CELL - 1, CELL - 1);
				Ui.rrb(g, x, y, CELL - 1, CELL - 1, 3, hov ? 0xFF2B2B3B : Ui.C_CARD, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				g.item(stack, x + 2, y + 2);
			}
		}
		g.disableScissor();

		int by = py + ph - 28;
		drawBtn(g, px + 12, by, 90, 18, "Use held item", mx, my);
		drawBtn(g, px + 108, by, 90, 18, maxEnchants ? "Max enchants ON" : "Max enchants OFF", mx, my);
		drawBtn(g, px + 204, by, 70, 18, "Clear slot", mx, my);
		g.text(font, shown.size() + " items", px + pw - 14 - font.width(shown.size() + " items"), by + 5, Ui.C_SUB, false);
		super.extractRenderState(g);
	}

	private void drawBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my) {
		boolean hov = inside(mx, my, x, y, w, h);
		Ui.rrb(g, x, y, w, h, 4, hov ? 0xFF2B2B3B : 0xFF1E1E2A, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String t = label;
		if (font.width(t) > w - 6) {
			t = t.substring(0, Math.max(1, t.length() - 3)) + "…";
			while (font.width(t) > w - 6 && t.length() > 2) {
				t = t.substring(0, t.length() - 2) + "…";
			}
		}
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
		for (Gear.Category cat : Gear.Category.values()) {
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
				pick(new ItemStack(shown.get(idx)));
				return true;
			}
		}
		int by = py + ph - 28;
		if (inside(mx, my, px + 12, by, 90, 18)) {
			if (minecraft != null && minecraft.player != null && !minecraft.player.getMainHandItem().isEmpty()) {
				pick(minecraft.player.getMainHandItem().copy());
			}
			return true;
		}
		if (inside(mx, my, px + 108, by, 90, 18)) {
			maxEnchants = !maxEnchants;
			return true;
		}
		if (inside(mx, my, px + 204, by, 70, 18)) {
			loadout.set(slot, ItemStack.EMPTY);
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

	private void pick(ItemStack stack) {
		if (maxEnchants && minecraft != null && minecraft.level != null) {
			Gear.applyMaxEnchants(stack, minecraft.level.registryAccess());
		}
		loadout.set(slot, stack);
		if (stack.is(Items.TOTEM_OF_UNDYING) && loadout.totemStock < 1) {
			loadout.totemStock = 8;
		}
		onClose();
	}

	private static boolean inside(double x, double y, int rx, int ry, int rw, int rh) {
		return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
	}

	private static String slotLabel(EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> "helmet";
			case CHEST -> "chest";
			case LEGS -> "legs";
			case FEET -> "boots";
			case MAINHAND -> "main hand";
			case OFFHAND -> "offhand";
			default -> slot.getSerializedName();
		};
	}
}
