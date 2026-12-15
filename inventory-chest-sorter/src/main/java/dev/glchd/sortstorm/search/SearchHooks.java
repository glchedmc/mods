package dev.glchd.sortstorm.search;

import dev.glchd.sortstorm.SortStormConfig;
import dev.glchd.sortstorm.SortStormMod;
import dev.glchd.sortstorm.ui.Ui;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * All the logic behind the search bar. Everything here is client-side drawing and input handling:
 * nothing is sent to the server and no inventory click is made.
 */
public final class SearchHooks {
	private static final int MAX_LENGTH = 64;
	private static final int SC_F = 9;
	private static final int SC_BACKSPACE = 42;
	private static final int SC_DELETE = 76;

	private static String text = "";
	private static boolean focused = false;
	private static Screen session = null;
	private static long openedAt = 0L;
	private static long reservedUntil = 0L;
	private static long swallowCharUntil = 0L;
	private static boolean lastHadMatches = true;
	/** Set when the server closes or replaces the open container itself (page flips, refreshes), as opposed to the player closing it. */
	private static long serverEventAt = 0L;
	private static String carryText = null;
	private static boolean carryFocus = false;
	private static long carryAt = 0L;
	private static Object carryType = null;
	private static final int MOD_GUI = 3072; // SDL left/right GUI (Command on a Mac)

	// Per-frame data
	private static final Map<Slot, ItemMatcher.Result> RESULTS = new IdentityHashMap<>();
	private static int matchCount = 0;
	private static int searchedCount = 0;
	private static boolean filtering = false;

	// Bar geometry for mouse clicks
	private static int barX, barY, barW, barH;
	private static boolean barVisible = false;

	/**
	 * Minecraft 26.3 reads the keyboard through SDL, and SDL only sends typed characters while "text input" is switched on.
	 * Vanilla switches it on only while a text box has focus, and the search bar is not a text box, so without this nothing
	 * the player types (or pastes) would ever reach the search. Owner token for Minecraft's TextInputManager.
	 */
	private static final Object TEXT_OWNER = new Object();
	private static boolean textInputOn = false;

	private SearchHooks() {
	}

