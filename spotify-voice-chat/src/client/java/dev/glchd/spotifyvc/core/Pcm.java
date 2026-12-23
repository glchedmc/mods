package dev.glchd.spotifyvc.core;

/** PCM helpers for 48 kHz 16-bit little-endian audio. */
public final class Pcm {
	public static final int SAMPLE_RATE = 48000;
	public static final int FRAME = 960; // 20 ms

	private Pcm() {
	}

	/** Decodes little-endian 16-bit bytes of interleaved multi-channel audio and downmixes to mono by averaging channels. */
	public static int bytesToMono(byte[] bytes, int byteLen, int channels, short[] out) {
		int ch = Math.max(1, channels);
		int frames = byteLen / (2 * ch);
		frames = Math.min(frames, out.length);
		for (int f = 0; f < frames; f++) {
			int sum = 0;
			for (int c = 0; c < ch; c++) {
				int i = (f * ch + c) * 2;
				sum += (short) ((bytes[i] & 0xFF) | (bytes[i + 1] << 8));
			}
			out[f] = (short) (sum / ch);
		}
		return frames;
	}

	/** Stereo (or N-channel) interleaved shorts to mono. */
	public static int downmix(short[] interleaved, int samples, int channels, short[] out) {
		int ch = Math.max(1, channels);
		int frames = Math.min(samples / ch, out.length);
		for (int f = 0; f < frames; f++) {
			int sum = 0;
			for (int c = 0; c < ch; c++) {
				sum += interleaved[f * ch + c];
			}
			out[f] = (short) (sum / ch);
		}
		return frames;
	}

	/** RMS level 0..1. */
	public static double rms(short[] a, int len) {
		if (len <= 0) {
			return 0;
		}
		double s = 0;
		for (int i = 0; i < len; i++) {
			double v = a[i] / 32768.0;
			s += v * v;
		}
		return Math.sqrt(s / len);
	}

	/** Maps an RMS value to a 0..1 meter position on a dB scale (-60 dB .. 0 dB). */
	public static double meter(double rms) {
		if (rms <= 0.001) {
			return 0;
		}
		double db = 20 * Math.log10(rms);
		return Math.max(0, Math.min(1, (db + 60) / 60));
	}

	/** Gentle two-note chime (E5 then A5) with exponential decay, ~1.2 s, peak about -9 dBFS. */
	public static short[] chime() {
		int n = (int) (SAMPLE_RATE * 1.2);
		short[] out = new short[n];
		double[] freqs = {659.25, 880.0};
		int half = SAMPLE_RATE * 3 / 10;
		for (int i = 0; i < n; i++) {
			int note = i < half ? 0 : 1;
			double t = (i - (note == 0 ? 0 : half)) / (double) SAMPLE_RATE;
			double env = Math.exp(-t * 4.0) * Math.min(1.0, t / 0.005);
			double v = Math.sin(2 * Math.PI * freqs[note] * t) * 0.8 + Math.sin(4 * Math.PI * freqs[note] * t) * 0.15;
			out[i] = (short) Math.round(v * env * 11000);
		}
		return out;
	}
}
