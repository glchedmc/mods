package dev.glchd.sortstorm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/** Places the Sort / Organize buttons and routes hotkeys and middle-click. */
public final class SortButtons {
	private SortButtons() {
	}

	/** Gap between the inventory panel and the floating button column. */
	public static final int GAP = 4;

	public static void onInit(AbstractContainerScreen<?> screen, Function<SortButton, SortButton> addWidget) {
		SortStormConfig config = SortStormConfig.get();
		if (!config.enabled || !SortTargets.isSupportedScreen(screen)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		boolean hasContainer = SortTargets.hasContainer(screen);
		boolean inventory = screen instanceof InventoryScreen;
		List<SortButton> column = new ArrayList<>();

		if (inventory && config.showOrganizeButton) {
			SortButton org = SortButton.organize(0, 0, 10, () -> SortEngine.startOrganize(mc));
			org.id = "organize";
			column.add(org);
			for (SortStormConfig.PresetId id : SortStormConfig.PresetId.values()) {
				SortButton b = new SortButton(0, 0, 10, () -> id.label, () -> false, "Use the " + id.label + " layout", () -> setPreset(id));
				b.selected = () -> SortStormConfig.get().preset == id;
				b.id = "preset:" + id.name();
				column.add(b);
			}
			SortButton edit = new SortButton(0, 0, 10, () -> "Layout…", () -> false, "Edit which item goes in every slot",
				() -> mc.gui.setScreen(new dev.glchd.sortstorm.editor.LayoutEditorScreen(screen)));
			edit.id = "layout";
			column.add(edit);
		} else if (inventory && config.showSortButton) {
			SortButton b = new SortButton(0, 0, 10, true, () -> SortEngine.start(mc, screen, true));
			b.id = "sort-inventory";
			column.add(b);
		}
		if (hasContainer && config.showSortButton) {
			SortButton chest = new SortButton(0, 0, 10, () -> SortEngine.isBusy() && !SortEngine.isTargetingPlayer() && !SortEngine.isOrganizing() ? "Stop" : "Sort chest",
				() -> SortEngine.isBusy() && !SortEngine.isTargetingPlayer() && !SortEngine.isOrganizing(), "Sort this container", () -> SortEngine.start(mc, screen, false));
			chest.id = "sort-chest";
			column.add(chest);
			if (config.includePlayerInventory) {
				SortButton inv = new SortButton(0, 0, 10, () -> SortEngine.isBusy() && SortEngine.isTargetingPlayer() && !SortEngine.isOrganizing() ? "Stop" : "Sort inv",
					() -> SortEngine.isBusy() && SortEngine.isTargetingPlayer() && !SortEngine.isOrganizing(), "Sort your inventory", () -> SortEngine.start(mc, screen, true));
				inv.id = "sort-inventory";
				column.add(inv);
			}
		}
		if (column.isEmpty()) {
			return;
		}
		int w = SortButton.widthFor(mc.font, "Organize", "Building", "Sort chest", "Layout…") + 4;
		for (int i = 0; i < column.size(); i++) {
			SortButton b = column.get(i);
			final int index = i;
			// the organize button gets a little gap from the presets below it
			final int extra = inventory && config.showOrganizeButton && i > 0 ? 4 : 0;
			final int extra2 = inventory && config.showOrganizeButton && i == column.size() - 1 ? 4 : 0;
			b.setWidth(w);
			b.placer = btn -> {
				int[] p = floatingPos(screen, w, index, extra + extra2);
				btn.setX(p[0]);
				btn.setY(p[1]);
			};
			b.placer.accept(b);
			addWidget.apply(b);
		}
	}

	/**
	 * Position of the {@code index}-th floating button: in the empty space right of the inventory panel,
	 * top-aligned with it. Recomputed every frame so it follows the panel when the recipe book opens.
	 * Clamped to the window when there is no room on the right.
	 */
	public static int[] floatingPos(AbstractContainerScreen<?> screen, int w, int index, int extraY) {
		int left = SortTargets.screenAccessLeft(screen);
		int top = SortTargets.screenAccessTop(screen);
		int guiW = SortTargets.screenAccessWidth(screen);
		int x = left + guiW + GAP;
		if (x + w > screen.width - 2) {
			x = Math.max(2, screen.width - 2 - w);
		}
		int y = top + 2 + index * (SortButton.HEIGHT + 3) + extraY;
		return new int[] {x, y};
	}

	/** Bounding box {x0, y0, x1, y1} of the floating buttons on this screen, or null when there are none. */
	public static int[] floatingBounds(AbstractContainerScreen<?> screen) {
		int[] r = null;
		for (var child : screen.children()) {
			if (child instanceof SortButton b && b.isVisible()) {
				if (b.placer != null) {
					b.placer.accept(b);
				}
				if (r == null) {
					r = new int[] {b.getX(), b.getY(), b.getX() + b.getWidth(), b.getY() + b.getHeight()};
				} else {
					r[0] = Math.min(r[0], b.getX());
					r[1] = Math.min(r[1], b.getY());
					r[2] = Math.max(r[2], b.getX() + b.getWidth());
					r[3] = Math.max(r[3], b.getY() + b.getHeight());
				}
			}
		}
		return r;
	}

	public static void setPreset(SortStormConfig.PresetId id) {
		SortStormConfig config = SortStormConfig.get();
		config.preset = id;
		SortStormConfig.save();
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui != null) {
			mc.gui.hud.setOverlayMessage(
				Component.literal("Inventory & Chest Sorter: " + id.label).withStyle(ChatFormatting.AQUA),
				false
			);
		}
	}

