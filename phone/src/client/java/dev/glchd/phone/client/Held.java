package dev.glchd.phone.client;

import dev.glchd.phone.client.ui.Ui;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Held mode: G raises the phone into the offhand corner of your screen. It is drawn over the game (not a menu), so you keep
 * walking, jumping and looking around. Hold the cursor key (Left Alt) to tap it with the mouse while you keep moving, press the
 * interact key (Enter) for full typing focus, arrow keys navigate without the cursor.
 */
public final class Held {
	/** Virtual size the phone UI is laid out in (the phone is centred in it, then scaled and moved into the corner). */
	static final int VW = 200, VH = 360;

	private static @Nullable PhoneScreen scr;
	static boolean up;
	static float raise, focus;
	static boolean suppress;
	/** Tests slow the raise animation down to take a mid-raise screenshot. */
	static volatile float slow = 1f;
	private static long lastNs;
	private static float phase, amp;
	// last drawn transform (for mapping the mouse)
	static float tx, ty, tk = 1f, tcx, tcy;
	private static boolean tFlat;

	private Held() {
	}

	public static PhoneScreen screen() {
		if (scr == null) {
			scr = new PhoneScreen();
			scr.held = true;
			scr.init(VW, VH);
		} else if (scr.width != VW || scr.height != VH || scr.bh <= 0 || scr.bw <= 0) {
			scr.held = true;
			scr.init(VW, VH);
		}
		return scr;
	}

	/**
	 * Computes a safe bottom-left anchor {px, py, k} for the held phone at any GUI scale or window size.
	 * Guarantees the phone never drifts into the middle of the screen even if config offsets are out of range.
	 */
	public static float[] computeSafeAnchor(float heldX, float heldUp, float heldSize, int gw, int gh, int bw, int bh) {
		int safeGw = Math.max(160, gw);
		int safeGh = Math.max(120, gh);
		int safeBw = Math.max(40, bw);
		int safeBh = Math.max(80, bh);
		float sx = Float.isFinite(heldX) ? Math.max(PhoneData.MIN_HELD_X, Math.min(PhoneData.MAX_HELD_X, heldX)) : PhoneData.DEFAULT_HELD_X;
		float su = Float.isFinite(heldUp) ? Math.max(PhoneData.MIN_HELD_UP, Math.min(PhoneData.MAX_HELD_UP, heldUp)) : PhoneData.DEFAULT_HELD_UP;
		float ss = Float.isFinite(heldSize) ? Math.max(PhoneData.MIN_HELD_SIZE, Math.min(PhoneData.MAX_HELD_SIZE, heldSize)) : PhoneData.DEFAULT_HELD_SIZE;
		float k = Math.max(0.30f, Math.min(0.85f, safeGh * ss / safeBh));
		// Also cap width so the phone never exceeds 34% of screen width on narrow / high-GUI-scale windows
		k = Math.min(k, (safeGw * 0.34f) / safeBw);
		float halfW = safeBw * k / 2f;
		float halfH = safeBh * k / 2f;
		float maxLeftEdge = Math.max(4f, Math.min(sx, safeGw * 0.14f));
		float px = maxLeftEdge + halfW;
		// Never allow phone center past 35% of screen width (firmly in left offhand corner)
		px = Math.max(halfW + 4f, Math.min(px, safeGw * 0.35f));
		float py = safeGh - halfH - su * k;
		// Keep anchored near the bottom half of the screen
		float minPy = Math.max(halfH + 8f, safeGh * 0.52f);
		float maxPy = safeGh - halfH + 8f;
		py = Math.max(minPy, Math.min(maxPy, py));
		return new float[] {px, py, k};
	}

	public static boolean isUp() {
		return up;
	}

	public static boolean visible() {
		return raise > 0.01f && !suppress;
	}

	public static void toggle() {
		if (up) {
			lower();
		} else {
			raise();
		}
	}

	public static void raise() {
		PhoneData d = PhoneData.get();
		if (d.enabled && !d.fullscreen) {
			screen();
			up = true;
		}
	}

