package dev.glchd.mobtycoon.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.mobtycoon.client.ui.Ui;
import dev.glchd.mobtycoon.core.BlockTier;
import dev.glchd.mobtycoon.core.NumFmt;
import dev.glchd.mobtycoon.core.PickaxeTier;
import dev.glchd.mobtycoon.core.Sprint;
import dev.glchd.mobtycoon.core.Tycoon;
import dev.glchd.mobtycoon.core.TycoonConfig;
import dev.glchd.mobtycoon.core.WorkerKind;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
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
import org.jspecify.annotations.Nullable;

/**
 * Mob Tycoon: the solo idle tycoon (mineable block, 3D mob worker bay, worker shop, pickaxes, golden emeralds,
 * beacon prestige), the online lobby (queue, challenges, player list) and the 3-minute 1v1 Tycoon Sprint.
 */
public final class MobTycoonScreen extends Screen {
	private enum View { PLAY, ONLINE }

	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		final @Nullable Runnable right;

		Hit(int x, int y, int w, int h, Runnable action, @Nullable Runnable right) {
			this.x = x; this.y = y; this.w = w; this.h = h; this.action = action; this.right = right;
		}
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private static final class Pop {
		double x, y, age;
		final String text;
		final int color;
		final boolean big;

		Pop(double x, double y, String text, int color, boolean big) {
			this.x = x; this.y = y; this.text = text; this.color = color; this.big = big;
		}
	}

	private static final class Spark {
		double x, y, vx, vy, age;
		final int color;

		Spark(double x, double y, double vx, double vy, int color) {
			this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.color = color;
		}
	}

	private static final int[] WORKER_COLORS = {0xFF5FD3F3, 0xFFB58B5A, 0xFFE6F2FF, 0xFFF2C230, 0xFFE0823A, 0xFFD8D8D8, 0xFFFFB52E, 0xFF2E6F8E};
	private static final Random FX = new Random();

	private final @Nullable Screen parent;
	private View view = View.PLAY;
	private boolean sprintView;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Pop> pops = new ArrayList<>();
	private final List<Spark> sparks = new ArrayList<>();
	private int px, py, pw, ph;
	private int mouseX, mouseY;
	private String toast = "";
	private long toastUntil;
	private static long lastFrame = System.currentTimeMillis();
	private static long lastAutosave = System.currentTimeMillis();
	private static long lastStatus;
	private static boolean sentFinal;
	private static Online.Match sentFinalFor;
	private double bounce;
	private double blockFlash;
	private double anim;
	private int playerScroll;
	private boolean confirmPrestige;
	private long confirmPrestigeUntil;
	private boolean confirmLeaveSprint;
	private double offlineShown;
	private double offlineSeconds;
	private long offlineUntil;
	private String banner = "";
	private long bannerUntil;
	private int bannerColor = Ui.C_GOOD;
	private long lastMineSound;

	/** mode 0 = solo, 1 = online + join queue, 2 = online tab. */
	public MobTycoonScreen(@Nullable Screen parent, int mode) {
		super(Component.literal("Mob Tycoon"));
		this.parent = parent;
		MobTycoonClient.solo();
		if (Online.match != null) {
			sprintView = true;
			view = View.PLAY;
		} else if (mode != 0) {
			view = View.ONLINE;
			if (mode == 1 && !Online.queued) {
				Online.joinQueue();
			}
		}
		if (MobTycoonClient.pendingOffline > 0 && !sprintView) {
			offlineShown = MobTycoonClient.pendingOffline;
			offlineSeconds = MobTycoonClient.pendingOfflineSeconds;
			offlineUntil = System.currentTimeMillis() + 9000;
			MobTycoonClient.pendingOffline = 0;
		}
		lastFrame = System.currentTimeMillis();
	}

	private TycoonConfig cfg() {
		return MobTycoonClient.config();
	}

	private Tycoon t() {
		Online.Match m = Online.match;
		return sprintView && m != null ? m.sprint.run : MobTycoonClient.solo();
	}

	private String n(double v) {
		return NumFmt.fmt(v, cfg().shortNumbers);
	}

	private void toast(String s) {
		toast = s;
		toastUntil = System.currentTimeMillis() + 2200;
	}

	private void banner(String s, int color) {
		banner = s;
		bannerColor = color;
		bannerUntil = System.currentTimeMillis() + 3200;
	}

	private void sound(int kind) {
		if (!cfg().soundEffects) return;
		try {
			switch (kind) {
				case 0 -> Ver.ui(SoundEvents.UI_BUTTON_CLICK.value(), 1.1f, 0.35f);
				case 1 -> Ver.ui(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f + FX.nextFloat() * 0.3f, 0.35f);
				case 2 -> Ver.ui(SoundEvents.PLAYER_LEVELUP, 1.0f, 0.6f);
				case 3 -> Ver.ui(SoundEvents.ITEM_PICKUP, 1.2f, 0.5f);
				case 4 -> Ver.ui(SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.8f);
				case 5 -> Ver.ui(SoundEvents.BEACON_ACTIVATE, 1.0f, 0.8f);
				case 6 -> Ver.ui(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.8f, 0.6f);
				case 7 -> Ver.ui(SoundEvents.ANVIL_USE, 1.4f, 0.35f);
				default -> Ver.ui(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 0.6f);
			}
		} catch (Exception ignored) {
		}
	}

