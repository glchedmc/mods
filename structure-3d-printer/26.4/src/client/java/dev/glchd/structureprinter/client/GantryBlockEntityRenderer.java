package dev.glchd.structureprinter.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Draws the printer's gantry and build-area outline as tinted, lit-up iron-textured boxes. */
public class GantryBlockEntityRenderer implements BlockEntityRenderer<PrinterBlockEntity, GantryBlockEntityRenderer.State> {
	private static final Identifier TEX = Identifier.withDefaultNamespace("textures/block/iron_block.png");
	private static final int FULL_BRIGHT = 15728880;
	private static final float[] SHADE = {0.55f, 1.0f, 0.82f, 0.82f, 0.68f, 0.68f};
	/** Boxes submitted last frame (tests). */
	public static volatile int lastBoxes;

	public static class State extends BlockEntityRenderState {
		List<double[]> boxes = List.of();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(PrinterBlockEntity be, State state, float partialTicks, Vec3 cameraPosition, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
		state.boxes = GantryRenderer.build(be);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.boxes.isEmpty()) {
			return;
		}
		BlockPos bp = state.blockPos;
		List<double[]> boxes = state.boxes;
		lastBoxes = boxes.size();
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(TEX), (pose, buf) -> {
			for (double[] b : boxes) {
				float x0 = (float) (b[0] - bp.getX()), y0 = (float) (b[1] - bp.getY()), z0 = (float) (b[2] - bp.getZ());
				float x1 = (float) (b[3] - bp.getX()), y1 = (float) (b[4] - bp.getY()), z1 = (float) (b[5] - bp.getZ());
				int c = (int) (long) b[6];
				cube(pose, buf, x0, y0, z0, x1, y1, z1, c);
			}
		});
	}

	private static int shade(int argb, float f) {
		int r = (int) ((argb >> 16 & 255) * f), g = (int) ((argb >> 8 & 255) * f), b = (int) ((argb & 255) * f);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private static void v(PoseStack.Pose pose, VertexConsumer buf, float x, float y, float z, int c, float u, float vv, float nx, float ny, float nz) {
		buf.addVertex(pose, x, y, z).setColor(c).setUv(u, vv).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, nx, ny, nz);
	}

	private static void cube(PoseStack.Pose p, VertexConsumer b, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
		float ux = Math.max(0.05f, x1 - x0), uy = Math.max(0.05f, y1 - y0), uz = Math.max(0.05f, z1 - z0);
		int cd = shade(c, SHADE[0]), cu = shade(c, SHADE[1]), cn = shade(c, SHADE[2]), cs = shade(c, SHADE[3]), cw = shade(c, SHADE[4]), ce = shade(c, SHADE[5]);
		// down
		v(p, b, x0, y0, z0, cd, 0, 0, 0, -1, 0); v(p, b, x1, y0, z0, cd, ux, 0, 0, -1, 0); v(p, b, x1, y0, z1, cd, ux, uz, 0, -1, 0); v(p, b, x0, y0, z1, cd, 0, uz, 0, -1, 0);
		// up
		v(p, b, x0, y1, z0, cu, 0, 0, 0, 1, 0); v(p, b, x0, y1, z1, cu, 0, uz, 0, 1, 0); v(p, b, x1, y1, z1, cu, ux, uz, 0, 1, 0); v(p, b, x1, y1, z0, cu, ux, 0, 0, 1, 0);
		// north (z0)
		v(p, b, x0, y0, z0, cn, 0, uy, 0, 0, -1); v(p, b, x0, y1, z0, cn, 0, 0, 0, 0, -1); v(p, b, x1, y1, z0, cn, ux, 0, 0, 0, -1); v(p, b, x1, y0, z0, cn, ux, uy, 0, 0, -1);
		// south (z1)
		v(p, b, x0, y0, z1, cs, 0, uy, 0, 0, 1); v(p, b, x1, y0, z1, cs, ux, uy, 0, 0, 1); v(p, b, x1, y1, z1, cs, ux, 0, 0, 0, 1); v(p, b, x0, y1, z1, cs, 0, 0, 0, 0, 1);
		// west (x0)
		v(p, b, x0, y0, z0, cw, 0, uy, -1, 0, 0); v(p, b, x0, y0, z1, cw, uz, uy, -1, 0, 0); v(p, b, x0, y1, z1, cw, uz, 0, -1, 0, 0); v(p, b, x0, y1, z0, cw, 0, 0, -1, 0, 0);
		// east (x1)
		v(p, b, x1, y0, z0, ce, 0, uy, 1, 0, 0); v(p, b, x1, y1, z0, ce, 0, 0, 1, 0, 0); v(p, b, x1, y1, z1, ce, uz, 0, 1, 0, 0); v(p, b, x1, y0, z1, ce, uz, uy, 1, 0, 0);
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public int getViewDistance() {
		return ClientConfig.get().renderDistance;
	}

	@Override
	public boolean shouldRender(PrinterBlockEntity be, Vec3 cameraPosition) {
		if (!be.hasSchematic()) {
			return false;
		}
		BlockPos o = be.origin();
		double cx = o.getX() + be.sizeX() / 2.0, cz = o.getZ() + be.sizeZ() / 2.0;
		double r = getViewDistance() + Math.max(be.sizeX(), be.sizeZ());
		return cameraPosition.distanceToSqr(cx, cameraPosition.y, cz) < r * r;
	}
}