	/** Switches SDL text input on while the search can take typing, off when it cannot. Cheap enough to call every frame. */
	private static void updateTextInput(boolean wanted) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (wanted) {
				mc.textInputManager().startTextInput(TEXT_OWNER);
				textInputOn = true;
			} else if (textInputOn) {
				mc.textInputManager().stopTextInput(TEXT_OWNER);
				textInputOn = false;
			}
		} catch (Throwable t) {
			SortStormMod.LOGGER.debug("Text input switch failed: {}", t.toString());
		}
	}

	/** True while this mod has asked for SDL text input (used by tests). */
	public static boolean textInputRequested() {
		return textInputOn;
	}

	// ------------------------------------------------------------------ state

	public static String text() {
		return text;
	}

	public static boolean focused() {
		return focused;
	}

	public static int matchCount() {
		return matchCount;
	}

	public static boolean filtering() {
		return filtering;
	}

	public static ItemMatcher.Result resultFor(Slot slot) {
		return RESULTS.getOrDefault(slot, ItemMatcher.Result.NONE);
	}

	/** Used by tests and by the settings menu. */
	public static void setText(String t) {
		text = t == null ? "" : (t.length() > MAX_LENGTH ? t.substring(0, MAX_LENGTH) : t);
	}

	public static void setFocused(boolean f) {
		focused = f;
	}

	/** Called when the server is about to close or replace the open container (a page flip or a refresh). */
	public static void markServerEvent() {
		serverEventAt = System.currentTimeMillis();
	}

	private static Object menuTypeOf(Screen screen) {
		try {
			return screen instanceof AbstractContainerScreen<?> acs ? acs.getMenu().getType() : null;
		} catch (Throwable t) {
			return null;
		}
	}

	/** True for Ctrl+F or Command+F (any layout: the typed letter is used, the physical F key is the fallback). */
	public static boolean isFocusChord(KeyEvent event) {
		boolean cmd = (event.modifiers() & MOD_GUI) != 0;
		if (!(event.hasControlDown() || cmd) || event.hasAltDown()) {
			return false;
		}
		int kc = event.keycode();
		if (kc == 'f' || kc == 'F') {
			return true;
		}
		boolean latin = (kc >= 'a' && kc <= 'z') || (kc >= 'A' && kc <= 'Z');
		return !latin && event.key() == SC_F;
	}

	private static boolean isPasteChord(KeyEvent event) {
		if (event.isPaste()) {
			return true;
		}
		boolean cmd = (event.modifiers() & MOD_GUI) != 0;
		int kc = event.keycode();
		return (kc == 'v' || kc == 'V') && (event.hasControlDown() || cmd) && !event.hasShiftDown() && !event.hasAltDown();
	}

	/** True when this screen is one the mod searches. Vanilla text boxes and screens that have their own search are left alone. */
	public static boolean supported(Screen screen) {
		SearchConfig c = SearchConfig.get();
		if (!SortStormConfig.get().enabled || !c.enabled || !(screen instanceof AbstractContainerScreen<?>)) {
			return false;
		}
		if (screen instanceof AnvilScreen || screen instanceof CreativeModeInventoryScreen) {
			return false;
		}
		if (screen.isInputCaptured()) {
			return false;
		}
		if (screen != session) {
			session = screen;
			openedAt = System.currentTimeMillis();
			focused = false;
			reservedUntil = 0L;
			if (!c.keepSearch) {
				text = "";
			}
			if (carryText != null && carryType != null && System.currentTimeMillis() - carryAt < 1000L && carryType == menuTypeOf(screen)) {
				// The server swapped this container for a fresh one of the same kind: keep the search going.
				text = carryText;
				focused = carryFocus;
			}
			carryText = null;
			carryType = null;
		}
		return true;
	}

	public static void onRemoved(Screen screen) {
		if (screen == session) {
			updateTextInput(false);
			long nowMs = System.currentTimeMillis();
			Object type = menuTypeOf(screen);
			if (nowMs - serverEventAt < 1000L && type != null && (!text.isEmpty() || focused)) {
				carryText = text;
				carryFocus = focused;
				carryAt = nowMs;
				carryType = type;
			} else {
				carryText = null;
				carryType = null;
			}
			serverEventAt = 0L;
			session = null;
			focused = false;
			if (!SearchConfig.get().keepSearch) {
				text = "";
			}
			RESULTS.clear();
			matchCount = 0;
			filtering = false;
		}
	}

	private static void sound(float pitch) {
		if (SearchConfig.get().sounds) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
		}
	}

	private static void startFocus() {
		updateTextInput(true);
		if (!focused) {
			focused = true;
			sound(1.4f);
		}
	}

	private static void clearAll() {
		boolean had = !text.isEmpty();
		text = "";
		focused = false;
		if (had) {
			sound(0.9f);
		}
	}

	// ------------------------------------------------------------------ per frame

	public static void frameStart(AbstractContainerScreen<?> screen) {
		RESULTS.clear();
		matchCount = 0;
		searchedCount = 0;
		filtering = false;
		if (!supported(screen)) {
			updateTextInput(false);
			return;
		}
		SearchConfig c = SearchConfig.get();
		updateTextInput(c.typeToSearch || focused || !text.isEmpty());
		ItemMatcher.prepare(text);
		if (text.isEmpty() || !ItemMatcher.hasTerms()) {
			lastHadMatches = true;
			return;
		}
		filtering = true;
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive()) {
				continue;
			}
			boolean inv = slot.container instanceof Inventory;
			if (inv ? !c.searchPlayerInventory : !c.searchContainer) {
				continue;
			}
			var stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			searchedCount++;
			ItemMatcher.Result r = ItemMatcher.match(stack);
			RESULTS.put(slot, r);
			if (r != ItemMatcher.Result.NONE) {
				matchCount++;
			}
		}
		if (c.sounds && matchCount == 0 && lastHadMatches && searchedCount > 0) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.3f));
		}
		lastHadMatches = matchCount > 0 || searchedCount == 0;
	}

	/** True when this slot's item should not be drawn at all (hide non-matches mode). */
	public static boolean hideSlot(Slot slot) {
		return filtering && SearchConfig.get().hideNonMatches && RESULTS.get(slot) == ItemMatcher.Result.NONE;
	}

	/** Draws the highlight and the dimming. The pose is already translated to the container's top-left corner. */
	public static void drawSlotOverlays(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
		if (!filtering) {
			return;
		}
		SearchConfig c = SearchConfig.get();
		int hi = c.highlightColor & 0xFFFFFF;
		int dimA = Math.round(c.dimStrength * 2.55f);
		int dim = (dimA << 24) | (c.dimColor & 0xFFFFFF);
		for (Map.Entry<Slot, ItemMatcher.Result> e : RESULTS.entrySet()) {
			Slot s = e.getKey();
			int x = s.x;
			int y = s.y;
			switch (e.getValue()) {
				case NONE -> {
					if (!c.hideNonMatches && dimA > 0) {
						g.fill(x, y, x + 16, y + 16, dim);
					}
				}
				case DIRECT -> {
					if (c.highlightStyle != SearchConfig.HighlightStyle.OUTLINE) {
						g.fill(x, y, x + 16, y + 16, (0x38 << 24) | hi);
					}
					if (c.highlightStyle != SearchConfig.HighlightStyle.FILL) {
						g.outline(x - 1, y - 1, 18, 18, 0xFF000000 | hi);
						g.outline(x, y, 16, 16, 0xFF000000 | hi);
					}
				}
				case INSIDE -> {
					g.fill(x, y, x + 16, y + 16, (0x22 << 24) | hi);
					g.outline(x - 1, y - 1, 18, 18, (0xB0 << 24) | hi);
				}
			}
		}
	}

	/** Draws the search bar. Coordinates are absolute (no pose translation). */
	public static void drawBar(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int left, int top, int imgW, int imgH) {
		barVisible = false;
		if (!supported(screen)) {
			return;
		}
		SearchConfig c = SearchConfig.get();
		if (!c.showBar && !focused && text.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int sh = mc.getWindow().getGuiScaledHeight();
		int w = Math.max(150, Math.min(imgW, 220));
		int h = 16;
		int x = left + (imgW - w) / 2;
		int above = top - h - 4;
		int below = top + imgH + 4;
		int y;
		boolean roomAbove = above >= 2;
		boolean roomBelow = below + h <= sh - 2;
		if (!roomAbove && !roomBelow) {
			// The container is as tall as the window (big GUI scale). Sit on the title row, right-aligned, so nothing is covered but the title's end.
			w = Math.max(100, Math.min(w, imgW - 70));
			x = left + imgW - w - 5;
			y = top + 1;
		} else if (c.barPosition == SearchConfig.BarPosition.TOP) {
			y = roomAbove ? above : below;
		} else {
			y = roomBelow ? below : above;
		}
		// Never sit on top of the sorter's floating buttons (they live right of the panel, but may be clamped inward on a narrow window).
		int[] btn = dev.glchd.sortstorm.SortButtons.floatingBounds(screen);
		if (btn != null && overlaps(x, y, w, h, btn)) {
			int nx = btn[0] - 4 - w;
			if (!roomAbove && !roomBelow) {
				x = Math.max(2, Math.min(x, btn[0] - 4 - w));
			} else if (nx >= 2) {
				x = nx;
			} else {
				int alt = y == above ? below : above;
				if (alt >= 2 && alt + h <= sh - 2 && !overlaps(x, alt, w, h, btn)) {
					y = alt;
				} else {
					x = Math.max(2, Math.min(x, btn[0] - 4 - w));
				}
			}
		}
		barX = x;
		barY = y;
		barW = w;
		barH = h;
		barVisible = true;

		int border = focused ? (0xFF000000 | c.highlightColor) : Ui.C_PANEL_BORDER;
		Ui.rrb(g, x, y, w, h, 4, 0xF0101016, border);
		int tx = x + 6;
		int ty = y + (h - 8) / 2;
		// magnifier
		int mcol = focused ? (0xFF000000 | c.highlightColor) : Ui.C_SUB;
		g.outline(tx, ty, 5, 5, mcol);
		g.fill(tx + 5, ty + 5, tx + 6, ty + 6, mcol);
		g.fill(tx + 6, ty + 6, tx + 7, ty + 7, mcol);
		tx += 11;

		String right = "";
		int rightCol = Ui.C_SUB;
		if (filtering && c.showMatchCount) {
			right = matchCount == 0 ? "no matches" : matchCount + (matchCount == 1 ? " match" : " matches");
			rightCol = matchCount == 0 ? Ui.C_BAD : Ui.C_GOOD;
		}
		int rightW = right.isEmpty() ? 0 : font.width(right) + 8;
		int avail = w - 11 - 12 - rightW;
		if (text.isEmpty() && !focused) {
			boolean mac = net.minecraft.util.Util.getPlatform() == net.minecraft.util.Util.OS.OSX;
			String hint = c.typeToSearch ? "Type to search" : mac ? "Click here or press Cmd+F" : "Click here or press Ctrl+F";
			g.text(font, hint, tx, ty, Ui.C_SUB, false);
		} else {
			String shown = text;
			while (font.width(shown) > avail && shown.length() > 1) {
				shown = shown.substring(1);
			}
			g.text(font, shown, tx, ty, Ui.C_TEXT, false);
			if (focused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
				int cx = tx + font.width(shown);
				g.fill(cx, ty - 1, cx + 1, ty + 9, Ui.C_TEXT);
			}
		}
		if (!right.isEmpty()) {
			g.text(font, right, x + w - 6 - font.width(right), ty, rightCol, false);
		}
	}

	private static boolean overlaps(int x, int y, int w, int h, int[] r) {
		return x < r[2] && x + w > r[0] && y < r[3] && y + h > r[1];
	}

	/** Search bar rectangle {x, y, w, h} as last drawn, or null when it is not showing. Used by tests. */
	public static int[] barRect() {
		return barVisible ? new int[] {barX, barY, barW, barH} : null;
	}

	// ------------------------------------------------------------------ input

	private static boolean isModifierKey(int sc) {
		return sc >= 224 && sc <= 231;
	}

	private static boolean isFunctionKey(int sc) {
		return (sc >= 58 && sc <= 69) || (sc >= 104 && sc <= 115);
	}

	private static boolean isLetterKey(int sc) {
		return sc >= 4 && sc <= 29;
	}

	/** Keys the container already uses, so they must keep working and must not start a search. */
	private static boolean isReservedStart(AbstractContainerScreen<?> screen, KeyEvent event, Slot hovered, boolean carriedEmpty) {
		Minecraft mc = Minecraft.getInstance();
		var o = mc.options;
		if (event.hasControlDown() || event.hasAltDown() || (event.modifiers() & MOD_GUI) != 0) {
			return true;
		}
		if (o.keyInventory.matches(event)) {
			return true;
		}
		if (hovered != null) {
			if (o.keyPickItem.matches(event) && hovered.hasItem()) {
				return true;
			}
			if (o.keyDrop.matches(event) && hovered.hasItem()) {
				return true;
			}
			if (carriedEmpty) {
				if (o.keySwapOffhand.matches(event)) {
					return true;
				}
				for (KeyMapping k : o.keyHotbarSlots) {
					if (k.matches(event)) {
						return true;
					}
				}
			}
		}
		if (screen instanceof AbstractRecipeBookScreen<?> && o.keyChat.matches(event)) {
			return true;
		}
		// Keys bound by other mods that produce a character (numpad, punctuation, ...). Letter keys are skipped on purpose,
		// otherwise most of the alphabet could never start a search.
		if (!isLetterKey(event.key())) {
			for (KeyMapping k : o.keyMappings) {
				if (k.matches(event) && !"minecraft".equals(k.getCategory().id().getNamespace())
					&& k != SortStormMod.SEARCH_FOCUS) {
					return true;
				}
			}
		}
		return false;
	}

	/** Returns true when the key press was used by the search and must not reach the container. */
	public static boolean onKey(AbstractContainerScreen<?> screen, KeyEvent event, Slot hovered, boolean carriedEmpty) {
		if (!supported(screen)) {
			return false;
		}
		SearchConfig c = SearchConfig.get();
		long now = System.currentTimeMillis();
		int sc = event.key();

		// Focus key or Ctrl+F
		if (SortStormMod.SEARCH_FOCUS.matches(event)) {
			swallowCharUntil = now + 60;
			if (focused) {
				focused = false;
			} else {
				startFocus();
			}
			return true;
		}
		if (c.ctrlF && isFocusChord(event)) {
			swallowCharUntil = now + 60;
			if (focused) {
				focused = false;
			} else {
				startFocus();
			}
			return true;
		}

		if (focused) {
			if (event.isEscape()) {
				clearAll();
				return true;
			}
			if (event.isConfirmation()) {
				focused = false;
				return true;
			}
			if (sc == SC_BACKSPACE) {
				if (text.isEmpty()) {
					focused = false;
				} else if ((event.modifiers() & MOD_GUI) != 0) {
					text = "";
				} else if (event.hasControlDown() || event.hasAltDown()) {
					int i = text.length();
					while (i > 0 && text.charAt(i - 1) == ' ') {
						i--;
					}
					while (i > 0 && text.charAt(i - 1) != ' ') {
						i--;
					}
					text = text.substring(0, i);
				} else {
					text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
				}
				if (text.isEmpty()) {
					focused = false;
					sound(0.9f);
				}
				return true;
			}
			if (sc == SC_DELETE) {
				clearAll();
				return true;
			}
			if (isPasteChord(event)) {
				String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
				if (clip != null) {
					for (int cp : clip.replace('\n', ' ').replace('\r', ' ').codePoints().toArray()) {
						append(cp);
					}
				}
				return true;
			}
			if (isModifierKey(sc) || isFunctionKey(sc)) {
				return false;
			}
			if (event.hasControlDown() || event.hasAltDown() || (event.modifiers() & MOD_GUI) != 0) {
				return false;
			}
			// Everything else is typing, so E, Q, F and 1-9 type instead of closing, dropping or swapping.
			return true;
		}

		// Not typing. A search that is still showing (after Enter) can be cleared with Esc or resumed with Backspace.
		if (!text.isEmpty()) {
			if (event.isEscape()) {
				clearAll();
				return true;
			}
			if (sc == SC_BACKSPACE) {
				focused = true;
				text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
				if (text.isEmpty()) {
					focused = false;
					sound(0.9f);
				}
				return true;
			}
		}
		// A key the container itself uses must not start a search with its character.
		if (isReservedStart(screen, event, hovered, carriedEmpty)) {
			reservedUntil = now + 120;
		} else {
			reservedUntil = 0L;
		}
		return false;
	}

	/** Called after the container and other mods handled a key. When it was used, its character must not start a search. */
	public static void afterKey(boolean consumed) {
		if (consumed && !focused) {
			reservedUntil = System.currentTimeMillis() + 120;
		}
	}

	private static void append(int cp) {
		if (cp < 32 || cp == 127 || Character.isISOControl(cp)) {
			return;
		}
		if (text.length() + Character.charCount(cp) > MAX_LENGTH) {
			return;
		}
		text += Character.toString(cp);
	}

	public static boolean onChar(AbstractContainerScreen<?> screen, CharacterEvent event) {
		if (!supported(screen)) {
			return false;
		}
		SearchConfig c = SearchConfig.get();
		long now = System.currentTimeMillis();
		if (now < swallowCharUntil) {
			return true;
		}
		int cp = event.codepoint();
		if (focused) {
			append(cp);
			return true;
		}
		if (!c.typeToSearch || !text.isEmpty()) {
			return false;
		}
		if (now < reservedUntil || now - openedAt < 200L) {
			return false;
		}
		if (cp <= 32 || cp == 127 || Character.isISOControl(cp) || Character.isWhitespace(cp)) {
			return false;
		}
		startFocus();
		append(cp);
		return true;
	}

	public static boolean onMouse(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (!supported(screen)) {
			return false;
		}
		if (barVisible && event.x() >= barX && event.x() < barX + barW && event.y() >= barY && event.y() < barY + barH) {
			if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
				clearAll();
			} else {
				startFocus();
			}
			return true;
		}
		if (focused) {
			focused = false;
		}
		return false;
	}

	/** Used by the settings key when pressed inside a container (nothing to open there). */
	public static boolean isFocusKey(KeyEvent event) {
		return SortStormMod.SEARCH_FOCUS.matches(event);
	}
}
