package dev.glchd.memorymatch.client;

import dev.glchd.memorymatch.client.ui.Ui;
import dev.glchd.memorymatch.core.MemoryDeck;
import dev.glchd.memorymatch.core.MemoryGame;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Draws a memory board: crisp dark card backs with an embossed pattern, smooth horizontal squeeze flips,
 * real 3D mob models / real item icons on the faces, glowing match flash and emerald rim on matched cards.
 */
public final class BoardView {
	public static final long FLIP_MS = 260;
	public static final long FLASH_MS = 650;

	private static final Map<String, ItemStack> STACKS = new HashMap<>();
	private final boolean[] shown = new boolean[64];
	private final long[] flipAt = new long[64];
	private final long[] matchAt = new long[64];
	private final boolean[] wasMatched = new boolean[64];
	private MemoryGame bound;
	private boolean primed;

	public int x, y, w, h;
	public int cols, rows;
	public int cardW, cardH, gap = 3;

	/** Resets animation state when a new game is shown. */
	public void bind(MemoryGame g) {
		if (bound != g) {
			bound = g;
			primed = false;
			java.util.Arrays.fill(shown, false);
			java.util.Arrays.fill(flipAt, 0);
			java.util.Arrays.fill(matchAt, 0);
			java.util.Arrays.fill(wasMatched, false);
		}
	}

	public void layout(MemoryGame g, int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		cols = g.size.cols;
		rows = g.size.rows;
		cardW = (w - gap * (cols - 1)) / cols;
		cardH = (h - gap * (rows - 1)) / rows;
		// centre the grid
		int gw = cardW * cols + gap * (cols - 1);
		int gh = cardH * rows + gap * (rows - 1);
		this.x = x + (w - gw) / 2;
		this.y = y + (h - gh) / 2;
	}

	public int cardX(int i) {
		return x + (i % cols) * (cardW + gap);
	}

	public int cardY(int i) {
		return y + (i / cols) * (cardH + gap);
	}

	public int cardAt(double mx, double my) {
		if (bound == null) {
			return -1;
		}
		for (int i = 0; i < bound.deck.length; i++) {
			int cx = cardX(i), cy = cardY(i);
			if (mx >= cx && mx < cx + cardW && my >= cy && my < cy + cardH) {
				return i;
			}
		}
		return -1;
	}

	private void track(MemoryGame g, long now) {
		for (int i = 0; i < g.deck.length; i++) {
			boolean face = g.up[i] || g.matched[i];
			if (!primed) {
				shown[i] = face;
			} else if (face != shown[i]) {
				shown[i] = face;
				flipAt[i] = now;
			}
			if (g.matched[i] && !wasMatched[i]) {
				matchAt[i] = primed ? now : now - FLASH_MS;
			}
			wasMatched[i] = g.matched[i];
		}
		primed = true;
	}

	public void draw(GuiGraphicsExtractor g, Font font, MemoryGame game, int mouseX, int mouseY, boolean animate, boolean interactive, long now) {
		bind(game);
		track(game, now);
		int hover = interactive ? cardAt(mouseX, mouseY) : -1;
		for (int i = 0; i < game.deck.length; i++) {
			drawCard(g, font, game, i, i == hover && !game.up[i] && !game.matched[i], animate, now);
		}
	}

