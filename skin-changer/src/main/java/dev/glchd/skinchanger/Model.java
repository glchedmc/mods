package dev.glchd.skinchanger;

import java.util.ArrayList;
import java.util.List;

/**
 * The player model as plain boxes, built exactly like vanilla PlayerModel / ModelPart.Cube (model space: y down,
 * the player faces -z, the player's right arm is at -x). Every face knows its corner positions and their texture UVs,
 * so a point on a face maps straight to a 64x64 skin pixel.
 */
public final class Model {
	public enum Part {
		HEAD("Head"), BODY("Body"), RIGHT_ARM("Right arm"), LEFT_ARM("Left arm"), RIGHT_LEG("Right leg"), LEFT_LEG("Left leg");

		public final String label;

		Part(String label) {
			this.label = label;
		}

		public Part mirror() {
			return switch (this) {
				case RIGHT_ARM -> LEFT_ARM;
				case LEFT_ARM -> RIGHT_ARM;
				case RIGHT_LEG -> LEFT_LEG;
				case LEFT_LEG -> RIGHT_LEG;
				default -> this;
			};
		}
	}

	public static final int BASE = 0, OUTER = 1;
	/** Direction ids: 0 down(visual top... model -y is up), names follow vanilla Direction. */
	public static final int DOWN = 0, UP = 1, WEST = 2, NORTH = 3, EAST = 4, SOUTH = 5;

	public static final class Face {
		public final int index;
		public final Part part;
		public final int layer;
		public final int dir;
		/** corners v0..v3, each {x,y,z} in model space */
		public final float[][] pos = new float[4][];
		/** uv of corners v0..v3 in texture pixels */
		public final float[][] uv = new float[4][];
		/** outward normal */
		public final float[] normal;
		/** texel rectangle [u0, v0, u1, v1) */
		public final int ru0, rv0, ru1, rv1;

		Face(int index, Part part, int layer, int dir, float[][] p, float[][] t, float[] normal) {
			this.index = index;
			this.part = part;
			this.layer = layer;
			this.dir = dir;
			for (int i = 0; i < 4; i++) {
				pos[i] = p[i];
				uv[i] = t[i];
			}
			this.normal = normal;
			float mu0 = Math.min(Math.min(t[0][0], t[1][0]), Math.min(t[2][0], t[3][0]));
			float mu1 = Math.max(Math.max(t[0][0], t[1][0]), Math.max(t[2][0], t[3][0]));
			float mv0 = Math.min(Math.min(t[0][1], t[1][1]), Math.min(t[2][1], t[3][1]));
			float mv1 = Math.max(Math.max(t[0][1], t[1][1]), Math.max(t[2][1], t[3][1]));
			ru0 = Math.round(mu0);
			ru1 = Math.round(mu1);
			rv0 = Math.round(mv0);
			rv1 = Math.round(mv1);
		}

		public boolean containsTexel(int u, int v) {
			return u >= ru0 && u < ru1 && v >= rv0 && v < rv1;
		}

		/** Face-local (s, t) in 0..1 of a texel centre. s runs v0->v1, t runs v0->v3. */
		public float[] localOf(int u, int v) {
			float du = uv[1][0] - uv[0][0];
			float dv = uv[3][1] - uv[0][1];
			float s = du == 0 ? 0 : (u + 0.5f - uv[0][0]) / du;
			float t = dv == 0 ? 0 : (v + 0.5f - uv[0][1]) / dv;
			return new float[]{s, t};
		}

		public float[] point(float s, float t) {
			float[] o = new float[3];
			for (int k = 0; k < 3; k++) {
				o[k] = pos[0][k] + s * (pos[1][k] - pos[0][k]) + t * (pos[3][k] - pos[0][k]);
			}
			return o;
		}

		/** Texel at local (s, t), clamped inside this face. */
		public int[] texelAt(float s, float t) {
			float u = uv[0][0] + s * (uv[1][0] - uv[0][0]) + t * (uv[3][0] - uv[0][0]);
			float v = uv[0][1] + s * (uv[1][1] - uv[0][1]) + t * (uv[3][1] - uv[0][1]);
			int iu = Math.max(ru0, Math.min(ru1 - 1, (int) Math.floor(u)));
			int iv = Math.max(rv0, Math.min(rv1 - 1, (int) Math.floor(v)));
			return new int[]{iu, iv};
		}

		public float[] center() {
			return point(0.5f, 0.5f);
		}
	}

	public final boolean slim;
	public final List<Face> faces = new ArrayList<>();
	/** texel -> face index, per layer; -1 for pixels no face uses */
	public final int[][] texelFace = new int[2][64 * 64];

