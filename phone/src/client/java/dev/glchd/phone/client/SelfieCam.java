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
import org.jspecify.annotations.Nullable;

/**
 * The real second world camera. Once per frame, before the normal frame is extracted, the world is rendered with the vanilla
 * front-facing third-person camera (CameraType.THIRD_PERSON_FRONT, the second F5 press: the camera sits in front of the subject
 * and looks at their face) into an offscreen render target. The Camera app (selfie) and FaceTime show that target live. If the
 * world render ever fails at runtime it switches itself off and the UI falls back to the paperdoll render.
 */
public final class SelfieCam {
	public static final int MAIN = 0, PIP = 1;

	/** True only while our own pass is running (read by the mixins). */
	public static volatile boolean active;
	/** Multiplier on the vanilla field of view for the camera app zoom (0.5x = 2, 2x = 0.5, 3x = 1/3). */
	public static float fovScale = 1f;
	/** Subject of the pass being rendered (entity id) and whether it gets the selfie arm pose. */
	public static int poseId = -1;
	public static boolean poseSubject;
	/** Extra zoom for the selfie framing (close-up of face and upper body). */
	public static final float SELFIE_ZOOM = 1.0f;
	/** Selfie camera distance in front of the subject (blocks); vanilla third person is 4. */
	public static final float SELFIE_DIST = 1.35f;
	/** How far the selfie camera is lowered below the eyes (blocks), to frame head and torso. */
	public static final float SELFIE_DROP = 0.35f;

	/**
	 * Selfie pose from the reference: only the subject's LEFT arm (the one holding the phone, on the right side of the picture)
	 * is stretched toward the camera, angled down to the bottom-right corner. The RIGHT arm is bent up beside the head/shoulder.
	 */
	public static void pose(net.minecraft.client.model.player.PlayerModel m) {
		// left arm: raised high, holding the phone, angled down toward the body. Right arm: untouched (relaxed at the side).
		m.leftArm.xRot = LEFT_X;
		m.leftArm.yRot = LEFT_Y;
		m.leftArm.zRot = LEFT_Z;
		// right arm: relaxed, hanging at the side
		m.rightArm.xRot = 0.0f;
		m.rightArm.yRot = 0.0f;
		m.rightArm.zRot = 0.05f;
	}

	// pose tuning (radians)
	public static float LEFT_X = -1.35f;
	public static float LEFT_Y = 0.0f;
	public static float LEFT_Z = -0.25f;
	// custom selfie camera: offsets from the subject's eyes, in blocks, in the subject's own frame
	public static float CAM_FWD = 1.05f;   // in front of the face
	public static float CAM_LEFT = 0.32f;  // toward the subject's left (right side of the picture)
	public static float CAM_UP = 0.08f;     // above the eyes
	public static float CAM_LOOK_DROP = 0.15f;

	/** Copies the saved pose/camera slider values (defaults are the approved ones). */
	public static void applySettings() {
		PhoneData d = PhoneData.get();
		LEFT_X = d.poseX;
		LEFT_Y = d.poseY;
		LEFT_Z = d.poseZ;
		CAM_FWD = d.camFwd;
		CAM_LEFT = d.camLeft;
		CAM_UP = d.camUp;
		CAM_LOOK_DROP = d.camDrop;
	} // look at a point this far below the eyes

	/** Access to the camera's entity and eye height (CameraMixin). */
	public interface CamAccess {
		@Nullable Entity phone$getEntity();

		void phone$setEntity(Entity e, boolean snapEye);

		float phone$getEye();

		float phone$getEyeOld();

		void phone$setEye(float eye, float old);
	}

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

	private static int DBGASP;

	private SelfieCam() {
	}

	/** Called by the UI every frame the view is on screen. subject: entity id, or -1 for yourself. fovDeg: 70 = 1x zoom. */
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
		// Tried even with Sodium: if its renderer cannot do the extra pass it fails and falls back after 3 tries.
		failed = false;
		failWhy = "";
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
		CamAccess cam = (CamAccess) (Object) gr.mainCamera();
		Entity oldCamEntity = cam.phone$getEntity();
		float oldEye = cam.phone$getEye(), oldEyeOld = cam.phone$getEyeOld();
		boolean ran = false;
		active = true;
		poseSubject = PhoneData.get().selfiePose;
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
				// Point the vanilla camera at the subject (another player for the FaceTime friend view).
				if (cam.phone$getEntity() != e) {
					cam.phone$setEntity(e, true);
				}
				fovScale = c.fovDeg <= 0 ? 1f : Math.max(0.2f, Math.min(3f, 70f / c.fovDeg));
				if (poseSubject) {
					fovScale *= SELFIE_ZOOM;
				}
				poseId = e.getId();
				swap.phone$setTarget(c.t);
				win.setWidth(c.t.width);
				win.setHeight(c.t.height);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				gr.update(dt);
				gr.extract(dt, true);
				if (DBGASP++ % 60 == 0) PhoneMod.LOGGER.info("ASPDBG target={}x{} win={}x{} fb={}x{} fovScale={}", c.t.width, c.t.height, win.getWidth(), win.getHeight(), win.getScreenWidth(), win.getScreenHeight(), fovScale);
				gr.renderLevel();
				if (oldCamEntity != null && cam.phone$getEntity() != oldCamEntity) {
					cam.phone$setEntity(oldCamEntity, false);
				}
				cam.phone$setEye(oldEye, oldEyeOld);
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
			if (oldCamEntity != null && cam.phone$getEntity() != oldCamEntity) {
				cam.phone$setEntity(oldCamEntity, false);
			}
			cam.phone$setEye(oldEye, oldEyeOld);
			fovScale = 1f;
			active = false;
			poseId = -1;
			if (ran || failures > 0) {
				try {
					gr.update(dt);
				} catch (Throwable t) {
					PhoneMod.LOGGER.warn("Phone could not restore the camera", t);
				}
			}
		}
	}
}
