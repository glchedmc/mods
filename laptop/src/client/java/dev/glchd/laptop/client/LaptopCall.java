package dev.glchd.laptop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/** FaceTime state when the Phone mod is not installed (same signals as Phone: ca call, cy accept, cn hang up). */
public final class LaptopCall {
	public enum State { IDLE, CALLING, RINGING, ACTIVE }

	public static State state = State.IDLE;
	public static @Nullable String peer;
	public static long since, startedActive;
	public static boolean testKeep;
	private static long lastRing;

	private LaptopCall() {
	}

	public static void start(String friend) {
		if (state != State.IDLE) {
			return;
		}
		peer = friend;
		state = State.CALLING;
		since = System.currentTimeMillis();
		LaptopNet.send(friend, "ca", "");
	}

	public static void incoming(String from) {
		peer = from;
		state = State.RINGING;
		since = System.currentTimeMillis();
		lastRing = 0;
	}

	public static void accept() {
		if (state == State.RINGING && peer != null) {
			LaptopNet.send(peer, "cy", "");
			connect();
		}
	}

	public static void connect() {
		state = State.ACTIVE;
		startedActive = System.currentTimeMillis();
	}

	public static void end(boolean tell) {
		if (tell && peer != null && state != State.IDLE) {
			LaptopNet.send(peer, "cn", "");
		}
		state = State.IDLE;
		peer = null;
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
		if (state == State.ACTIVE && peer != null && !LaptopNet.online(peer) && !testKeep) {
			end(false);
			return;
		}
		if (state == State.RINGING && LaptopData.get().sounds && now - lastRing > 2000) {
			lastRing = now;
			Ver.ui(SoundEvents.NOTE_BLOCK_BELL, 1.0f);
		}
	}
}