	public Model(boolean slim) {
		this.slim = slim;
		java.util.Arrays.fill(texelFace[0], -1);
		java.util.Arrays.fill(texelFace[1], -1);
		int aw = slim ? 3 : 4;
		box(Part.HEAD, BASE, 0, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 0f);
		box(Part.HEAD, OUTER, 32, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 0.5f);
		box(Part.BODY, BASE, 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, 0f);
		box(Part.BODY, OUTER, 16, 32, 0, 0, 0, -4, 0, -2, 8, 12, 4, 0.25f);
		float rax = slim ? -2 : -3;
		box(Part.RIGHT_ARM, BASE, 40, 16, -5, 2, 0, rax, -2, -2, aw, 12, 4, 0f);
		box(Part.RIGHT_ARM, OUTER, 40, 32, -5, 2, 0, rax, -2, -2, aw, 12, 4, 0.25f);
		box(Part.LEFT_ARM, BASE, 32, 48, 5, 2, 0, -1, -2, -2, aw, 12, 4, 0f);
		box(Part.LEFT_ARM, OUTER, 48, 48, 5, 2, 0, -1, -2, -2, aw, 12, 4, 0.25f);
		box(Part.RIGHT_LEG, BASE, 0, 16, -1.9f, 12, 0, -2, 0, -2, 4, 12, 4, 0f);
		box(Part.RIGHT_LEG, OUTER, 0, 32, -1.9f, 12, 0, -2, 0, -2, 4, 12, 4, 0.25f);
		box(Part.LEFT_LEG, BASE, 16, 48, 1.9f, 12, 0, -2, 0, -2, 4, 12, 4, 0f);
		box(Part.LEFT_LEG, OUTER, 0, 48, 1.9f, 12, 0, -2, 0, -2, 4, 12, 4, 0.25f);
	}

	private void box(Part part, int layer, int tu, int tv, float ox, float oy, float oz, float bx, float by, float bz, float w, float h, float d, float grow) {
		float minX = ox + bx - grow, minY = oy + by - grow, minZ = oz + bz - grow;
		float maxX = ox + bx + w + grow, maxY = oy + by + h + grow, maxZ = oz + bz + d + grow;
		float[] t0 = {minX, minY, minZ}, t1 = {maxX, minY, minZ}, t2 = {maxX, maxY, minZ}, t3 = {minX, maxY, minZ};
		float[] l0 = {minX, minY, maxZ}, l1 = {maxX, minY, maxZ}, l2 = {maxX, maxY, maxZ}, l3 = {minX, maxY, maxZ};
		float u0 = tu, u1 = tu + d, u2 = tu + d + w, u22 = tu + d + w + w, u3 = tu + d + w + d, u4 = tu + d + w + d + w;
		float v0 = tv, v1 = tv + d, v2 = tv + d + h;
		face(part, layer, DOWN, new float[][]{l1, l0, t0, t1}, u1, v0, u2, v1, new float[]{0, -1, 0});
		face(part, layer, UP, new float[][]{t2, t3, l3, l2}, u2, v1, u22, v0, new float[]{0, 1, 0});
		face(part, layer, WEST, new float[][]{t0, l0, l3, t3}, u0, v1, u1, v2, new float[]{-1, 0, 0});
		face(part, layer, NORTH, new float[][]{t1, t0, t3, t2}, u1, v1, u2, v2, new float[]{0, 0, -1});
		face(part, layer, EAST, new float[][]{l1, t1, t2, l2}, u2, v1, u3, v2, new float[]{1, 0, 0});
		face(part, layer, SOUTH, new float[][]{l0, l1, l2, l3}, u3, v1, u4, v2, new float[]{0, 0, 1});
	}

	private void face(Part part, int layer, int dir, float[][] v, float fu0, float fv0, float fu1, float fv1, float[] n) {
		// same corner -> uv assignment as vanilla ModelPart.Polygon
		float[][] t = {{fu1, fv0}, {fu0, fv0}, {fu0, fv1}, {fu1, fv1}};
		Face f = new Face(faces.size(), part, layer, dir, v, t, n);
		faces.add(f);
		for (int u = f.ru0; u < f.ru1; u++) {
			for (int vv = f.rv0; vv < f.rv1; vv++) {
				if (u >= 0 && u < 64 && vv >= 0 && vv < 64) {
					texelFace[layer][vv * 64 + u] = f.index;
				}
			}
		}
	}

	public Face faceOf(int layer, int u, int v) {
		if (u < 0 || v < 0 || u >= 64 || v >= 64) {
			return null;
		}
		int i = texelFace[layer][v * 64 + u];
		return i < 0 ? null : faces.get(i);
	}

	public Face find(Part part, int layer, int dir) {
		for (Face f : faces) {
			if (f.part == part && f.layer == layer && f.dir == dir) {
				return f;
			}
		}
		return null;
	}

	/** The texel on the other side of the body (left <-> right), or null. */
	public int[] mirror(int layer, int u, int v) {
		Face f = faceOf(layer, u, v);
		if (f == null) {
			return null;
		}
		int md = f.dir == WEST ? EAST : f.dir == EAST ? WEST : f.dir;
		Face g = find(f.part.mirror(), layer, md);
		if (g == null) {
			return null;
		}
		float[] st = f.localOf(u, v);
		float[] p = f.point(st[0], st[1]);
		p[0] = -p[0];
		float[] a = sub(g.pos[1], g.pos[0]), b = sub(g.pos[3], g.pos[0]), q = sub(p, g.pos[0]);
		float s = dot(q, a) / dot(a, a), t = dot(q, b) / dot(b, b);
		return g.texelAt(s, t);
	}

	static float[] sub(float[] a, float[] b) {
		return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static float dot(float[] a, float[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	/** Base-layer areas Minecraft always draws fully opaque (SkinTextureDownloader.setNoAlpha). */
	public static boolean forcedOpaque(int u, int v) {
		return (v < 16 && u < 32) || (v >= 16 && v < 32) || (v >= 48 && u >= 16 && u < 48);
	}
}
