package dev.glchd.reciperush.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.reciperush.client.ui.Ui;
import dev.glchd.reciperush.core.RecipeBook;
import dev.glchd.reciperush.core.RrConfig;
import dev.glchd.reciperush.core.RrRace;
import dev.glchd.reciperush.core.RrSession;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Crafting Recipe Rush: dark crafting-table board with the target item, an interactive 3x3 grid, an ingredient
 * palette, timers and scores, plus the Online 1v1 Race / Queue lobby tab.
 */
public final class RecipeRushScreen extends Screen {
	private static final Random RNG = new Random();
	private static final Map<String, ItemStack> STACKS = new HashMap<>();

	private interface Action { void run(int button); }

	private static final class Hit {
		final int x, y, w, h;
		final Action action;
		Hit(int x, int y, int w, int h, Action action) { this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; }
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	private final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private final int[][] gridSlots = new int[9][4];
	private int px, py, pw, ph, mouseX, mouseY;
	private boolean onlineTab;
	private @Nullable RrSession solo;
	private RrSession.Mode soloMode = RrSession.Mode.SPEEDRUN;
	private boolean recorded;
	private boolean newBest;
	private long flashUntil;
	private long shakeUntil;
	private int paintButton = -1;
	private int lastPaintSlot = -1;
	private String toast = "";
	private long toastUntil;
	private int playerScroll;
	private @Nullable String hoverItem;
	private @Nullable String hoverText;
	private long countdownStart;
	private int lastCountShown = 4;

	public RecipeRushScreen(@Nullable Screen parent, boolean online) {
		super(Component.literal("Crafting Recipe Rush"));
		this.parent = parent;
		this.onlineTab = online;
		int lm = RecipeRushClient.config().lastMode;
		soloMode = lm == 1 ? RrSession.Mode.ENDLESS : lm == 2 ? RrSession.Mode.HARDCORE : RrSession.Mode.SPEEDRUN;
	}

	public void refresh() {
	}

	private RrConfig cfg() { return RecipeRushClient.config(); }

	private @Nullable RrSession session() {
		if (onlineTab) {
			return RecipeRushOnline.race != null ? RecipeRushOnline.race.mine : null;
		}
		return solo;
	}

	// ------------------------------------------------------------------ sounds / helpers
	private void snd(net.minecraft.sounds.SoundEvent s, float pitch, float vol) {
		if (!cfg().soundEffects) return;
		try { Ver.ui(s, pitch, vol); } catch (Exception ignored) { }
	}

	private void click() { snd(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f); }

	private void showToast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2000;
	}

	static ItemStack stack(String id) {
		if (id == null || id.isEmpty()) return ItemStack.EMPTY;
		if (id.startsWith("#")) id = RecipeBook.displayItem(id);
		return STACKS.computeIfAbsent(id, k -> {
			Identifier rid = Identifier.tryParse(k.contains(":") ? k : "minecraft:" + k);
			if (rid != null && BuiltInRegistries.ITEM.containsKey(rid)) {
				return new ItemStack(BuiltInRegistries.ITEM.getValue(rid));
			}
			return ItemStack.EMPTY;
		});
	}

