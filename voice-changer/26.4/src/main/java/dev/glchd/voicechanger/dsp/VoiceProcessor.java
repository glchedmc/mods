package dev.glchd.voicechanger.dsp;

/**
 * The whole effect chain for one 48 kHz mono stream. State carries across calls, so 960-sample frames join without clicks.
 * Chain: pitch/formant (phase vocoder) -> drive -> robot (ring mod) -> bitcrush -> EQ (low cut, high cut, bass, treble)
 * -> echo -> reverb -> dry/wet -> volume -> soft limiter.
 * Not thread-safe: use one instance per audio thread.
 */
public final class VoiceProcessor {
	public static final int RATE = 48000;

	private final PitchShifter shifter = new PitchShifter();
	private final double[] dryLine = new double[PitchShifter.DELAY];
	private int dryPos;
	private double[] buf = new double[960];
	private double[] dry = new double[960];

	private final Biquad lowCutF = new Biquad(), highCutF = new Biquad(), bassF = new Biquad(), trebleF = new Biquad();
	private double eqLow = -1, eqHigh = -1, eqBass = 99, eqTreble = 99;

	private double driveLp;
	private double ringPhase;
	private double crushHold, crushCount = 1e9;

	private final double[] echoBuf = new double[RATE * 11 / 10];
	private int echoPos;
	private double echoLp;

	private final Reverb reverb = new Reverb();

	private double limEnv = 1;
	private static final double CEILING = 0.89;
	private static final double LIM_RELEASE = 1 - Math.exp(-1.0 / (0.08 * RATE));

	/** Peak of the last input / output block, 0..1 (for the level meter). */
	public volatile double lastInPeak, lastOutPeak;

	public void reset() {
		shifter.reset();
		java.util.Arrays.fill(dryLine, 0);
		dryPos = 0;
		lowCutF.clear();
		highCutF.clear();
		bassF.clear();
		trebleF.clear();
		driveLp = 0;
		ringPhase = 0;
		crushHold = 0;
		crushCount = 1e9;
		java.util.Arrays.fill(echoBuf, 0);
		echoLp = 0;
		reverb.clear();
		limEnv = 1;
	}

	/** Processes one block of 16-bit PCM and returns a new array of the same length. */
	public short[] process(short[] in, VoiceSettings s) {
		int n = in.length;
		if (buf.length < n) {
			buf = new double[n];
			dry = new double[n];
		}
		double pin = 0;
		for (int i = 0; i < n; i++) {
			buf[i] = in[i] / 32768.0;
			pin = Math.max(pin, Math.abs(buf[i]));
		}
		lastInPeak = pin;
		processDouble(buf, n, s);
		short[] out = new short[n];
		double pout = 0;
		for (int i = 0; i < n; i++) {
			double v = Math.max(-1, Math.min(1, buf[i]));
			pout = Math.max(pout, Math.abs(v));
			out[i] = (short) Math.round(v * 32767);
		}
		lastOutPeak = pout;
		return out;
	}

