package dev.glchd.voicechanger.dsp;

/**
 * Streaming phase-vocoder pitch shifter with a cepstral spectral envelope, so pitch and formants can be moved separately.
 * <p>
 * STFT of 1024 samples (21 ms at 48 kHz), Hann window, 8x overlap (hop 128). Each analysis bin's true frequency is
 * estimated from its phase advance, the bins are moved to {@code k * pitch} and re-synthesised with accumulated phase,
 * so the length (speed) never changes. For formant control the magnitude spectrum is first divided by its smooth
 * envelope (low-quefrency cepstrum), shifted, and multiplied by the envelope stretched by the formant factor.
 * Latency is fixed at {@link #DELAY} samples (21.3 ms) whether or not anything is shifted, so the dry signal can be
 * aligned with it. Output length always equals input length, any block size works and state carries across blocks.
 */
public final class PitchShifter {
	public static final int N = 1024;
	public static final int OSAMP = 8;
	public static final int HOP = N / OSAMP;
	private static final int LATENCY = N - HOP;
	/** Total delay from input to output in samples (21.3 ms at 48 kHz). */
	public static final int DELAY = N;
	private static final int HALF = N / 2;
	/** Cepstral lifter: keep quefrencies below 1.25 ms (60 samples), i.e. under the period of a 800 Hz voice. */
	private static final int LIFTER = 60;

	private final Fft fft = new Fft(N);
	private final double[] window = new double[N];
	private final double[] inFifo = new double[N];
	private final double[] outFifo = new double[N];
	private final double[] accum = new double[2 * N];
	private final double[] lastPhase = new double[HALF + 1];
	private final double[] sumPhase = new double[HALF + 1];
	private final double[] re = new double[N], im = new double[N];
	private final double[] cre = new double[N], cim = new double[N];
	private final double[] anaMag = new double[HALF + 1], anaFreq = new double[HALF + 1];
	private final double[] synMag = new double[HALF + 1], synFreq = new double[HALF + 1];
	private final double[] env = new double[HALF + 1];
	private final double[] anaPhase = new double[HALF + 1], peakPh = new double[HALF + 1];
	private final int[] peakOf = new int[HALF + 1], srcK = new int[HALF + 1];
	private final double[] srcMag = new double[HALF + 1];
	/**
	 * Phase locking (Laroche and Dolson peak-region shifting) for downward shifts, where it measured closer to an ideal
	 * re-synthesised voice (tools/Quality.java); upward shifts use the classic per-bin vocoder, which measured better there.
	 * null = automatic, true/false force it (for tests).
	 */
	public static Boolean phaseLocking = null;
	private final double expct = 2 * Math.PI * HOP / N;
	private final double norm;
	private int rover = LATENCY;
	private double pitchFactor = 1, formantFactor = 1;
	private boolean bypass = true;

