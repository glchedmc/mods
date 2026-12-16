package dev.glchd.laptop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * The 3D laptop drawn on the counter (client-side picture, like a particle: nothing exists on the server). MacBook-style:
 * aluminium unibody, black keys, trackpad, a lid on a hinge that opens smoothly, and a lit screen that shows the desktop
 * (wallpaper, menu bar, dock, the front window) while it is awake.
 */
public final class LaptopRenderer {
	static final float W = 0.60f, D = 0.42f, BASE_H = 0.026f, LID_T = 0.012f;
	static final float OPEN_DEG = 108f;
	/** The model is built in "laptop units" and drawn at this scale, so it is about one block wide on the counter. */
	static final float SCALE = 1.5f;
	/** Plain white texture: colours come from the vertices, so the model is drawn as solid, depth-tested geometry with world light. */
	static final net.minecraft.resources.Identifier WHITE = net.minecraft.resources.Identifier.fromNamespaceAndPath("laptop", "textures/misc/white.png");
	private static final int FULL_BRIGHT = 0xF000F0;

	private LaptopRenderer() {
	}

	static final int[][] BODY = {
		{0xFFC9CCD1, 0xFF1B1B1D, 0xFFB6B9BE}, // Silver: body, keys, trackpad
		{0xFF35363A, 0xFF101012, 0xFF2C2D31}, // Space Black
		{0xFF2C3542, 0xFF0F1216, 0xFF263040}, // Midnight
		{0xFFE5DECF, 0xFF1D1C1A, 0xFFD7D0C1}, // Starlight
	};
	public static final String[] BODY_NAMES = {"Silver", "Space Black", "Midnight", "Starlight"};

	/** Middle of the screen in world space (for the camera). */
	public static Vec3 screenCenter(LaptopData.Spot s, float lidK) {
		float a = (float) Math.toRadians(OPEN_DEG * lidK);
		float[] p = lidPoint(0f, 0f, D * 0.5f, a);
		return world(s, p[0], p[1], p[2]);
	}

	private static Vec3 world(LaptopData.Spot s, float lx, float ly, float lz) {
		double y = Math.toRadians(s.yaw);
		double sin = Math.sin(y), cos = Math.cos(y);
		// local +x = your right, +z = toward you (front), +y = up
		double wx = lx * -cos + lz * sin;
		double wz = lx * -sin + lz * -cos;
		return new Vec3(s.x + 0.5 + wx * SCALE, s.y + s.top + ly * SCALE, s.z + 0.5 + wz * SCALE);
	}

	/** Lid local point (x across, y thickness, z from hinge toward the front edge when closed) rotated open by a. */
	static float[] lidPoint(float x, float y, float z, float a) {
		float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
		float ny = y * cos + z * sin;
		float nz = -y * sin + z * cos;
		return new float[] {x, BASE_H + 0.001f + ny, -D / 2f + nz};
	}

	public static void submit(LevelRenderState ls, PoseStack ps, SubmitNodeCollector sc) {
		LaptopView.frame();
		LaptopData.Spot s = LaptopView.spot();
		Minecraft mc = Minecraft.getInstance();
		if (s == null || mc.level == null || !LaptopData.get().enabled) {
			return;
		}
		Vec3 cp = ls.cameraRenderState.pos;
		if (cp.distanceToSqr(s.x + 0.5, s.y + 0.5, s.z + 0.5) > 64 * 64) {
			return;
		}
		BlockPos lp = new BlockPos(s.x, s.y + (s.top >= 0.999f ? 1 : 0), s.z);
		int sky = mc.level.getBrightness(LightLayer.SKY, lp) - mc.level.getSkyDarken();
		int blk = mc.level.getBrightness(LightLayer.BLOCK, lp);
		int packed = Math.max(0, Math.min(15, blk)) << 4 | Math.max(0, Math.min(15, sky + mc.level.getSkyDarken())) << 20;
		float lidK = LaptopView.ease(LaptopView.lid);
		ps.pushPose();
		ps.translate(s.x + 0.5 - cp.x, s.y + s.top - cp.y, s.z + 0.5 - cp.z);
		ps.scale(SCALE, SCALE, SCALE);
		sc.submitCustomGeometry(ps, RenderTypes.entityCutout(WHITE), (pose, buf) -> new Emit(pose, buf, s.yaw, packed).laptop(lidK));
		ps.popPose();
	}

	private static final class Emit {
		final PoseStack.Pose pose;
		final VertexConsumer buf;
		final float sin, cos;
		final int light;
		boolean glow;
		float lidA = 0f;
		boolean onLid;