	/** Processes {@code n} samples (-1..1) in place. */
	public void processDouble(double[] x, int n, VoiceSettings s) {
		if (dry.length < n) {
			dry = new double[n];
		}
		// dry copy, delayed by exactly the vocoder latency so mixing never combs
		for (int i = 0; i < n; i++) {
			dry[i] = dryLine[dryPos];
			dryLine[dryPos] = x[i];
			dryPos = (dryPos + 1) % dryLine.length;
		}
		shifter.set(s.pitch, s.formant);
		shifter.process(x, n);

		// drive
		if (s.drive >= 0.5) {
			double d = s.drive / 100.0;
			double g = Math.pow(10, d * 30 / 20.0);
			double makeup = 1 / Math.sqrt(g);
			double fc = 12000 - 6000 * d;
			double a = 1 - Math.exp(-2 * Math.PI * fc / RATE);
			for (int i = 0; i < n; i++) {
				double y = Math.tanh(g * x[i]) * makeup;
				driveLp += a * (y - driveLp);
				x[i] = driveLp;
			}
		}
		// robot: ring modulation
		if (s.robot >= 0.5) {
			double a = s.robot / 100.0;
			double inc = 2 * Math.PI * s.robotHz / RATE;
			for (int i = 0; i < n; i++) {
				x[i] *= (1 - a) + a * Math.sin(ringPhase) * 1.3;
				ringPhase += inc;
				if (ringPhase > 2 * Math.PI) {
					ringPhase -= 2 * Math.PI;
				}
			}
		}
		// bitcrush
		if (s.bits < 15.5 || s.crushRate >= 1.5) {
			double step = 2.0 / Math.pow(2, s.bits);
			for (int i = 0; i < n; i++) {
				crushCount += 1;
				if (crushCount >= s.crushRate) {
					crushCount -= s.crushRate;
					if (crushCount > s.crushRate) {
						crushCount = 0;
					}
					crushHold = s.bits < 15.5 ? Math.round(x[i] / step) * step : x[i];
				}
				x[i] = crushHold;
			}
		}
		// EQ
		if (s.lowCut != eqLow) {
			eqLow = s.lowCut;
			lowCutF.highpass(eqLow, 0.707);
		}
		if (s.highCut != eqHigh) {
			eqHigh = s.highCut;
			highCutF.lowpass(eqHigh, 0.707);
		}
		if (s.bass != eqBass) {
			eqBass = s.bass;
			bassF.lowShelf(200, eqBass);
		}
		if (s.treble != eqTreble) {
			eqTreble = s.treble;
			trebleF.highShelf(3500, eqTreble);
		}
		boolean lc = s.lowCut > 21, hc = s.highCut < 19999, bs = Math.abs(s.bass) >= 0.1, tr = Math.abs(s.treble) >= 0.1;
		if (lc || hc || bs || tr) {
			for (int i = 0; i < n; i++) {
				double v = x[i];
				if (lc) {
					v = lowCutF.run(v);
				}
				if (hc) {
					v = highCutF.run(v);
				}
				if (bs) {
					v = bassF.run(v);
				}
				if (tr) {
					v = trebleF.run(v);
				}
				x[i] = v;
			}
		}
		// echo (runs whenever its tail may still ring, so turning it down fades out instead of cutting)
		if (s.echoMix >= 0.5) {
			int delay = Math.max(1, Math.min(echoBuf.length - 1, (int) Math.round(s.echoMs * RATE / 1000.0)));
			double fb = s.echoFeedback / 100.0, mx = s.echoMix / 100.0;
			double a = 1 - Math.exp(-2 * Math.PI * 5000 / RATE);
			for (int i = 0; i < n; i++) {
				int rp = echoPos - delay;
				if (rp < 0) {
					rp += echoBuf.length;
				}
				double d = echoBuf[rp];
				echoLp += a * (d - echoLp);
				echoBuf[echoPos] = x[i] + fb * echoLp;
				echoPos = (echoPos + 1) % echoBuf.length;
				x[i] = x[i] + mx * d;
			}
		}
		// reverb
		if (s.reverb >= 0.5) {
			double r = s.reverb / 100.0;
			reverb.setRoom(s.roomSize / 100.0);
			for (int i = 0; i < n; i++) {
				double w = reverb.run(x[i]);
				x[i] = x[i] * (1 - 0.4 * r) + w * r;
			}
		}
		// dry/wet, volume, limiter
		double wet = s.mix / 100.0;
		double gain = Math.pow(10, s.gainDb / 20.0);
		for (int i = 0; i < n; i++) {
			double v = (dry[i] * (1 - wet) + x[i] * wet) * gain;
			double av = Math.abs(v);
			double need = av > CEILING ? CEILING / av : 1;
			if (need < limEnv) {
				limEnv = need; // instant attack: the peak itself is caught, so nothing overshoots
			} else {
				limEnv += (1 - limEnv) * LIM_RELEASE; // 80 ms release
			}
			v *= limEnv;
			x[i] = softClip(v);
		}
	}

	/** Linear below 0.8, then bends smoothly towards 0.99; never reaches full scale. */
	static double softClip(double v) {
		double a = Math.abs(v);
		if (a <= 0.8) {
			return v;
		}
		return Math.signum(v) * (0.8 + 0.19 * Math.tanh((a - 0.8) / 0.19));
	}

