package dev.glchd.laptop.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import dev.glchd.laptop.LaptopMod;
import java.lang.reflect.Field;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * FaceTime camera, the laptop's own copy of the Phone's approach: once per frame (only while a FaceTime view is on screen)
 * the world is rendered with the vanilla front-facing third-person camera (CameraType.THIRD_PERSON_FRONT) into an offscreen
 * target, moved in close to the face. Never runs inside the Phone's own pass, so both mods can be installed together.
 */
public final class Cam {
	public static final int MAIN = 0, PIP = 1;
	public static volatile boolean active;
	public static float fovScale = 1f;
	public static int poseId = -1;
	public static boolean poseSubject;
	public static final float DIST = 1.35f, DROP = 0.35f;

	public interface CamAccess {
		@Nullable Entity laptop$getEntity();

		void laptop$setEntity(Entity e, boolean snapEye);

		float laptop$getEye();

		float laptop$getEyeOld();

		void laptop$setEye(float eye, float old);
	}

	static final class Chan {
		@Nullable RenderTarget t;
		int w, h, subject = -1, fps = 15;
		long want, last;
		boolean valid;
		float cost;
		long frames;
	}

	private static final Chan[] CH = {new Chan(), new Chan()};
	private static int failures;
	public static boolean failed;
	private static @Nullable Field phoneActive;
	private static boolean phoneChecked;

	private Cam() {
	}

	/** True while the Phone mod's own camera pass is running (then the laptop stays out of the way). */
	private static boolean phoneBusy() {
		if (!phoneChecked) {
			phoneChecked = true;
			try {
				phoneActive = Class.forName("dev.glchd.phone.client.SelfieCam").getField("active");
			} catch (Throwable ignored) {
				phoneActive = null;
			}
		}
		try {
			return phoneActive != null && phoneActive.getBoolean(null);
		} catch (Throwable t) {
			return false;
		}
	}

	public static void want(int ch, int subject, int w, int h, int fps) {
		Chan c = CH[ch];
		c.want = System.currentTimeMillis() + 300;
		c.subject = subject;
		c.w = Math.max(16, w & ~1);
		c.h = Math.max(16, h & ~1);
		c.fps = Math.max(1, fps);
	}

	public static boolean ready(int ch) {
		Chan c = CH[ch];
		return !failed && c.valid && c.t != null && System.currentTimeMillis() - c.last < 2500;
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

	public static void pre(GameRenderer gr, TargetSwap swap, DeltaTracker dt, boolean advance) {
		if (active || failed) {
			return;
		}
		long now = System.currentTimeMillis();
		boolean any = false;
		for (Chan c : CH) {
			if (now < c.want) {
				any = true;
			} else if (c.t != null && now - c.want > 4000) {
				free(c);
			}
		}
		Minecraft mc = Minecraft.getInstance();
		if (!any || !advance || mc.level == null || mc.player == null || !mc.isGameLoadFinished() || phoneBusy()) {
			return;
		}
		RenderTarget orig = swap.laptop$getTarget();
		Window win = mc.getWindow();
		int ow = win.getWidth(), oh = win.getHeight();
		CameraType oldType = mc.options.getCameraType();
		CamAccess cam = (CamAccess) (Object) gr.mainCamera();
		Entity oldCamEntity = cam.laptop$getEntity();
		float oldEye = cam.laptop$getEye(), oldEyeOld = cam.laptop$getEyeOld();
		boolean ran = false;
		active = true;
		try {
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
				if (cam.laptop$getEntity() != e) {
					cam.laptop$setEntity(e, true);
				}
				poseSubject = c.subject < 0;
				poseId = e.getId();
				swap.laptop$setTarget(c.t);
				win.setWidth(c.t.width);
				win.setHeight(c.t.height);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				gr.update(dt);
				gr.extract(dt, true);
				gr.renderLevel();
				if (oldCamEntity != null && cam.laptop$getEntity() != oldCamEntity) {
					cam.laptop$setEntity(oldCamEntity, false);
				}
				cam.laptop$setEye(oldEye, oldEyeOld);
				c.cost = c.cost * 0.7f + (System.nanoTime() - t0) / 1_000_000f * 0.3f;
				c.last = now;
				c.valid = true;
				c.frames++;
				ran = true;
			}
			failures = 0;
		} catch (Throwable t) {
			failures++;
			LaptopMod.LOGGER.warn("Laptop FaceTime camera failed ({}/3)", failures, t);
			if (failures >= 3) {
				failed = true;
			}
		} finally {
			swap.laptop$setTarget(orig);
			win.setWidth(ow);
			win.setHeight(oh);
			mc.options.setCameraType(oldType);
			if (oldCamEntity != null && cam.laptop$getEntity() != oldCamEntity) {
				cam.laptop$setEntity(oldCamEntity, false);
			}
			cam.laptop$setEye(oldEye, oldEyeOld);
			fovScale = 1f;
			active = false;
			poseId = -1;
			poseSubject = false;
			if (ran || failures > 0) {
				try {
					gr.update(dt);
				} catch (Throwable t) {
					LaptopMod.LOGGER.warn("Laptop could not restore the camera", t);
				}
			}
		}
	}
}
