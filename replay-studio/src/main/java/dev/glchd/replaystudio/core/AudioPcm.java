package dev.glchd.replaystudio.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Pure-Java audio helpers for clip sound: a rolling PCM ring (per stem), decoding Minecraft's OpenAL sample buffers,
 * resampling with pitch, distance attenuation, mixing stems with gains and soft limiting, WAV writing and waveform peaks.
 * No Minecraft classes, so it is covered by tests/run.sh.
 */
public final class AudioPcm {
	public static final int RATE = 48000;

	private AudioPcm() {
	}

	/** Rolling buffer of interleaved float samples in [-1, 1], indexed by absolute sample number on the nanoTime clock. */
	public static final class Ring {
		public final int channels;
		private final float[] data;
		private final int cap; // frames
		private long end; // absolute frame index one past the newest written frame
		private boolean any;
		private final long epochNanos;

		public Ring(int channels, double seconds, long epochNanos) {
			this.channels = channels;
			this.cap = Math.max(RATE, (int) Math.ceil(seconds * RATE));
			this.data = new float[cap * channels];
			this.epochNanos = epochNanos;
		}

		public long frameAt(long nanos) {
			return Math.round((nanos - epochNanos) / 1e9 * RATE);
		}

		public long nanosAt(long frame) {
			return epochNanos + Math.round(frame * 1e9 / RATE);
		}

		public synchronized long end() {
			return end;
		}

		public synchronized boolean hasAudio() {
			return any;
		}

		/** Adds samples (interleaved, length frames*channels) so that the block ENDS at endNanos. Overlaps are summed. */
		public synchronized void addEndingAt(long endNanos, float[] samples, int frames, float gain) {
			long start = frameAt(endNanos) - frames;
			mixAt(start, samples, frames, gain);
		}

		/** Adds samples starting at absolute frame {@code start}. Frames older than the ring are dropped. */
		public synchronized void mixAt(long start, float[] samples, int frames, float gain) {
			if (frames <= 0) return;
			long blockEnd = start + frames;
			if (blockEnd > end) {
				// advance: clear the frames that scroll in
				long clearFrom = Math.max(end, blockEnd - cap);
				for (long f = clearFrom; f < blockEnd; f++) {
					int idx = (int) Math.floorMod(f, cap) * channels;
					for (int c = 0; c < channels; c++) data[idx + c] = 0f;
				}
				end = blockEnd;
			}
			long oldest = end - cap;
			for (int i = 0; i < frames; i++) {
				long f = start + i;
				if (f < oldest || f >= end) continue;
				int idx = (int) Math.floorMod(f, cap) * channels;
				for (int c = 0; c < channels; c++) {
					float v = samples[i * channels + c] * gain;
					if (v != 0f) any = true;
					data[idx + c] += v;
				}
			}
		}

		/** Overwrites (sets) samples starting at absolute frame start, extending the ring if needed. */
		public synchronized void putAt(long start, float[] samples, int frames) {
			if (frames <= 0) return;
			long blockEnd = start + frames;
			if (blockEnd > end) {
				long clearFrom = Math.max(end, blockEnd - cap);
				for (long f = clearFrom; f < blockEnd; f++) {
					int idx = (int) Math.floorMod(f, cap) * channels;
					for (int c = 0; c < channels; c++) data[idx + c] = 0f;
				}
				end = blockEnd;
			}
			long oldest = end - cap;
			for (int i = 0; i < frames; i++) {
				long f = start + i;
				if (f < oldest || f >= end) continue;
				int idx = (int) Math.floorMod(f, cap) * channels;
				for (int c = 0; c < channels; c++) {
					if (samples[i * channels + c] != 0f) any = true;
					data[idx + c] = samples[i * channels + c];
				}
			}
		}

		/** Copies [fromNanos, toNanos) as interleaved floats; missing parts are silence. */
		public synchronized float[] slice(long fromNanos, long toNanos) {
			long a = frameAt(fromNanos), b = frameAt(toNanos);
			int n = (int) Math.max(0, b - a);
			float[] out = new float[n * channels];
			long oldest = end - cap;
			for (int i = 0; i < n; i++) {
				long f = a + i;
				if (f < oldest || f >= end) continue;
				int idx = (int) Math.floorMod(f, cap) * channels;
				for (int c = 0; c < channels; c++) out[i * channels + c] = data[idx + c];
			}
			return out;
		}
	}

	/** Decodes an OpenAL-style PCM buffer (8-bit unsigned or 16-bit signed little endian, 1 or 2 channels) to interleaved floats. */
	public static float[] decode(byte[] pcm, int bits, int channels) {
		int bytes = bits / 8;
		int frames = pcm.length / Math.max(1, bytes * channels);
		float[] out = new float[frames * channels];
		for (int i = 0; i < frames * channels; i++) {
			if (bits == 8) {
				out[i] = ((pcm[i] & 0xFF) - 128) / 128f;
			} else {
				int lo = pcm[i * 2] & 0xFF, hi = pcm[i * 2 + 1];
				out[i] = (short) ((hi << 8) | lo) / 32768f;
			}
		}
		return out;
	}

