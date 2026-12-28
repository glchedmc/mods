package dev.glchd.replaystudio.core;

/**
 * Custom POV presets for photos, clips and replay shots. Pure math: given the player's eye position and look angles,
 * returns the camera pose {x, y, z, yaw, pitch, roll, fov, distance}. Minecraft convention: yaw 0 looks +Z (south),
 * forward = (-sin(yaw), 0, cos(yaw)); positive pitch looks down.
 */
public final class Pov {
	private Pov() {
	}

	public static final String[] IDS = {"first_person", "third_person_back", "third_person_front", "shoulder", "orbit", "top_down",
		"low_hero", "custom1", "custom2", "custom3"};
	public static final String[] LABELS = {"First-Person", "Third-Person Back", "Selfie (Front)", "Shoulder Cam", "Cinematic Orbit",
		"Top-Down", "Low-Angle Hero", "Custom 1", "Custom 2", "Custom 3"};

	/** A saved custom POV slot: offsets in the player's local frame (right, up, forward), extra yaw/pitch/roll, FOV. */
	public static final class Slot {
		public double right = 0.8, up = 0.3, forward = -2.5;
		public double yaw = 0, pitch = 0, roll = 0;
		public double fov = 70;
		public boolean lookAtPlayer = true;

		public Slot copy() {
			Slot s = new Slot();
			s.right = right;
			s.up = up;
			s.forward = forward;
			s.yaw = yaw;
			s.pitch = pitch;
			s.roll = roll;
			s.fov = fov;
			s.lookAtPlayer = lookAtPlayer;
			return s;
		}
	}

	public static int indexOf(String id) {
		for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
		return 0;
	}

	public static boolean isCustom(int preset) {
		return preset >= 7 && preset <= 9;
	}

	/** Saturn's schema only allows some preset names; map ours onto those. */
	public static String saturnPreset(int preset) {
		return switch (preset) {
			case 0 -> "first_person";
			case 1 -> "third_person_back";
			case 2 -> "third_person_front";
			case 4 -> "orbit";
			case 3, 5, 6 -> "cinematic";
			default -> "custom";
		};
	}

	public static double[] forward(double yawDeg) {
		double y = Math.toRadians(yawDeg);
		return new double[] {-Math.sin(y), Math.cos(y)};
	}

	public static double[] right(double yawDeg) {
		double y = Math.toRadians(yawDeg);
		return new double[] {-Math.cos(y), -Math.sin(y)};
	}

	/** Yaw/pitch that looks from camera c to target t. */
	public static double[] lookAt(double cx, double cy, double cz, double tx, double ty, double tz) {
		double dx = tx - cx, dy = ty - cy, dz = tz - cz;
		double yaw = Math.toDegrees(Math.atan2(-dx, dz));
		double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		return new double[] {yaw, pitch};
	}

	/**
	 * @param preset index into IDS
	 * @param ex,ey,ez player eye position
	 * @param yaw,pitch player look
	 * @param baseFov player's FOV
	 * @param time seconds, animates the orbit
	 * @param slot custom slot (for custom presets), may be null
	 */
	public static double[] pose(int preset, double ex, double ey, double ez, double yaw, double pitch, double baseFov, double time, Slot slot) {
		double[] f = forward(yaw);
		double[] r = right(yaw);
		double feet = ey - 1.62;
		switch (preset) {
			case 1: { // third person back
				double d = 4.0;
				double p = Math.toRadians(pitch);
				double cx = ex - f[0] * Math.cos(p) * d, cz = ez - f[1] * Math.cos(p) * d, cy = ey + Math.sin(p) * d;
				return new double[] {cx, cy, cz, yaw, pitch, 0, baseFov, d};
			}
			case 2: { // selfie / front
				double d = 3.0;
				double cx = ex + f[0] * d, cz = ez + f[1] * d, cy = ey + 0.2;
				double[] l = lookAt(cx, cy, cz, ex, ey - 0.2, ez);
				return new double[] {cx, cy, cz, l[0], l[1], 0, Math.max(baseFov, 70), d};
			}
			case 3: { // shoulder cam
				double d = 2.6;
				double cx = ex - f[0] * d + r[0] * 0.75, cz = ez - f[1] * d + r[1] * 0.75, cy = ey + 0.35;
				return new double[] {cx, cy, cz, yaw, pitch, 0, baseFov, d};
			}
			case 4: { // cinematic orbit
				double d = 5.0;
				double a = yaw + time * 24.0;
				double[] of = forward(a);
				double cx = ex - of[0] * d, cz = ez - of[1] * d, cy = ey + 1.2;
				double[] l = lookAt(cx, cy, cz, ex, ey - 0.6, ez);
				return new double[] {cx, cy, cz, l[0], l[1], 0, 60, d};
			}
			case 5: { // top-down
				double h = 9.0;
				return new double[] {ex, ey + h, ez, yaw, 89.5, 0, baseFov, h};
			}
			case 6: { // low-angle hero, in front and below looking up
				double d = 3.2;
				double cx = ex + f[0] * d + r[0] * 0.6, cz = ez + f[1] * d + r[1] * 0.6, cy = feet + 0.35;
				double[] l = lookAt(cx, cy, cz, ex, ey - 0.3, ez);
				return new double[] {cx, cy, cz, l[0], l[1], 0, 55, d};
			}
			case 7, 8, 9: {
				Slot s = slot == null ? new Slot() : slot;
				double cx = ex + r[0] * s.right + f[0] * s.forward;
				double cz = ez + r[1] * s.right + f[1] * s.forward;
				double cy = ey + s.up;
				double cyaw = yaw + s.yaw, cpitch = pitch + s.pitch;
				if (s.lookAtPlayer) {
					double[] l = lookAt(cx, cy, cz, ex, ey - 0.2, ez);
					cyaw = l[0] + s.yaw;
					cpitch = l[1] + s.pitch;
				}
				double d = Math.sqrt(s.right * s.right + s.up * s.up + s.forward * s.forward);
				return new double[] {cx, cy, cz, cyaw, Math.max(-90, Math.min(90, cpitch)), s.roll, s.fov, d};
			}
			default:
				return new double[] {ex, ey, ez, yaw, pitch, 0, baseFov, 0};
		}
	}
}
