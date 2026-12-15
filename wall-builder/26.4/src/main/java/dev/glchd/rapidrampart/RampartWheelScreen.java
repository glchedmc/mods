package dev.glchd.rapidrampart;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.rapidrampart.ui.Ui;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Hold-to-open radial wheel (Effortless Building style): a ring with one segment per preset.
 * Move the mouse to highlight one and release the key to pick it; scroll cycles; the buttons
 * under the ring set the axis lock and the height of the highlighted preset.
 */
public class RampartWheelScreen extends Screen {
	private static final int R_OUT = 96;
	private static final int R_IN = 42;
	private final boolean stayOpen;
	private int mx, my;
	private int hovered = -1;
	private int cx, cy;
	private int[][] chipBoxes = new int[0][];
	private Runnable[] chipActions = new Runnable[0];

	public RampartWheelScreen(boolean stayOpen) {
		super(Component.literal("Wall Builder wheel"));
		this.stayOpen = stayOpen;
	}

	public static Item icon(Preset p) {
		return switch (p.shape) {
			case Preset.WALL -> Items.STONE_BRICKS;
			case Preset.LINE -> Items.END_ROD;
			case Preset.BRIDGE -> Items.OAK_PLANKS;
			case Preset.FLOOR -> Items.SMOOTH_STONE_SLAB;
			case Preset.PILLAR -> Items.QUARTZ_PILLAR;
			case Preset.BOX -> Items.BRICKS;
			case Preset.STAIRS -> Items.OAK_STAIRS;
			case Preset.PANIC -> Items.OBSIDIAN;
			default -> Items.NAME_TAG;
		};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		cx = width / 2;
		cy = height / 2 - 14;
		clearActionBar();
	}

