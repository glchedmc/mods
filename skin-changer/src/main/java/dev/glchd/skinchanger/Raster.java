package dev.glchd.skinchanger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A tiny CPU renderer for the player model: orthographic view, z-buffer for the base layer, back-to-front alpha
 * blending for the outer layer. Alongside the colour image it fills a pick buffer, so the editor knows exactly which
 * skin pixel is under every screen pixel (that is how painting on the 3D model works).
 */
public final class Raster {
	public int w, h;
	public int[] color = new int[0];
	/** (layer << 12) | (v << 6) | u, or -1 */
	public int[] pick = new int[0];
	private float[] zbuf = new float[0];
	private float[] pickZ = new float[0];

	public float yaw, pitch, scale = 10f, panX, panY;
	public int background = 0xFF14141C;
	public boolean grid = true;

	public void resize(int nw, int nh) {
		if (nw == w && nh == h) {
			return;
		}
		w = Math.max(1, nw);
		h = Math.max(1, nh);
		color = new int[w * h];
		pick = new int[w * h];
		zbuf = new float[w * h];
		pickZ = new float[w * h];
	}

	/** Rotates a model point into view space {x right, y down, z away from the viewer}. */
	public float[] view(float[] p) {
		float x = p[0], y = p[1] - 8f, z = p[2];
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
		float x1 = x * cy - z * sy;
		float z1 = x * sy + z * cy;
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		float y2 = y * cp - z1 * sp;
		float z2 = y * sp + z1 * cp;
		return new float[]{w / 2f + panX + x1 * scale, h / 2f + panY + y2 * scale, z2};
	}

	private float[] viewDir(float[] n) {
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
		float x1 = n[0] * cy - n[2] * sy;
		float z1 = n[0] * sy + n[2] * cy;
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		return new float[]{x1, n[1] * cp - z1 * sp, n[1] * sp + z1 * cp};
	}

	/**
	 * @param tex 64x64 ARGB skin
	 * @param showBase draw the base layer
	 * @param showOuter draw the outer layer
	 * @param pickLayer layer the pick buffer reports (BASE or OUTER), -1 for none
	 * @param parts which body parts are shown
	 * @param hover texel id to highlight, or -1
	 */
	public void render(Model model, int[] tex, boolean showBase, boolean showOuter, int pickLayer, boolean[] parts, int hover, float dimBase) {
		Arrays.fill(color, background);
		Arrays.fill(pick, -1);
		Arrays.fill(zbuf, Float.POSITIVE_INFINITY);
		Arrays.fill(pickZ, Float.POSITIVE_INFINITY);
		List<Model.Face> outer = new ArrayList<>();
		for (Model.Face f : model.faces) {
			if (!parts[f.part.ordinal()]) {
				continue;
			}
			if (viewDir(f.normal)[2] >= -1e-4f) {
				continue; // facing away
			}
			if (f.layer == Model.BASE) {
				if (showBase) {
					drawFace(f, tex, false, pickLayer == Model.BASE, hover, dimBase);
				}
			} else if (showOuter) {
				outer.add(f);
			}
		}
		outer.sort((a, b) -> Float.compare(view(b.center())[2], view(a.center())[2]));
		for (Model.Face f : outer) {
			drawFace(f, tex, true, pickLayer == Model.OUTER, hover, 0f);
		}
	}

