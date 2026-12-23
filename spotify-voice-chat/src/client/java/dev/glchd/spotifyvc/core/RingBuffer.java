package dev.glchd.spotifyvc.core;

import java.util.Arrays;

/**
 * Single-producer / single-consumer lock-free ring of 16-bit mono samples.
 * The capture thread (or test-tone thread) pushes; the Simple Voice Chat audio thread pops one 20 ms frame at a time.
 */
public final class RingBuffer {
	private final short[] buf;
	private final int mask;
	private volatile long write;
	private volatile long read;
	private volatile long dropped;

	public RingBuffer(int capacityPow2) {
		int cap = Integer.highestOneBit(Math.max(2, capacityPow2));
		if (cap < capacityPow2) {
			cap <<= 1;
		}
		buf = new short[cap];
		mask = cap - 1;
	}

	public int capacity() {
		return buf.length;
	}

	public int available() {
		return (int) (write - read);
	}

	public int free() {
		return buf.length - available();
	}

	public long dropped() {
		return dropped;
	}

	/** Pushes samples; when full, the oldest unread samples are dropped so latency stays bounded. */
	public synchronized void push(short[] src, int off, int len) {
		if (len > buf.length) {
			off += len - buf.length;
			len = buf.length;
		}
		int over = len - free();
		if (over > 0) {
			read += over;
			dropped += over;
		}
		long w = write;
		for (int i = 0; i < len; i++) {
			buf[(int) ((w + i) & mask)] = src[off + i];
		}
		write = w + len;
	}

	public void push(short[] src) {
		push(src, 0, src.length);
	}

	/**
	 * Pops up to {@code len} samples into dst. Missing samples are filled with silence.
	 * @return number of real samples read (less than len means underrun)
	 */
	public int pop(short[] dst, int len) {
		long r = read;
		int avail = (int) (write - r);
		int n = Math.min(len, avail);
		for (int i = 0; i < n; i++) {
			dst[i] = buf[(int) ((r + i) & mask)];
		}
		if (n < len) {
			Arrays.fill(dst, n, len, (short) 0);
		}
		read = r + n;
		return n;
	}

	public void clear() {
		read = write;
	}
}
