package dev.glchd.fullchunkrender;

import java.util.Arrays;

/** Section nodes sorted nearest first; reused buffers, refilled by a scan, drained a few per frame. */
public final class Candidates {
	private long[] nodes = new long[1024];
	private long[] keys = new long[1024];
	private int size, index;
	public long lastScanFrame = -1000;

	public void clear() {
		size = 0;
		index = 0;
	}

	public void add(long node, float distSq) {
		if (size == nodes.length) {
			nodes = Arrays.copyOf(nodes, size * 2);
			keys = Arrays.copyOf(keys, size * 2);
		}
		nodes[size] = node;
		keys[size] = ((long) Float.floatToIntBits(distSq) << 32) | size;
		size++;
	}

	/** Sort by distance (float bits of a positive float sort like ints). */
	public void sort() {
		Arrays.sort(keys, 0, size);
		long[] sorted = new long[size];
		for (int i = 0; i < size; i++) {
			sorted[i] = nodes[(int) (keys[i] & 0xFFFFFFFFL)];
		}
		System.arraycopy(sorted, 0, nodes, 0, size);
		index = 0;
	}

	public boolean hasNext() {
		return index < size;
	}

	public long next() {
		return nodes[index++];
	}

	public int remaining() {
		return size - index;
	}
}
