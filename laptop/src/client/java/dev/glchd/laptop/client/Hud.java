package dev.glchd.laptop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/** Small hint when you look at your laptop or stand near it. */
final class Hud {
	private Hud() {
	}

	/** A solid arrow centred on (cx, cy), pointing up when deg = 0, turned clockwise by deg. */
	static void arrow(GuiGraphicsExtractor g, float cx, float cy, float size, double deg, int color, int edge) {
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) Math.toRadians(deg));
		float k = size / 16f;
		g.pose().scale(k, k);
		// 16 x 16 arrow: head rows 0-8, shaft rows 8-16, outline first
		for (int pass = 0; pass < 2; pass++) {
			int c = pass == 0 ? edge : color;
			int o = pass == 0 ? 1 : 0;
			for (int r = 0; r < 9; r++) {
				int half = r;
				g.fill(-half - o, -8 + r - o, half + 1 + o, -8 + r + 1 + o, c);
			}
			g.fill(-3 - o, 1 - o, 4 + o, 8 + o, c);
		}
		g.pose().popMatrix();
	}

	private static void tracker(GuiGraphicsExtractor g, Minecraft mc) {
		FindMy.Loc l = FindMy.tracked();
		if (l == null) {
			return;
		}
		int cx = g.guiWidth() / 2, y = 8;
		String name = l.name;
		String sub = FindMy.sameDim(l) ? FindMy.distance(l) : "In the " + FindMy.dimName(l.dim);
		int w = Math.max(mc.font.width(name), mc.font.width(sub)) + 34;
		g.fill(cx - w / 2, y, cx + w / 2, y + 24, 0x99000000);
		g.text(mc.font, name, cx - w / 2 + 28, y + 3, 0xFFFFFFFF, false);
		g.text(mc.font, sub, cx - w / 2 + 28, y + 13, 0xFFB8E8C0, false);
		double a = FindMy.relAngle(l);
		if (Double.isNaN(a)) {
			g.text(mc.font, "?", cx - w / 2 + 10, y + 8, 0xFFFFD54A, false);
		} else {
			arrow(g, cx - w / 2 + 13, y + 12, 16, a, 0xFF34C759, 0xFF0B3B16);
		}
	}

	static void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden() || !LaptopData.get().enabled) {
			return;
		}
		tracker(g, mc);
		LaptopData.Spot s = LaptopView.spot();
		if (s == null) {
			return;
		}
		Vec3 c = LaptopView.spotCenter(s);
		if (c.distanceTo(mc.player.getEyePosition()) > LaptopView.USE_RANGE) {
			return;
		}
		String t = LaptopView.onCushion() && LaptopData.get().sit ? "[" + LaptopClient.keyName() + "] Sit and use laptop" : "[" + LaptopClient.keyName() + "] Use laptop";
		int w = mc.font.width(t) + 12;
		int x = g.guiWidth() / 2 - w / 2, y = g.guiHeight() / 2 + 14;
		g.fill(x, y, x + w, y + 13, 0x88000000);
		g.text(mc.font, t, x + 6, y + 3, 0xFFFFFFFF, false);
	}
}