	/** Added delay in milliseconds when the effect is on. */
	public static double latencyMs() {
		return PitchShifter.DELAY * 1000.0 / RATE;
	}

	/** RBJ cookbook biquad, transposed direct form II. */
	static final class Biquad {
		double b0 = 1, b1, b2, a1, a2, z1, z2;

		void clear() {
			z1 = z2 = 0;
		}

		double run(double x) {
			double y = b0 * x + z1;
			z1 = b1 * x - a1 * y + z2;
			z2 = b2 * x - a2 * y;
			return y;
		}

		private void norm(double nb0, double nb1, double nb2, double na0, double na1, double na2) {
			b0 = nb0 / na0;
			b1 = nb1 / na0;
			b2 = nb2 / na0;
			a1 = na1 / na0;
			a2 = na2 / na0;
		}

		void highpass(double f, double q) {
			double w = 2 * Math.PI * f / RATE, c = Math.cos(w), al = Math.sin(w) / (2 * q);
			norm((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al);
		}

		void lowpass(double f, double q) {
			double w = 2 * Math.PI * f / RATE, c = Math.cos(w), al = Math.sin(w) / (2 * q);
			norm((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al);
		}

		void lowShelf(double f, double db) {
			double A = Math.pow(10, db / 40), w = 2 * Math.PI * f / RATE, c = Math.cos(w), al = Math.sin(w) / 2 * Math.sqrt(2);
			double sa = 2 * Math.sqrt(A) * al;
			norm(A * ((A + 1) - (A - 1) * c + sa), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - sa),
				(A + 1) + (A - 1) * c + sa, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - sa);
		}

		void highShelf(double f, double db) {
			double A = Math.pow(10, db / 40), w = 2 * Math.PI * f / RATE, c = Math.cos(w), al = Math.sin(w) / 2 * Math.sqrt(2);
			double sa = 2 * Math.sqrt(A) * al;
			norm(A * ((A + 1) + (A - 1) * c + sa), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - sa),
				(A + 1) - (A - 1) * c + sa, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - sa);
		}
	}

	/** Mono Freeverb (Schroeder/Moorer): 8 damped combs into 4 allpasses, tuned for 48 kHz. */
	static final class Reverb {
		private static final int[] COMB = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
		private static final int[] AP = {556, 441, 341, 225};
		private final double[][] comb = new double[8][];
		private final double[] combLp = new double[8];
		private final int[] combPos = new int[8];
		private final double[][] ap = new double[4][];
		private final int[] apPos = new int[4];
		private double feedback = 0.84, damp = 0.25;

		Reverb() {
			for (int i = 0; i < 8; i++) {
				comb[i] = new double[COMB[i] * RATE / 44100];
			}
			for (int i = 0; i < 4; i++) {
				ap[i] = new double[AP[i] * RATE / 44100];
			}
		}

		void setRoom(double size) {
			feedback = 0.7 + 0.28 * size;
			damp = 0.4 - 0.2 * size;
		}

		void clear() {
			for (double[] c : comb) {
				java.util.Arrays.fill(c, 0);
			}
			for (double[] a : ap) {
				java.util.Arrays.fill(a, 0);
			}
			java.util.Arrays.fill(combLp, 0);
		}

		double run(double x) {
			double in = x * 0.015, out = 0;
			for (int i = 0; i < 8; i++) {
				double[] b = comb[i];
				double y = b[combPos[i]];
				combLp[i] = y * (1 - damp) + combLp[i] * damp;
				b[combPos[i]] = in + combLp[i] * feedback;
				if (++combPos[i] >= b.length) {
					combPos[i] = 0;
				}
				out += y;
			}
			for (int i = 0; i < 4; i++) {
				double[] b = ap[i];
				double bo = b[apPos[i]];
				b[apPos[i]] = out + bo * 0.5;
				out = bo - out;
				if (++apPos[i] >= b.length) {
					apPos[i] = 0;
				}
			}
			return out * 3;
		}
	}
}
