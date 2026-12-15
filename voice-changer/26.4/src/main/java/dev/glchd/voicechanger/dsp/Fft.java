package dev.glchd.voicechanger.dsp;

/** In-place iterative radix-2 complex FFT. */
final class Fft {
	private final int n;
	private final int[] rev;
	private final double[] cos, sin;

	Fft(int n) {
		this.n = n;
		int bits = Integer.numberOfTrailingZeros(n);
		rev = new int[n];
		for (int i = 0; i < n; i++) {
			rev[i] = Integer.reverse(i) >>> (32 - bits);
		}
		cos = new double[n / 2];
		sin = new double[n / 2];
		for (int i = 0; i < n / 2; i++) {
			cos[i] = Math.cos(2 * Math.PI * i / n);
			sin[i] = Math.sin(2 * Math.PI * i / n);
		}
	}

	/** inverse=false: X[k] = sum x[n] e^{-i2pi kn/N}. inverse=true: same with +i and NO 1/N scaling. */
	void transform(double[] re, double[] im, boolean inverse) {
		for (int i = 0; i < n; i++) {
			int j = rev[i];
			if (j > i) {
				double t = re[i];
				re[i] = re[j];
				re[j] = t;
				t = im[i];
				im[i] = im[j];
				im[j] = t;
			}
		}
		double sgn = inverse ? 1 : -1;
		for (int size = 2; size <= n; size <<= 1) {
			int half = size >> 1, step = n / size;
			for (int i = 0; i < n; i += size) {
				for (int j = 0; j < half; j++) {
					double wr = cos[j * step], wi = sgn * sin[j * step];
					int a = i + j, b = a + half;
					double xr = re[b] * wr - im[b] * wi;
					double xi = re[b] * wi + im[b] * wr;
					re[b] = re[a] - xr;
					im[b] = im[a] - xi;
					re[a] += xr;
					im[a] += xi;
				}
			}
		}
	}
}