	public static boolean onKey(AbstractContainerScreen<?> screen, KeyEvent event) {
		if (!SortStormConfig.get().enabled) {
			return false;
		}
		if (SortStormMod.CYCLE_PRESET != null && SortStormMod.CYCLE_PRESET.matches(event)) {
			cyclePreset();
			return true;
		}
		if (SortStormMod.ORGANIZE != null && SortStormMod.ORGANIZE.matches(event)) {
			SortEngine.startOrganize(Minecraft.getInstance());
			return true;
		}
		if (!SortTargets.isSupportedScreen(screen)) {
			return false;
		}
		if ((SortStormMod.OPEN_MENU != null && SortStormMod.OPEN_MENU.matches(event))
			|| (SortStormMod.SEARCH_SETTINGS != null && SortStormMod.SEARCH_SETTINGS.matches(event))) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.gui != null) {
				mc.gui.hud.setOverlayMessage(
					Component.literal("Inventory & Chest Sorter: close the container to open settings").withStyle(ChatFormatting.GRAY),
					false
				);
			}
			return true;
		}
		if (SortStormMod.SORT != null && SortStormMod.SORT.matches(event)) {
			triggerSortUnderMouse(screen);
			return true;
		}
		return false;
	}

	public static boolean onMouse(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!SortStormConfig.get().enabled || !SortTargets.isSupportedScreen(screen)) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return false;
		}
		boolean sortMouse = SortStormMod.SORT != null && SortStormMod.SORT.matchesMouse(event);
		boolean middle = event.button() == InputConstants.MOUSE_BUTTON_MIDDLE;
		if (!sortMouse && !middle) {
			return false;
		}
		if (isCreativePick(mc, event)) {
			return false;
		}
		if (middle && !sortMouse && mc.player.hasInfiniteMaterials()) {
			return false;
		}
		triggerSortUnderMouse(screen, event.x(), event.y());
		return true;
	}

	public static void cyclePreset() {
		SortStormConfig config = SortStormConfig.get();
		config.preset = config.preset.next();
		SortStormConfig.save();
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui != null) {
			mc.gui.hud.setOverlayMessage(
				Component.literal("Inventory & Chest Sorter: " + config.preset.label).withStyle(ChatFormatting.AQUA),
				false
			);
		}
	}

	public static void triggerSortUnderMouse(AbstractContainerScreen<?> screen) {
		Minecraft mc = Minecraft.getInstance();
		double x = mc.mouseHandler.getScaledXPos(mc.getWindow());
		double y = mc.mouseHandler.getScaledYPos(mc.getWindow());
		triggerSortUnderMouse(screen, x, y);
	}

	public static void triggerSortUnderMouse(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !SortStormConfig.get().enabled) {
			return;
		}
		SortTargets.Area area = SortTargets.areaAt(screen, mc.player, mouseX, mouseY);
		boolean player = area == SortTargets.Area.PLAYER;
		if (player && !SortStormConfig.get().includePlayerInventory && !(screen instanceof InventoryScreen)) {
			if (SortTargets.hasContainer(screen)) {
				player = false;
			} else {
				return;
			}
		}
		if (!player && !SortTargets.hasContainer(screen)) {
			player = true;
		}
		if (player && screen instanceof InventoryScreen) {
			SortEngine.startOrganize(mc);
			return;
		}
		SortEngine.start(mc, screen, player);
	}

	private static boolean isCreativePick(Minecraft mc, MouseButtonEvent event) {
		return mc.player != null
			&& mc.player.hasInfiniteMaterials()
			&& mc.options.keyPickItem.matchesMouse(event);
	}
}
