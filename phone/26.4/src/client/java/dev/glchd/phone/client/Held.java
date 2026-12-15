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
		}
		return scr;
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
		float e = ease(raise);
		float fe = Math.max(0f, Math.min(1f, focus));
		fe = 0f; // the phone stays in the same spot in every held state
		float kHeld = Math.max(0.3f, Math.min(0.85f, gh * 0.68f / s.bh));
		float kFocus = Math.min(1.2f, (gh - 8f) / s.bh);
		float k = kHeld + (kFocus - kHeld) * fe;
		float cx = s.x + s.bw / 2f, cy = s.y + s.bh / 2f;
		float hx = 16f + s.bw * kHeld / 2f, hy = gh - s.bh * kHeld / 2f + 6f * kHeld;
		float fx = gw * 0.5f, fy = gh * 0.5f;
		float px = hx + (fx - hx) * fe, py = hy + (fy - hy) * fe;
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
			s.drawBack(g);
		} else {
			int lmx = -1000, lmy = -1000;
			if (tFlat) {
				double mxs = mc.mouseHandler.getScaledXPos(mc.getWindow()), mys = mc.mouseHandler.getScaledYPos(mc.getWindow());
				lmx = (int) ((mxs - tx) / tk + tcx);
				lmy = (int) ((mys - ty) / tk + tcy);
			}
			s.drawHeld(g, lmx, lmy, 0f);
			g.pose().pushMatrix();
			g.pose().translate(s.x, s.y);
			Banner.draw(g, mc.font, s.bw);
			g.pose().popMatrix();
		}
		g.pose().popMatrix();
	}

	/** Mouse position on screen -> phone layout coordinates, or null while the phone is moving. */
	static double @Nullable [] toLocal(double mx, double my) {
		if (!tFlat) {
			return null;
		}
		return new double[]{(mx - tx) / tk + tcx, (my - ty) / tk + tcy};
	}

	/** Where a registered control is on screen right now (GUI units), for tests. */
	static int @Nullable [] screenRect(String id) {
		int[] r = PhoneScreen.RECTS.get(id);
		if (r == null) {
			return null;
		}
		return new int[]{Math.round((r[0] - tcx) * tk + tx), Math.round((r[1] - tcy) * tk + ty), Math.round(r[2] * tk), Math.round(r[3] * tk)};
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
