package dev.glchd.spotifyvc.core;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Owns the ring buffers and decides, for every 20 ms Simple Voice Chat frame, what music goes out.
 * No Simple Voice Chat or Minecraft classes here, so it is unit-testable.
 */
public final class AudioHub {
	public final RingBuffer music = new RingBuffer(16384); // ~340 ms
	public final RingBuffer test = new RingBuffer(1 << 19); // ~10 s for chime/wav
	public final LoopbackAudioCapture capture;

	private final Supplier<SvcConfig> config;
	private final BooleanSupplier spotifyPaused;
	private final short[] musicFrame = new short[Pcm.FRAME];
	private final short[] testFrame = new short[Pcm.FRAME];

	public volatile boolean connected;
	public volatile long lastMergeNanos;
	public volatile double outLevel;
	public volatile boolean sendingMusic;
	public volatile String pauseReason = "";
	private volatile boolean lastWasTestOnly;

	public AudioHub(Supplier<SvcConfig> config, BooleanSupplier spotifyPaused, LoopbackAudioCapture.Log log) {
		this.config = config;
		this.spotifyPaused = spotifyPaused;
		this.capture = new LoopbackAudioCapture(music, test, log);
	}

	/** True if SVC called us in the last 2 seconds (SVC's mic thread only runs while connected and voice chat is enabled). */
	public boolean svcActive() {
		return connected && System.nanoTime() - lastMergeNanos < 2_000_000_000L;
	}

	/**
	 * Builds the music audio to merge into this outgoing frame (volume + ducking applied), or null if nothing to send.
	 * @param len frame length (960)
	 * @param micActive player is talking
	 */
	public short[] musicForFrame(int len, boolean micActive) {
		lastMergeNanos = System.nanoTime();
		SvcConfig c = config.get();
		len = Math.min(len, Pcm.FRAME);
		int got = music.pop(musicFrame, len);
		int gotTest = test.available() > 0 ? test.pop(testFrame, len) : 0;

		boolean paused = c.autoPause && spotifyPaused.getAsBoolean();
		boolean send = c.enabled && c.broadcast && got > 0 && !paused;
		pauseReason = !c.enabled ? "Mod disabled" : !c.broadcast ? "Broadcast off" : paused ? "Spotify paused" : got == 0 && c.broadcast ? "No audio from device" : "";
		boolean testOn = gotTest > 0 && c.enabled;

		if (!send && !testOn) {
			sendingMusic = false;
			outLevel = 0;
			lastWasTestOnly = false;
			return null;
		}
		lastWasTestOnly = !send;
		double g = Math.max(0, Math.min(200, c.musicVolume)) / 100.0;
		if (c.mode() == Mixer.Mode.MIX_WITH_MIC && c.micDucking && micActive) {
			g *= c.duckLevel;
		}
		short[] out = new short[len];
		for (int i = 0; i < len; i++) {
			double v = send ? musicFrame[i] * g : 0;
			if (testOn) {
				v += testFrame[i];
			}
			out[i] = Mixer.softClip(v);
		}
		sendingMusic = true;
		outLevel = Pcm.rms(out, len);
		return out;
	}

	/** True when the last merged audio was only a test chime while broadcasting was off (keep the mic then). */
	public boolean lastWasTestOnly() {
		return lastWasTestOnly;
	}

	/**
	 * Music Only mode: SVC's outgoing frame is mic + our music. Returns a music-only replacement, or null to keep it.
	 * @param mergedMusic the audio we merged into this frame (null if we merged nothing)
	 */
	public short[] musicOnly(short[] mergedMusic) {
		SvcConfig c = config.get();
		if (mergedMusic == null || c.mode() != Mixer.Mode.MUSIC_ONLY || lastWasTestOnly) {
			return null;
		}
		return mergedMusic.clone();
	}
}