		Emit(PoseStack.Pose pose, VertexConsumer buf, float yaw, int light) {
			this.pose = pose;
			this.buf = buf;
			double y = Math.toRadians(yaw);
			this.sin = (float) Math.sin(y);
			this.cos = (float) Math.cos(y);
			this.light = light;
		}

		private void v(float x, float y, float z, int c) {
			float yy = y, zz = z;
			if (onLid) {
				float[] p = lidPoint(x, y, z, lidA);
				yy = p[1];
				zz = p[2];
			}
			float wx = x * -cos + zz * sin;
			float wz = x * -sin + zz * -cos;
			org.joml.Vector3f t = pose.pose().transformPosition(wx, yy, wz, new org.joml.Vector3f());
			org.joml.Vector3f n = pose.transformNormal(0f, 1f, 0f, new org.joml.Vector3f());
			buf.addVertex(t.x, t.y, t.z, c, 0.5f, 0.5f, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, glow ? FULL_BRIGHT : light, n.x, n.y, n.z);
		}

		private int shade(int c, float f, boolean lit) {
			float k = f;
			int r = Math.min(255, (int) ((c >> 16 & 255) * k)), g = Math.min(255, (int) ((c >> 8 & 255) * k)), b = Math.min(255, (int) ((c & 255) * k));
			return (c & 0xFF000000) | r << 16 | g << 8 | b;
		}

		/** Flat quad on a plane of constant y. */
		private void flat(float x0, float z0, float x1, float z1, float y, int c) {
			v(x0, y, z0, c);
			v(x0, y, z1, c);
			v(x1, y, z1, c);
			v(x1, y, z0, c);
		}

		private void box(float x0, float y0, float z0, float x1, float y1, float z1, int c, boolean lit) {
			int top = shade(c, 1.0f, lit), bot = shade(c, 0.55f, lit), ns = shade(c, 0.82f, lit), ew = shade(c, 0.7f, lit);
			flat(x0, z0, x1, z1, y1, top);
			flat(x0, z0, x1, z1, y0, bot);
			v(x0, y0, z0, ns); v(x1, y0, z0, ns); v(x1, y1, z0, ns); v(x0, y1, z0, ns);
			v(x0, y0, z1, ns); v(x0, y1, z1, ns); v(x1, y1, z1, ns); v(x1, y0, z1, ns);
			v(x0, y0, z0, ew); v(x0, y1, z0, ew); v(x0, y1, z1, ew); v(x0, y0, z1, ew);
			v(x1, y0, z0, ew); v(x1, y0, z1, ew); v(x1, y1, z1, ew); v(x1, y1, z0, ew);
		}

		void laptop(float lidK) {
			LaptopData d = LaptopData.get();
			int[] col = BODY[Math.floorMod(d.body, BODY.length)];
			float hw = W / 2f, hd = D / 2f;
			// soft contact shadow
			onLid = false;
			// base unibody
			box(-hw, 0.003f, -hd, hw, BASE_H, hd, col[0], true);
			box(-hw + 0.02f, 0.0f, -hd + 0.02f, hw - 0.02f, 0.003f, hd - 0.02f, 0xFF2A2A2C, true); // rubber feet strip
			float ky = BASE_H + 0.0012f;
			// keyboard: 6 rows, MacBook layout-ish
			float kx0 = -0.255f, kx1 = 0.255f, kz0 = -hd + 0.05f;
			float[] rowH = {0.016f, 0.026f, 0.026f, 0.026f, 0.026f, 0.026f};
			int[] cols = {14, 14, 14, 13, 12, 9};
			float z = kz0;
			int key = shade(col[1], 1f, true);
			for (int r = 0; r < 6; r++) {
				int n = cols[r];
				float gap = 0.004f;
				float total = kx1 - kx0;
				if (r == 5) {
					// bottom row: small keys, wide space bar in the middle
					float unit = (total - gap * 8) / 14f;
					float x = kx0;
					float[] widths = {unit, unit, unit, unit * 1.3f, unit * 5.4f, unit * 1.3f, unit, unit, unit};
					for (float w : widths) {
						flat(x, z, x + w, z + rowH[r] - gap, ky, key);
						x += w + gap;
					}
				} else {
					float kw = (total - gap * (n - 1)) / n;
					for (int i = 0; i < n; i++) {
						float x = kx0 + i * (kw + gap);
						flat(x, z, x + kw, z + rowH[r] - gap, ky, key);
					}
				}
				z += rowH[r];
			}
			// trackpad
			flat(-0.115f, z + 0.02f, 0.115f, hd - 0.025f, ky - 0.0006f, shade(col[2], 1f, true));
			// hinge
			box(-hw + 0.06f, BASE_H - 0.004f, -hd - 0.006f, hw - 0.06f, BASE_H + 0.008f, -hd + 0.004f, shade(col[0], 0.6f, false), true);

			// ---- lid
			onLid = true;
			lidA = (float) Math.toRadians(OPEN_DEG * lidK);
			box(-hw, 0f, 0f, hw, LID_T, D, col[0], true);
			// logo on the back (glows softly when the screen is on)
			float logoK = lidK > 0.3f ? 1f : 0.6f;
			int logo = shade(0xFFF4F4F6, logoK, lidK < 0.3f);
			this.glow = lidK > 0.3f;
			octagon(0f, LID_T + 0.0008f, D * 0.5f, 0.032f, logo);
			this.glow = false;
			// screen side (faces down when closed, toward you when open)
			float sy = -0.0008f;
			flat(-hw + 0.004f, 0.004f, hw - 0.004f, D - 0.004f, sy, 0xFF050506);
			if (lidK > 0.05f) {
				glow = true;
				drawScreen(-hw + 0.016f, 0.018f, hw - 0.016f, D - 0.03f, sy - 0.0006f, lidK);
				glow = false;
			}
		}