	// ------------------------------------------------------------------ simulation
	/** Keeps an online sprint running (and syncing) even while the tycoon screen is closed. */
	public static void backgroundTick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof MobTycoonScreen) {
			return;
		}
		long now = System.currentTimeMillis();
		float dt = Math.min(1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		Online.Match m = Online.match;
		if (m != null) {
			if (sentFinalFor != m) {
				sentFinalFor = m;
				sentFinal = false;
			}
			advanceSprint(m, dt, now);
		}
	}

	private static void advanceSprint(Online.Match m, float dt, long now) {
		if (!m.sprint.finished) {
			m.sprint.tick(dt);
		}
		if (now - lastStatus > 3000 || (m.sprint.finished && !sentFinal && (sentFinal = true))) {
			lastStatus = now;
			Online.sendStatus(m.sprint.finished ? 1 : 0);
		}
		if (m.over() && !m.resultRecorded && (m.oppState >= 1 || now - m.lastSeen > 15_000)) {
			recordResult(m);
		}
	}

	private void update() {
		long now = System.currentTimeMillis();
		float dt = Math.min(0.25f, (now - lastFrame) / 1000f);
		lastFrame = now;
		anim += dt * 20;
		bounce = Math.max(0, bounce - dt * 5);
		blockFlash = Math.max(0, blockFlash - dt * 3);
		Online.Match m = Online.match;
		if (m != null && sprintView) {
			if (sentFinalFor != m) {
				sentFinalFor = m;
				sentFinal = false;
			}
			if (!m.sprint.finished) {
				handleEvents(m.sprint.run, m.sprint.tick(dt));
			}
			if (now - lastStatus > 3000 || (m.sprint.finished && !sentFinal && (sentFinal = true))) {
				lastStatus = now;
				Online.sendStatus(m.sprint.finished ? 1 : 0);
			}
			if (m.over() && !m.resultRecorded && (m.oppState >= 1 || now - m.lastSeen > 15_000)) {
				recordResult(m);
			}
		} else {
			Tycoon s = MobTycoonClient.solo();
			handleEvents(s, s.tick(dt));
			if (now - lastAutosave > 20_000) {
				lastAutosave = now;
				MobTycoonClient.saveConfig();
			}
		}
		for (Iterator<Pop> it = pops.iterator(); it.hasNext();) {
			Pop p = it.next();
			p.age += dt;
			p.y -= dt * 22;
			if (p.age > 1.1) it.remove();
		}
		for (Iterator<Spark> it = sparks.iterator(); it.hasNext();) {
			Spark p = it.next();
			p.age += dt;
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			p.vy += 60 * dt;
			if (p.age > 0.7) it.remove();
		}
	}

	private static void recordResult(Online.Match m) {
		m.resultRecorded = true;
		TycoonConfig c = MobTycoonClient.config();
		c.sprintsPlayed++;
		double mine = m.sprint.netWorth();
		int cmp = m.oppState == 2 ? 1 : Sprint.compare(mine, m.oppWorth);
		if (cmp > 0) {
			c.sprintWins++;
		}
		c.bestSprintWorth = Math.max(c.bestSprintWorth, mine);
		MobTycoonClient.saveConfig();
		if (cmp > 0 && MobTycoonClient.config().soundEffects) { try { Ver.ui(SoundEvents.PLAYER_LEVELUP, 1f, 0.6f); } catch (Exception ignored) {} }
	}

	private void handleEvents(Tycoon t, int ev) {
		if ((ev & Tycoon.EV_GOLDEN_SPAWN) != 0) {
			sound(4);
		}
		if ((ev & Tycoon.EV_BLOCK_UP) != 0) {
			sound(2);
			banner("New block unlocked: " + t.block().label + "!", Ui.C_GOOD);
			blockFlash = 1;
		}
	}

	// ------------------------------------------------------------------ input
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		MobTycoonClient.saveConfig();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void removed() {
		MobTycoonClient.saveConfig();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (sprintView && Online.match != null && !Online.match.over() && !confirmLeaveSprint) {
				confirmLeaveSprint = true;
				return true;
			}
			if (view == View.ONLINE) {
				view = View.PLAY;
				return true;
			}
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_SPACE && view == View.PLAY) {
			mine(mineCx, mineCy);
			return true;
		}
		if (k == InputConstants.KEY_B && view == View.PLAY) {
			Tycoon t = t();
			t.buyMode = (t.buyMode + 1) % 3;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
		boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left || right) {
			double mx = event.x(), my = event.y();
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(mx, my)) {
					if (left || h.right == null) {
						h.action.run();
					} else {
						h.right.run();
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (view == View.ONLINE) {
			playerScroll = Math.max(0, playerScroll - (int) Math.signum(sy));
			return true;
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	// ------------------------------------------------------------------ rendering
	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(), my = g.mouseY();
		drawAll(g, mx, my);
	}

	private int mineCx, mineCy, mineSize;
	private int canvasX, canvasY, canvasW, canvasH;

	private void drawAll(GuiGraphicsExtractor g, int mx, int my) {
		mouseX = mx;
		mouseY = my;
		hits.clear();
		update();
		g.fill(0, 0, width, height, 0xB0080810);
		pw = Math.min(width - 6, 640);
		ph = Math.min(height - 6, 360);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 7, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		if (Online.match != null && !sprintView && view != View.ONLINE) {
			sprintView = true;
		}
		if (view == View.ONLINE && !(sprintView && Online.match != null)) {
			drawHeader(g, false);
			drawOnline(g);
		} else if (sprintView && Online.match != null) {
			drawHeader(g, true);
			drawPlay(g);
		} else {
			sprintView = false;
			drawHeader(g, false);
			drawPlay(g);
		}
		drawOverlays(g);
	}

	private void drawHeader(GuiGraphicsExtractor g, boolean sprint) {
		String title = sprint ? "Tycoon Sprint" : "Mob Tycoon";
		g.text(font, title, px + 10, py + 8, Ui.C_TEXT, false);
		int tx = px + 10 + font.width(title) + 8;
		button(g, px + pw - 20, py + 5, 14, 14, "x", true, false, () -> {
			if (sprint && Online.match != null && !Online.match.over() && !confirmLeaveSprint) {
				confirmLeaveSprint = true;
			} else {
				onClose();
			}
		});
		button(g, px + pw - 74, py + 5, 50, 14, "Settings", true, false, () -> Minecraft.getInstance().gui.setScreen(new SettingsScreen(this)));
		if (!sprint) {
			button(g, tx, py + 5, 50, 14, "Tycoon", true, view == View.PLAY, () -> view = View.PLAY);
			String onlineLbl = "Online" + (Online.incoming.isEmpty() ? "" : " (" + Online.incoming.size() + ")");
			button(g, tx + 54, py + 5, 62, 14, onlineLbl, true, view == View.ONLINE, () -> view = View.ONLINE);
		} else {
			Online.Match m = Online.match;
			if (m != null) {
				g.text(font, "vs " + m.name, tx, py + 8, Ui.C_SUB, false);
			}
		}
	}

	private boolean hover(int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean enabled, boolean accent, Runnable action) {
		boolean hov = enabled && hover(x, y, w, h);
		int fill = !enabled ? 0xFF1A1A22 : accent ? (hov ? 0xFF6AA0FF : Ui.C_ACCENT) : (hov ? 0xFF2A2A38 : Ui.C_CARD);
		Ui.rrb(g, x, y, w, h, 3, fill, accent ? 0xFF7FB0FF : Ui.C_CARD_BORDER);
		int col = enabled ? Ui.C_TEXT : Ui.C_SUB;
		String l = clipStr(label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, col, false);
		if (enabled) {
			hits.add(new Hit(x, y, w, h, () -> { sound(0); action.run(); }, null));
		}
	}

	private void greenButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean enabled, Runnable action) {
		boolean hov = enabled && hover(x, y, w, h);
		int fill = !enabled ? 0xFF1A1A22 : hov ? 0xFF2E7D4A : 0xFF23633A;
		Ui.rrb(g, x, y, w, h, 3, fill, enabled ? 0xFF3FA864 : 0xFF262633);
		String l = clipStr(label, w - 4);
		g.text(font, l, x + (w - font.width(l)) / 2, y + (h - 8) / 2, enabled ? 0xFFFFFFFF : Ui.C_SUB, false);
		if (enabled) {
			hits.add(new Hit(x, y, w, h, () -> { sound(3); action.run(); }, null));
		}
	}

	private String clipStr(String s, int maxW) {
		if (font.width(s) <= maxW) return s;
		String e = "..";
		while (s.length() > 1 && font.width(s + e) > maxW) {
			s = s.substring(0, s.length() - 1);
		}
		return s + e;
	}

	/** Centred label that shrinks (down to 60%) instead of truncating when it does not fit. */
	private void centeredFit(GuiGraphicsExtractor g, String s, int cx, int y, int maxW, int color) {
		int tw = font.width(s);
		if (tw <= maxW) {
			centered(g, s, cx, y, color);
			return;
		}
		float sc = Math.max(0.6f, maxW / (float) tw);
		if (tw * sc > maxW + 0.5f) {
			centered(g, clipStr(s, (int) (maxW / sc)), cx, y, color);
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate(cx, y + 4);
		g.pose().scale(sc, sc);
		g.text(font, s, -tw / 2, -4, color, false);
		g.pose().popMatrix();
	}

	private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(font, s, cx - font.width(s) / 2, y, color, false);
	}

	private void scaledItem(GuiGraphicsExtractor g, ItemStack stack, float cx, float cy, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(scale, scale);
		g.item(stack, -8, -8);
		g.pose().popMatrix();
	}

	private static Item blockItem(BlockTier b) {
		return switch (b) {
			case WOOD -> Items.OAK_LOG;
			case STONE -> Items.STONE;
			case IRON -> Items.IRON_ORE;
			case GOLD -> Items.GOLD_ORE;
			case DIAMOND -> Items.DIAMOND_ORE;
			case EMERALD -> Items.EMERALD_ORE;
			case NETHERITE -> Items.ANCIENT_DEBRIS;
			case BEACON -> Items.BEACON;
		};
	}

	/** Pixel-art bare fist (skin tones) centred on (cx, cy), about 16px at scale 1. */
	private void drawFist(GuiGraphicsExtractor g, float cx, float cy, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().scale(scale, scale);
		int line = 0xFF5A3A22, skin = 0xFFC68C5A, light = 0xFFDCA876, shade = 0xFFA06C40;
		// outline
		g.fill(-6, -7, 6, 5, line);
		g.fill(-7, -5, 7, 3, line);
		g.fill(-4, 5, 4, 8, line);
		// wrist
		g.fill(-3, 4, 3, 7, shade);
		// palm + fingers
		g.fill(-5, -6, 5, 4, skin);
		g.fill(-6, -4, 6, 2, skin);
		// knuckles
		g.fill(-5, -6, 5, -4, light);
		for (int fx = -2; fx <= 3; fx += 3) {
			g.fill(fx, -6, fx + 1, -3, shade);
		}
		// finger fold line and thumb across the front
		g.fill(-5, -1, 4, 0, shade);
		g.fill(-6, 0, 3, 3, light);
		g.fill(3, 0, 4, 3, shade);
		g.pose().popMatrix();
	}

	private static Item pickItem(PickaxeTier p) {
		return switch (p) {
			case HAND, WOOD -> Items.WOODEN_PICKAXE;
			case STONE -> Items.STONE_PICKAXE;
			case IRON -> Items.IRON_PICKAXE;
			case GOLD -> Items.GOLDEN_PICKAXE;
			case DIAMOND -> Items.DIAMOND_PICKAXE;
			case NETHERITE -> Items.NETHERITE_PICKAXE;
		};
	}

	// ================================================================== play
	private void drawPlay(GuiGraphicsExtractor g) {
		Tycoon t = t();
		Online.Match m = sprintView ? Online.match : null;
		int top = py + 24;
		// columns keep the 226:150:rest proportions of the full-size panel and shrink together on small GUIs
		int inner = pw - 16 - 12;
		int leftX = px + 8, leftW = Math.round(inner * 226f / 606f);
		int midX = leftX + leftW + 6, midW = Math.round(inner * 150f / 606f);
		int rightX = midX + midW + 6, rightW = px + pw - 8 - rightX;
		int bottom = py + ph - 8;

		// ---------------- left: stats + mine canvas
		int statsH = 34;
		Ui.rrb(g, leftX, top, leftW, statsH, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		scaledItem(g, new ItemStack(Items.EMERALD), leftX + 16, top + 13, 1.4f);
		String em = n(t.emeralds);
		g.pose().pushMatrix();
		g.pose().translate(leftX + 28, top + 6);
		g.pose().scale(1.5f, 1.5f);
		g.text(font, em, 0, 0, 0xFF5CFFA8, true);
		g.pose().popMatrix();
		String eps = n(t.eps()) + "/sec";
		g.text(font, eps, leftX + leftW - 6 - font.width(eps), top + 8, Ui.C_TEXT, false);
		String sub = "per click " + n(t.clickPower()) + (t.stars > 0 ? "   Stars " + t.stars + " (x" + String.format(java.util.Locale.ROOT, "%.1f", t.prestigeMult()) + ")" : "");
		g.text(font, clipStr(sub, leftW - 12), leftX + 8, top + 23, Ui.C_SUB, false);
		if (t.boostLeft > 0) {
			String b = "5x BOOST " + (int) Math.ceil(t.boostLeft) + "s";
			int bw = font.width(b) + 8;
			Ui.rrb(g, leftX + leftW - bw - 4, top + 21, bw, 11, 3, 0xFF5A4410, 0xFFFFD24A);
			g.text(font, b, leftX + leftW - bw, top + 23, 0xFFFFE08A, false);
		}

		canvasX = leftX;
		canvasY = top + statsH + 5;
		canvasW = leftW;
		canvasH = bottom - canvasY;
		drawCanvas(g, t);

		// ---------------- middle: worker showcase bay
		drawBay(g, t, midX, top, midW, bottom - top);

		// ---------------- right: shop
		drawShop(g, t, rightX, top, rightW, bottom - top);

		if (m != null) {
			drawSprintHud(g, m);
		}
	}

	private void drawCanvas(GuiGraphicsExtractor g, Tycoon t) {
		BlockTier b = t.block();
		Ui.rrb(g, canvasX, canvasY, canvasW, canvasH, 5, 0xFF12121A, t.boostLeft > 0 ? 0xFFFFD24A : Ui.C_CARD_BORDER);
		// subtle stone backdrop
		for (int yy = canvasY + 4; yy < canvasY + canvasH - 4; yy += 12) {
			for (int xx = canvasX + 4 + ((yy / 12) % 2) * 6; xx < canvasX + canvasW - 4; xx += 12) {
				g.fill(xx, yy, xx + 1, yy + 1, 0xFF1E1E2A);
			}
		}
		g.enableScissor(canvasX + 1, canvasY + 1, canvasX + canvasW - 1, canvasY + canvasH - 1);
		try {
			String name = b.label;
			centered(g, name, canvasX + canvasW / 2, canvasY + 6, Ui.C_TEXT);
			BlockTier nx = b.next();
			if (nx != null) {
				double prog = Math.max(0, Math.min(1, (t.runEarned - b.unlockAt) / (nx.unlockAt - b.unlockAt)));
				int bx0 = canvasX + 14, bw = canvasW - 28, by0 = canvasY + 18;
				Ui.rr(g, bx0, by0, bw, 4, 2, Ui.C_TRACK);
				Ui.rr(g, bx0, by0, (int) (bw * prog), 4, 2, 0xFF5CFFA8);
				String s = "Next: " + nx.label + " at " + n(nx.unlockAt);
				centered(g, s, canvasX + canvasW / 2, by0 + 7, Ui.C_SUB);
			} else {
				centered(g, "Max tier reached!", canvasX + canvasW / 2, canvasY + 19, Ui.C_WARN);
			}

			// bottom of the canvas is reserved for the two hint lines, plus the sprint score strip during sprints
			boolean sprinting = sprintView && Online.match != null;
			int reserve = sprinting ? 50 : 26;
			int areaTop = canvasY + 36, areaBot = canvasY + canvasH - reserve;
			mineSize = Math.min(canvasW - 50, sprinting ? areaBot - areaTop - 12 : canvasH - 80);
			mineSize = Math.max(32, mineSize);
			mineCx = canvasX + canvasW / 2;
			mineCy = (areaTop + areaBot) / 2;
			float scale = mineSize / 16f * (1f - 0.12f * (float) bounce);
			// glow behind the block
			int glow = b == BlockTier.BEACON ? 0x335CFFF0 : 0x222E7D4A;
			Ui.rr(g, mineCx - mineSize / 2 - 6, mineCy - mineSize / 2 - 6, mineSize + 12, mineSize + 12, 4, glow);
			if (blockFlash > 0) {
				int a = (int) (blockFlash * 160);
				Ui.rr(g, mineCx - mineSize / 2 - 8, mineCy - mineSize / 2 - 8, mineSize + 16, mineSize + 16, 4, (a << 24) | 0xFFFFFF);
			}
			boolean hov = hover(mineCx - mineSize / 2, mineCy - mineSize / 2, mineSize, mineSize);
			scaledItem(g, new ItemStack(blockItem(b)), mineCx, mineCy + (float) bounce * 3f, scale * (hov ? 1.03f : 1f));
			hits.add(new Hit(canvasX + 1, canvasY + 30, canvasW - 2, canvasH - 31, () -> mine(mouseX, mouseY), () -> mine(mouseX, mouseY)));

			// golden emerald event
			if (t.goldenActive) {
				int gx = canvasX + (int) (t.goldenX * canvasW);
				int gRange = Math.max(0, canvasH - (sprinting ? 100 : 76));
				int gy = canvasY + 34 + (int) (t.goldenY * gRange);
				final int fx = Math.max(canvasX + 16, Math.min(canvasX + canvasW - 16, gx));
				float pulse = 1.6f + 0.25f * (float) Math.sin(anim * 0.3);
				int rr = 15;
				Ui.rr(g, fx - rr, gy - rr, rr * 2, rr * 2, 4, 0x66FFD24A);
				scaledItem(g, new ItemStack(Items.GOLD_BLOCK), fx, gy, pulse * 0.9f);
				scaledItem(g, new ItemStack(Items.EMERALD), fx, gy, pulse * 0.55f);
				hits.add(new Hit(fx - rr - 2, gy - rr - 2, rr * 2 + 4, rr * 2 + 4, () -> {
					if (t.goldenActive) {
						t.catchGolden();
						sound(4);
						sound(6);
						banner("Golden Emerald! 5x production for 20s", Ui.C_WARN);
						burst(fx, gy, 14, 0xFFFFD24A);
					}
				}, null));
			}

			// sparkles & floating numbers
			for (Spark s : sparks) {
				int a = (int) (255 * Math.max(0, 1 - s.age / 0.7));
				g.fill((int) s.x, (int) s.y, (int) s.x + 2, (int) s.y + 2, (a << 24) | (s.color & 0xFFFFFF));
			}
			for (Pop p : pops) {
				int a = (int) (255 * Math.max(0, Math.min(1, (1.1 - p.age) / 0.5)));
				int col = (a << 24) | (p.color & 0xFFFFFF);
				if (p.big) {
					g.pose().pushMatrix();
					g.pose().translate((float) p.x, (float) p.y);
					g.pose().scale(1.3f, 1.3f);
					g.text(font, p.text, -font.width(p.text) / 2, 0, col, true);
					g.pose().popMatrix();
				} else {
					g.text(font, p.text, (int) p.x - font.width(p.text) / 2, (int) p.y, col, true);
				}
			}
			String hint = "Click the block to mine  (Space)";
			if (font.width(hint) > canvasW - 8) hint = "Click to mine (Space)";
			centered(g, clipStr(hint, canvasW - 8), canvasX + canvasW / 2, canvasY + canvasH - 22, Ui.C_SUB);
			String tier = "Block x" + trim(b.clickMult) + "   " + t.pick().label + " x" + trim(t.pick().clickMult);
			centered(g, clipStr(tier, canvasW - 8), canvasX + canvasW / 2, canvasY + canvasH - 11, Ui.C_SUB);
		} finally {
			g.disableScissor();
		}
	}

	private static String trim(double d) {
		return d == Math.floor(d) ? String.valueOf((long) d) : String.format(java.util.Locale.ROOT, "%.2f", d);
	}

	private void mine(int mx, int my) {
		Tycoon t = t();
		Online.Match m = sprintView ? Online.match : null;
		if (m != null && m.over()) {
			return;
		}
		if (mx < canvasX || mx > canvasX + canvasW || my < canvasY || my > canvasY + canvasH) {
			mx = mineCx;
			my = mineCy;
		}
		Tycoon.ClickResult r = t.click();
		bounce = 1;
		if (cfg().soundEffects) {
			long now = System.currentTimeMillis();
			if (now - lastMineSound > 45) {
				lastMineSound = now;
				Ver.mineHit(t.block().ordinal(), 0.9f + FX.nextFloat() * 0.3f, 0.5f);
			}
			if (r.crit) {
				sound(6);
			}
		}
		if (cfg().floatingNumbers) {
			pops.add(new Pop(mx + FX.nextInt(13) - 6, my - 6, "+" + n(r.gained) + (r.crit ? " CRIT!" : ""), r.crit ? 0xFFFFD24A : 0xFF5CFFA8, r.crit));
			if (pops.size() > 30) pops.remove(0);
		}
		burst(mx, my, r.crit ? 12 : 3, r.crit ? 0xFFFFD24A : 0xFFB0B0C0);
	}

	private void burst(double x, double y, int count, int color) {
		for (int i = 0; i < count; i++) {
			double a = FX.nextDouble() * Math.PI * 2;
			double sp = 30 + FX.nextDouble() * 60;
			sparks.add(new Spark(x, y, Math.cos(a) * sp, Math.sin(a) * sp - 20, FX.nextBoolean() ? color : 0xFFFFFFFF));
		}
		while (sparks.size() > 120) sparks.remove(0);
	}

	private void drawBay(GuiGraphicsExtractor g, Tycoon t, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		centered(g, "Worker Bay", x + w / 2, y + 5, Ui.C_TEXT);
		String cnt = t.totalWorkers() + " hired";
		centered(g, cnt, x + w / 2, y + 15, Ui.C_SUB);
		int top = y + 26;
		int rows = 4, cols = 2;
		int cw = (w - 8) / cols, ch = (h - 30) / rows;
		for (int i = 0; i < WorkerKind.values().length; i++) {
			WorkerKind k = WorkerKind.values()[i];
			int cx = x + 4 + (i % cols) * cw, cy = top + (i / cols) * ch;
			int owned = t.workers[i];
			boolean hired = owned > 0;
			Ui.rrb(g, cx + 1, cy + 1, cw - 2, ch - 2, 3, hired ? 0xFF1C1C28 : 0xFF141419, hired ? Ui.C_CARD_BORDER : 0xFF20202A);
			float feet = cy + ch - 12;
			float bob = hired ? (float) Math.sin(anim * 0.12 + i) * 1.2f : 0;
			float scale = Math.max(6f, Math.min(cw * 0.42f, (ch - 16) / MobModels.modelHeight(k.name()) * 0.95f));
			if (k == WorkerKind.ALLAY || k == WorkerKind.BEE) {
				bob -= 3 + (float) Math.sin(anim * 0.1 + i) * 2f;
			}
			boolean drawn = MobModels.draw(g, k.name(), cx + cw / 2f, feet + bob, scale, (float) anim + i * 13, false, cx + 2, cy + 2, cx + cw - 2, cy + ch - 11);
			if (!drawn) {
				int s = (int) (scale * 1.2f);
				Ui.rr(g, (int) (cx + cw / 2f - s / 2f), (int) (feet - s * 1.5f + bob), s, (int) (s * 1.5f), 3, hired ? WORKER_COLORS[i] : 0xFF33333F);
			}
			if (!hired) {
				g.fill(cx + 2, cy + 2, cx + cw - 2, cy + ch - 11, 0x99101016);
			}
			String lbl = hired ? k.label + " x" + owned : k.label;
			centeredFit(g, lbl, cx + cw / 2, cy + ch - 10, cw - 4, hired ? Ui.C_TEXT : Ui.C_SUB);
		}
	}

	private static final String[] BUY_MODES = {"1x", "10x", "Max"};

	private void drawShop(GuiGraphicsExtractor g, Tycoon t, int x, int y, int w, int h) {
		Ui.rrb(g, x, y, w, h, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Shop", x + 6, y + 5, Ui.C_TEXT, false);
		int mw = 30;
		for (int i = 0; i < 3; i++) {
			int bx = x + w - 6 - (3 - i) * (mw + 2);
			final int mode = i;
			boolean sel = t.buyMode == i;
			boolean hov = hover(bx, y + 3, mw, 12);
			Ui.rrb(g, bx, y + 3, mw, 12, 3, sel ? Ui.C_ACCENT : hov ? 0xFF2B2B3B : 0xFF1E1E2A, sel ? 0xFF7FAAFF : Ui.C_CARD_BORDER);
			centered(g, BUY_MODES[i], bx + mw / 2, y + 5, Ui.C_TEXT);
			hits.add(new Hit(bx, y + 3, mw, 12, () -> { t.buyMode = mode; sound(0); }, null));
		}
		int top = y + 19;
		int reserved = 62;
		int rowsH = h - 19 - reserved - 4;
		int rh = rowsH / 8;
		for (int i = 0; i < 8; i++) {
			WorkerKind k = WorkerKind.values()[i];
			int ry = top + i * rh;
			int owned = t.workers[i];
			int count = t.buyCount(k);
			double cost = t.buyCost(k);
			boolean can = t.canBuy(k);
			boolean hov = hover(x + 3, ry, w - 6, rh - 1);
			Ui.rrb(g, x + 3, ry, w - 6, rh - 1, 3, can ? (hov ? 0xFF243328 : 0xFF1D2820) : (hov ? 0xFF222230 : 0xFF181821), can ? 0xFF2F6B45 : Ui.C_CARD_BORDER);
			// mini icon
			g.fill(x + 6, ry + 3, x + 9, ry + rh - 4, WORKER_COLORS[i]);
			String buy = (t.buyMode == 2 ? "Max " + Math.max(1, count) : BUY_MODES[t.buyMode]) ;
			String cs = n(cost);
			int rightCol = Math.max(font.width(buy), font.width(cs));
			int nameW = Math.max(10, w - 8 - rightCol - 6 - 12);
			String nm = k.label + (owned > 0 ? "  Lv " + owned : "");
			g.text(font, clipStr(nm, nameW), x + 12, ry + 3, owned > 0 ? Ui.C_TEXT : 0xFFBFBFD0, false);
			String rate = owned > 0 ? n(k.production(owned) * t.globalMult()) + "/s" : n(k.baseRate) + "/s each";
			if (rh >= 22) {
				g.text(font, clipStr(rate, nameW), x + 12, ry + 13, Ui.C_SUB, false);
			}
			g.text(font, buy, x + w - 8 - font.width(buy), ry + 3, can ? Ui.C_GOOD : Ui.C_SUB, false);
			g.text(font, cs, x + w - 8 - font.width(cs), ry + (rh >= 22 ? 13 : 12), can ? 0xFF5CFFA8 : Ui.C_BAD, false);
			final WorkerKind kk = k;
			hits.add(new Hit(x + 3, ry, w - 6, rh - 1, () -> buyWorker(kk), null));
		}
		// pickaxe upgrade
		int pyy = top + 8 * rh + 2;
		PickaxeTier cur = t.pick();
		PickaxeTier nx = cur.next();
		boolean canP = t.canUpgradePickaxe();
		boolean hovP = hover(x + 3, pyy, w - 6, 28);
		Ui.rrb(g, x + 3, pyy, w - 6, 28, 3, canP ? (hovP ? 0xFF243328 : 0xFF1D2820) : 0xFF181821, canP ? 0xFF2F6B45 : Ui.C_CARD_BORDER);
		// the row sells the next tier; while still on bare hands show a fist instead of a pickaxe icon
		if (cur == PickaxeTier.HAND) {
			drawFist(g, x + 15, pyy + 14, 1.1f);
		} else {
			scaledItem(g, new ItemStack(pickItem(nx != null ? nx : cur)), x + 15, pyy + 14, 1.1f);
		}
		int pickTextW = nx != null ? w - 28 - 12 - font.width(n(nx.cost)) : w - 36;
		g.text(font, clipStr(nx != null ? nx.label : "Netherite Pickaxe", Math.max(10, pickTextW)), x + 28, pyy + 5, Ui.C_TEXT, false);
		g.text(font, nx != null ? "Click x" + trim(cur.clickMult) + " > x" + trim(nx.clickMult) : "Max tier", x + 28, pyy + 16, Ui.C_SUB, false);
		if (nx != null) {
			String cs = n(nx.cost);
			g.text(font, cs, x + w - 8 - font.width(cs), pyy + 10, canP ? 0xFF5CFFA8 : Ui.C_BAD, false);
			hits.add(new Hit(x + 3, pyy, w - 6, 28, () -> {
				if (t.upgradePickaxe()) {
					sound(7);
					banner(t.pick().label + "!", Ui.C_GOOD);
				} else {
					toast("Not enough emeralds.");
				}
			}, null));
		}
		// prestige
		int qy = pyy + 31;
		boolean sprint = sprintView && Online.match != null;
		int gain = t.prestigeGain();
		boolean canQ = !sprint && t.canPrestige();
		boolean armed = confirmPrestige && System.currentTimeMillis() < confirmPrestigeUntil;
		boolean hovQ = hover(x + 3, qy, w - 6, 26);
		Ui.rrb(g, x + 3, qy, w - 6, 26, 3, canQ ? (hovQ ? 0xFF2A3A55 : 0xFF1E2A42) : 0xFF181821, canQ ? 0xFF4F8CFF : Ui.C_CARD_BORDER);
		scaledItem(g, new ItemStack(Items.BEACON), x + 15, qy + 13, 1.1f);
		if (sprint) {
			g.text(font, clipStr(w >= 150 ? "Prestige off in sprints" : "Off in sprints", w - 36), x + 28, qy + 9, Ui.C_SUB, false);
		} else {
			String qt = armed ? "Click again: Prestige" : "Beacon Prestige";
			if (font.width(qt) > w - 36) qt = armed ? "Click again!" : "Prestige";
			g.text(font, clipStr(qt, w - 36), x + 28, qy + 4, canQ ? Ui.C_TEXT : Ui.C_SUB, false);
			String s = gain > 0 ? "+" + gain + " star" + (gain > 1 ? "s" : "") + " (+" + (gain * 10) + "%)" : "Stars " + t.stars + ", need " + n(Math.pow(t.stars + 1, 2) * Tycoon.PRESTIGE_DIVISOR);
			g.text(font, clipStr(s, w - 36), x + 28, qy + 15, gain > 0 ? Ui.C_WARN : Ui.C_SUB, false);
			if (canQ) {
				hits.add(new Hit(x + 3, qy, w - 6, 26, () -> {
					if (confirmPrestige && System.currentTimeMillis() < confirmPrestigeUntil) {
						confirmPrestige = false;
						int got = t.prestige();
						sound(5);
						banner("Prestige! +" + got + " stars. Permanent x" + String.format(java.util.Locale.ROOT, "%.1f", t.prestigeMult()), Ui.C_WARN);
						MobTycoonClient.saveConfig();
					} else {
						confirmPrestige = true;
						confirmPrestigeUntil = System.currentTimeMillis() + 4000;
					}
				}, null));
			}
		}
	}

	private void buyWorker(WorkerKind k) {
		Tycoon t = t();
		int before = t.workers[k.ordinal()];
		int got = t.buy(k);
		if (got <= 0) {
			toast("Not enough emeralds.");
			return;
		}
		int after = t.workers[k.ordinal()];
		for (int ms : WorkerKind.MILESTONES) {
			if (before < ms && after >= ms) {
				sound(2);
				banner(k.label + " Lv " + ms + " milestone: production x2!", Ui.C_WARN);
				return;
			}
		}
	}

	// ================================================================== sprint HUD
	private void drawSprintHud(GuiGraphicsExtractor g, Online.Match m) {
		// timer + opponent bar across the top of the header area
		String time = NumFmt.clock(m.sprint.remaining());
		int tw = 46;
		int tx = px + pw - 80 - tw - 4;
		Ui.rrb(g, tx, py + 5, tw, 14, 3, 0xFF1E1E2A, m.sprint.remaining() <= 30 ? Ui.C_BAD : Ui.C_CARD_BORDER);
		centered(g, time, tx + tw / 2, py + 8, m.sprint.remaining() <= 30 ? Ui.C_BAD : Ui.C_TEXT);

		// opponent strip at the bottom of the left canvas
		double mine = m.sprint.netWorth(), theirs = m.oppWorth;
		int y = canvasY + canvasH - 34;
		int x = canvasX + 6, w = canvasW - 12;
		// sits just above the hint lines (hints start at canvasH - 22)
		y = canvasY + canvasH - 46;
		Ui.rrb(g, x, y, w, 22, 3, 0xE0181821, Ui.C_CARD_BORDER);
		double total = mine + theirs;
		double frac = total <= 0 ? 0.5 : mine / total;
		int half = w - 4;
		Ui.rr(g, x + 2, y + 13, half, 6, 2, 0xFF7A2E2E);
		Ui.rr(g, x + 2, y + 13, (int) (half * frac), 6, 2, 0xFF2E9D5A);
		String a = "You " + n(mine);
		String b = m.name + " " + n(theirs);
		g.text(font, clipStr(a, w / 2 - 4), x + 4, y + 3, 0xFF5CFFA8, false);
		String bb = clipStr(b, w / 2 - 4);
		g.text(font, bb, x + w - 4 - font.width(bb), y + 3, 0xFFFF8A8A, false);
	}

	// ================================================================== online lobby
	private void drawOnline(GuiGraphicsExtractor g) {
		int top = py + 26;
		if (Online.match != null) {
			g.text(font, "A sprint is running.", px + 10, top + 6, Ui.C_WARN, false);
			button(g, px + 10, top + 20, 120, 16, "Back to Sprint", true, true, () -> { sprintView = true; view = View.PLAY; });
			return;
		}
		if (!TycoonNet.online()) {
			g.text(font, "Join a multiplayer server to play Tycoon Sprints with friends who have this mod.", px + 10, top + 6, Ui.C_WARN, false);
			g.text(font, "Your solo tycoon works anywhere.", px + 10, top + 18, Ui.C_SUB, false);
			top += 34;
		}
		boolean net = TycoonNet.online();
		int leftW = (pw - 30) / 2;
		Ui.rrb(g, px + 10, top, leftW, 86, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Matchmaking Queue", px + 16, top + 5, Ui.C_TEXT, false);
		g.text(font, "3-minute 1v1 Tycoon Sprint", px + 16, top + 17, Ui.C_SUB, false);
		if (Online.queued) {
			int s = Online.queueSeconds();
			g.text(font, String.format("Searching... %d:%02d", s / 60, s % 60), px + 16, top + 30, Ui.C_WARN, false);
			g.text(font, "Other queued players seen: " + Online.queuedPlayersSeen(), px + 16, top + 41, Ui.C_SUB, false);
			button(g, px + 16, top + 60, leftW - 12, 16, "Cancel", net, false, Online::leaveQueue);
		} else {
			g.text(font, "Pairs you with the next player", px + 16, top + 30, Ui.C_SUB, false);
			g.text(font, "searching on this server.", px + 16, top + 40, Ui.C_SUB, false);
			button(g, px + 16, top + 60, leftW - 12, 16, "Join Queue", net, true, Online::joinQueue);
		}
		int iy = top + 92;
		if (!Online.incoming.isEmpty()) {
			Online.Invite inv = Online.incoming.get(0);
			Ui.rrb(g, px + 10, iy, leftW, 44, 4, 0xFF1E2A1E, Ui.C_GOOD);
			g.text(font, clipStr(inv.player + " challenges you!", leftW - 12), px + 16, iy + 5, Ui.C_TEXT, false);
			g.text(font, "3-minute Tycoon Sprint", px + 16, iy + 16, Ui.C_SUB, false);
			button(g, px + 16, iy + 27, (leftW - 18) / 2, 13, "Accept", true, true, () -> Online.accept(inv));
			button(g, px + 19 + (leftW - 18) / 2, iy + 27, (leftW - 18) / 2, 13, "Decline", true, false, () -> Online.decline(inv));
		} else if (!Online.outgoing.isEmpty()) {
			Online.Invite inv = Online.outgoing.get(0);
			Ui.rrb(g, px + 10, iy, leftW, 44, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "Waiting for " + inv.player + "...", px + 16, iy + 6, Ui.C_WARN, false);
			button(g, px + 16, iy + 24, leftW - 12, 13, "Cancel Challenge", true, false, () -> Online.cancel(inv));
		} else {
			Ui.rrb(g, px + 10, iy, leftW, 44, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
			g.text(font, "How sprints work", px + 16, iy + 5, Ui.C_TEXT, false);
			g.text(font, "Both start from 0 emeralds with", px + 16, iy + 16, Ui.C_SUB, false);
			g.text(font, "the same Golden Emerald timing.", px + 16, iy + 26, Ui.C_SUB, false);
			g.text(font, "Highest net worth after 3:00 wins.", px + 16, iy + 35, Ui.C_SUB, false);
		}
		int ry = iy + 50;
		Ui.rrb(g, px + 10, ry, leftW, Math.max(20, py + ph - 8 - ry), 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Your sprint record", px + 16, ry + 5, Ui.C_TEXT, false);
		g.text(font, "Wins " + cfg().sprintWins + " / " + cfg().sprintsPlayed, px + 16, ry + 17, Ui.C_SUB, false);
		g.text(font, "Best net worth " + n(cfg().bestSprintWorth), px + 16, ry + 28, Ui.C_SUB, false);

		int lx = px + 20 + leftW;
		int lw = px + pw - 10 - lx;
		Ui.rrb(g, lx, top, lw, ph - (top - py) - 8, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Online Players", lx + 6, top + 5, Ui.C_TEXT, false);
		List<String> names = TycoonNet.onlineNames();
		int rowH = 15;
		int rows = Math.max(1, (ph - (top - py) - 30) / rowH);
		playerScroll = Math.min(playerScroll, Math.max(0, names.size() - rows));
		if (names.isEmpty()) {
			g.text(font, net ? "Nobody else is online." : "Not on a server.", lx + 6, top + 20, Ui.C_SUB, false);
		}
		for (int i = 0; i < rows && i + playerScroll < names.size(); i++) {
			String nm = names.get(i + playerScroll);
			int y = top + 18 + i * rowH;
			boolean mod = Online.hasMod(nm);
			g.text(font, clipStr(nm, lw - 96), lx + 6, y + 3, Ui.C_TEXT, false);
			String badge = mod ? "MOD" : "?";
			g.text(font, badge, lx + lw - 62 - font.width(badge), y + 3, mod ? Ui.C_GOOD : Ui.C_SUB, false);
			button(g, lx + lw - 58, y + 1, 54, 13, "Challenge", net, mod, () -> {
				if (Online.challenge(nm)) toast("Challenge sent to " + nm);
			});
		}
	}

	// ================================================================== overlays
	private void drawOverlays(GuiGraphicsExtractor g) {
		long now = System.currentTimeMillis();
		Online.Match m = Online.match;
		if (m != null && sprintView && view == View.PLAY) {
			if (m.over()) {
				drawSprintResult(g, m);
			} else if (confirmLeaveSprint) {
				hits.clear();
				int w = 230, h = 64;
				int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
				Ui.rrb(g, x, y, w, h, 6, 0xF814141C, Ui.C_WARN);
				centered(g, "Leave the sprint?", x + w / 2, y + 8, Ui.C_TEXT);
				centered(g, "Your opponent will be told you left.", x + w / 2, y + 21, Ui.C_SUB);
				button(g, x + 8, y + h - 20, (w - 24) / 2, 14, "Leave Sprint", true, false, () -> {
					Online.leaveMatch();
					sprintView = false;
					confirmLeaveSprint = false;
					view = View.ONLINE;
				});
				button(g, x + 16 + (w - 24) / 2, y + h - 20, (w - 24) / 2, 14, "Keep Playing", true, true, () -> confirmLeaveSprint = false);
			}
		}
		if (offlineShown > 0 && now < offlineUntil && !sprintView) {
			String s1 = "Welcome back! Offline earnings";
			String s2 = "+" + n(offlineShown) + " emeralds for " + NumFmt.clock(offlineSeconds) + " away";
			int w = Math.max(font.width(s1), font.width(s2)) + 34;
			int x = px + (pw - w) / 2, y = py + 26;
			hits.removeIf(hh -> hh.y < y + 28 && hh.y + hh.h > y);
			Ui.rrb(g, x, y, w, 28, 5, 0xF01A2A20, 0xFF3FA864);
			scaledItem(g, new ItemStack(Items.EMERALD), x + 14, y + 14, 1.2f);
			g.text(font, s1, x + 26, y + 5, Ui.C_TEXT, false);
			g.text(font, s2, x + 26, y + 16, 0xFF5CFFA8, false);
			hits.add(new Hit(x, y, w, 28, () -> offlineUntil = 0, null));
		}
		boolean playShown = !(view == View.ONLINE && !(sprintView && Online.match != null));
		if (!banner.isEmpty() && now < bannerUntil && playShown && canvasW > 0) {
			// bottom of the mine canvas, just above the hint lines (and above the sprint score strip),
			// so it never covers the header, the "Shop" title / "hired" count, or the worker bay
			boolean sprinting = sprintView && Online.match != null;
			int reserve = sprinting ? 50 : 26;
			int maxW = canvasW - 10;
			int textW = font.width(banner);
			float sc = Math.min(1f, (maxW - 14) / (float) Math.max(1, textW));
			sc = Math.max(0.5f, sc);
			int tw = Math.min(maxW, Math.round(textW * sc) + 14);
			int x = canvasX + (canvasW - tw) / 2;
			int y = canvasY + canvasH - reserve - 17;
			Ui.rrb(g, x, y, tw, 14, 4, 0xF0181822, bannerColor);
			if (sc >= 0.999f) {
				g.text(font, banner, x + (tw - textW) / 2, y + 3, bannerColor, false);
			} else {
				g.pose().pushMatrix();
				g.pose().translate(x + tw / 2f, y + 7);
				g.pose().scale(sc, sc);
				g.text(font, banner, -textW / 2, -4, bannerColor, false);
				g.pose().popMatrix();
			}
		}
		if (!toast.isEmpty() && now < toastUntil) {
			int tw = font.width(toast) + 12;
			int x = px + (pw - tw) / 2, y = py + ph - 30;
			Ui.rrb(g, x, y, tw, 14, 4, 0xF02A1A1E, Ui.C_WARN);
			g.text(font, toast, x + 6, y + 3, Ui.C_TEXT, false);
		}
		// incoming challenge banner while playing solo
		if (!Online.incoming.isEmpty() && view == View.PLAY && !sprintView) {
			Online.Invite inv = Online.incoming.get(0);
			int w = 250, h = 20;
			int x = px + (pw - w) / 2, y = py + ph - 26;
			Ui.rrb(g, x, y, w, h, 4, 0xF01E2A1E, Ui.C_GOOD);
			g.text(font, clipStr(inv.player + " challenges you!", 130), x + 6, y + 6, Ui.C_TEXT, false);
			button(g, x + w - 104, y + 3, 48, 14, "Accept", true, true, () -> Online.accept(inv));
			button(g, x + w - 53, y + 3, 48, 14, "Decline", true, false, () -> Online.decline(inv));
		}
	}

	private void drawSprintResult(GuiGraphicsExtractor g, Online.Match m) {
		hits.clear();
		double mine = m.sprint.netWorth();
		int cmp = m.oppState == 2 ? 1 : Sprint.compare(mine, m.oppWorth);
		int w = 250, h = 104;
		int x = px + (pw - w) / 2, y = py + (ph - h) / 2;
		Ui.rrb(g, x, y, w, h, 6, 0xF814141C, cmp > 0 ? Ui.C_GOOD : cmp < 0 ? Ui.C_BAD : Ui.C_WARN);
		String title = m.oppState == 2 ? "OPPONENT LEFT - YOU WIN" : cmp > 0 ? "YOU WIN!" : cmp < 0 ? "YOU LOSE" : "TIE";
		centered(g, title, x + w / 2, y + 8, cmp > 0 ? Ui.C_GOOD : cmp < 0 ? Ui.C_BAD : Ui.C_WARN);
		centered(g, "You: " + n(mine) + " net worth", x + w / 2, y + 24, Ui.C_TEXT);
		String opp = m.oppState == 2 ? m.name + " left the sprint" : m.name + ": " + n(m.oppWorth) + " net worth" + (m.oppState == 0 ? " (still playing)" : "");
		centered(g, opp, x + w / 2, y + 35, Ui.C_SUB);
		centered(g, "Your solo tycoon was not changed.", x + w / 2, y + 47, Ui.C_SUB);
		String rm = m.iAskedRematch ? (m.theyAskedRematch ? "Starting rematch..." : "Waiting for " + m.name + "...") : m.theyAskedRematch ? "Accept Rematch" : "Rematch";
		boolean canRm = m.oppState != 2 && !m.iAskedRematch && TycoonNet.online();
		greenButton(g, x + 8, y + h - 36, w - 16, 14, rm, canRm, Online::requestRematch);
		button(g, x + 8, y + h - 19, (w - 24) / 2, 14, "Back to Lobby", true, false, () -> {
			Online.endMatch();
			sprintView = false;
			view = View.ONLINE;
		});
		button(g, x + 16 + (w - 24) / 2, y + h - 19, (w - 24) / 2, 14, "Close", true, false, () -> {
			Online.endMatch();
			sprintView = false;
			onClose();
		});
	}
}
