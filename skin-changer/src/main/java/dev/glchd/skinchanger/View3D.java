package dev.glchd.skinchanger;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/** The 3D model view: Raster + a texture, drawn at full screen resolution inside a GUI rectangle. */
public final class View3D implements AutoCloseable {
	public final Raster raster = new Raster();
	private final Tex tex;
	public int x, y, w, h;
	public float zoom = 1f;
	private long lastKey = Long.MIN_VALUE;

	public View3D(String name) {
		tex = new Tex(name, 16, 16);
		raster.yaw = (float) Math.toRadians(-25);
		raster.pitch = (float) Math.toRadians(-12);
	}

	public void reset() {
		raster.yaw = (float) Math.toRadians(-25);
		raster.pitch = (float) Math.toRadians(-12);
		zoom = 1f;
		lastKey = Long.MIN_VALUE;
	}

	public int factor() {
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	public boolean contains(double mx, double my) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/** Texel id under a GUI position, or -1. */
	public int pickAt(double mx, double my) {
		if (!contains(mx, my)) {
			return -1;
		}
		int f = factor();
		return raster.pickAt((int) ((mx - x) * f), (int) ((my - y) * f));
	}

	/** GUI position of a visible texel, or null. */
	public double[] locate(int id) {
		double[] p = raster.locate(id);
		if (p == null) {
			return null;
		}
		int f = factor();
		return new double[]{x + p[0] / f, y + p[1] / f, p[2]};
	}

	public void rotate(double dx, double dy) {
		raster.yaw -= (float) (dx * 0.012);
		raster.pitch = (float) Math.max(-1.45, Math.min(1.45, raster.pitch - dy * 0.012));
	}

	public void zoomBy(double steps) {
		zoom = (float) Math.max(0.5, Math.min(6.0, zoom * Math.pow(1.12, steps)));
	}

	public void draw(GuiGraphicsExtractor g, Model model, int[] skin, int skinVersion, boolean showBase, boolean showOuter, int pickLayer, boolean[] parts, int hover, float dimBase) {
		int f = factor();
		int rw = Math.max(1, w * f), rh = Math.max(1, h * f);
		raster.resize(rw, rh);
		tex.resize(rw, rh);
		raster.scale = Math.min(rw / 20f, rh / 36f) * zoom;
		raster.grid = Cfg.get().grid;
		long key = 17;
		key = key * 31 + Float.floatToIntBits(raster.yaw);
		key = key * 31 + Float.floatToIntBits(raster.pitch);
		key = key * 31 + Float.floatToIntBits(raster.scale);
		key = key * 31 + skinVersion;
		key = key * 31 + java.util.Arrays.hashCode(skin);
		key = key * 31 + (showBase ? 1 : 0) + (showOuter ? 2 : 0) + (pickLayer + 1) * 4 + (model.slim ? 64 : 0) + (raster.grid ? 128 : 0);
		key = key * 31 + java.util.Arrays.hashCode(parts);
		key = key * 31 + hover;
		key = key * 31 + Float.floatToIntBits(dimBase);
		key = key * 31 + rw * 7919L + rh;
		if (key != lastKey) {
			lastKey = key;
			raster.render(model, skin, showBase, showOuter, pickLayer, parts, hover, dimBase);
			tex.upload(raster.color);
		}
		g.blit(RenderPipelines.GUI_TEXTURED, tex.id, x, y, 0, 0, w, h, rw, rh, rw, rh);
	}

	@Override
	public void close() {
		tex.close();
	}
}