	public static float[] decode(java.nio.ByteBuffer buf, int bits, int channels) {
		java.nio.ByteBuffer d = buf.duplicate();
		byte[] b = new byte[d.remaining()];
		d.get(b);
		return decode(b, bits, channels);
	}

	/**
	 * Renders a source sound into stereo 48 kHz for the output window.
	 * @param src interleaved source samples
	 * @param srcRate source sample rate
	 * @param srcCh source channels
	 * @param srcPos source frame position (fractional) at the first output frame
	 * @param step source frames advanced per output frame (srcRate / 48000 * pitch)
	 * @param outFrames output frames to render
	 * @param gainL left gain
	 * @param gainR right gain
	 * @param loop loop the source
	 * @return stereo interleaved output, and the source position after the last rendered frame is NOT returned
	 */
	public static float[] renderStereo(float[] src, int srcCh, double srcPos, double step, int outFrames, float gainL, float gainR, boolean loop) {
		float[] out = new float[outFrames * 2];
		int srcFrames = src.length / Math.max(1, srcCh);
		if (srcFrames == 0) return out;
		double p = srcPos;
		for (int i = 0; i < outFrames; i++, p += step) {
			double q = p;
			if (loop) {
				q = q % srcFrames;
				if (q < 0) q += srcFrames;
			} else if (q < 0 || q >= srcFrames) {
				continue;
			}
			int i0 = (int) q;
			int i1 = i0 + 1;
			if (i1 >= srcFrames) i1 = loop ? 0 : srcFrames - 1;
			float t = (float) (q - i0);
			float l, r;
			if (srcCh == 1) {
				l = src[i0] + (src[i1] - src[i0]) * t;
				r = l;
			} else {
				float l0 = src[i0 * srcCh], l1 = src[i1 * srcCh];
				float r0 = src[i0 * srcCh + 1], r1 = src[i1 * srcCh + 1];
				l = l0 + (l1 - l0) * t;
				r = r0 + (r1 - r0) * t;
			}
			out[i * 2] += l * gainL;
			out[i * 2 + 1] += r * gainR;
		}
		return out;
	}

	/** Linear distance attenuation like OpenAL's AL_LINEAR_DISTANCE_CLAMPED: 1 at 0, 0 at maxDistance. */
	public static float attenuation(double distance, double maxDistance) {
		if (maxDistance <= 0) return 1f;
		double d = Math.max(0, Math.min(distance, maxDistance));
		return (float) (1.0 - d / maxDistance);
	}

