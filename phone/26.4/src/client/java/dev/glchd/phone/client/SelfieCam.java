package dev.glchd.phone.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import dev.glchd.phone.PhoneMod;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The real second world camera. Once per frame, before the normal frame is extracted, the world is rendered (including the
 * subject's own model) from a camera in front of the subject, looking back at them, into an offscreen render target. The Camera
 * app and FaceTime show that target live. If the world render ever fails at runtime it switches itself off and the UI falls back
 * to the paperdoll render.
 */
public final class SelfieCam {
	public static final int MAIN = 0, PIP = 1;

	/** True only while our own pass is running (read by the mixins). */
	public static volatile boolean active;
	public static double x, y, z;
	public static float yaw, pitch, fov = 70f;
	private static boolean pose;

	public static final class Chan {
		@Nullable RenderTarget t;
		int w, h, subject = -1, fps = 15;
		float dist = 1.6f, height = 0f, fovDeg = 70f;
		long want, last;
		boolean valid;
		float cost;
		long frames;
	}

	private static final Chan[] CH = {new Chan(), new Chan()};
	private static int failures;
	public static boolean failed;
	public static String failWhy = "";

	static {
		reset();
	}

	private SelfieCam() {
	}

	public static boolean hasPose() {
		return pose;
	}

	/** Called by the UI every frame the view is on screen. subject: entity id, or -1 for yourself. */
	public static void want(int ch, int subject, int w, int h, float dist, float height, float fovDeg, int fps) {
		Chan c = CH[ch];
		c.want = System.currentTimeMillis() + 300;
		c.subject = subject;
		c.w = Math.max(16, w & ~1);
		c.h = Math.max(16, h & ~1);
		c.dist = dist;
		c.height = height;
		c.fovDeg = fovDeg;
		c.fps = Math.max(1, fps);
	}

	/** True if the offscreen view has a fresh picture to show. */
	public static boolean ready(int ch) {
		Chan c = CH[ch];
		return !failed && c.valid && c.t != null && System.currentTimeMillis() - c.last < 2500;
	}

	public static @Nullable RenderTarget target(int ch) {
		return ready(ch) ? CH[ch].t : null;
	}

	public static long frames(int ch) {
		return CH[ch].frames;
	}

	public static void draw(GuiGraphicsExtractor g, int ch, int x0, int y0, int x1, int y1, boolean mirror) {
		Chan c = CH[ch];
		if (c.t != null) {
			Ver.drawTarget(g, c.t, x0, y0, x1, y1, mirror);
		}
	}

	public static void reset() {
		failed = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium");
		failWhy = failed ? "Sodium replaces the world renderer" : "";
		failures = 0;
		for (Chan c : CH) {
			if (c != null) {
				free(c);
			}
		}
	}

	private static void free(Chan c) {
		RenderTarget t = c.t;
		c.t = null;
		c.valid = false;
		if (t != null) {
			try {
				t.destroyBuffers();
			} catch (RuntimeException ignored) {
			}
		}
	}

	/** Called at the head of GameRenderer.extract. */
	public static void pre(GameRenderer gr, TargetSwap swap, DeltaTracker dt, boolean advance) {
		if (active || failed) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		boolean any = false;
		for (Chan c : CH) {
			if (now < c.want) {
				any = true;
			} else if (c.t != null && now - c.want > 4000) {
				free(c);
			}
		}
		if (!any || !advance || mc.level == null || mc.player == null || !mc.isGameLoadFinished()) {
			return;
		}
		RenderTarget orig = swap.phone$getTarget();
		Window win = mc.getWindow();
		int ow = win.getWidth(), oh = win.getHeight();
		CameraType oldType = mc.options.getCameraType();
		boolean ran = false;
		active = true;
		try {
			float pt = dt.getGameTimeDeltaPartialTick(false);
			for (Chan c : CH) {
				if (now >= c.want || (c.valid && now - c.last < Math.max(1000L / c.fps, (long) (c.cost * 5f)))) {
					continue;
				}
				Entity e = c.subject < 0 ? mc.player : mc.level.getEntity(c.subject);
				if (e == null) {
					c.valid = false;
					continue;
				}
				if (c.t == null || c.t.width != c.w || c.t.height != c.h) {
					free(c);
					c.t = Ver.newTarget(c.w, c.h);
				}
				long t0 = System.nanoTime();
				computePose(mc, e, c, pt);
				swap.phone$setTarget(c.t);
				win.setWidth(c.t.width);
				win.setHeight(c.t.height);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				gr.update(dt);
				gr.extract(dt, true);
				gr.renderLevel();
				c.cost = c.cost * 0.7f + (System.nanoTime() - t0) / 1_000_000f * 0.3f;
				c.last = now;
				c.valid = true;
				c.frames++;
				ran = true;
			}
			failures = 0;
		} catch (Throwable t) {
			failures++;
			failWhy = t.toString();
			PhoneMod.LOGGER.warn("Phone selfie world render failed ({}/3)", failures, t);
			if (failures >= 3) {
				failed = true;
				PhoneMod.LOGGER.warn("Phone selfie world render disabled, using the paperdoll fallback");
			}
		} finally {
			swap.phone$setTarget(orig);
			win.setWidth(ow);
			win.setHeight(oh);
			mc.options.setCameraType(oldType);
			active = false;
			pose = false;
			if (ran || failures > 0) {
				try {
					gr.update(dt);
				} catch (Throwable t) {
					PhoneMod.LOGGER.warn("Phone could not restore the camera", t);
				}
			}
		}
	}

	private static void computePose(Minecraft mc, Entity e, Chan c, float pt) {
		double yawR = Math.toRadians(e.getViewYRot(pt));
		double fx = -Math.sin(yawR), fz = Math.cos(yawR);
		Vec3 eye = e.getEyePosition(pt);
		double dist = Math.max(0.6, c.dist);
		Vec3 cam = eye.add(fx * dist, c.height, fz * dist);
		HitResult hit = mc.level.clip(new ClipContext(eye, cam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
		if (hit.getType() != HitResult.Type.MISS) {
			Vec3 back = hit.getLocation().subtract(eye);
			double len = back.length();
			double keep = Math.max(0.35, len - 0.25);
			cam = eye.add(back.scale(keep / Math.max(1e-4, len)));
		}
		Vec3 aim = eye.add(0, -0.7, 0);
		double dx = aim.x - cam.x, dy = aim.y - cam.y, dz = aim.z - cam.z;
		x = cam.x;
		y = cam.y;
		z = cam.z;
		yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		fov = Math.max(20f, Math.min(110f, c.fovDeg));
		pose = true;
	}
}
