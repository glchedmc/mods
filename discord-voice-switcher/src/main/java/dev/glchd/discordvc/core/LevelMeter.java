package dev.glchd.discordvc.core;

/** Peak meter with fast attack and slow decay, 0..1 on a -60..0 dB scale. */
public final class LevelMeter {
	private volatile float level;
	private volatile long lastSound;

	public void feed(short[] pcm) {
		if (pcm == null || pcm.length == 0) {
			return;
		}
		int peak = 0;
		for (short s : pcm) {
			int a = Math.abs((int) s);
			if (a > peak) {
				peak = a;
			}
		}
		feedPeak(peak / 32768.0);
	}

	public void feedPeak(double peak) {
		double db = peak <= 1e-5 ? -60 : 20 * Math.log10(peak);
		float v = (float) Math.max(0, Math.min(1, (db + 60) / 60));
		float cur = level;
		level = v > cur ? v : cur * 0.85f + v * 0.15f;
		if (peak > 0.01) {
			lastSound = System.currentTimeMillis();
		}
	}

	public float level() {
		return level;
	}

	public boolean recent(long ms) {
		return System.currentTimeMillis() - lastSound < ms;
	}

	public void decay() {
		level *= 0.9f;
	}
}
