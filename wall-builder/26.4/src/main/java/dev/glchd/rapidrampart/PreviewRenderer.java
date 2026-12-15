package dev.glchd.rapidrampart;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;

/** Ghost outline of the shape you are about to build, plus the blocks still queued in a running build. */
public final class PreviewRenderer {
	private static final int DRAW_CAP = 4096;

	private PreviewRenderer() {
	}

	public static void emit(double camX, double camY, double camZ) {
		Minecraft mc = Minecraft.getInstance();
		RampartConfig cfg = RampartConfig.get();
		if (mc.level == null || mc.player == null || !cfg.showPreview) {
			return;
		}
		int rgb = RapidRampartMod.previewTooBig ? 0xFF4040 : cfg.previewColor;
		int alpha = Math.round(cfg.previewOpacity * 2.55f);
		int stroke = 0xFF000000 | rgb;
		int fill = (alpha << 24) | rgb;
		if (Builder.active()) {
			draw(Builder.remaining(), 0xC0000000 | rgb, (Math.max(8, alpha / 2) << 24) | rgb, cfg);
			return;
		}
		if (!RapidRampartMod.buildMode) {
			return;
		}
		List<BlockPos> pv = RapidRampartMod.preview;
		if (RapidRampartMod.pointA == null && !cfg.showCursorBlock && pv.size() <= 1) {
			return;
		}
		draw(pv, stroke, fill, cfg);
		if (RapidRampartMod.pointA != null) {
			GizmoProperties gp = Gizmos.cuboid(new AABB(RapidRampartMod.pointA).inflate(0.03), GizmoStyle.stroke(0xFFF4C14D, cfg.outlineWidth + 1.0f));
			if (cfg.previewThroughWalls) {
				gp.setAlwaysOnTop();
			}
		}
	}

	private static void draw(List<BlockPos> list, int stroke, int fill, RampartConfig cfg) {
		int n = 0;
		GizmoStyle style = (fill >>> 24) > 0 ? GizmoStyle.strokeAndFill(stroke, cfg.outlineWidth, fill) : GizmoStyle.stroke(stroke, cfg.outlineWidth);
		for (BlockPos p : list) {
			if (n++ >= DRAW_CAP) {
				break;
			}
			GizmoProperties gp = Gizmos.cuboid(new AABB(p).deflate(0.02), style);
			if (cfg.previewThroughWalls) {
				gp.setAlwaysOnTop();
			}
		}
	}
}