	private void drawFace(Model.Face f, int[] tex, boolean blend, boolean pickable, int hover, float dim) {
		float[] p0 = view(f.pos[0]), p1 = view(f.pos[1]), p3 = view(f.pos[3]);
		float ax = p1[0] - p0[0], ay = p1[1] - p0[1], az = p1[2] - p0[2];
		float bx = p3[0] - p0[0], by = p3[1] - p0[1], bz = p3[2] - p0[2];
		float det = ax * by - ay * bx;
		if (Math.abs(det) < 1e-3f) {
			return;
		}
		float p2x = p1[0] + bx, p2y = p1[1] + by;
		int x0 = (int) Math.floor(Math.min(Math.min(p0[0], p1[0]), Math.min(p3[0], p2x)));
		int x1 = (int) Math.ceil(Math.max(Math.max(p0[0], p1[0]), Math.max(p3[0], p2x)));
		int y0 = (int) Math.floor(Math.min(Math.min(p0[1], p1[1]), Math.min(p3[1], p2y)));
		int y1 = (int) Math.ceil(Math.max(Math.max(p0[1], p1[1]), Math.max(p3[1], p2y)));
		x0 = Math.max(0, x0);
		y0 = Math.max(0, y0);
		x1 = Math.min(w - 1, x1);
		y1 = Math.min(h - 1, y1);
		float du = f.uv[1][0] - f.uv[0][0], dv = f.uv[3][1] - f.uv[0][1];
		float texelPx = Math.min((float) Math.hypot(ax, ay) / Math.max(1e-3f, Math.abs(du)), (float) Math.hypot(bx, by) / Math.max(1e-3f, Math.abs(dv)));
		boolean drawGrid = grid && texelPx >= 7f;
		float eps = drawGrid ? 1f / texelPx : 0;
		int layerBits = f.layer << 12;
		float inv = 1f / det;
		for (int y = y0; y <= y1; y++) {
			float qy = y + 0.5f - p0[1];
			for (int x = x0; x <= x1; x++) {
				float qx = x + 0.5f - p0[0];
				float s = (qx * by - qy * bx) * inv;
				float t = (ax * qy - ay * qx) * inv;
				if (s < 0 || s >= 1 || t < 0 || t >= 1) {
					continue;
				}
				float z = p0[2] + s * az + t * bz;
				int i = y * w + x;
				if (z >= zbuf[i]) {
					continue;
				}
				float u = f.uv[0][0] + s * du;
				float v = f.uv[0][1] + t * dv;
				int iu = Math.max(f.ru0, Math.min(f.ru1 - 1, (int) Math.floor(u)));
				int iv = Math.max(f.rv0, Math.min(f.rv1 - 1, (int) Math.floor(v)));
				int id = layerBits | (iv << 6) | iu;
				int c = tex[iv * 64 + iu];
				if (!blend) {
					c |= 0xFF000000; // the game draws the base layer solid
				}
				boolean hov = id == hover;
				if (pickable && z < pickZ[i]) {
					pickZ[i] = z;
					pick[i] = id;
				}
				int a = c >>> 24;
				if (blend && a == 0 && !hov) {
					continue;
				}
				int rgb = c & 0xFFFFFF;
				if (dim > 0) {
					rgb = mix(rgb, 0x000000, dim);
				}
				if (drawGrid) {
					float fu = u - (float) Math.floor(u), fv = v - (float) Math.floor(v);
					if (fu < eps || fu > 1 - eps || fv < eps || fv > 1 - eps) {
						rgb = mix(rgb, 0x000000, 0.18f);
					}
				}
				if (hov) {
					rgb = mix(rgb, 0xFFFFFF, 0.45f);
					a = Math.max(a, 150);
				}
				if (blend) {
					int dst = color[i];
					color[i] = 0xFF000000 | mix(dst & 0xFFFFFF, rgb, a / 255f);
				} else {
					color[i] = 0xFF000000 | rgb;
					zbuf[i] = z;
				}
			}
		}
	}

	public static int mix(int a, int b, float t) {
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
		int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
		return ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	/** Centre (in raster pixels) of every pixel showing this texel id, or null if it is not visible. */
	public double[] locate(int id) {
		long sx = 0, sy = 0, n = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (pick[y * w + x] == id) {
					sx += x;
					sy += y;
					n++;
				}
			}
		}
		if (n == 0) {
			return null;
		}
		double cx = (double) sx / n, cy = (double) sy / n;
		// make sure the centroid itself shows the texel (faces are convex, texels are parallelograms, so it does)
		return new double[]{cx + 0.5, cy + 0.5, n};
	}

	public int pickAt(int x, int y) {
		if (x < 0 || y < 0 || x >= w || y >= h) {
			return -1;
		}
		return pick[y * w + x];
	}
}