	public PitchShifter() {
		double sw = 0;
		for (int i = 0; i < N; i++) {
			window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / N);
			sw += window[i] * window[i];
		}
		norm = HOP / sw; // overlap-add of window^2 at hop HOP sums to sw/HOP
	}

	public void reset() {
		java.util.Arrays.fill(inFifo, 0);
		java.util.Arrays.fill(outFifo, 0);
		java.util.Arrays.fill(accum, 0);
		java.util.Arrays.fill(lastPhase, 0);
		java.util.Arrays.fill(sumPhase, 0);
		rover = LATENCY;
	}

	/** @param semis pitch in semitones; @param formantSemis formant shift in semitones (0 = keep natural formants). */
	public void set(double semis, double formantSemis) {
		pitchFactor = Math.pow(2, semis / 12.0);
		formantFactor = Math.pow(2, formantSemis / 12.0);
		bypass = Math.abs(semis) < 0.01 && Math.abs(formantSemis) < 0.01;
	}

	/** Processes {@code len} samples in place (values roughly -1..1). */
	public void process(double[] buf, int len) {
		for (int i = 0; i < len; i++) {
			inFifo[rover] = buf[i];
			buf[i] = outFifo[rover - LATENCY];
			rover++;
			if (rover >= N) {
				rover = LATENCY;
				frame();
			}
		}
	}

	private void frame() {
		if (bypass) {
			// pure delay with the same latency: output the hop that is now LATENCY samples old
			for (int k = 0; k < HOP; k++) {
				outFifo[k] = inFifo[k];
			}
			// keep the vocoder phase memory fresh so switching on later does not click
			analyse();
		} else {
			analyse();
			synthesise();
		}
		System.arraycopy(inFifo, HOP, inFifo, 0, LATENCY);
	}

	private void analyse() {
		for (int k = 0; k < N; k++) {
			re[k] = inFifo[k] * window[k];
			im[k] = 0;
		}
		fft.transform(re, im, false);
		for (int k = 0; k <= HALF; k++) {
			double mag = Math.hypot(re[k], im[k]);
			double phase = Math.atan2(im[k], re[k]);
			double d = phase - lastPhase[k];
			lastPhase[k] = phase;
			anaPhase[k] = phase;
			d -= k * expct;
			d -= 2 * Math.PI * Math.rint(d / (2 * Math.PI));
			anaMag[k] = mag;
			anaFreq[k] = k + OSAMP * d / (2 * Math.PI);
		}
	}

	private void envelope() {
		for (int k = 0; k <= HALF; k++) {
			double l = Math.log(anaMag[k] + 1e-9);
			cre[k] = l;
			cim[k] = 0;
			if (k > 0 && k < HALF) {
				cre[N - k] = l;
				cim[N - k] = 0;
			}
		}
		fft.transform(cre, cim, true);
		for (int q = 0; q < N; q++) {
			int qq = Math.min(q, N - q);
			double w = qq < LIFTER ? 1 : (qq == LIFTER ? 0.5 : 0);
			cre[q] = cre[q] / N * w;
			cim[q] = 0;
		}
		fft.transform(cre, cim, false);
		for (int k = 0; k <= HALF; k++) {
			env[k] = Math.exp(cre[k]);
		}
	}

	private double envAt(double bin) {
		if (bin <= 0) {
			return env[0];
		}
		if (bin >= HALF) {
			return env[HALF];
		}
		int i = (int) bin;
		double f = bin - i;
		return env[i] * (1 - f) + env[i + 1] * f;
	}

	private void synthesise() {
		boolean formants = Math.abs(formantFactor - pitchFactor) > 1e-4;
		if (formants) {
			envelope();
		}
		java.util.Arrays.fill(synMag, 0);
		java.util.Arrays.fill(synFreq, 0);
		java.util.Arrays.fill(srcMag, -1);
		for (int k = 0; k <= HALF; k++) {
			int idx = (int) Math.round(k * pitchFactor);
			if (idx > HALF) {
				break;
			}
			double m = anaMag[k];
			if (formants) {
				m /= Math.max(env[k], 1e-9);
			}
			synMag[idx] += m;
			if (anaMag[k] > srcMag[idx]) {
				srcMag[idx] = anaMag[k];
				srcK[idx] = k;
				synFreq[idx] = anaFreq[k] * pitchFactor;
			}
		}
		if (formants) {
			for (int j = 0; j <= HALF; j++) {
				synMag[j] *= envAt(j / formantFactor);
			}
		}
		boolean lock = phaseLocking != null ? phaseLocking : pitchFactor < 0.999;
		if (lock) {
			// peaks and their regions of influence (boundary = lowest bin between two peaks)
			int prev = -1;
			for (int k = 0; k <= HALF; k++) {
				boolean pk = (k == 0 || anaMag[k] > anaMag[k - 1]) && (k == HALF || anaMag[k] >= anaMag[k + 1]);
				if (pk) {
					if (prev < 0) {
						for (int j = 0; j < k; j++) {
							peakOf[j] = k;
						}
					} else {
						int lo = prev;
						for (int j = prev + 1; j < k; j++) {
							if (anaMag[j] < anaMag[lo]) {
								lo = j;
							}
						}
						for (int j = prev + 1; j <= lo; j++) {
							peakOf[j] = prev;
						}
						for (int j = lo + 1; j < k; j++) {
							peakOf[j] = k;
						}
					}
					peakOf[k] = k;
					prev = k;
				}
			}
			for (int j = prev + 1; j <= HALF; j++) {
				peakOf[j] = prev;
			}
			// Peak-region shifting (Laroche and Dolson): each peak moves with its whole region by a whole number of bins,
			// so the window's main lobe keeps its shape; the peak's phase advances at its shifted true frequency and the
			// other bins keep their analysed phase offset to the peak.
			java.util.Arrays.fill(re, 0, HALF + 1, 0);
			java.util.Arrays.fill(im, 0, HALF + 1, 0);
			for (int k = 0; k <= HALF; k++) {
				if (peakOf[k] != k) {
					continue;
				}
				int ip = (int) Math.round(k * pitchFactor);
				if (ip > HALF) {
					peakPh[k] = Double.NaN;
					continue;
				}
				double d = anaFreq[k] * pitchFactor - ip;
				double ph = sumPhase[ip] + 2 * Math.PI * d / OSAMP + ip * expct;
				peakPh[k] = ph - 2 * Math.PI * Math.rint(ph / (2 * Math.PI));
			}
			for (int k = 0; k <= HALF; k++) {
				int p = peakOf[k];
				if (Double.isNaN(peakPh[p])) {
					continue;
				}
				int t = k + (int) Math.round(p * pitchFactor) - p;
				if (t < 0 || t > HALF) {
					continue;
				}
				double m = anaMag[k];
				if (formants) {
					m = m / Math.max(env[k], 1e-9) * envAt(t / formantFactor);
				}
				double ph = peakPh[p] + (anaPhase[k] - anaPhase[p]);
				re[t] += m * Math.cos(ph);
				im[t] += m * Math.sin(ph);
			}
			for (int k = 0; k <= HALF; k++) {
				if (peakOf[k] == k && !Double.isNaN(peakPh[k])) {
					sumPhase[(int) Math.round(k * pitchFactor)] = peakPh[k];
				}
			}
		} else {
			for (int k = 0; k <= HALF; k++) {
				double d = synFreq[k] - k;
				d = 2 * Math.PI * d / OSAMP;
				d += k * expct;
				double ph = sumPhase[k] + d;
				ph -= 2 * Math.PI * Math.rint(ph / (2 * Math.PI));
				sumPhase[k] = ph;
				re[k] = synMag[k] * Math.cos(ph);
				im[k] = synMag[k] * Math.sin(ph);
			}
		}
		im[0] = 0;
		im[HALF] = 0;
		for (int k = 1; k < HALF; k++) {
			re[N - k] = re[k];
			im[N - k] = -im[k];
		}
		fft.transform(re, im, true);
		for (int k = 0; k < N; k++) {
			accum[k] += window[k] * re[k] / N * norm;
		}
		System.arraycopy(accum, 0, outFifo, 0, HOP);
		System.arraycopy(accum, HOP, accum, 0, N + N - HOP);
		java.util.Arrays.fill(accum, 2 * N - HOP, 2 * N, 0);
	}
}