	private void drawCard(GuiGraphicsExtractor g, Font font, MemoryGame game, int i, boolean hover, boolean animate, long now) {
		int cx = cardX(i), cy = cardY(i);
		boolean face = shown[i];
		float t = 1f;
		if (animate && flipAt[i] > 0) {
			t = Math.min(1f, (now - flipAt[i]) / (float) FLIP_MS);
		}
		// squeeze: width goes 1 -> 0 during the first half, 0 -> 1 during the second; the visible side swaps at the middle
		float squeeze = 1f;
		boolean drawFace = face;
		if (t < 1f) {
			squeeze = Math.abs(1f - 2f * t);
			drawFace = t < 0.5f ? !face : face;
			squeeze = Math.max(0.06f, squeeze);
		}
		int vw = Math.max(2, Math.round(cardW * squeeze));
		int vx = cx + (cardW - vw) / 2;
		boolean matched = game.matched[i];
		float flash = 0f;
		if (matched && matchAt[i] > 0 && now - matchAt[i] < FLASH_MS) {
			flash = 1f - (now - matchAt[i]) / (float) FLASH_MS;
		}

		if (!drawFace) {
			drawBack(g, vx, cy, vw, cardH, hover, squeeze);
			return;
		}
		int border = matched ? 0xFF3FBF6A : 0xFF3A3A52;
		int fill = matched ? 0xFF16241C : 0xFF1E1E2A;
		if (flash > 0) {
			border = Ui.mix(border, 0xFFB8FFD0, flash);
			fill = Ui.mix(fill, 0xFF2E8B4E, flash * 0.7f);
		}
		Ui.rrb(g, vx, cy, vw, cardH, 3, fill, border);
		if (matched) {
			g.fill(vx + 2, cy + cardH - 2, vx + vw - 2, cy + cardH - 1, Ui.withAlpha(0x3FBF6A, 160));
		}
		if (squeeze < 0.45f || vw < 10) {
			return;
		}
		String f = game.deck[i];
		int pad = 2;
		int fx0 = cx + pad, fy0 = cy + pad, fx1 = cx + cardW - pad, fy1 = cy + cardH - pad;
		boolean labelFits = cardH >= 44 && squeeze > 0.8f;
		if (labelFits) {
			fy1 -= 8;
		}
		if (MemoryDeck.isMob(f)) {
			int size = Math.max(6, Math.min(cardW, fy1 - fy0) * 3 / 5);
			// the entity renderer rect follows the squeeze so the model narrows with the card
			int mx0 = vx + pad, mx1 = vx + vw - pad;
			boolean drawn = squeeze > 0.85f
				? MobModels.draw(g, MemoryDeck.key(f), fx0, fy0, fx1, fy1, size, true, i, cx, cy, cx + cardW, cy + cardH)
				: MobModels.draw(g, MemoryDeck.key(f), mx0, fy0, mx1, fy1, Math.max(4, Math.round(size * squeeze)), false, i, vx, cy, vx + vw, cy + cardH);
			if (!drawn) {
				int s = Math.max(6, Math.min(vw - 8, fy1 - fy0 - 4));
				Ui.rrb(g, vx + (vw - s) / 2, fy0 + (fy1 - fy0 - s) / 2, s, s, 3, MobModels.fallbackColor(f), 0xFF000000);
				String ini = MemoryDeck.label(f).substring(0, 1);
				g.text(font, ini, vx + (vw - font.width(ini)) / 2, fy0 + (fy1 - fy0 - 8) / 2, 0xFF101016, false);
			}
		} else {
			float scale = Math.max(0.75f, Math.min(cardW, fy1 - fy0) / 20f);
			item(g, MemoryDeck.key(f), vx + vw / 2f, (fy0 + fy1) / 2f, scale * Math.max(0.2f, squeeze), vx, cy, vx + vw, cy + cardH);
		}
		if (labelFits) {
			String n = MemoryDeck.label(f);
			if (font.width(n) <= cardW - 4) {
				g.text(font, n, cx + (cardW - font.width(n)) / 2, cy + cardH - 10, matched ? 0xFFB8E8C8 : Ui.C_TEXT, false);
			}
		}
		if (matched && squeeze > 0.8f) {
			// small check / sparkle accent in the top-right corner
			int sx = cx + cardW - 7, sy = cy + 3;
			int col = flash > 0 ? 0xFFE8FFF0 : 0xFF7DDC9A;
			g.fill(sx, sy + 2, sx + 1, sy + 4, col);
			g.fill(sx + 1, sy + 3, sx + 2, sy + 5, col);
			g.fill(sx + 2, sy + 2, sx + 3, sy + 4, col);
			g.fill(sx + 3, sy + 1, sx + 4, sy + 3, col);
			g.fill(sx + 4, sy, sx + 5, sy + 2, col);
		}
		if (flash > 0.3f && squeeze > 0.8f) {
			// sparkles
			int a = (int) (flash * 255);
			g.fill(cx + 3, cy + 3, cx + 4, cy + 4, Ui.withAlpha(0xFFFFFF, a));
			g.fill(cx + cardW - 4, cy + cardH - 5, cx + cardW - 3, cy + cardH - 4, Ui.withAlpha(0xFFFFFF, a));
		}
	}