	private void item(GuiGraphicsExtractor g, String id, float cx, float cy, float scale) {
		ItemStack s = stack(id);
		if (s.isEmpty()) {
			String n = RecipeBook.pretty(id);
			g.text(font, n.substring(0, 1), (int) cx - 3, (int) cy - 4, Ui.C_TEXT, false);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(scale, scale);
		g.item(s, -8, -8);
		g.pose().popMatrix();
	}

	private String name(String id) {
		ItemStack s = stack(id);
		return s.isEmpty() ? RecipeBook.pretty(id) : s.getHoverName().getString();
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}

	// ------------------------------------------------------------------ game flow
	private void startSolo(RrSession.Mode m) {
		soloMode = m;
		cfg().lastMode = m == RrSession.Mode.ENDLESS ? 1 : m == RrSession.Mode.HARDCORE ? 2 : 0;
		RecipeRushClient.saveConfig();
		solo = new RrSession(m, RNG.nextLong(), cfg().difficulty, cfg().distractors, System.currentTimeMillis());
		recorded = false;
		newBest = false;
		flashUntil = 0;
		click();
	}

	private boolean countingDown(long now) {
		return onlineTab && RecipeRushOnline.race != null && now - countdownStart < 3000;
	}

	private void afterGridChange(RrSession s) {
		long now = System.currentTimeMillis();
		if (s.checkSolved(now)) {
			flashUntil = now + 450;
			snd(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f + Math.min(0.8f, s.streak * 0.05f), 0.6f);
			snd(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2f, 0.5f);
			if (onlineTab) {
				RecipeRushOnline.afterSolve();
			}
		}
	}

	private void place(RrSession s, int slot) {
		if (s.over || countingDown(System.currentTimeMillis())) return;
		if (s.place(slot)) {
			snd(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.6f, 0.25f);
			afterGridChange(s);
		}
	}

	private void clearSlot(RrSession s, int slot) {
		if (s.over) return;
		if (s.clearSlot(slot)) {
			click();
			afterGridChange(s);
		}
	}

	private void skip(RrSession s) {
		if (s.over || countingDown(System.currentTimeMillis())) return;
		int livesBefore = s.lives;
		s.skip(System.currentTimeMillis());
		if (s.lives < livesBefore) {
			shakeUntil = System.currentTimeMillis() + 350;
			snd(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.5f);
		} else {
			click();
		}
		if (onlineTab) RecipeRushOnline.reportIfDone();
	}

	private void recordSolo() {
		RrSession s = solo;
		if (s == null || !s.over || recorded) return;
		recorded = true;
		RrConfig c = cfg();
		c.gamesPlayed++;
		c.totalCrafted += s.solved;
		switch (s.mode) {
			case SPEEDRUN -> { if (s.solved > c.bestSpeedrun) { c.bestSpeedrun = s.solved; newBest = s.solved > 0; } }
			case ENDLESS -> { if (s.bestStreak > c.bestEndlessStreak) { c.bestEndlessStreak = s.bestStreak; newBest = s.bestStreak > 0; } }
			case HARDCORE -> { if (s.bestStreak > c.bestHardcoreStreak) { c.bestHardcoreStreak = s.bestStreak; newBest = s.bestStreak > 0; } }
			default -> { }
		}
		RecipeRushClient.saveConfig();
	}

	// ------------------------------------------------------------------ input
	private int slotAt(double mx, double my) {
		for (int i = 0; i < 9; i++) {
			int[] r = gridSlots[i];
			if (r[2] > 0 && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) return i;
		}
		return -1;
	}

	private static boolean isLeft(int b) { return b == InputConstants.MOUSE_BUTTON_LEFT || b == 0; }
	private static boolean isRight(int b) { return b == InputConstants.MOUSE_BUTTON_RIGHT; }

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int b = event.button();
		RrSession s = session();
		// While the result pop-up or countdown overlay is showing, overlay buttons win over the grid.
		boolean overlayUp = s != null && (s.over || countingDown(System.currentTimeMillis()));
		if (s != null && !overlayUp) {
			int slot = slotAt(event.x(), event.y());
			if (slot >= 0) {
				if (isRight(b)) {
					clearSlot(s, slot);
				} else if (isLeft(b)) {
					place(s, slot);
					paintButton = 0;
					lastPaintSlot = slot;
				}
				return true;
			}
		}
		if (isLeft(b) || isRight(b)) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) {
					h.action.run(isRight(b) ? 1 : 0);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		RrSession s = session();
		if (s != null && !s.over && paintButton == 0 && isLeft(event.button())) {
			int slot = slotAt(event.x(), event.y());
			if (slot >= 0 && slot != lastPaintSlot) {
				lastPaintSlot = slot;
				place(s, slot);
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		paintButton = -1;
		lastPaintSlot = -1;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		RrSession s = session();
		if (s != null && !s.over) {
			if (k >= InputConstants.KEY_1 && k <= InputConstants.KEY_9) {
				int i = k - InputConstants.KEY_1;
				if (i < s.palette.size()) {
					s.select(i);
					click();
				}
				return true;
			}
			if (k == InputConstants.KEY_C) {
				s.clearGrid();
				click();
				return true;
			}
			if (k == InputConstants.KEY_TAB) {
				skip(s);
				return true;
			}
			if (k == InputConstants.KEY_BACKSPACE) {
				s.clearGrid();
				return true;
			}
		} else if (!onlineTab && (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_SPACE)) {
			startSolo(soloMode);
			return true;
		}
		return super.keyPressed(event);
	}

	// ------------------------------------------------------------------ drawing
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		mouseX = mx;
		mouseY = my;
		hits.clear();
		hoverItem = null;
		hoverText = null;
		for (int i = 0; i < 9; i++) gridSlots[i][2] = 0;
		long now = System.currentTimeMillis();
		if (onlineTab && RecipeRushOnline.race != null) {
			if (seenRace != RecipeRushOnline.race) {
				seenRace = RecipeRushOnline.race;
				countdownStart = now;
				lastCountShown = 4;
			}
			RecipeRushOnline.tickRace(now);
			int c = (int) Math.ceil((3000 - (now - countdownStart)) / 1000.0);
			if (now - countdownStart < 3000 && c != lastCountShown) {
				lastCountShown = c;
				snd(SoundEvents.UI_BUTTON_CLICK.value(), 0.8f, 0.4f);
			}
		}
		RrSession s = session();
		if (s != null && countingDown(now)) {
			s.startMs = now;
			s.recipeStartMs = now;
		}
		if (s != null && !onlineTab) {
			int livesBefore = s.lives;
			if (s.tick(now) && s.lives < livesBefore) {
				shakeUntil = now + 350;
				snd(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.5f);
			}
			recordSolo();
		}
		g.fill(0, 0, width, height, 0x99080810);
		pw = Math.min(470, width - 8);
		ph = Math.min(300, height - 6);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_CARD_BORDER);
		drawHeader(g);
		if (onlineTab && RecipeRushOnline.race == null) {
			drawLobby(g);
		} else if (s == null) {
			drawStart(g);
		} else {
			drawGame(g, s, now);
		}
		if (!toast.isEmpty() && now < toastUntil) {
			int tw = font.width(toast) + 16;
			int tx = px + (pw - tw) / 2;
			Ui.rrb(g, tx, py + ph - 22, tw, 16, 4, 0xEE101018, Ui.C_ACCENT);
			g.text(font, toast, tx + 8, py + ph - 18, 0xFFFFFFFF, false);
		}
		if (hoverItem != null) {
			ItemStack st = stack(hoverItem);
			if (!st.isEmpty()) g.setTooltipForNextFrame(font, st, mx, my);
			else g.setTooltipForNextFrame(Component.literal(RecipeBook.pretty(hoverItem)), mx, my);
		} else if (hoverText != null) {
			g.setTooltipForNextFrame(Component.literal(hoverText), mx, my);
		}
	}