	public static void lower() {
		up = false;
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof HeldScreen) {
			mc.gui.setScreen(null);
		}
	}

	/** Leaves cursor / typing focus and goes back to walking, the phone stays raised. */
	public static void leaveFocus() {
		Minecraft mc = Minecraft.getInstance();
		if (scr != null) {
			scr.blurInput();
		}
		if (mc.gui.screen() instanceof HeldScreen) {
			mc.gui.setScreen(null);
		}
	}

	static void openFocus(boolean typing) {
		Minecraft mc = Minecraft.getInstance();
		if (up && mc.gui.screen() == null && mc.level != null) {
			mc.gui.setScreen(new HeldScreen(typing));
		}
	}

	/** Client tick: keys that only matter while the phone is held. */
	public static void tick(Minecraft mc) {
		PhoneData d = PhoneData.get();
		if (up && (!d.enabled || d.fullscreen || mc.level == null || mc.player == null)) {
			up = false;
		}
		if (mc.level == null) {
			raise = 0;
		}
		if (!up || mc.gui.screen() != null) {
			while (PhoneClient.CURSOR.consumeClick()) {
			}
			while (PhoneClient.INTERACT.consumeClick()) {
			}
			while (PhoneClient.NAV_UP.consumeClick() | PhoneClient.NAV_DOWN.consumeClick() | PhoneClient.NAV_LEFT.consumeClick() | PhoneClient.NAV_RIGHT.consumeClick()) {
			}
			return;
		}
		PhoneScreen s = screen();
		if (PhoneClient.CURSOR.isDown()) {
			while (PhoneClient.CURSOR.consumeClick()) {
			}
			openFocus(false);
			return;
		}
		while (PhoneClient.INTERACT.consumeClick()) {
			if (s.hasSel()) {
				s.activateSel();
			} else if (s.pageId().equals("LOCK")) {
				s.navigate(0, -1);
			} else {
				openFocus(true);
				return;
			}
		}
		while (PhoneClient.NAV_UP.consumeClick()) {
			s.navigate(0, -1);
		}
		while (PhoneClient.NAV_DOWN.consumeClick()) {
			s.navigate(0, 1);
		}
		while (PhoneClient.NAV_LEFT.consumeClick()) {
			s.navigate(-1, 0);
		}
		while (PhoneClient.NAV_RIGHT.consumeClick()) {
			s.navigate(1, 0);
		}
	}

	private static float ease(float t) {
		t = Math.max(0f, Math.min(1f, t));
		float c1 = 1.2f, c3 = c1 + 1f;
		return 1f + c3 * (float) Math.pow(t - 1f, 3) + c1 * (float) Math.pow(t - 1f, 2);
	}

	private static void step(float dt, Minecraft mc) {
		float target = up ? 1f : 0f;
		float rate = dt / ((up ? 0.55f : 0.35f) * slow);
		raise = raise < target ? Math.min(target, raise + rate) : Math.max(target, raise - rate);
		float ft = mc.gui.screen() instanceof HeldScreen ? 1f : 0f;
		float fr = dt / 0.22f;
		focus = focus < ft ? Math.min(ft, focus + fr) : Math.max(ft, focus - fr);
		Entity p = mc.player;
		if (p != null) {
			Vec3 v = p.getDeltaMovement();
			float speed = (float) Math.sqrt(v.x * v.x + v.z * v.z);
			float target2 = Math.min(1f, speed / 0.2f) * (p.onGround() ? 1f : 0.35f);
			amp += (target2 - amp) * Math.min(1f, 8f * dt);
			phase += speed * 46f * dt;
		}
	}

	/** Called every frame by the HUD element. */
	public static void drawHud(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		long now = System.nanoTime();
		float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (now - lastNs) / 1e9f);
		lastNs = now;
		PhoneData d = PhoneData.get();
		if (mc.level == null || mc.player == null || !d.enabled || d.fullscreen) {
			return;
		}
		step(dt, mc);
		if (raise <= 0.001f) {
			drawBubble(g, mc);
			return;
		}
		if (suppress) {
			return;
		}
		PhoneScreen s = screen();
		int gw = g.guiWidth(), gh = g.guiHeight();
		d.clampHeld();
		float e = ease(raise);
		float[] anchor = computeSafeAnchor(d.heldX, d.heldUp, d.heldSize, gw, gh, s.bw, s.bh);
		float px = anchor[0], py = anchor[1], kHeld = anchor[2];
		float k = kHeld;
		float cx = s.x + s.bw / 2f, cy = s.y + s.bh / 2f;
		float w = d.heldBob ? 1f : 0f;
		px += (float) Math.sin(phase) * amp * 4f * w;
		py += Math.abs((float) Math.cos(phase)) * amp * 5f * w;
		py += (1f - e) * (s.bh * kHeld + 30f);
		float rot = 0f;
		float t = Math.min(1f, raise / 0.6f);
		float flip = (float) Math.cos(Math.PI * (1f - Math.max(0f, Math.min(1f, t))));
		boolean back = flip < 0f;
		float sxk = Math.max(0.02f, Math.abs(flip));
		g.pose().pushMatrix();
		g.pose().translate(px, py);
		g.pose().scale(k * sxk, k);
		g.pose().translate(-cx, -cy);
		tx = px;
		ty = py;
		tk = k;
		tcx = cx;
		tcy = cy;
		tFlat = raise >= 0.99f;
		if (back) {
			drawAngled(g, s, -1000, -1000, true);
		} else {
			int lmx = -1000, lmy = -1000;
			if (tFlat) {
				double mxs = mc.mouseHandler.getScaledXPos(mc.getWindow()), mys = mc.mouseHandler.getScaledYPos(mc.getWindow());
				double[] lm = toLocal(mxs, mys);
				if (lm != null) {
					lmx = (int) lm[0];
					lmy = (int) lm[1];
				}
			}
			drawAngled(g, s, lmx, lmy, false);
			// left (offhand) arm and hand gripping the lower-left edge of the phone, drawn over the bezel but clipped off the screen
		}
		g.pose().popMatrix();
		// left (offhand) arm and hand gripping the lower-left edge of the phone (screen space, over the bezel, clipped off the screen area)
		if (!back) {
			drawArm(g, mc, px, py, k, cx, cy, s, e);
		}
	}

	/**
	 * The player's left arm, drawn from the skin like a first-person held item: it comes up from the bottom-left corner and the
	 * hand grips the lower-left edge of the phone. The phone itself is not moved.
	 */
	/**
	 * Left fist and forearm holding the phone: the forearm comes up from the bottom-left of the screen and the fist grips the
	 * lower-left edge of the phone, with fingers wrapped over the left bezel. Drawn from the player's skin, unrotated-safe:
	 * the forearm is drawn as an upright textured quad rotated about its fist end.
	 */
	private static void drawArm(GuiGraphicsExtractor g, Minecraft mc, float px, float py, float k, float cx, float cy, PhoneScreen s, float e) {
		int gh = g.guiHeight();
		if (mc.player == null || !(mc.player instanceof net.minecraft.client.player.AbstractClientPlayer ap)) {
			return;
		}
		net.minecraft.world.entity.player.PlayerSkin skin = ap.getSkin();
		net.minecraft.resources.Identifier tex = skin.body().texturePath();
		boolean slim = skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		int aw = slim ? 3 : 4;
		// cx is the phone centre in the 200-wide held layout (cx = s.x + s.bw / 2), so the left edge is px - (cx - s.x) * k
		float left = px - (cx - s.x) * k;
		float phoneBottom = py + (s.y + s.bh - cy) * k;
		float pw = s.bw * k;
		float wpx = Math.max(20f, pw * 0.36f);
		float u = wpx / aw;
		// fist centre: just left of the phone's left edge, lower part of the phone
		float fx = left - wpx * 0.30f + 19f;
		float fy = phoneBottom - s.bh * k * 0.14f + (1f - e) * 90f;
		float ang = (float) Math.toRadians(22); // forearm leans down-left from the fist
		float len = (gh - fy) / (float) Math.cos(ang) + 6f * u;
		var rp = net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
		int innerLeft = Math.round(left + 5f * k + 0.5f);
		int innerBot = Math.round(phoneBottom - 3f * k);
		g.enableScissor(0, 0, Math.max(1, innerLeft), gh + 10);
		drawArmPart(g, rp, tex, fx, fy, ang, wpx, u, len, aw);
		g.disableScissor();
		if (innerBot < gh) {
			g.enableScissor(0, Math.max(0, innerBot), g.guiWidth(), gh + 10);
			drawArmPart(g, rp, tex, fx, fy, ang, wpx, u, len, aw);
			g.disableScissor();
		}
	}

	private static void drawArmPart(GuiGraphicsExtractor g, com.mojang.renderpearl.api.pipeline.RenderPipeline rp, net.minecraft.resources.Identifier tex,
			float fx, float fy, float ang, float wpx, float u, float len, int aw) {
		int wi = Math.round(wpx);
		int li = Math.round(len);
		// forearm: local origin at the fist end, drawn downward (local +y) then rotated by ang so it leans left
		g.pose().pushMatrix();
		g.pose().translate(fx, fy - u * 2.5f);
		g.pose().rotate(ang);
		int x0 = -wi / 2;
		// skin of the left arm front (36,52) then sleeve (52,52); v 52..64 = shoulder..hand.
		// negative source height flips it so the hand end (v 64) is at the fist on top and the shoulder runs down off screen
		g.blit(rp, tex, x0, 0, 36f, 64f, wi, li, aw, -12, 64, 64);
		g.blit(rp, tex, x0, 0, 52f, 64f, wi, li, aw, -12, 64, 64);
		g.pose().popMatrix();
		// fist: skin block at the grip, slightly wider than the forearm
		int fw = Math.round(wpx * 1.05f), fh = Math.round(u * 4.2f);
		int fxx = Math.round(fx - fw / 2f), fyy = Math.round(fy - fh / 2f);
		g.blit(rp, tex, fxx, fyy, 44f, 52f, fw, fh, aw, 4, 64, 64);
		// fingers wrapped over the left edge of the phone: three short skin bars to the right of the fist
		int bw2 = Math.round(u * 2.4f), bh2 = Math.max(2, Math.round(u * 1.0f));
		for (int i = 0; i < 3; i++) {
			int yy = fyy + Math.round(fh * 0.12f) + i * Math.round(u * 1.3f);
			g.blit(rp, tex, fxx + fw - Math.round(u * 0.5f), yy, 44f, 53f + i, bw2, bh2, aw, 1, 64, 64);
		}
	}

	// ---- angled perspective look (reference: bottom wider and closer, top narrower and tilted away, slight lean)
	static final float P_TOP = 0.88f, P_BOT = 1.0f, P_LEAN = 5f;
	static final int STRIPS = 36;

	static float pScale(PhoneScreen s, double ly) {
		double v = (ly - s.y) / s.bh;
		v = Math.max(-0.05, Math.min(1.05, v));
		return (float) (P_TOP + (P_BOT - P_TOP) * v);
	}

	static float pLean(PhoneScreen s, double ly) {
		double v = (ly - s.y) / s.bh;
		v = Math.max(-0.05, Math.min(1.05, v));
		return (float) (P_LEAN * (v - 0.5));
	}

	/** Draw the held phone in horizontal strips, each scaled for the perspective. Pose must be the phone layout pose. */
	private static void drawAngled(GuiGraphicsExtractor g, PhoneScreen s, int lmx, int lmy, boolean back) {
		float top = s.y - 3, bot = s.y + s.bh + 3;
		for (int i = 0; i < STRIPS; i++) {
			float y0 = top + (bot - top) * i / STRIPS, y1 = top + (bot - top) * (i + 1) / STRIPS;
			float mid = (y0 + y1) / 2f;
			float sc = pScale(s, mid), sh = pLean(s, mid);
			g.enableScissor(s.x - 30, (int) Math.floor(y0) - 1, s.x + s.bw + 30, (int) Math.ceil(y1) + 1);
			g.pose().pushMatrix();
			g.pose().translate(cx0(s) + sh, cy0(s));
			g.pose().scale(sc, 1f); // x only: scaling y per strip left gaps (seams)
			g.pose().translate(-cx0(s), -cy0(s));
			if (back) {
				s.drawBack(g);
			} else {
				s.drawHeld(g, lmx, lmy, 0f);
				g.pose().pushMatrix();
				g.pose().translate(s.x, s.y);
				Banner.draw(g, mc0().font, s.bw);
				g.pose().popMatrix();
			}
			g.pose().popMatrix();
			g.disableScissor();
		}
	}

	private static float cx0(PhoneScreen s) {
		return s.x + s.bw / 2f;
	}

	private static float cy0(PhoneScreen s) {
		return s.y + s.bh / 2f;
	}

	private static Minecraft mc0() {
		return Minecraft.getInstance();
	}

	/** Mouse position on screen -> phone layout coordinates, or null while the phone is moving. */
	static double @Nullable [] toLocal(double mx, double my) {
		if (!tFlat) {
			return null;
		}
		double u = (mx - tx) / tk, w = (my - ty) / tk;
		PhoneScreen s = screen();
		double cx = s.x + s.bw / 2.0;
		double ly = s.y + s.bh / 2.0 + w;
		double sc = pScale(s, ly), sh = pLean(s, ly);
		double lx = cx + (u - sh) / sc;
		return new double[]{lx, ly};
	}

	/** Where a registered control is on screen right now (GUI units), for tests. */
	static int @Nullable [] screenRect(String id) {
		int[] r = PhoneScreen.RECTS.get(id);
		if (r == null) {
			return null;
		}
		PhoneScreen s = screen();
		double cx = s.x + s.bw / 2.0, cy = s.y + s.bh / 2.0;
		double lx = r[0] + r[2] / 2.0, ly = r[1] + r[3] / 2.0;
		double sc = pScale(s, ly), sh = pLean(s, ly);
		double sxp = tx + (cx + (lx - cx) * sc + sh - tcx) * tk;
		double syp = ty + (ly - tcy) * tk;
		return new int[]{(int) Math.round(sxp - r[2] * tk * sc / 2), (int) Math.round(syp - r[3] * tk * sc / 2), (int) Math.round(r[2] * tk * sc), (int) Math.round(r[3] * tk * sc)};
	}

	/** Small call bubble while the phone is lowered: the call and its live camera keep running. */
	private static void drawBubble(GuiGraphicsExtractor g, Minecraft mc) {
		if (Call.state == Call.State.IDLE || Call.peer == null) {
			return;
		}
		String who = Call.peer;
		int x = 6, y = 6, w = 92, h = 48;
		Ui.rrb(g, x, y, w, h, 8, 0xE61C1C1E, 0xFF48484A);
		var live = Call.state == Call.State.ACTIVE ? Selfie.find(who, PhoneData.get().cam.liveDist) : null;
		boolean showed = false;
		if (live != null) {
			PhoneData.Cam cam = PhoneData.get().cam;
			SelfieCam.want(SelfieCam.MAIN, live.getId(), 160, 240, cam.dist, 0f, cam.fov, 10);
			if (SelfieCam.ready(SelfieCam.MAIN)) {
				SelfieCam.draw(g, SelfieCam.MAIN, x + 4, y + 4, x + 4 + 28, y + 4 + 40, false);
				showed = true;
			}
		}
		int tx0 = x + (showed ? 36 : 8);
		g.text(mc.font, mc.font.plainSubstrByWidth(who, w - (showed ? 40 : 12)), tx0, y + 8, 0xFFFFFFFF, false);
		String st = Call.state == Call.State.ACTIVE ? Call.timer() : Call.state == Call.State.RINGING ? "ringing" : "calling";
		g.text(mc.font, st, tx0, y + 20, 0xFF30D158, false);
		g.text(mc.font, PhoneClient.keyName() + " = phone", tx0, y + 32, 0xFF8E8E93, false);
	}

	static void movementSync() {
		KeyMapping.setAll();
	}
}
