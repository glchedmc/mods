package dev.glchd.steedscope;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The exact camera the world was drawn with this frame, for projecting world points onto the HUD.
 *
 * <p>It is rebuilt once per frame from the game's own camera render state (the same projection, view rotation,
 * hurt tilt and view bobbing that {@code GameRenderer.renderLevel} uses), so boxes, tracers and labels sit exactly on
 * the entity instead of drifting or wobbling. Nothing here allocates per entity: results go to static scratch
 * fields.
 */
public final class SteedView {
	/** Points closer than this (in front of the eye, blocks) count as behind the camera. */
	public static final double NEAR = 0.05;
	private static final Matrix4f VIEW_PROJ = new Matrix4f();
	private static final Matrix4f BOB = new Matrix4f();
	private static final Vector4f TMP = new Vector4f();
	private static final Vector3f AXIS = new Vector3f(0.0F, Mth.SQRT_OF_TWO / 2.0F, Mth.SQRT_OF_TWO / 2.0F);

	public static boolean valid;
	public static double camX, camY, camZ;
	/** Size of the framebuffer in device pixels (what the projection was set up for). */
	public static double width, height;

	/** Output of {@link #clip}: clip-space x, y and w (w is the depth in front of the eye). */
	public static double cx, cy, cw;
	/** Output of {@link #toScreen}: device pixels. */
	public static double sx, sy;

	private SteedView() {
	}

	/** Captures this frame's camera. Call once per frame before projecting; false when there is no world view. */
	public static boolean begin(Minecraft mc) {
		valid = false;
		GameRenderState gs = mc.gameRenderer.gameRenderState();
		CameraRenderState cs = gs.levelRenderState.cameraRenderState;
		if (!cs.initialized) {
			return false;
		}
		width = mc.getWindow().getWidth();
		height = mc.getWindow().getHeight();
		if (width < 1 || height < 1) {
			return false;
		}
		VIEW_PROJ.set(cs.projectionMatrix);
		BOB.identity();
		OptionsRenderState opts = gs.optionsRenderState;
		bobHurt(cs.entityRenderState, opts, BOB);
		if (opts.bobView) {
			bobView(cs.entityRenderState, BOB);
		}
		VIEW_PROJ.mul(BOB);
		PlayerRenderState ps = gs.levelRenderState.playerRenderState;
		float spin = Math.max(ps.portalEffectIntensity, ps.nauseaEffectIntensity) * (opts.screenEffectScale * opts.screenEffectScale);
		if (spin > 0.0F) {
			float skew = 5.0F / (spin * spin + 5.0F) - spin * 0.04F;
			skew *= skew;
			float angle = ps.spinningEffectAngle * (float) (Math.PI / 180.0);
			VIEW_PROJ.rotate(angle, AXIS);
			VIEW_PROJ.scale(1.0F / skew, 1.0F, 1.0F);
			VIEW_PROJ.rotate(-angle, AXIS);
		}
		VIEW_PROJ.mul(cs.viewRotationMatrix);
		camX = cs.pos.x;
		camY = cs.pos.y;
		camZ = cs.pos.z;
		valid = true;
		return true;
	}

	/** Same as GameRenderer.bobHurt. */
	private static void bobHurt(CameraEntityRenderState e, OptionsRenderState opts, Matrix4f m) {
		if (!e.isLiving) {
			return;
		}
		float hurt = e.hurtTime;
		if (e.isDeadOrDying) {
			float duration = Math.min(e.deathTime, 20.0F);
			m.rotateZ((float) Math.toRadians(40.0F - 8000.0F / (duration + 200.0F)));
		}
		if (hurt < 0.0F || e.hurtDuration <= 0) {
			return;
		}
		hurt /= e.hurtDuration;
		hurt = Mth.sin(hurt * hurt * hurt * hurt * (float) Math.PI);
		float rr = e.hurtDir;
		m.rotateY((float) Math.toRadians(-rr));
		m.rotateZ((float) Math.toRadians(-hurt * 14.0 * opts.damageTiltStrength));
		m.rotateY((float) Math.toRadians(rr));
	}

	/** Same as GameRenderer.bobView. */
	private static void bobView(CameraEntityRenderState e, Matrix4f m) {
		if (!e.isPlayer) {
			return;
		}
		float walk = e.backwardsInterpolatedWalkDistance;
		float bob = e.bob;
		m.translate(Mth.sin(walk * (float) Math.PI) * bob * 0.5F, -Math.abs(Mth.cos(walk * (float) Math.PI) * bob), 0.0F);
		m.rotateZ((float) Math.toRadians(Mth.sin(walk * (float) Math.PI) * bob * 3.0F));
		m.rotateX((float) Math.toRadians(Math.abs(Mth.cos(walk * (float) Math.PI - 0.2F) * bob) * 5.0F));
	}

	/** World point to clip space, into {@link #cx}, {@link #cy}, {@link #cw}. */
	public static void clip(double x, double y, double z) {
		TMP.set((float) (x - camX), (float) (y - camY), (float) (z - camZ), 1.0F);
		VIEW_PROJ.transform(TMP);
		cx = TMP.x;
		cy = TMP.y;
		cw = TMP.w;
	}

	/** Clip-space point (with w &gt; 0) to device pixels, into {@link #sx}, {@link #sy}. */
	public static void toScreen(double x, double y, double w) {
		sx = (x / w * 0.5 + 0.5) * width;
		sy = (0.5 - y / w * 0.5) * height;
	}

	/** Projects a world point to device pixels; false when it is behind the camera. */
	public static boolean project(double x, double y, double z) {
		clip(x, y, z);
		if (cw < NEAR) {
			return false;
		}
		toScreen(cx, cy, cw);
		return true;
	}

	/** The partial tick the game itself used to place this entity this frame. */
	public static float partialTick(Minecraft mc, net.minecraft.client.DeltaTracker delta, Entity e) {
		return delta.getGameTimeDeltaPartialTick(mc.level == null || !mc.level.tickRateManager().isEntityFrozen(e));
	}
}