		private void octagon(float cx, float y, float cz, float r, int c) {
			for (int i = 0; i < 8; i++) {
				double a0 = Math.PI * 2 * i / 8, a1 = Math.PI * 2 * (i + 1) / 8;
				v(cx, y, cz, c);
				v(cx + (float) Math.cos(a0) * r, y, cz + (float) Math.sin(a0) * r, c);
				v(cx + (float) Math.cos(a1) * r, y, cz + (float) Math.sin(a1) * r, c);
				v(cx, y, cz, c);
			}
		}

		/** Screen content. z0 = hinge side (bottom of the picture), z1 = top edge. x0 = your left. */
		private void drawScreen(float x0, float z0, float x1, float z1, float y, float lidK) {
			LaptopData d = LaptopData.get();
			boolean awake = LaptopView.using || LaptopView.lid > 0.6f;
			float bright = awake ? Math.min(1f, (lidK - 0.3f) / 0.5f) : 0f;
			if (bright <= 0f) {
				return;
			}
			int[] wp = Desktop.WALLPAPERS[Math.floorMod(d.wallpaper, Desktop.WALLPAPERS.length)].colors();
			int bands = 10;
			for (int i = 0; i < bands; i++) {
				float t0 = i / (float) bands, t1 = (i + 1) / (float) bands;
				int c = shade(Desktop.gradAt(wp, 1f - (t0 + t1) / 2f), bright, false);
				// wallpaper strip (mirror x so it reads correctly from the front)
				flat(x0, z0 + (z1 - z0) * t0, x1, z0 + (z1 - z0) * t1, y, c);
			}
			float h = z1 - z0, w = x1 - x0;
			boolean dark = Desktop.dark();
			// menu bar
			flat(x0, z1 - h * 0.045f, x1, z1, y - 0.0003f, shade(dark ? 0xFF1C1C20 : 0xFFEDEDF2, bright, false));
			// front window
			if (LaptopView.using) {
				float wx0 = x0 + w * 0.2f, wx1 = x1 - w * 0.2f, wz0 = z0 + h * 0.22f, wz1 = z1 - h * 0.12f;
				flat(wx0, wz0, wx1, wz1, y - 0.0004f, shade(dark ? 0xFF242428 : 0xFFFAFAFC, bright, false));
				flat(wx0, wz1 - h * 0.05f, wx1, wz1, y - 0.0005f, shade(dark ? 0xFF323238 : 0xFFE4E4EA, bright, false));
				flat(wx0, wz0, wx0 + w * 0.15f, wz1 - h * 0.05f, y - 0.0005f, shade(dark ? 0xFF1D1D21 : 0xFFEFEFF3, bright, false));
			}
			// dock
			float dw = w * 0.5f, dz0 = z0 + h * 0.02f, dz1 = z0 + h * 0.1f;
			flat(-dw / 2f, dz0, dw / 2f, dz1, y - 0.0004f, shade(dark ? 0xFF3A3A40 : 0xFFD8DCE4, bright, false));
			int[] icons = Desktop.DOCK_COLORS;
			float iw = dw / (icons.length + 1);
			for (int i = 0; i < icons.length; i++) {
				float cx = -dw / 2f + iw * (i + 1);
				// x is mirrored on the lid: your left is +x in lid space when seen from the front
				flat(-(cx - iw * 0.32f), dz0 + h * 0.012f, -(cx + iw * 0.32f), dz1 - h * 0.012f, y - 0.0005f, shade(icons[i], bright, false));
			}
			// camera notch
			flat(-0.012f, z1 - 0.012f, 0.012f, z1 + 0.012f, y - 0.0006f, 0xFF000000);
		}
	}
}
