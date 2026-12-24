package dev.glchd.items3d.core;

/**
 * Client-side falling state for the Falling Reactions feature. Pure Java (no Minecraft classes) so the
 * self-test can exercise the detection, the anti-flicker hold and the scream-sound cooldown.
 */
public final class FallingTracker {
	/** Ticks the falling pose is held after the raw falling test stops being true (prevents flicker). */
	public static final int HOLD_TICKS = 4;
	/** Minimum ticks between two chest screams (2.5 seconds). */
	public static final int SOUND_COOLDOWN_TICKS = 50;
	public static final double MIN_FALL_DISTANCE = 1.2;
	public static final double MIN_DOWN_SPEED = -0.38;

	private int hold = 0;
	private int cooldown = 0;
	private boolean falling = false;
	private boolean wasRaw = false;

	/** Raw per-tick falling test. */
	public static boolean rawFalling(boolean hasPlayer, boolean onGround, boolean inWater, boolean fallFlying, boolean flying,
			double fallDistance, double velocityY) {
		if (!hasPlayer || onGround || inWater || fallFlying || flying) return false;
		return fallDistance > MIN_FALL_DISTANCE || velocityY < MIN_DOWN_SPEED;
	}

	/** Whether the item (path only) is a chest, chest boat/raft or chest minecart (plays the scream sound). */
	public static boolean isChestLike(String itemPath) {
		if (itemPath == null) return false;
		if (itemPath.equals("chest") || itemPath.equals("trapped_chest") || itemPath.equals("ender_chest")) return true;
		if (itemPath.endsWith("copper_chest")) return true;
		if (itemPath.endsWith("_chest_boat") || itemPath.equals("bamboo_chest_raft")) return true;
		return itemPath.equals("chest_minecart");
	}

	/**
	 * Advance one client tick.
	 * @return true if the chest scream sound should be played this tick.
	 */
	public boolean tick(boolean raw, boolean holdingChest, boolean reactionsEnabled, boolean soundEnabled) {
		if (cooldown > 0) cooldown--;
		boolean started = raw && !wasRaw;
		wasRaw = raw;
		if (raw) hold = HOLD_TICKS;
		// The hold is evaluated before it is counted down, so the falling pose stays for HOLD_TICKS full ticks
		// after the raw falling test stops being true.
		boolean held = raw || hold > 0;
		if (!raw && hold > 0) hold--;
		boolean nowFalling = reactionsEnabled && held;
		boolean landed = falling && !nowFalling;
		falling = nowFalling;
		if (landed || !raw && hold == 0) {
			// reset on landing so the next fall can scream right away
			if (!raw) cooldown = 0;
		}
		if (started && reactionsEnabled && soundEnabled && holdingChest && cooldown == 0) {
			cooldown = SOUND_COOLDOWN_TICKS;
			return true;
		}
		return false;
	}

	public boolean isFalling() {
		return falling;
	}

	public int cooldown() {
		return cooldown;
	}

	public void reset() {
		hold = 0;
		cooldown = 0;
		falling = false;
		wasRaw = false;
	}
}