	private @Nullable RrRace seenRace;

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
	}

	private boolean hover(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	/** style 0 dark, 1 accent, 2 green, 3 red, 4 active tab */
	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, @Nullable Runnable action, int style) {
		boolean enabled = action != null;
		boolean hov = enabled && hover(x, y, w, h);
		int fill = style == 1 ? Ui.C_ACCENT : style == 2 ? 0xFF2F6B3A : style == 3 ? 0xFF6B2F35 : style == 4 ? 0xFF2E3F66 : 0xFF22222E;
		if (hov) fill = Ui.mix(fill, 0xFFFFFFFF, 0.15f);
		if (!enabled) fill = 0xFF1A1A22;
		Ui.rrb(g, x, y, w, h, 4, fill, style == 4 ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String l = trim(label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled ? Ui.C_TEXT : 0xFF5A5A6C, false);
		if (enabled) hits.add(new Hit(x, y, w, h, b -> action.run()));
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		g.text(font, "Crafting Recipe Rush", px + 10, py + 8, Ui.C_TEXT, false);
		int rx = px + pw - 8 - 16;
		button(g, rx, py + 5, 16, 15, "X", this::onClose, 0);
		rx -= 19;
		button(g, rx, py + 5, 16, 15, "", () -> { click(); Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)); }, 0);
		if (hover(rx, py + 5, 16, 15)) hoverText = "Settings (/reciperush settings)";
		// gear-ish dot on the settings button
		for (int k = 0; k < 3; k++) {
			int ly = py + 8 + k * 3;
			g.fill(rx + 3, ly, rx + 13, ly + 1, Ui.C_TEXT);
			int kx = rx + 4 + (k == 1 ? 5 : k == 2 ? 2 : 6);
			g.fill(kx, ly - 1, kx + 2, ly + 2, Ui.C_ACCENT);
		}

		// tabs
		String[] tabs = {"60s Speedrun", "Endless", "Hardcore", "Online"};
		int tx = px + 14 + font.width("Crafting Recipe Rush") + 10;
		int avail = rx - 6 - tx;
		int gap = 3;
		int total = 0;
		int[] ws = new int[4];
		for (int i = 0; i < 4; i++) { ws[i] = font.width(tabs[i]) + 10; total += ws[i] + gap; }
		if (total > avail) {
			tabs = new String[] {"Speedrun", "Endless", "Hard", "Online"};
			total = 0;
			for (int i = 0; i < 4; i++) { ws[i] = font.width(tabs[i]) + 8; total += ws[i] + gap; }
			tx = Math.max(px + 8, rx - 6 - total);
		}
		for (int i = 0; i < 4; i++) {
			final int idx = i;
			boolean active = i == 3 ? onlineTab : (!onlineTab && soloMode.ordinal() == i);
			button(g, tx, py + 5, ws[i], 15, tabs[i], () -> {
				if (idx == 3) {
					onlineTab = true;
				} else {
					onlineTab = false;
					RrSession.Mode m = RrSession.Mode.values()[idx];
					if (solo == null || solo.over || soloMode != m) startSolo(m);
				}
				click();
			}, active ? 4 : 0);
			tx += ws[i] + gap;
		}
		g.fill(px + 8, py + 23, px + pw - 8, py + 24, 0xFF23232F);
	}

	private void drawStart(GuiGraphicsExtractor g) {
		int cx = px + pw / 2;
		int y = py + 50;
		centered(g, soloMode.label, cx, y, Ui.C_TEXT);
		y += 16;
		String desc = switch (soloMode) {
			case SPEEDRUN -> "Craft as many recipes as you can in 60 seconds.";
			case ENDLESS -> "3 lives, 15 seconds per recipe. How long a streak can you keep?";
			case HARDCORE -> "Endless rules with Hard recipes only.";
			default -> "";
		};
		centered(g, desc, cx, y, Ui.C_SUB);
		y += 14;
		if (soloMode != RrSession.Mode.HARDCORE) {
			centered(g, "Difficulty: " + cfg().difficultyName(), cx, y, Ui.C_SUB);
		}
		y += 24;
		button(g, cx - 50, y, 100, 20, "Start", () -> startSolo(soloMode), 2);
		y += 30;
		centered(g, "Best: " + best(soloMode), cx, y, Ui.C_WARN);
		y += 30;
		centered(g, "1-9 select ingredient   Left-click / drag: place   Right-click: clear", cx, y, Ui.C_SUB);
		centered(g, "C clear grid   Tab skip   Enter start", cx, y + 12, Ui.C_SUB);
	}

	private int best(RrSession.Mode m) {
		RrConfig c = cfg();
		return m == RrSession.Mode.SPEEDRUN ? c.bestSpeedrun : m == RrSession.Mode.ENDLESS ? c.bestEndlessStreak : c.bestHardcoreStreak;
	}

	private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	private String trim(String s, int w) {
		return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - 6)) + "..";
	}

	private static String secs(long ms) {
		return String.format(java.util.Locale.ROOT, "%.1f", ms / 1000.0);
	}

	private void drawGame(GuiGraphicsExtractor g, RrSession s, long now) {
		boolean flash = now < flashUntil;
		int top = py + 28;
		int bottom = py + ph - 6;
		int leftX = px + 8, leftW = 118;
		int rightW = 112, rightX = px + pw - 8 - rightW;
		int midX = leftX + leftW + 6, midW = rightX - 6 - midX;

		// ---------------- left: target card
		Ui.rrb(g, leftX, top, leftW, bottom - top, 5, Ui.C_CARD, flash ? Ui.C_GOOD : Ui.C_CARD_BORDER);
		RecipeBook.Recipe r = s.current;
		centered(g, "CRAFT THIS", leftX + leftW / 2, top + 6, Ui.C_SUB);
		int boxS = 44;
		int bx = leftX + (leftW - boxS) / 2, by = top + 18;
		Ui.rrb(g, bx, by, boxS, boxS, 4, 0xFF10101A, flash ? Ui.C_GOOD : 0xFF3A3A4C);
		item(g, r.result, bx + boxS / 2f, by + boxS / 2f, 2.0f);
		if (r.resultCount > 1) {
			String c = String.valueOf(r.resultCount);
			g.text(font, c, bx + boxS - font.width(c) - 3, by + boxS - 9, 0xFFFFFFFF, true);
		}
		if (hover(bx, by, boxS, boxS)) hoverItem = r.result;
		String nm = name(r.result);
		centered(g, trim(nm, leftW - 8), leftX + leftW / 2, by + boxS + 5, Ui.C_TEXT);
		int tierCol = r.tier == 0 ? Ui.C_GOOD : r.tier == 1 ? Ui.C_WARN : Ui.C_BAD;
		centered(g, RecipeBook.TIER_NAMES[r.tier] + (r.shaped ? "" : " - Shapeless"), leftX + leftW / 2, by + boxS + 16, tierCol);

		int iy = by + boxS + 30;
		if (cfg().showHints) {
			iy = drawHint(g, r, leftX, leftW, iy);
		} else {
			List<String> toks = RecipeBook.ingredientTokens(r);
			centered(g, toks.size() + (toks.size() == 1 ? " ingredient" : " ingredients"), leftX + leftW / 2, iy, Ui.C_SUB);
			iy += 12;
		}
		// mini recipe layout (always small, dim) when hints on; otherwise nothing

		// ---------------- middle: crafting grid + arrow + result
		int slot = Math.max(18, Math.min(30, (midW - 8 - 26) / 3));
		int gridW = slot * 3;
		int resW = slot + 4;
		int totalW = gridW + 22 + resW;
		int gx = midX + Math.max(0, (midW - totalW) / 2);
		int gy = top + 26;
		if (now < shakeUntil) gx += (int) (((now / 40) % 2 == 0) ? 2 : -2);
		g.text(font, "Crafting", gx, top + 10, Ui.C_SUB, false);
		// wooden crafting table backdrop
		Ui.rrb(g, gx - 5, gy - 5, gridW + 10, gridW + 10, 4, 0xFF3B2E22, 0xFF5A4632);
		boolean canPlay = !s.over && !countingDown(now);
		for (int i = 0; i < 9; i++) {
			int x = gx + (i % 3) * slot, y = gy + (i / 3) * slot;
			gridSlots[i][0] = x; gridSlots[i][1] = y; gridSlots[i][2] = slot; gridSlots[i][3] = slot;
			boolean hov = canPlay && hover(x, y, slot, slot);
			int fill = flash ? 0xFF1F4A2A : 0xFF1B1B24;
			Ui.rrb(g, x + 1, y + 1, slot - 2, slot - 2, 2, hov ? Ui.mix(fill, 0xFFFFFFFF, 0.10f) : fill, flash ? Ui.C_GOOD : hov ? 0xFF6A6A84 : 0xFF2E2E3C);
			String it = s.grid[i];
			if (it != null && !it.isEmpty()) {
				item(g, it, x + slot / 2f, y + slot / 2f, Math.min(1.25f, (slot - 4) / 16f));
				if (hover(x, y, slot, slot)) hoverItem = it;
			} else if (hov && !s.selectedItem().isEmpty()) {
				// ghost of the held ingredient
				item(g, s.selectedItem(), x + slot / 2f, y + slot / 2f, Math.min(1.0f, (slot - 6) / 16f));
				g.fill(x + 1, y + 1, x + slot - 1, y + slot - 1, 0x88101018);
			}
		}
		// arrow
		int ax = gx + gridW + 6, ay = gy + gridW / 2;
		int arrowCol = flash ? Ui.C_GOOD : 0xFF8D8DA3;
		g.fill(ax, ay - 1, ax + 9, ay + 2, arrowCol);
		for (int k = 0; k < 4; k++) g.fill(ax + 8 + k, ay - 4 + k, ax + 9 + k, ay + 5 - k, arrowCol);
		int rxp = ax + 16, ryp = ay - resW / 2;
		Ui.rrb(g, rxp, ryp, resW, resW, 3, flash ? 0xFF1F4A2A : 0xFF15151E, flash ? Ui.C_GOOD : 0xFF3A3A4C);
		List<RecipeBook.Recipe> made = RecipeBook.matching(s.grid);
		if (flash) {
			item(g, r.result, rxp + resW / 2f, ryp + resW / 2f, Math.min(1.4f, (resW - 4) / 16f));
		} else if (!made.isEmpty()) {
			item(g, made.get(0).result, rxp + resW / 2f, ryp + resW / 2f, Math.min(1.4f, (resW - 4) / 16f));
			if (hover(rxp, ryp, resW, resW)) hoverItem = made.get(0).result;
		}
		if (flash) {
			centered(g, "Crafted!", gx + gridW / 2, gy + gridW + 8, Ui.C_GOOD);
		}

		// palette
		int palSlot = Math.max(18, Math.min(24, (midW - 4) / 9 - 2));
		int palY = bottom - palSlot - 12;
		int n = s.palette.size();
		int palW = n * (palSlot + 2) - 2;
		int palX = midX + Math.max(0, (midW - palW) / 2);
		g.text(font, "Ingredients (1-" + n + ")", palX, palY - 11, Ui.C_SUB, false);
		for (int i = 0; i < n; i++) {
			int x = palX + i * (palSlot + 2);
			boolean sel = i == s.selected;
			boolean hov = hover(x, palY, palSlot, palSlot);
			Ui.rrb(g, x, palY, palSlot, palSlot, 3, sel ? 0xFF24365C : hov ? 0xFF26263A : 0xFF181822, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			String it = s.palette.get(i);
			item(g, it, x + palSlot / 2f, palSlot / 2f + palY - 1, Math.min(1.0f, (palSlot - 6) / 16f));
			String num = String.valueOf(i + 1);
			g.text(font, num, x + 2, palY + 1, sel ? Ui.C_ACCENT : 0xFF70708A, false);
			if (hov) hoverItem = it;
			final int idx = i;
			if (canPlay) hits.add(new Hit(x, palY, palSlot, palSlot, b -> { s.select(idx); click(); }));
		}
		// buttons under grid
		int btnY = gy + gridW + 8;
		if (btnY + 16 < palY - 13) {
			int bw = 62;
			int bxx = gx + gridW / 2 - bw - 3;
			button(g, bxx, btnY, bw, 15, "Clear (C)", canPlay ? () -> { s.clearGrid(); click(); } : null, 0);
			button(g, bxx + bw + 6, btnY, bw, 15, "Skip (Tab)", canPlay ? () -> skip(s) : null, 0);
		}

		// ---------------- right: HUD
		Ui.rrb(g, rightX, top, rightW, bottom - top, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		int hy = top + 7;
		centered(g, s.mode.label, rightX + rightW / 2, hy, Ui.C_TEXT);
		hy += 14;
		long rem = s.remainingMs(now);
		boolean perRecipe = s.mode == RrSession.Mode.ENDLESS || s.mode == RrSession.Mode.HARDCORE;
		float frac;
		if (perRecipe) frac = rem / (float) RrSession.PER_RECIPE_MS;
		else frac = rem / (float) (s.mode == RrSession.Mode.ONLINE ? RrSession.ONLINE_MS : RrSession.SPEEDRUN_MS);
		String tlabel = perRecipe ? secs(rem) + "s" : (int) Math.ceil(rem / 1000.0) + "s";
		centered(g, tlabel, rightX + rightW / 2, hy, rem < 5000 && !s.over ? Ui.C_BAD : Ui.C_WARN);
		hy += 11;
		int barX = rightX + 8, barW = rightW - 16;
		g.fill(barX, hy, barX + barW, hy + 4, Ui.C_TRACK);
		g.fill(barX, hy, barX + (int) (barW * Math.max(0, Math.min(1, frac))), hy + 4, rem < 5000 ? Ui.C_BAD : Ui.C_ACCENT);
		hy += 10;
		hud(g, rightX, rightW, hy, "Crafted", String.valueOf(s.solved), Ui.C_TEXT); hy += 12;
		if (perRecipe) {
			StringBuilder lv = new StringBuilder();
			for (int i = 0; i < RrSession.LIVES; i++) lv.append(i < s.lives ? "# " : "- ");
			hud(g, rightX, rightW, hy, "Lives", lv.toString().trim(), s.lives <= 1 ? Ui.C_BAD : Ui.C_GOOD); hy += 12;
			hud(g, rightX, rightW, hy, "Streak", String.valueOf(s.streak), Ui.C_TEXT); hy += 12;
			hud(g, rightX + rightW, rightW, hy, "Best streak", String.valueOf(Math.max(s.bestStreak, best(s.mode))), Ui.C_WARN); hy += 12;
		} else if (s.mode == RrSession.Mode.SPEEDRUN) {
			hud(g, rightX, rightW, hy, "Streak", String.valueOf(s.streak), Ui.C_TEXT); hy += 12;
			hud(g, rightX, rightW, hy, "Best", String.valueOf(cfg().bestSpeedrun), Ui.C_WARN); hy += 12;
			hud(g, rightX, rightW, hy, "Skipped", String.valueOf(s.skipped), Ui.C_SUB); hy += 12;
		} else {
			RrRace race = RecipeRushOnline.race;
			hud(g, rightX, rightW, hy, "Goal", "First to 10", Ui.C_SUB); hy += 14;
			if (race != null) {
				g.fill(rightX + 6, hy - 2, rightX + rightW - 6, hy - 1, Ui.C_CARD_BORDER);
				hy += 3;
				g.text(font, trim(race.opponent, rightW - 12), rightX + 6, hy, Ui.C_TEXT, false); hy += 11;
				hud(g, rightX, rightW, hy, "Their crafted", String.valueOf(race.opponentSolved), Ui.C_ACCENT); hy += 11;
				// progress bars: me vs them
				g.fill(barX, hy, barX + barW, hy + 4, Ui.C_TRACK);
				g.fill(barX, hy, barX + barW * Math.min(10, s.solved) / 10, hy + 4, Ui.C_GOOD);
				hy += 6;
				g.fill(barX, hy, barX + barW, hy + 4, Ui.C_TRACK);
				g.fill(barX, hy, barX + barW * Math.min(10, race.opponentSolved) / 10, hy + 4, Ui.C_ACCENT);
				hy += 8;
				String os = race.opponentLeft ? "Opponent left" : race.opponentDone ? "Opponent finished" : "Opponent crafting...";
				g.text(font, trim(os, rightW - 12), rightX + 6, hy, Ui.C_SUB, false); hy += 12;
			}
		}
		if (s.mode != RrSession.Mode.ONLINE && s.mode != RrSession.Mode.HARDCORE) {
			hud(g, rightX, rightW, hy, "Difficulty", cfg().difficultyName(), Ui.C_SUB);
		}

		int byy = bottom - 20;
		if (s.mode == RrSession.Mode.ONLINE) {
			button(g, rightX + 6, byy, rightW - 12, 15, "Leave Race", () -> { RecipeRushOnline.leave(); click(); }, 3);
		} else {
			button(g, rightX + 6, byy, rightW - 12, 15, "Restart", () -> startSolo(s.mode), 0);
		}

		// overlays
		if (countingDown(now)) {
			int c = (int) Math.ceil((3000 - (now - countdownStart)) / 1000.0);
			overlayBox(g, String.valueOf(Math.max(1, c)), "Get ready - same recipes for both players", Ui.C_WARN, null, null);
		} else if (s.over) {
			drawOver(g, s);
		}
	}

	private int drawHint(GuiGraphicsExtractor g, RecipeBook.Recipe r, int leftX, int leftW, int iy) {
		if (r.shaped) {
			String[] pt = RecipeBook.patternTokens(r);
			int hs = 16;
			int hx = leftX + (leftW - hs * 3) / 2;
			for (int i = 0; i < 9; i++) {
				int x = hx + (i % 3) * hs, y = iy + (i / 3) * hs;
				g.fill(x, y, x + hs - 1, y + hs - 1, 0xFF12121A);
				if (!pt[i].isEmpty()) {
					item(g, RecipeBook.displayItem(pt[i]), x + hs / 2f, y + hs / 2f, 0.8f);
				}
			}
			centered(g, "Hint (any spot / mirrored)", leftX + leftW / 2, iy + hs * 3 + 2, Ui.C_SUB);
			return iy + hs * 3 + 13;
		}
		centered(g, "Hint - shapeless:", leftX + leftW / 2, iy, Ui.C_SUB);
		iy += 11;
		for (String t : r.rows) {
			String nm = RecipeBook.tokenName(t);
			centered(g, trim(nm, leftW - 6), leftX + leftW / 2, iy, Ui.C_TEXT);
			iy += 10;
		}
		return iy + 2;
	}

	private void hud(GuiGraphicsExtractor g, int x, int w, int y, String label, String value, int vc) {
		g.text(font, label, x + 7, y, Ui.C_SUB, false);
		g.text(font, value, x + w - 7 - font.width(value), y, vc, false);
	}

	private void overlayBox(GuiGraphicsExtractor g, String big, String sub, int col, @Nullable Runnable primary, @Nullable String primaryLabel) {
		int w = 210, h = primary == null ? 58 : 84;
		int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
		Ui.rrb(g, x, y, w, h, 6, 0xF4101018, col);
		centered(g, big, x + w / 2, y + 10, col);
		centered(g, trim(sub, w - 10), x + w / 2, y + 26, Ui.C_TEXT);
		if (primary != null) {
			int bw = (w - 24) / 2;
			button(g, x + 8, y + 56, bw, 18, primaryLabel, primary, 2);
			if (solo != null && !onlineTab) {
				button(g, x + 16 + bw, y + 56, bw, 18, "Change Mode", () -> { solo = null; click(); }, 0);
			} else {
				button(g, x + 16 + bw, y + 56, bw, 18, "Back to Lobby", () -> { RecipeRushOnline.leave(); click(); }, 0);
			}
		}
		// Swallow clicks behind the overlay, but keep the header X (Close) clickable.
		hits.add(new Hit(px, py, pw, ph, b -> { }));
		if (primary != null) {
			int bw = (w - 24) / 2;
			// re-add button hit areas above the swallower (reverse hit order)
			hits.add(new Hit(x + 8, y + 56, bw, 18, bb -> primary.run()));
			if (solo != null && !onlineTab) {
				hits.add(new Hit(x + 16 + bw, y + 56, bw, 18, bb -> { solo = null; click(); }));
			} else {
				hits.add(new Hit(x + 16 + bw, y + 56, bw, 18, bb -> { RecipeRushOnline.leave(); click(); }));
			}
		}
		addOverlayClose();
	}

	/** Re-register the header X above the overlay's click swallower so Close still works. */
	private void addOverlayClose() {
		int rx = px + pw - 8 - 16;
		hits.add(new Hit(rx, py + 5, 16, 15, b -> onClose()));
	}

	private void drawOver(GuiGraphicsExtractor g, RrSession s) {
		String big, sub;
		int col = Ui.C_WARN;
		Runnable primary;
		String label;
		if (s.mode == RrSession.Mode.ONLINE) {
			RrRace race = RecipeRushOnline.race;
			if (race == null) return;
			int w = race.winner();
			if (!race.bothDone()) {
				big = "Finished!";
				sub = "You crafted " + s.solved + " - waiting for " + race.opponent + "...";
			} else {
				big = w == RrRace.ME ? "You win!" : w == RrRace.OPPONENT ? "You lose" : "Draw!";
				col = w == RrRace.ME ? Ui.C_GOOD : w == RrRace.OPPONENT ? Ui.C_BAD : Ui.C_WARN;
				sub = "You " + s.solved + " - " + race.opponent + " " + race.opponentSolved + (race.opponentLeft ? " (left)" : "");
			}
			boolean canRematch = race.bothDone();
			primary = canRematch ? () -> { Online.challenge(race.opponent, true); RecipeRushOnline.leave(); click(); } : null;
			label = "Rematch";
			int bw = 210, bh = 84;
			int x = px + (pw - bw) / 2, y = py + (ph - bh) / 2;
			hits.add(new Hit(px, py, pw, ph, b -> { }));
			addOverlayClose();
			Ui.rrb(g, x, y, bw, bh, 6, 0xF4101018, col);
			centered(g, big, x + bw / 2, y + 10, col);
			centered(g, trim(sub, bw - 10), x + bw / 2, y + 28, Ui.C_TEXT);
			centered(g, "Record: " + cfg().onlineWins + "W " + cfg().onlineLosses + "L " + cfg().onlineDraws + "D", x + bw / 2, y + 40, Ui.C_SUB);
			int bwid = (bw - 24) / 2;
			button(g, x + 8, y + 58, bwid, 18, "Rematch", primary, 2);
			button(g, x + 16 + bwid, y + 58, bwid, 18, "Back to Lobby", () -> { RecipeRushOnline.leave(); click(); }, 0);
			return;
		}
		recordSolo();
		if (s.mode == RrSession.Mode.SPEEDRUN) {
			big = "Time's up!";
			sub = "Crafted " + s.solved + (newBest ? " - NEW BEST!" : "   Best " + cfg().bestSpeedrun);
		} else {
			big = "Game Over";
			sub = "Best streak " + s.bestStreak + " (" + s.solved + " crafted)" + (newBest ? " - NEW BEST!" : "");
		}
		if (newBest) col = Ui.C_GOOD;
		int bw = 210, bh = 84;
		int x = px + (pw - bw) / 2, y = py + (ph - bh) / 2;
		hits.add(new Hit(px, py, pw, ph, b -> { }));
		addOverlayClose();
		Ui.rrb(g, x, y, bw, bh, 6, 0xF4101018, col);
		centered(g, big, x + bw / 2, y + 10, col);
		centered(g, trim(sub, bw - 10), x + bw / 2, y + 28, Ui.C_TEXT);
		centered(g, "Press Enter to play again", x + bw / 2, y + 40, Ui.C_SUB);
		int bwid = (bw - 24) / 2;
		button(g, x + 8, y + 58, bwid, 18, "Play Again", () -> startSolo(s.mode), 2);
		button(g, x + 16 + bwid, y + 58, bwid, 18, "Change Mode", () -> { solo = null; click(); }, 0);
	}

	// ------------------------------------------------------------------ online lobby
	private List<String> wrapLines(String text, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String cand = line.length() == 0 ? word : line + " " + word;
			if (font.width(cand) > maxW && line.length() > 0) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(cand);
			}
		}
		if (line.length() > 0) out.add(line.toString());
		return out;
	}

	private void drawLobby(GuiGraphicsExtractor g) {
		int top = py + 30;
		int leftW = (pw - 28) * 54 / 100;
		int rightX = px + 10 + leftW + 8;
		int rightW = px + pw - 10 - rightX;
		int bottom = py + ph - 8;
		int y = top;

		g.text(font, "Online 1v1 Recipe Race", px + 10, y, Ui.C_TEXT, false);
		y += 12;
		String intro = GameNet.online() ? "Race another player: same recipes in the same order. First to 10 wins, or most crafted after 90 s." : "Join a multiplayer server to race other players. Solo modes work anywhere.";
		for (String ln : wrapLines(intro, leftW)) {
			g.text(font, ln, px + 10, y, GameNet.online() ? Ui.C_SUB : Ui.C_WARN, false);
			y += 10;
		}
		y += 4;

		int qh = 60;
		Ui.rrb(g, px + 10, y, leftW, qh, 4, Ui.C_CARD, Online.queued ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", px + 16, y + 6, Ui.C_TEXT, false);
		if (Online.queued) {
			String dots = ".".repeat((int) ((System.currentTimeMillis() / 400) % 4));
			g.text(font, trim("Searching Queue" + dots + " (" + Online.queueSeconds() + "s)", leftW - 12), px + 16, y + 19, Ui.C_WARN, false);
			button(g, px + 16, y + 34, leftW - 12, 18, "Cancel Queue", () -> { Online.cancelQueue(); click(); }, 3);
		} else {
			g.text(font, trim("Pairs you with the next queued player.", leftW - 12), px + 16, y + 19, Ui.C_SUB, false);
			button(g, px + 16, y + 33, leftW - 12, 18, "Join Queue", GameNet.online() ? () -> { Online.joinQueue(); click(); } : null, 2);
		}
		y += qh + 6;

		if (GameNet.online() && !Online.status.isEmpty() && !Online.status.startsWith("Join a multiplayer server")) {
			g.text(font, trim(Online.status, leftW), px + 10, y, Ui.C_SUB, false);
			y += 12;
		}

		for (Online.Invite inv : new ArrayList<>(Online.incoming)) {
			if (y + 34 > bottom) break;
			Ui.rrb(g, px + 10, y, leftW, 34, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, trim(inv.player + (inv.rematch ? " wants a rematch" : " challenges you!"), leftW - 12), px + 16, y + 5, Ui.C_TEXT, false);
			int hw = (leftW - 16) / 2;
			button(g, px + 16, y + 17, hw, 13, "Accept", () -> { Online.accept(inv); click(); }, 2);
			button(g, px + 20 + hw, y + 17, hw, 13, "Decline", () -> { Online.decline(inv); click(); }, 3);
			y += 38;
		}
		for (Online.Invite inv : new ArrayList<>(Online.outgoing)) {
			if (y + 30 > bottom) break;
			Ui.rrb(g, px + 10, y, leftW, 30, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, trim("Waiting for " + inv.player + "...", leftW - 12), px + 16, y + 4, Ui.C_WARN, false);
			button(g, px + 16, y + 15, leftW - 12, 12, "Cancel Challenge", () -> { Online.cancelChallenge(inv); click(); }, 3);
			y += 34;
		}
		if (y + 22 < bottom) {
			g.text(font, "Online record: " + cfg().onlineWins + "W " + cfg().onlineLosses + "L " + cfg().onlineDraws + "D", px + 10, y, Ui.C_SUB, false);
			y += 12;
			for (String ln : wrapLines("Works on any server through hidden private messages - no plugins needed.", leftW)) {
				if (y + 10 > bottom) break;
				g.text(font, ln, px + 10, y, Ui.C_SUB, false);
				y += 10;
			}
		}

		Ui.rrb(g, rightX, top, rightW, bottom - top, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Challenge Player", rightX + 8, top + 6, Ui.C_TEXT, false);
		int scanW = Math.min(70, font.width("Find Users") + 10);
		button(g, rightX + rightW - scanW - 6, top + 4, scanW, 13, "Find Users", GameNet.online() ? () -> { Online.pingAll(); click(); } : null, 0);
		g.fill(rightX + 6, top + 20, rightX + rightW - 6, top + 21, Ui.C_CARD_BORDER);

		int pyRow = top + 25;
		List<String> names = GameNet.online() ? GameNet.onlineNames() : List.of();
		int rows = Math.max(1, (bottom - 6 - pyRow) / 18);
		if (names.isEmpty()) {
			g.text(font, GameNet.online() ? "No other players online." : "Not on a server", rightX + 8, pyRow + 2, Ui.C_SUB, false);
		}
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		for (int i = playerScroll; i < names.size() && i < playerScroll + rows; i++) {
			String n = names.get(i);
			Ui.rrb(g, rightX + 6, pyRow, rightW - 12, 16, 3, 0xFF14141D, Ui.C_CARD_BORDER);
			boolean known = Online.knows(n);
			int chW = 54;
			int badgeW = known ? font.width("MOD") + 4 : 0;
			g.text(font, trim(n, rightW - chW - badgeW - 24), rightX + 10, pyRow + 4, Ui.C_TEXT, false);
			if (known) {
				g.text(font, "MOD", rightX + rightW - chW - 12 - font.width("MOD"), pyRow + 4, Ui.C_GOOD, false);
			}
			button(g, rightX + rightW - chW - 8, pyRow + 1, chW, 14, "Challenge", Online.queued ? null : () -> { Online.challenge(n, false); click(); }, 1);
			pyRow += 18;
		}
	}
}
