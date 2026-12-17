package dev.glchd.replaystudio.core;

import java.util.Arrays;

/** One recorded entity state. Positions are relative to the replay origin. Items are registry ids ("" = empty). */
public final class Snap {
	public static final int F_GROUND = 1, F_SNEAK = 2, F_SPRINT = 4, F_INVIS = 8, F_SWING = 16, F_FLYING = 32, F_LEFTHAND = 64;
	public static final int ITEMS = 6; // main, off, head, chest, legs, feet

	public float x, y, z;
	public float yRot, xRot, headRot, bodyRot;
	public float walkPos, walkSpeed, attack;
	public byte pose;
	public byte flags;
	public String[] items = {"", "", "", "", "", ""};

	public Snap copy() {
		Snap s = new Snap();
		s.x = x;
		s.y = y;
		s.z = z;
		s.yRot = yRot;
		s.xRot = xRot;
		s.headRot = headRot;
		s.bodyRot = bodyRot;
		s.walkPos = walkPos;
		s.walkSpeed = walkSpeed;
		s.attack = attack;
		s.pose = pose;
		s.flags = flags;
		s.items = items.clone();
		return s;
	}

	public boolean same(Snap o) {
		return o != null && Math.abs(x - o.x) < 1e-3 && Math.abs(y - o.y) < 1e-3 && Math.abs(z - o.z) < 1e-3 && Math.abs(yRot - o.yRot) < 0.05
			&& Math.abs(xRot - o.xRot) < 0.05 && Math.abs(headRot - o.headRot) < 0.05 && Math.abs(bodyRot - o.bodyRot) < 0.05
			&& Math.abs(walkPos - o.walkPos) < 1e-3 && Math.abs(walkSpeed - o.walkSpeed) < 1e-3 && Math.abs(attack - o.attack) < 1e-3
			&& pose == o.pose && flags == o.flags && Arrays.equals(items, o.items);
	}

	private static float lerpAngle(float a, float b, float t) {
		float d = b - a;
		d = d - 360f * (float) Math.floor((d + 180f) / 360f);
		return a + d * t;
	}

	/** In-between state; discrete fields come from a. */
	public static Snap lerp(Snap a, Snap b, float t) {
		Snap s = a.copy();
		s.x = a.x + (b.x - a.x) * t;
		s.y = a.y + (b.y - a.y) * t;
		s.z = a.z + (b.z - a.z) * t;
		s.yRot = lerpAngle(a.yRot, b.yRot, t);
		s.xRot = a.xRot + (b.xRot - a.xRot) * t;
		s.headRot = lerpAngle(a.headRot, b.headRot, t);
		s.bodyRot = lerpAngle(a.bodyRot, b.bodyRot, t);
		s.walkPos = a.walkPos + (b.walkPos - a.walkPos) * t;
		s.walkSpeed = a.walkSpeed + (b.walkSpeed - a.walkSpeed) * t;
		s.attack = b.attack < a.attack ? b.attack * t : a.attack + (b.attack - a.attack) * t;
		return s;
	}
}