	/** the vanilla action bar sits right under the axis chips; hide it while the wheel is open */
	private void clearActionBar() {
		if (minecraft != null) minecraft.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.empty(), false);
	}

	private List<Preset> presets() {
		return RampartConfig.get().presets;
	}

	private int segmentAt(double x, double y) {
		double dx = x - cx, dy = y - cy;
		double d = Math.sqrt(dx * dx + dy * dy);
		int n = presets().size();
		if (d < R_IN || d > R_OUT + 24 || n == 0) {
			return -1;
		}
		double ang = Math.toDegrees(Math.atan2(dy, dx)) + 90.0; // 0 = top, clockwise
		ang = ((ang % 360) + 360) % 360;
		double seg = 360.0 / n;
		return (int) Math.floor(((ang + seg / 2) % 360) / seg);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, 0x55000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		mx = mouseX;
		my = mouseY;
		hovered = segmentAt(mouseX, mouseY);
		RampartConfig cfg = RampartConfig.get();
		List<Preset> list = presets();
		int n = list.size();
		double seg = 360.0 / Math.max(1, n);
		// ring, drawn as small cells in polar order
		for (int r = R_IN; r <= R_OUT; r += 2) {
			int steps = (int) (2 * Math.PI * r / 2.0);
			for (int s = 0; s < steps; s++) {
				double ang = 360.0 * s / steps;
				int idx = (int) Math.floor(((ang + seg / 2) % 360) / seg);
				double within = ((ang + seg / 2) % 360) - idx * seg;
				boolean gap = n > 1 && (within < 1.2 * 40.0 / r || within > seg - 1.2 * 40.0 / r);
				if (gap) {
					continue;
				}
				int col;
				if (idx == hovered) {
					col = 0xE0305CB0;
				} else if (idx == cfg.activePreset) {
					col = 0xD0233050;
				} else {
					col = 0xD0101016;
				}
				if (r >= R_OUT - 1 || r <= R_IN + 1) {
					col = idx == hovered ? 0xFF4F8CFF : 0xFF2E2E3E;
				}
				double rad = Math.toRadians(ang - 90.0);
				int x = cx + (int) Math.round(Math.cos(rad) * r);
				int y = cy + (int) Math.round(Math.sin(rad) * r);
				g.fill(x, y, x + 2, y + 2, col);
			}
		}
		// icons and names
		for (int i = 0; i < n; i++) {
			Preset p = list.get(i);
			double rad = Math.toRadians(i * seg - 90.0);
			int ix = cx + (int) Math.round(Math.cos(rad) * (R_IN + R_OUT) / 2.0);
			int iy = cy + (int) Math.round(Math.sin(rad) * (R_IN + R_OUT) / 2.0);
			g.item(new ItemStack(icon(p)), ix - 8, iy - 12);
			String name = p.name;
			float sc = 0.6f;
			int maxW = (int) (Math.max(40, 2 * Math.PI * ((R_IN + R_OUT) / 2.0) / Math.max(1, n) - 4) / sc);
			while (name.length() > 3 && font.width(name) > maxW) {
				name = name.substring(0, name.length() - 1);
			}
			if (!name.equals(p.name)) {
				name = name.substring(0, name.length() - 1) + "…";
			}
			g.pose().pushMatrix();
			g.pose().translate(ix, iy + 6);
			g.pose().scale(sc, sc);
			int col = i == hovered ? 0xFFFFFFFF : (i == cfg.activePreset ? 0xFFF4C14D : Ui.C_TEXT);
			g.text(font, name, -font.width(name) / 2, 0, col, true);
			g.pose().popMatrix();
		}
		// centre: what would be picked
		Preset show = hovered >= 0 && hovered < n ? list.get(hovered) : cfg.active();
		g.centeredText(font, show.name, cx, cy - 12, hovered >= 0 ? 0xFFFFFFFF : 0xFFF4C14D);
		String detail = show.shapeName() + (show.shape == Preset.PANIC ? "" : "  h" + (show.height == 0 ? "→B" : String.valueOf(show.height)) + (show.thickness > 1 ? " w" + show.thickness : ""));
		g.centeredText(font, detail, cx, cy - 1, Ui.C_SUB);
		g.centeredText(font, "axis " + Shapes.AXIS_NAMES[cfg.axisLock], cx, cy + 10, Ui.C_SUB);

		// buttons under the ring: axis lock and height of the highlighted/active preset
		int by = cy + R_OUT + 12;
		int cw = 34, gap = 3;
		int total = Shapes.AXIS_NAMES.length * cw + (Shapes.AXIS_NAMES.length - 1) * gap;
		int bx = cx - total / 2;
		chipBoxes = new int[Shapes.AXIS_NAMES.length + 2][];
		chipActions = new Runnable[Shapes.AXIS_NAMES.length + 2];
		for (int i = 0; i < Shapes.AXIS_NAMES.length; i++) {
			int x = bx + i * (cw + gap);
			boolean sel = cfg.axisLock == i;
			chip(g, x, by, cw, 14, Shapes.AXIS_NAMES[i], sel, i);
			final int axis = i;
			chipActions[i] = () -> cfg.axisLock = axis;
		}
		Preset target = cfg.active();
		int hy = by + 18;
		String h = "Height " + (target.height == 0 ? "→B" : String.valueOf(target.height));
		int hw = font.width(h) + 10;
		int hx = cx - hw / 2;
		chip(g, hx - 20, hy, 16, 14, "-", false, Shapes.AXIS_NAMES.length);
		Ui.rrb(g, hx, hy, hw, 14, 4, 0xFF181821, Ui.C_CARD_BORDER);
		g.text(font, h, hx + 5, hy + 3, Ui.C_TEXT, false);
		chip(g, hx + hw + 4, hy, 16, 14, "+", false, Shapes.AXIS_NAMES.length + 1);
		chipActions[Shapes.AXIS_NAMES.length] = () -> target.height = Math.max(0, target.height - 1);
		chipActions[Shapes.AXIS_NAMES.length + 1] = () -> target.height = Math.min(64, target.height + 1);

		String key = RapidRampartMod.WHEEL.getTranslatedKeyMessage().getString();
		g.centeredText(font, "Release " + key + " to pick  ·  scroll to cycle  ·  click a button", cx, hy + 22, 0xFF6C6C84);
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean sel, int idx) {
		boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
		Ui.rrb(g, x, y, w, h, 4, sel ? Ui.C_ACCENT : (hov ? 0xFF2A2A3A : 0xFF181821), sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		g.text(font, label, x + (w - font.width(label)) / 2, y + 3, sel ? 0xFFFFFFFF : Ui.C_TEXT, false);
		chipBoxes[idx] = new int[]{x, y, w, h};
	}

	private void pick(int idx) {
		RampartConfig cfg = RampartConfig.get();
		if (idx >= 0 && idx < cfg.presets.size()) {
			cfg.activePreset = idx;
		}
		RampartConfig.save();
		RapidRampartMod.clearSelection();
		Minecraft mc = Minecraft.getInstance();
		onClose();
		RapidRampartMod.sayPreset(mc);
		if (cfg.sounds && mc.player != null) {
			mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, 1.4f);
		}
	}

	/** Test hook: put the mouse at a segment's centre. */
	public double[] segmentCentre(int i) {
		int n = Math.max(1, presets().size());
		double rad = Math.toRadians(i * 360.0 / n - 90.0);
		return new double[]{cx + Math.cos(rad) * (R_IN + R_OUT) / 2.0, cy + Math.sin(rad) * (R_IN + R_OUT) / 2.0};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		for (int i = 0; i < chipBoxes.length; i++) {
			int[] b = chipBoxes[i];
			if (b != null && e.x() >= b[0] && e.x() < b[0] + b[2] && e.y() >= b[1] && e.y() < b[1] + b[3]) {
				chipActions[i].run();
				RampartConfig.save();
				return true;
			}
		}
		int s = segmentAt(e.x(), e.y());
		if (s >= 0) {
			pick(s);
			return true;
		}
		return super.mouseClicked(e, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		RampartConfig cfg = RampartConfig.get();
		if (sy != 0 && !cfg.presets.isEmpty()) {
			cfg.activePreset = Math.floorMod(cfg.activePreset + (sy < 0 ? 1 : -1), cfg.presets.size());
			RampartConfig.save();
			RapidRampartMod.clearSelection();
		}
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		if (!stayOpen && RapidRampartMod.WHEEL.matches(e)) {
			pick(hovered);
			return true;
		}
		return super.keyReleased(e);
	}

	@Override
	public void tick() {
		super.tick();
		clearActionBar();
		if (stayOpen) {
			return;
		}
		InputConstants.Key k = KeyMappingHelper.getBoundKeyOf(RapidRampartMod.WHEEL);
		if (k.getType() == InputConstants.Type.KEYBOARD && k.getValue() >= 0 && !InputConstants.isKeyDown(k.getValue())) {
			pick(hovered);
		}
	}
}
