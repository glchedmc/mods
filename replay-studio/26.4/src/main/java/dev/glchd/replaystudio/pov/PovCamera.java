package dev.glchd.replaystudio.pov;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.core.Pov;
import dev.glchd.replaystudio.replay.Playback;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Live custom POV for photos and clips. Preset 0 (First-Person) leaves the vanilla camera alone; any other preset moves the
 * camera every frame (through CameraMixin) so the rolling clip buffer records that POV too.
 */
public final class PovCamera {
	private static int preset = -1;
	private static double @Nullable [] lastPose;
	private static @Nullable CameraType savedType;
	private static final long START = System.nanoTime();

	private PovCamera() {
	}

	public static int preset() {
		if (preset < 0) preset = Config.get().povPreset;
		return preset;
	}

	public static double @Nullable [] lastPose() {
		return lastPose;
	}

	public static void set(int p) {
		preset = Math.max(0, Math.min(Pov.IDS.length - 1, p));
		Config.get().povPreset = preset;
		Config.save();
		applyCameraType();
		Hud.toast("POV: " + Pov.LABELS[preset], Hud.INFO);
	}

	public static void cycle(int dir) {
		set(Math.floorMod(preset() + dir, Pov.IDS.length));
	}

	private static void applyCameraType() {
		Minecraft mc = Minecraft.getInstance();
		try {
			if (preset() == 0) {
				if (savedType != null) {
					mc.options.setCameraType(savedType);
					savedType = null;
				}
				return;
			}
			if (savedType == null) savedType = mc.options.getCameraType();
			// show the player's own body for every external POV
			if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		} catch (Throwable ignored) {
		}
	}

	/** Camera pose for the live POV, or null when the vanilla camera should be used. */
	public static double @Nullable [] cameraPose() {
		if (preset() == 0 || Playback.active()) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return null;
		try {
			var p = mc.player;
			float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			double ex = p.getEyePosition(pt).x, ey = p.getEyePosition(pt).y, ez = p.getEyePosition(pt).z;
			double yaw = p.getViewYRot(pt), pitch = p.getViewXRot(pt);
			double fov = mc.options.fov().get();
			int pr = preset();
			Pov.Slot slot = Pov.isCustom(pr) ? Config.get().povSlots[pr - 7] : null;
			double t = (System.nanoTime() - START) / 1e9;
			double[] pose = Pov.pose(pr, ex, ey, ez, yaw, pitch, fov, t, slot);
			lastPose = pose;
			return pose;
		} catch (Throwable t) {
			return null;
		}
	}

	public static void tick() {
		if (preset() != 0 && !Playback.active()) applyCameraType();
	}
}
