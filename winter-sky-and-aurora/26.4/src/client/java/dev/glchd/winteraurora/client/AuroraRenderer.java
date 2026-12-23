package dev.glchd.winteraurora.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.glchd.winteraurora.core.AuroraConfig;
import dev.glchd.winteraurora.core.AuroraMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * Draws animated aurora ribbons as glowing, camera-following curtains high in the sky.
 * Submitted through Fabric's COLLECT_SUBMITS event with the additive lightning render type (no mixins).
 * The curtains are kept well inside the far plane and fade out before the render-distance fog.
 */
public final class AuroraRenderer {
	private static final long START = System.nanoTime();
	/** Smoothed visibility, so toggles and always-on switches fade instead of popping. */
	private static float shown;
	private static long lastNanos = START;

	private AuroraRenderer() {
	}

	static double time() {
		return (System.nanoTime() - START) / 1.0e9;
	}

	/** Target visibility for the current frame (0..1), before smoothing. */
	static float targetVisibility(Minecraft mc, LevelRenderState ls) {
		AuroraConfig c = AuroraConfigStore.get();
		if (!c.enabled || !c.aurora || mc.level == null) {
			return 0f;
		}
		if (c.overworldOnly && mc.level.dimensionType().skybox() != DimensionType.Skybox.OVERWORLD) {
			return 0f;
		}
		float v = AuroraMath.nightVisibility(mc.level.getOverworldClockTime(), c.alwaysOn);
		if (c.hideInRain) {
			v *= AuroraMath.clamp01(1f - mc.level.getRainLevel(ls.worldPartialTicks));
		}
		return v;
	}

	public static void submit(LevelRenderState ls, PoseStack ps, SubmitNodeCollector sc) {
		Minecraft mc = Minecraft.getInstance();
		long now = System.nanoTime();
		float dt = Math.min(0.25f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		float target = targetVisibility(mc, ls);
		shown += (target - shown) * Math.min(1f, dt * 2.5f);
		if (Math.abs(target - shown) < 0.003f) {
			shown = target;
		}
		if (shown <= 0.004f || mc.level == null) {
			return;
		}
		AuroraConfig c = AuroraConfigStore.get();
		float visibility = shown;
		int[] pal = AuroraMath.palette(c.palette, c.customPrimary, c.customSecondary, c.customAccent);
		double time = time();
		double speed = c.speed;
		double intensity = c.intensity;
		int ribbons = c.ribbons;

		// Keep the curtains inside the far plane and before the render-distance fog.
		float depthFar = ls.cameraRenderState.depthFar;
		float fogEnd = ls.cameraRenderState.fogData != null ? ls.cameraRenderState.fogData.renderDistanceEnd : depthFar;
		double limit = Math.min(depthFar * 0.8, fogEnd * 0.9);
		double dist = Math.max(40.0, Math.min(110.0, limit));
		float fade = (float) Math.max(0.35, Math.min(1.0, dist / 110.0));
		visibility *= fade;
		float vis = visibility;

		ps.pushPose();
		// Pose stacks in COLLECT_SUBMITS are camera-relative: leave the origin at the camera.
		sc.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, buf) -> {
			for (int r = 0; r < ribbons; r++) {
				ribbon(pose, buf, r, dist, time, speed, pal, vis, intensity);
			}
		});
		ps.popPose();
	}

	private static void ribbon(PoseStack.Pose pose, VertexConsumer buf, int r, double dist, double time, double speed, int[] pal, float vis, double intensity) {
		// Spread ribbons over the northern half of the sky plus a bit, each at its own distance and facing.
		double heading = Math.toRadians(-150.0 + r * (120.0 / Math.max(1, 3)) + (r >= 3 ? 25.0 : 0.0));
		double d = dist * (0.82 + 0.06 * r);
		double cx = Math.sin(heading) * d + AuroraMath.drift(r, time, speed);
		double cz = -Math.cos(heading) * d;
		// Ribbon runs perpendicular to its heading.
		double ax = Math.cos(heading), az = Math.sin(heading);
		// Outward normal (away from the camera) for the wave offset.
		double nx = Math.sin(heading), nz = -Math.cos(heading);
		double halfLen = d * 1.15;
		int segs = AuroraMath.SEGMENTS;
		int bands = AuroraMath.BANDS;
		double[] px = new double[segs + 1];
		double[] pz = new double[segs + 1];
		double[] y0 = new double[segs + 1];
		double[] hgt = new double[segs + 1];
		double[] ss = new double[segs + 1];
		for (int i = 0; i <= segs; i++) {
			double u = i / (double) segs;
			double s = (u - 0.5) * 2.0 * halfLen;
			double w = AuroraMath.wave(r, s, time, speed);
			ss[i] = s;
			px[i] = cx + ax * s + nx * w;
			pz[i] = cz + az * s + nz * w;
			y0[i] = AuroraMath.baseHeight(r, s, time, speed);
			hgt[i] = AuroraMath.curtainHeight(r, s, time, speed);
		}
		for (int i = 0; i < segs; i++) {
			double ua = i / (double) segs, ub = (i + 1) / (double) segs;
			for (int b = 0; b < bands; b++) {
				float ha = b / (float) bands, hb = (b + 1) / (float) bands;
				int ca = AuroraMath.heightColor(pal, ha), cb = AuroraMath.heightColor(pal, hb);
				int aa0 = AuroraMath.vertexAlpha(r, ss[i], ua, ha, time, speed, vis, intensity);
				int ab0 = AuroraMath.vertexAlpha(r, ss[i + 1], ub, ha, time, speed, vis, intensity);
				int ab1 = AuroraMath.vertexAlpha(r, ss[i + 1], ub, hb, time, speed, vis, intensity);
				int aa1 = AuroraMath.vertexAlpha(r, ss[i], ua, hb, time, speed, vis, intensity);
				if ((aa0 | ab0 | ab1 | aa1) == 0) {
					continue;
				}
				v(pose, buf, px[i], y0[i] + hgt[i] * ha, pz[i], ca, aa0);
				v(pose, buf, px[i + 1], y0[i + 1] + hgt[i + 1] * ha, pz[i + 1], ca, ab0);
				v(pose, buf, px[i + 1], y0[i + 1] + hgt[i + 1] * hb, pz[i + 1], cb, ab1);
				v(pose, buf, px[i], y0[i] + hgt[i] * hb, pz[i], cb, aa1);
			}
		}
	}

	private static void v(PoseStack.Pose pose, VertexConsumer buf, double x, double y, double z, int rgb, int a) {
		buf.addVertex(pose, (float) x, (float) y, (float) z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, a);
	}

}
