package dev.glchd.phone.client;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * FaceTime state. There is no video or audio: a call is a ringing screen with the friend's face and a timer,
 * signalled with phone packets. Voice (if you want it) goes through Simple Voice Chat, see PhoneScreen.
 */
public final class Call {
	public enum State { IDLE, CALLING, RINGING, ACTIVE }

	public static State state = State.IDLE;
	/** Tests: keep a staged call active even if the other name is not online. */
	public static boolean testKeep;
	public static @Nullable String peer;
	public static long since;
	public static long startedActive;
	private static long lastRing;

	private Call() {
	}

	public static void start(String friend) {
		if (state != State.IDLE) {
			return;
		}
		peer = friend;
		state = State.CALLING;
		since = System.currentTimeMillis();
		PhoneNet.send(friend, "ca", "");
	}

	public static void incoming(String from) {
		peer = from;
		state = State.RINGING;
		since = System.currentTimeMillis();
		lastRing = 0;
	}

	public static void accept() {
		if (state == State.RINGING && peer != null) {
			PhoneNet.send(peer, "cy", "");
			connect();
		}
	}

	public static void connect() {
		state = State.ACTIVE;
		startedActive = System.currentTimeMillis();
	}

	/** Hang up, decline or cancel. tell = also send it to the friend. */
	public static void end(boolean tell) {
		if (tell && peer != null && state != State.IDLE) {
			PhoneNet.send(peer, "cn", "");
		}
		state = State.IDLE;
		peer = null;
	}

	public static long activeSeconds() {
		return Math.max(0, (System.currentTimeMillis() - startedActive) / 1000);
	}

	public static String timer() {
		long s = activeSeconds();
		return String.format("%02d:%02d", s / 60, s % 60);
	}

	public static void tick(Minecraft mc) {
		if (state == State.IDLE) {
			return;
		}
		long now = System.currentTimeMillis();
		if ((state == State.CALLING || state == State.RINGING) && now - since > 30_000) {
			end(state == State.CALLING);
			return;
		}
		if (state == State.ACTIVE && peer != null && !PhoneNet.online(peer) && !testKeep) {
			end(false);
			return;
		}
		if (state == State.RINGING && PhoneData.get().sounds && now - lastRing > 2000) {
			lastRing = now;
			Ver.ui(SoundEvents.NOTE_BLOCK_BELL, 1.0f);
		}
	}
}
