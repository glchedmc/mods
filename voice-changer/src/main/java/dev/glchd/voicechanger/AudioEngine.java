package dev.glchd.voicechanger;

import dev.glchd.voicechanger.dsp.VoiceProcessor;
import dev.glchd.voicechanger.dsp.VoiceSettings;

/**
 * Glue between Simple Voice Chat and the DSP, with no SVC classes in it (safe to load when SVC is missing).
 * One processor per audio path: the live mic stream SVC sends to the server, and SVC's own "Test microphone" preview.
 */
public final class AudioEngine {
	private AudioEngine() {
	}

	/** After this long without audio the effect state (echo tails, pitch buffers) is cleared, so old sound never leaks into a new sentence. */
	private static final long GAP_NS = 250_000_000L;

	public static final Stream SEND = new Stream();
	public static final Stream TEST = new Stream();

	/** Frames changed so far (the game test and the menu read these). */
	public static volatile long framesProcessed, framesPassedThrough;
	/** Last time any mic audio came through, System.nanoTime. */
	public static volatile long lastAudioNs;

	public static final class Stream {
		private final VoiceProcessor proc = new VoiceProcessor();
		private long last;
		private final VoiceSettings snap = new VoiceSettings();

		/** Returns the audio to use instead of {@code in} (may be {@code in} itself when the changer is off). */
		public synchronized short[] process(short[] in) {
			long now = System.nanoTime();
			lastAudioNs = now;
			if (in == null || in.length == 0) {
				return in;
			}
			VcConfig c = VcConfig.get();
			if (now - last > GAP_NS) {
				proc.reset();
			}
			last = now;
			snap.copyFrom(c.voice);
			if (!c.enabled || snap.isNeutral()) {
				double p = 0;
				for (short v : in) {
					p = Math.max(p, Math.abs(v / 32768.0));
				}
				proc.lastInPeak = p;
				proc.lastOutPeak = p;
				framesPassedThrough++;
				return in;
			}
			short[] out = proc.process(in, snap);
			framesProcessed++;
			return out;
		}

		public double inPeak() {
			return proc.lastInPeak;
		}

		public double outPeak() {
			return proc.lastOutPeak;
		}

		public long lastNs() {
			return last;
		}
	}

	/** The stream that had audio most recently (for the menu's level meter). */
	public static Stream recent() {
		return TEST.lastNs() > SEND.lastNs() ? TEST : SEND;
	}

	public static boolean audioRecently() {
		return System.nanoTime() - Math.max(SEND.lastNs(), TEST.lastNs()) < 400_000_000L;
	}
}
