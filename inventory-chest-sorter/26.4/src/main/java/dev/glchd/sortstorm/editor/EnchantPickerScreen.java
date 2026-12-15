package dev.glchd.sortstorm.editor;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.sortstorm.ui.Ui;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/** Searchable enchantment list in the same style as the item picker. */
public class EnchantPickerScreen extends Screen {
	private static final int ROW = 18;

	public record Ench(String id, String name, int maxLevel) {
	}

	private final @Nullable Screen parent;
	private final String what;
	private final BiConsumer<String, Integer> onPick;
	private final List<Ench> all;
	private final List<Ench> shown = new ArrayList<>();
	private final List<String> already;
	private String query = "";
	private EditBox search;
	private int scroll;
	private int px, py, pw, ph;
	private int listX, listY, listW, listH;
	private static final ItemStack BOOK = new ItemStack(Items.ENCHANTED_BOOK);

	public EnchantPickerScreen(@Nullable Screen parent, String what, List<String> already, BiConsumer<String, Integer> onPick) {
		super(Component.literal("Pick enchantment"));
		this.parent = parent;
		this.what = what;
		this.onPick = onPick;
		this.already = already;
		this.all = available();
		filter();
	}

	/** Every enchantment from the world's registry, or the vanilla list when no world is loaded. */
	public static List<Ench> available() {
		List<Ench> out = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			Registry<Enchantment> reg = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
			for (Holder.Reference<Enchantment> h : reg.listElements().toList()) {
				out.add(new Ench(h.key().identifier().toString(), h.value().description().getString(), h.value().getMaxLevel()));
			}
		} else {
			for (Field f : Enchantments.class.getFields()) {
				if (Modifier.isStatic(f.getModifiers()) && f.getType() == ResourceKey.class) {
					try {
						ResourceKey<?> k = (ResourceKey<?>) f.get(null);
						out.add(new Ench(k.identifier().toString(), pretty(k.identifier().getPath()), 5));
					} catch (Exception ignored) {
					}
				}
			}
		}
		out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return out;
	}

	public static String nameOf(String id) {
		for (Ench e : available()) {
			if (e.id.equals(id)) {
				return e.name;
			}
		}
		int c = id.indexOf(':');
		return pretty(c >= 0 ? id.substring(c + 1) : id);
	}

	public static int maxOf(String id) {
		for (Ench e : available()) {
			if (e.id.equals(id)) {
				return e.maxLevel;
			}
		}
		return 5;
	}

	public static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	private static String pretty(String path) {
		StringBuilder b = new StringBuilder();
		for (String w : path.split("_")) {
			if (!w.isEmpty()) {
				b.append(b.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
			}
		}
		return b.toString();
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
		search.setHint(Component.literal("Search enchantments").withStyle(ChatFormatting.DARK_GRAY));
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
		String q = query.trim().toLowerCase(Locale.ROOT);
		for (Ench e : all) {
			if (q.isEmpty() || e.name.toLowerCase(Locale.ROOT).contains(q) || e.id.contains(q)) {
				shown.add(e);
			}
		}
	}

	public int shownCount() {
		return shown.size();
	}

	public @Nullable String shownId(int i) {
		return i >= 0 && i < shown.size() ? shown.get(i).id : null;
	}

	public int[] rowCenter(int index) {
		return new int[] {listX + listW / 2, listY + (index - scroll) * ROW + ROW / 2};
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
		g.text(font, "Add enchantment for " + what, px + 14, py + 10, Ui.C_TEXT, false);
		g.text(font, "Esc back", px + pw - 14 - font.width("Esc back"), py + 10, Ui.C_SUB, false);
		int fx = px + 12, fy = py + 24, fw = pw - 24;
		Ui.rrb(g, fx, fy, fw, 16, 5, 0xFF14141C, search.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		search.setX(fx + 5);
		search.setY(fy + 4);
		search.setWidth(fw - 10);

		listX = px + 12;
		listY = py + 46;
		listW = pw - 24 - 8;
		listH = ph - 46 - 34;
		int visible = Math.max(1, listH / ROW);
		int maxScroll = Math.max(0, shown.size() - visible);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		g.enableScissor(listX, listY, listX + listW, listY + listH);
		for (int r = 0; r <= visible; r++) {
			int i = scroll + r;
			if (i >= shown.size()) {
				break;
			}
			Ench e = shown.get(i);
			int y = listY + r * ROW;
			boolean hov = inside(mx, my, listX, y, listW, ROW - 1) && my < listY + listH;
			boolean have = already.contains(e.id);
			Ui.rrb(g, listX, y, listW, ROW - 1, 3, hov ? 0xFF2B2B3B : Ui.C_CARD, hov ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			g.item(BOOK, listX + 1, y);
			g.text(font, e.name, listX + 22, y + 5, have ? Ui.C_GOOD : Ui.C_TEXT, false);
			String right = (have ? "added · " : "") + "max " + roman(e.maxLevel);
			g.text(font, right, listX + listW - 6 - font.width(right), y + 5, Ui.C_SUB, false);
		}
		g.disableScissor();
		if (shown.size() > visible) {
			int sx = listX + listW + 4;
			Ui.rr(g, sx, listY, 3, listH, 1, 0xFF1D1D28);
			int bh = Math.max(14, listH * visible / shown.size());
			int by = listY + (int) ((long) (listH - bh) * scroll / Math.max(1, maxScroll));
			Ui.rr(g, sx, by, 3, bh, 1, 0xFF5A5A72);
		}
		String count = shown.size() + " enchantments";
		g.text(font, "Click to add it at max level, then set the minimum level", px + 14, py + ph - 20, Ui.C_SUB, false);
		g.text(font, count, px + pw - 14 - font.width(count), py + ph - 20, Ui.C_SUB, false);
		super.extractRenderState(g);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int) event.x();
		int my = (int) event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inside(mx, my, listX, listY, listW, listH)) {
			int i = scroll + (my - listY) / ROW;
			if (i >= 0 && i < shown.size()) {
				Ench e = shown.get(i);
				onPick.accept(e.id, e.maxLevel);
				onClose();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll -= (int) Math.signum(scrollY);
		return true;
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
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static boolean inside(double x, double y, int rx, int ry, int rw, int rh) {
		return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
	}
}