	/**
	 * Stereo pan gains for a source relative to the listener.
	 * @return {left, right} in 0..1 (constant-power-ish)
	 */
	public static float[] pan(double lx, double ly, double lz, double fx, double fy, double fz, double sx, double sy, double sz) {
		double dx = sx - lx, dy = sy - ly, dz = sz - lz;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-4) return new float[] {1f, 1f};
		dx /= len;
		dy /= len;
		dz /= len;
		// right vector = forward x up(0,1,0) = (-fz, 0, fx)? forward (fx,fy,fz) cross up (0,1,0) = (fy*0 - fz*1, fz*0 - fx*0, fx*1 - fy*0) = (-fz, 0, fx)
		double rx = -fz, rz = fx;
		double rl = Math.sqrt(rx * rx + rz * rz);
		if (rl < 1e-6) return new float[] {1f, 1f};
		double side = (dx * rx + dz * rz) / rl; // -1 left .. 1 right
		side = Math.max(-1, Math.min(1, side));
		double ang = (side + 1) * Math.PI / 4; // 0 .. pi/2
		return new float[] {(float) Math.cos(ang) * 1.41421f > 1f ? 1f : (float) (Math.cos(ang) * 1.41421f),
			(float) (Math.sin(ang) * 1.41421f) > 1f ? 1f : (float) (Math.sin(ang) * 1.41421f)};
	}

	/** Converts mono to stereo (centred). */
	public static float[] monoToStereo(float[] mono) {
		float[] out = new float[mono.length * 2];
		for (int i = 0; i < mono.length; i++) {
			out[i * 2] = mono[i];
			out[i * 2 + 1] = mono[i];
		}
		return out;
	}

	/** Mixes stereo stems with gains into one stereo buffer of the longest length, with a soft limiter. */
	public static float[] mixStereo(float[][] stems, float[] gains) {
		int n = 0;
		for (float[] s : stems) n = Math.max(n, s.length);
		float[] out = new float[n];
		for (int k = 0; k < stems.length; k++) {
			float[] s = stems[k];
			float g = gains[k];
			if (g == 0f) continue;
			for (int i = 0; i < s.length; i++) out[i] += s[i] * g;
		}
		limit(out);
		return out;
	}

	/** Soft limiter: keeps |x| <= 1 smoothly above 0.8. */
	public static void limit(float[] x) {
		for (int i = 0; i < x.length; i++) {
			float v = x[i];
			float a = Math.abs(v);
			if (a > 0.8f) {
				float over = a - 0.8f;
				a = 0.8f + 0.2f * (float) Math.tanh(over / 0.2f);
				v = Math.signum(v) * a;
			}
			x[i] = Math.max(-1f, Math.min(1f, v));
		}
	}

	public static boolean silent(float[] x) {
		for (float v : x) if (Math.abs(v) > 1e-4f) return false;
		return true;
	}

	public static void applyGain(float[] x, float g) {
		for (int i = 0; i < x.length; i++) x[i] *= g;
		limit(x);
	}

	/** Writes 16-bit PCM WAV. */
	public static void writeWav(Path file, float[] interleaved, int channels, int rate) throws IOException {
		Path tmp = file.resolveSibling(file.getFileName() + ".part");
		try (OutputStream o = Files.newOutputStream(tmp)) {
			int dataLen = interleaved.length * 2;
			int byteRate = rate * channels * 2;
			o.write(new byte[] {'R', 'I', 'F', 'F'});
			le32(o, 36 + dataLen);
			o.write(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
			le32(o, 16);
			le16(o, 1);
			le16(o, channels);
			le32(o, rate);
			le32(o, byteRate);
			le16(o, channels * 2);
			le16(o, 16);
			o.write(new byte[] {'d', 'a', 't', 'a'});
			le32(o, dataLen);
			byte[] buf = new byte[Math.min(interleaved.length, 8192) * 2];
			int bi = 0;
			for (float v : interleaved) {
				int s = Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f);
				if (bi + 2 > buf.length) {
					o.write(buf, 0, bi);
					bi = 0;
				}
				buf[bi++] = (byte) (s & 0xFF);
				buf[bi++] = (byte) ((s >> 8) & 0xFF);
			}
			o.write(buf, 0, bi);
		}
		Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	private static void le32(OutputStream o, int v) throws IOException {
		o.write(v & 0xFF);
		o.write((v >> 8) & 0xFF);
		o.write((v >> 16) & 0xFF);
		o.write((v >> 24) & 0xFF);
	}

	private static void le16(OutputStream o, int v) throws IOException {
		o.write(v & 0xFF);
		o.write((v >> 8) & 0xFF);
	}

	/** Reads a 16-bit PCM WAV written by writeWav: returns interleaved floats, sets info[0]=channels, info[1]=rate. */
	public static float[] readWav(Path file, int[] info) throws IOException {
		byte[] b = Files.readAllBytes(file);
		int pos = 12, ch = 0, rate = 0, bits = 16;
		float[] out = new float[0];
		while (pos + 8 <= b.length) {
			String id = new String(b, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
			int len = (b[pos + 4] & 0xFF) | (b[pos + 5] & 0xFF) << 8 | (b[pos + 6] & 0xFF) << 16 | (b[pos + 7] & 0xFF) << 24;
			int body = pos + 8;
			if (id.equals("fmt ")) {
				ch = (b[body + 2] & 0xFF) | (b[body + 3] & 0xFF) << 8;
				rate = (b[body + 4] & 0xFF) | (b[body + 5] & 0xFF) << 8 | (b[body + 6] & 0xFF) << 16 | (b[body + 7] & 0xFF) << 24;
				bits = (b[body + 14] & 0xFF) | (b[body + 15] & 0xFF) << 8;
			} else if (id.equals("data")) {
				int n = Math.min(len, b.length - body);
				byte[] d = new byte[Math.max(0, n)];
				System.arraycopy(b, body, d, 0, d.length);
				out = decode(d, bits, Math.max(1, ch));
			}
			pos = body + len + (len & 1);
		}
		info[0] = ch;
		info[1] = rate;
		return out;
	}

	/** Peak envelope of interleaved audio: {@code buckets} values in 0..1. */
	public static float[] peaks(float[] interleaved, int channels, int buckets) {
		float[] out = new float[Math.max(1, buckets)];
		int frames = interleaved.length / Math.max(1, channels);
		if (frames == 0) return out;
		for (int b = 0; b < out.length; b++) {
			int a = (int) ((long) b * frames / out.length), e = (int) ((long) (b + 1) * frames / out.length);
			float m = 0;
			for (int i = a; i < Math.max(e, a + 1) && i < frames; i++) {
				for (int c = 0; c < channels; c++) m = Math.max(m, Math.abs(interleaved[i * channels + c]));
			}
			out[b] = Math.min(1f, m);
		}
		return out;
	}
}
