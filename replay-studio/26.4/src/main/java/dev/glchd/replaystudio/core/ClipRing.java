package dev.glchd.replaystudio.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Rolling buffer of compressed frames, bounded by age and by total bytes. Thread-safe. */
public final class ClipRing {
	public record Frame(long nanos, byte[] data, int w, int h, float cursorX, float cursorY, boolean cursorClick) {
		public Frame(long nanos, byte[] data, int w, int h) {
			this(nanos, data, w, h, 0.5f, 0.5f, false);
		}
	}

	private final ArrayDeque<Frame> frames = new ArrayDeque<>();
	private long bytes;
	private long maxBytes;
	private long maxAgeNanos;

	public ClipRing(long maxBytes, long maxAgeNanos) {
		this.maxBytes = maxBytes;
		this.maxAgeNanos = maxAgeNanos;
	}

	public synchronized void limits(long maxBytes, long maxAgeNanos) {
		this.maxBytes = maxBytes;
		this.maxAgeNanos = maxAgeNanos;
		trim(Long.MIN_VALUE);
	}

	public synchronized void add(Frame f) {
		frames.addLast(f);
		bytes += f.data().length;
		trim(f.nanos());
	}

	private void trim(long now) {
		long newest = frames.isEmpty() ? now : Math.max(now, frames.peekLast().nanos());
		while (!frames.isEmpty() && (bytes > maxBytes || newest - frames.peekFirst().nanos() > maxAgeNanos)) {
			bytes -= frames.removeFirst().data().length;
		}
	}

	/** Frames from the last windowNanos (relative to the newest frame), oldest first. */
	public synchronized List<Frame> snapshot(long windowNanos) {
		List<Frame> out = new ArrayList<>();
		if (frames.isEmpty()) {
			return out;
		}
		long newest = frames.peekLast().nanos();
		for (Frame f : frames) {
			if (newest - f.nanos() <= windowNanos) {
				out.add(f);
			}
		}
		out.sort(Comparator.comparingLong(Frame::nanos));
		return out;
	}

	public synchronized void clear() {
		frames.clear();
		bytes = 0;
	}

	public synchronized int size() {
		return frames.size();
	}

	public synchronized long bytes() {
		return bytes;
	}

	public synchronized double seconds() {
		return frames.size() < 2 ? 0 : (frames.peekLast().nanos() - frames.peekFirst().nanos()) / 1e9;
	}

	/**
	 * Constant-frame-rate schedule for variable-rate captures: for each output frame, the index of the captured frame to
	 * show (repeats fill gaps, extra captures are dropped), so the video plays at real speed.
	 */
	public static int[] cfr(long[] nanos, int fps) {
		if (nanos.length == 0) {
			return new int[0];
		}
		long start = nanos[0];
		int count = (int) Math.max(1, Math.round((nanos[nanos.length - 1] - start) / 1e9 * fps) + 1);
		int[] out = new int[count];
		int j = 0;
		for (int i = 0; i < count; i++) {
			long t = start + Math.round(i * 1e9 / fps);
			while (j + 1 < nanos.length && nanos[j + 1] <= t) {
				j++;
			}
			out[i] = j;
		}
		return out;
	}
}