	private void drawBack(GuiGraphicsExtractor g, int vx, int cy, int vw, int ch, boolean hover, float squeeze) {
		Ui.rrb(g, vx, cy, vw, ch, 3, hover ? 0xFF262638 : 0xFF1A1A26, hover ? Ui.C_ACCENT : 0xFF32324A);
		if (vw < 8 || ch < 8) {
			return;
		}
		// inner frame
		g.fill(vx + 2, cy + 2, vx + vw - 2, cy + 3, 0xFF2A2A3C);
		g.fill(vx + 2, cy + ch - 3, vx + vw - 2, cy + ch - 2, 0xFF2A2A3C);
		if (squeeze > 0.5f) {
			g.fill(vx + 2, cy + 2, vx + 3, cy + ch - 2, 0xFF2A2A3C);
			g.fill(vx + vw - 3, cy + 2, vx + vw - 2, cy + ch - 2, 0xFF2A2A3C);
			// embossed diamond lattice
			int ccx = vx + vw / 2, ccy = cy + ch / 2;
			int r = Math.max(2, Math.min(vw, ch) / 5);
			for (int d = -r; d <= r; d++) {
				int half = r - Math.abs(d);
				int yy = ccy + d;
				if (half == 0) {
					g.fill(ccx, yy, ccx + 1, yy + 1, 0xFF34344C);
				} else {
					g.fill(ccx - half, yy, ccx - half + 1, yy + 1, 0xFF34344C);
					g.fill(ccx + half, yy, ccx + half + 1, yy + 1, 0xFF34344C);
				}
			}
			if (r >= 3) {
				g.fill(ccx - 1, ccy - 1, ccx + 2, ccy + 2, 0xFF3E3E5A);
			}
			// corner dots
			if (vw > 16 && ch > 16) {
				g.fill(vx + 4, cy + 4, vx + 5, cy + 5, 0xFF30304A);
				g.fill(vx + vw - 5, cy + 4, vx + vw - 4, cy + 5, 0xFF30304A);
				g.fill(vx + 4, cy + ch - 5, vx + 5, cy + ch - 4, 0xFF30304A);
				g.fill(vx + vw - 5, cy + ch - 5, vx + vw - 4, cy + ch - 4, 0xFF30304A);
			}
		}
		if (hover) {
			g.fill(vx + 1, cy + 1, vx + vw - 1, cy + ch - 1, Ui.C_HOVER);
		}
	}

	static ItemStack stack(String id) {
		return STACKS.computeIfAbsent(id, k -> {
			Identifier rid = Identifier.tryParse("minecraft:" + k);
			if (rid != null && BuiltInRegistries.ITEM.containsKey(rid)) {
				return new ItemStack(BuiltInRegistries.ITEM.getValue(rid));
			}
			return ItemStack.EMPTY;
		});
	}

	static void item(GuiGraphicsExtractor g, String id, float cx, float cy, float scale, int clipX0, int clipY0, int clipX1, int clipY1) {
		ItemStack s = stack(id);
		if (s.isEmpty()) {
			return;
		}
		g.enableScissor(clipX0, clipY0, clipX1, clipY1);
		try {
			g.pose().pushMatrix();
			g.pose().translate(cx, cy);
			g.pose().scale(scale, scale);
			g.item(s, -8, -8);
			g.pose().popMatrix();
		} finally {
			g.disableScissor();
		}
	}
}
