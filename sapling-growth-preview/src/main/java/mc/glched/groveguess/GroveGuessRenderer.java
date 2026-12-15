package mc.glched.groveguess;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class GroveGuessRenderer {
	private static final float TRUNK_WIDTH = 2.5F;
	private static final float CLEAR_WIDTH = 1.5F;
	private static final float CANOPY_WIDTH = 2.0F;
	private static final int GREEN = ARGB.colorFromFloat(0.95F, 0.25F, 0.9F, 0.3F);
	private static final int RED = ARGB.colorFromFloat(0.95F, 0.95F, 0.2F, 0.15F);
	private static final int CANOPY_OK = ARGB.colorFromFloat(0.55F, 0.35F, 1.0F, 0.35F);
	private static final int CANOPY_BAD = ARGB.colorFromFloat(0.55F, 1.0F, 0.35F, 0.2F);
	private static final int ROOT = ARGB.colorFromFloat(0.5F, 0.55F, 0.35F, 0.15F);
	private static final int TEXT_YES = ARGB.color(255, 80, 230, 90);
	private static final int TEXT_NO = ARGB.color(255, 235, 70, 60);
	private static final int TEXT_NOTE = ARGB.color(255, 230, 230, 210);

	private GroveGuessRenderer() {
	}

	static void emit(Minecraft client, GroveGuessPreview preview) {
		if (preview == null || preview.hanging) {
			if (preview != null) {
				drawText(preview);
			}
			return;
		}

		Level level = client.level;
		if (level == null) {
			return;
		}

		TreeShape shape = preview.shape;
		BlockPos origin = preview.origin;
		int trunkW = shape.trunkWidth;
		int minH = shape.minHeight;
		int maxH = shape.maxHeight;

		boolean anyBlocked = false;
		for (int y = 0; y < maxH; y++) {
			for (int dx = 0; dx < trunkW; dx++) {
				for (int dz = 0; dz < trunkW; dz++) {
					BlockPos cell = origin.offset(dx, y, dz);
					boolean free = GroveGuessAnalyzer.isTrunkCellFree(level, cell);
					if (!free) {
						anyBlocked = true;
					}
					if (y < minH || !free) {
						drawBlock(cell, free ? GREEN : RED, y < minH ? TRUNK_WIDTH : CLEAR_WIDTH);
					}
				}
			}
		}

		// FeatureSize clearance rings at each minimum-trunk layer.
		for (int y = 0; y <= minH; y++) {
			int size = shape.sizeAt(y);
			if (size <= 0) {
				continue;
			}
			boolean layerFree = true;
			for (int dx = -size; dx <= size; dx++) {
				for (int dz = -size; dz <= size; dz++) {
					if (!GroveGuessAnalyzer.isFree(level, origin.offset(dx, y, dz), shape.ignoreVines)) {
						layerFree = false;
						break;
					}
				}
				if (!layerFree) {
					break;
				}
			}
			double x1 = origin.getX() - size;
			double z1 = origin.getZ() - size;
			double x2 = origin.getX() + size + 1;
			double z2 = origin.getZ() + size + 1;
			double y0 = origin.getY() + y;
			ring(x1, x2, z1, z2, y0, layerFree ? GREEN : RED, CLEAR_WIDTH);
			if (!layerFree) {
				anyBlocked = true;
			}
		}

		int canopyY0 = origin.getY() + Math.max(1, minH - 2);
		int canopyY1 = origin.getY() + maxH + 1;
		double cx1 = origin.getX() - shape.canopyRadius;
		double cz1 = origin.getZ() - shape.canopyRadius;
		double cx2 = origin.getX() + trunkW + shape.canopyRadius;
		double cz2 = origin.getZ() + trunkW + shape.canopyRadius;
		AABB canopy = new AABB(cx1, canopyY0, cz1, cx2, canopyY1, cz2);
		Gizmos.cuboid(canopy, GizmoStyle.stroke(anyBlocked ? CANOPY_BAD : CANOPY_OK, CANOPY_WIDTH));

		if (shape.rootRadius > 0 && shape.rootDepth > 0) {
			double rx1 = origin.getX() - shape.rootRadius;
			double rz1 = origin.getZ() - shape.rootRadius;
			double rx2 = origin.getX() + 1 + shape.rootRadius;
			double rz2 = origin.getZ() + 1 + shape.rootRadius;
			AABB roots = new AABB(rx1, origin.getY() - shape.rootDepth, rz1, rx2, origin.getY(), rz2);
			Gizmos.cuboid(roots, GizmoStyle.stroke(ROOT, 1.5F));
		}

		drawText(preview);
	}

	private static void drawText(GroveGuessPreview preview) {
		int color = preview.canGrow ? TEXT_YES : TEXT_NO;
		Gizmos.billboardTextOverBlock(preview.headline, preview.placePos, 6, color, 0.35F);
		int line = 5;
		int shown = 0;
		for (String reason : preview.reasons) {
			if (shown >= 5) {
				break;
			}
			int reasonColor = reason.startsWith("The real") || reason.contains("random") ? TEXT_NOTE : color;
			// Keep billboard lines short enough to read.
			String text = reason.length() > 64 ? reason.substring(0, 63) + "\u2026" : reason;
			Gizmos.billboardTextOverBlock(text, preview.placePos, line, reasonColor, 0.22F);
			line--;
			shown++;
		}
	}

	private static void drawBlock(BlockPos pos, int color, float width) {
		double x1 = pos.getX();
		double y1 = pos.getY();
		double z1 = pos.getZ();
		double x2 = x1 + 1;
		double y2 = y1 + 1;
		double z2 = z1 + 1;
		line(x1, y1, z1, x1, y2, z1, color, width);
		line(x2, y1, z1, x2, y2, z1, color, width);
		line(x1, y1, z2, x1, y2, z2, color, width);
		line(x2, y1, z2, x2, y2, z2, color, width);
		ring(x1, x2, z1, z2, y1, color, width);
		ring(x1, x2, z1, z2, y2, color, width);
	}

	private static void ring(double minX, double maxX, double minZ, double maxZ, double y, int color, float width) {
		line(minX, y, minZ, maxX, y, minZ, color, width);
		line(maxX, y, minZ, maxX, y, maxZ, color, width);
		line(maxX, y, maxZ, minX, y, maxZ, color, width);
		line(minX, y, maxZ, minX, y, minZ, color, width);
	}

	private static void line(double x1, double y1, double z1, double x2, double y2, double z2, int color, float width) {
		Gizmos.line(new Vec3(x1, y1, z1), new Vec3(x2, y2, z2), color, width);
	}
}
