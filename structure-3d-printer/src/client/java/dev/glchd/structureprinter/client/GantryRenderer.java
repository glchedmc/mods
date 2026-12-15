package dev.glchd.structureprinter.client;

import dev.glchd.structureprinter.PrinterFrame;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;

/**
 * Draws the giant gantry over every printer's build area: four corner towers, yellow top rails, a bridge that rides
 * on telescoping legs and follows the current layer, a carriage and a nozzle with a glowing tip and a laser to the
 * block being printed. Geometry only; GantryBlockEntityRenderer draws it (nothing is placed in the world).
 */
public final class GantryRenderer {
	private GantryRenderer() {}

	private record Box(double x0, double y0, double z0, double x1, double y1, double z1, int color) {}

	private static final List<Box> BOXES = new ArrayList<>();
	/** Printers drawn last frame (tests). */
	public static int drawnPrinters;

	private static final int STEEL = 0xFF3A404C;
	private static final int STEEL_DARK = 0xFF262A33;
	private static final int RAIL = 0xFFE0A030;
	private static final int ACCENT = 0xFF4F8CFF;
	private static final int GLOW = 0xFF7FD4FF;


	private static void box(double x0, double y0, double z0, double x1, double y1, double z1, int color) {
		BOXES.add(new Box(Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1), color));
	}

	static List<PrinterBlockEntity> printers(Minecraft mc) {
		List<PrinterBlockEntity> out = new ArrayList<>();
		synchronized (PrinterBlockEntity.LOADED) {
			for (PrinterBlockEntity be : PrinterBlockEntity.LOADED) {
				if (be.getLevel() == mc.level && !be.isRemoved() && be.hasSchematic()) {
					out.add(be);
				}
			}
		}
		return out;
	}

	/** Client tick: slide each print head toward its target so it glides instead of jumping. */
	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			return;
		}
		for (PrinterBlockEntity be : printers(mc)) {
			BlockPos o = be.origin();
			double tx, ty, tz;
			BlockPos h = be.head();
			if (h != null) {
				tx = h.getX() + 0.5;
				ty = h.getY();
				tz = h.getZ() + 0.5;
			} else {
				tx = o.getX() + 0.5;
				ty = o.getY() + be.sizeY();
				tz = o.getZ() + 0.5;
			}
			if (Double.isNaN(be.clientHeadX)) {
				be.clientHeadX = tx;
				be.clientHeadY = ty;
				be.clientHeadZ = tz;
			} else {
				be.clientHeadX += (tx - be.clientHeadX) * 0.35;
				be.clientHeadY += (ty - be.clientHeadY) * 0.25;
				be.clientHeadZ += (tz - be.clientHeadZ) * 0.35;
			}
		}
	}

	/** Edges of a box as thin beams (used for the build-area outline and the current layer). */
	private static void frame(double x0, double y0, double z0, double x1, double y1, double z1, double t, int color) {
		box(x0 - t, y0 - t, z0 - t, x1 + t, y0 + t, z0 + t, color);
		box(x0 - t, y1 - t, z0 - t, x1 + t, y1 + t, z0 + t, color);
		box(x0 - t, y0 - t, z1 - t, x1 + t, y0 + t, z1 + t, color);
		box(x0 - t, y1 - t, z1 - t, x1 + t, y1 + t, z1 + t, color);
		box(x0 - t, y0 - t, z0 - t, x0 + t, y0 + t, z1 + t, color);
		box(x1 - t, y0 - t, z0 - t, x1 + t, y0 + t, z1 + t, color);
		box(x0 - t, y1 - t, z0 - t, x0 + t, y1 + t, z1 + t, color);
		box(x1 - t, y1 - t, z0 - t, x1 + t, y1 + t, z1 + t, color);
		box(x0 - t, y0, z0 - t, x0 + t, y1, z0 + t, color);
		box(x1 - t, y0, z0 - t, x1 + t, y1, z0 + t, color);
		box(x0 - t, y0, z1 - t, x0 + t, y1, z1 + t, color);
		box(x1 - t, y0, z1 - t, x1 + t, y1, z1 + t, color);
	}

	/** Builds the boxes (world coordinates, x0 y0 z0 x1 y1 z1 argb) for one printer. */
	public static List<double[]> build(PrinterBlockEntity be) {
		BOXES.clear();
		ClientConfig c = ClientConfig.get();
		List<double[]> out = new ArrayList<>();
		if (!c.visuals || !be.hasSchematic()) {
			return out;
		}
		BlockPos o = be.origin();
		int w = be.sizeX(), hgt = be.sizeY(), d = be.sizeZ();
		PrinterBlockEntity.Status st = be.status();
		boolean running = st == PrinterBlockEntity.Status.PRINTING || st == PrinterBlockEntity.Status.WAITING || st == PrinterBlockEntity.Status.PAUSED;
		int m = PrinterFrame.margin(w, d);
		double X0 = o.getX() - m / 2.0, X1 = o.getX() + w + m / 2.0, Z0 = o.getZ() - m / 2.0, Z1 = o.getZ() + d + m / 2.0;
		double Y0 = o.getY(), T = o.getY() + hgt + 3;
		boolean clear = be.spaceClear();
		if (c.showOutline) {
			int base = !clear ? 0xFFE04040 : running ? 0xFF2E5BB0 : ACCENT;
			frame(o.getX(), o.getY(), o.getZ(), o.getX() + w, o.getY() + hgt, o.getZ() + d, running ? 0.04 : 0.07, base);
			if (!clear) {
				frame(o.getX() - m, o.getY(), o.getZ() - m, o.getX() + w + m, o.getY() + PrinterFrame.frameH(w, hgt, d), o.getZ() + d + m, 0.05, 0xFFE04040);
			}
			if (running) {
				double ly = o.getY() + be.layer();
				frame(o.getX(), ly, o.getZ(), o.getX() + w, ly + 1, o.getZ() + d, 0.06, st == PrinterBlockEntity.Status.WAITING ? 0xFFFF6B6B : 0xFFFFD24A);
			}
		}
		if (c.showGantry) {
			double k = PrinterFrame.scale(w, d);
			double t = 0.45 * k;
			for (double[] p : new double[][]{{X0, Z0}, {X1, Z0}, {X0, Z1}, {X1, Z1}}) {
				box(p[0] - t, Y0, p[1] - t, p[0] + t, T + 0.8 * k, p[1] + t, STEEL);
				box(p[0] - t - 0.2 * k, Y0, p[1] - t - 0.2 * k, p[0] + t + 0.2 * k, Y0 + 0.4 * k, p[1] + t + 0.2 * k, STEEL_DARK);
				for (double y = Y0 + 1; y < T; y += 6) {
					box(p[0] - t - 0.02, y, p[1] - t - 0.02, p[0] + t + 0.02, y + 0.35 * k, p[1] + t + 0.02, RAIL);
				}
			}
			// feed rail from the controller to the front of the machine so the whole thing reads as one printer
			BlockPos cp = be.getBlockPos();
			double cx = cp.getX() + 0.5, cz = cp.getZ() + 0.5;
			boolean alongX = Math.abs(o.getX() + w / 2.0 - cx) > Math.abs(o.getZ() + d / 2.0 - cz);
			if (alongX) {
				double fx = cx < o.getX() ? X0 : X1;
				double zmid = Math.max(Z0, Math.min(Z1, cz));
				box(Math.min(cx, fx) + (cx < fx ? 0.5 : -0.5), Y0, zmid - 0.3, Math.max(cx, fx) + (cx < fx ? 0.5 : -0.5) - 1, Y0 + 0.5, zmid + 0.3, STEEL_DARK);
				box(Math.min(cx, fx) + 0.5, Y0 + 0.5, zmid - 0.12, Math.max(cx, fx) - 0.5, Y0 + 0.62, zmid + 0.12, RAIL);
			} else {
				double fz = cz < o.getZ() ? Z0 : Z1;
				double xmid = Math.max(X0, Math.min(X1, cx));
				box(xmid - 0.3, Y0, Math.min(cz, fz) + 0.5, xmid + 0.3, Y0 + 0.5, Math.max(cz, fz) - 0.5, STEEL_DARK);
				box(xmid - 0.12, Y0 + 0.5, Math.min(cz, fz) + 0.5, xmid + 0.12, Y0 + 0.62, Math.max(cz, fz) - 0.5, RAIL);
			}
			box(X0, T, Z0 - 0.4 * k, X1, T + 0.8 * k, Z0 + 0.4 * k, RAIL);
			box(X0, T, Z1 - 0.4 * k, X1, T + 0.8 * k, Z1 + 0.4 * k, RAIL);
			box(X0 - 0.4 * k, T, Z0, X0 + 0.4 * k, T + 0.8 * k, Z1, STEEL);
			box(X1 - 0.4 * k, T, Z0, X1 + 0.4 * k, T + 0.8 * k, Z1, STEEL);
			boolean nan = Double.isNaN(be.clientHeadX);
			double hx = nan ? o.getX() + 0.5 : be.clientHeadX;
			double hy = nan ? o.getY() + hgt : be.clientHeadY;
			double hz = nan ? o.getZ() + 0.5 : be.clientHeadZ;
			double bridgeY = Math.min(T - 1.2 * k, hy + 1.5 + 0.8 * k);
			for (double z : new double[]{Z0, Z1}) {
				box(hx - 0.9 * k, T + 0.8 * k, z - 0.6 * k, hx + 0.9 * k, T + 0.8 * k + 0.5 * k, z + 0.6 * k, STEEL_DARK);
				box(hx - 0.35 * k, bridgeY, z - 0.35 * k, hx + 0.35 * k, T, z + 0.35 * k, STEEL);
			}
			box(hx - 0.5 * k, bridgeY, Z0, hx + 0.5 * k, bridgeY + 0.7 * k, Z1, STEEL);
			box(hx - 0.52 * k, bridgeY + 0.7 * k, Z0, hx + 0.52 * k, bridgeY + 0.8 * k, Z1, RAIL);
			box(hx - 0.8 * k, bridgeY - 0.3, hz - 0.8 * k, hx + 0.8 * k, bridgeY + 1.0 * k, hz + 0.8 * k, ACCENT);
			box(hx - 0.25 * k, hy + 1.15, hz - 0.25 * k, hx + 0.25 * k, bridgeY - 0.3, hz + 0.25 * k, 0xFF9AA3B5);
			boolean glow = st == PrinterBlockEntity.Status.PRINTING;
			int tip = glow ? ((Util.getMillis() / 120) % 2 == 0 ? GLOW : 0xFFFFFFFF) : st == PrinterBlockEntity.Status.WAITING ? 0xFFFF6B6B : 0xFF5A6070;
			box(hx - 0.32 * k, hy + 1.0, hz - 0.32 * k, hx + 0.32 * k, hy + 1.18, hz + 0.32 * k, tip);
			if (glow) {
				box(hx - 0.06, hy + 0.55, hz - 0.06, hx + 0.06, hy + 1.0, hz + 0.06, 0xFFBFEAFF);
			}
		}
		for (Box b : BOXES) {
			out.add(new double[]{b.x0, b.y0, b.z0, b.x1, b.y1, b.z1, b.color});
		}
		BOXES.clear();
		return out;
	}
}
