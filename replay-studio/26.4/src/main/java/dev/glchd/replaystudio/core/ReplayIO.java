package dev.glchd.replaystudio.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The .rsr replay format. File = "RSRP" + int version (plain), then one gzip stream of records:
 * META, then per tick a TICK record followed by SPAWN / STATE (only entities that changed) / REMOVE / MARKER records,
 * END at the very end. A file cut short by a crash still loads up to its last complete record.
 */
public final class ReplayIO {
	public static final int VERSION = 1;
	static final int END = 0, TICK = 1, SPAWN = 2, STATE = 3, REMOVE = 4, STR = 5, MARKER = 6, META = 7, CURSOR = 8;

	private ReplayIO() {
	}

	/** Encodes records into memory on the game thread; drain() hands the bytes to the file writer thread. */
	public static final class Writer {
		private final ByteArrayOutputStream buf = new ByteArrayOutputStream(1 << 16);
		private final DataOutputStream out = new DataOutputStream(buf);
		private final Map<String, Integer> strings = new HashMap<>();
		private final Map<Integer, Snap> last = new HashMap<>();
		private int tick = -1;

		public Writer(Map<String, String> meta, double ox, double oy, double oz) {
			try {
				out.writeByte(META);
				out.writeDouble(ox);
				out.writeDouble(oy);
				out.writeDouble(oz);
				out.writeInt(meta.size());
				for (Map.Entry<String, String> e : meta.entrySet()) {
					out.writeUTF(e.getKey());
					out.writeUTF(e.getValue());
				}
			} catch (IOException ignored) {
			}
		}

		public int tick() {
			return tick;
		}

		public void tick(float cx, float cy, float cz, float yaw, float pitch, float fov, long day, float rain, float thunder) {
			tick++;
			try {
				out.writeByte(TICK);
				out.writeFloat(cx);
				out.writeFloat(cy);
				out.writeFloat(cz);
				out.writeFloat(yaw);
				out.writeFloat(pitch);
				out.writeFloat(fov);
				out.writeLong(day);
				out.writeFloat(rain);
				out.writeFloat(thunder);
			} catch (IOException ignored) {
			}
		}

		private int str(String s) throws IOException {
			Integer i = strings.get(s);
			if (i == null) {
				i = strings.size();
				strings.put(s, i);
				out.writeByte(STR);
				out.writeInt(i);
				out.writeUTF(s);
			}
			return i;
		}

		public boolean known(int id) {
			return last.containsKey(id);
		}

		public void spawn(int id, String type, long m, long l, String name) {
			try {
				int ti = str(type);
				out.writeByte(SPAWN);
				out.writeInt(id);
				out.writeInt(ti);
				out.writeLong(m);
				out.writeLong(l);
				out.writeUTF(name == null ? "" : name);
				last.put(id, null);
			} catch (IOException ignored) {
			}
		}

		/** Writes the state only if it changed since the last one written for this entity. */
		public void state(int id, Snap s) {
			Snap prev = last.get(id);
			if (prev != null && prev.same(s)) {
				return;
			}
			try {
				int[] it = new int[Snap.ITEMS];
				for (int i = 0; i < Snap.ITEMS; i++) {
					it[i] = str(s.items[i] == null ? "" : s.items[i]);
				}
				out.writeByte(STATE);
				out.writeInt(id);
				out.writeFloat(s.x);
				out.writeFloat(s.y);
				out.writeFloat(s.z);
				out.writeFloat(s.yRot);
				out.writeFloat(s.xRot);
				out.writeFloat(s.headRot);
				out.writeFloat(s.bodyRot);
				out.writeFloat(s.walkPos);
				out.writeFloat(s.walkSpeed);
				out.writeFloat(s.attack);
				out.writeByte(s.pose);
				out.writeByte(s.flags);
				for (int i : it) {
					out.writeInt(i);
				}
				last.put(id, s.copy());
			} catch (IOException ignored) {
			}
		}

		public void remove(int id) {
			if (last.remove(id) == null && !last.containsKey(id)) {
				// unknown or already gone; still harmless to write
			}
			try {
				out.writeByte(REMOVE);
				out.writeInt(id);
			} catch (IOException ignored) {
			}
		}

		public java.util.Set<Integer> ids() {
			return last.keySet();
		}

		public void cursor(float nx, float ny, boolean clicked) {
			try {
				out.writeByte(CURSOR);
				out.writeFloat(nx);
				out.writeFloat(ny);
				out.writeByte(clicked ? 1 : 0);
			} catch (IOException ignored) {
			}
		}

		public void marker(String label) {
			try {
				out.writeByte(MARKER);
				out.writeUTF(label);
			} catch (IOException ignored) {
			}
		}

		public void end() {
			try {
				out.writeByte(END);
			} catch (IOException ignored) {
			}
		}

		public byte[] drain() {
			byte[] b = buf.toByteArray();
			buf.reset();
			return b;
		}
	}

	/** File side: plain header, then a sync-flushable gzip stream. */
	public static final class Sink implements AutoCloseable {
		private final OutputStream gz;

		public Sink(OutputStream raw) throws IOException {
			OutputStream o = new BufferedOutputStream(raw, 1 << 16);
			o.write("RSRP".getBytes(StandardCharsets.US_ASCII));
			new DataOutputStream(o).writeInt(VERSION);
			gz = new GZIPOutputStream(o, 1 << 16, true);
		}

		public void write(byte[] b) throws IOException {
			gz.write(b);
		}

		public void flush() throws IOException {
			gz.flush();
		}

		@Override
		public void close() throws IOException {
			gz.close();
		}
	}

	public static ReplayData read(InputStream raw) throws IOException {
		InputStream bin = new BufferedInputStream(raw, 1 << 16);
		DataInputStream hdr = new DataInputStream(bin);
		byte[] magic = new byte[4];
		hdr.readFully(magic);
		if (!"RSRP".equals(new String(magic, StandardCharsets.US_ASCII))) {
			throw new IOException("Not a Replay and Clip Studio replay");
		}
		int ver = hdr.readInt();
		if (ver > VERSION) {
			throw new IOException("Replay was made by a newer version (format " + ver + ")");
		}
		ReplayData d = new ReplayData();
		Map<Integer, String> strings = new HashMap<>();
		int tick = -1;
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(bin, 1 << 16), 1 << 16))) {
			loop:
			while (true) {
				int type = in.readUnsignedByte();
				switch (type) {
					case END -> {
						break loop;
					}
					case META -> {
						d.ox = in.readDouble();
						d.oy = in.readDouble();
						d.oz = in.readDouble();
						int n = in.readInt();
						for (int i = 0; i < n; i++) {
							d.meta.put(in.readUTF(), in.readUTF());
						}
					}
					case TICK -> {
						float[] v = new float[6];
						for (int i = 0; i < 6; i++) {
							v[i] = in.readFloat();
						}
						long day = in.readLong();
						float rain = in.readFloat(), th = in.readFloat();
						tick++;
						d.ensure(tick);
						System.arraycopy(v, 0, d.cam, tick * 6, 6);
						d.day[tick] = day;
						d.rain[tick] = rain;
						d.thunder[tick] = th;
						d.ticks = tick + 1;
					}
					case STR -> {
						int i = in.readInt();
						strings.put(i, in.readUTF());
					}
					case SPAWN -> {
						ReplayData.Ent e = new ReplayData.Ent();
						e.id = in.readInt();
						e.type = strings.getOrDefault(in.readInt(), "");
						e.uuidM = in.readLong();
						e.uuidL = in.readLong();
						e.name = in.readUTF();
						e.spawn = Math.max(0, tick);
						ReplayData.Ent old = d.ents.get(e.id);
						if (old != null && old.n > 0) {
							// id reused (respawn): keep the old history under a synthetic key
							d.ents.put(-old.id - 1 - d.ents.size() * 7919, old);
						}
						d.ents.put(e.id, e);
					}
					case STATE -> {
						int id = in.readInt();
						Snap s = new Snap();
						s.x = in.readFloat();
						s.y = in.readFloat();
						s.z = in.readFloat();
						s.yRot = in.readFloat();
						s.xRot = in.readFloat();
						s.headRot = in.readFloat();
						s.bodyRot = in.readFloat();
						s.walkPos = in.readFloat();
						s.walkSpeed = in.readFloat();
						s.attack = in.readFloat();
						s.pose = in.readByte();
						s.flags = in.readByte();
						for (int i = 0; i < Snap.ITEMS; i++) {
							s.items[i] = strings.getOrDefault(in.readInt(), "");
						}
						ReplayData.Ent e = d.ents.get(id);
						if (e != null) {
							e.add(Math.max(0, tick), s);
						}
					}
					case REMOVE -> {
						ReplayData.Ent e = d.ents.get(in.readInt());
						if (e != null) {
							e.remove = Math.max(0, tick);
						}
					}
					case MARKER -> d.markers.add(new ReplayData.Marker(Math.max(0, tick), in.readUTF()));
					case CURSOR -> {
						float nx = in.readFloat(), ny = in.readFloat();
						int clk = in.readUnsignedByte();
						if (tick >= 0) {
							d.ensure(tick);
							d.cursor[tick * 3] = nx;
							d.cursor[tick * 3 + 1] = ny;
							d.cursor[tick * 3 + 2] = clk != 0 ? 1f : 0f;
							d.hasCursor = true;
						}
					}
					default -> throw new IOException("Corrupt replay (record " + type + ")");
				}
			}
		} catch (EOFException e) {
			d.truncated = true;
		} catch (IOException e) {
			if (d.ticks == 0) {
				throw e;
			}
			d.truncated = true;
		}
		// entities with a remove tick before any state never existed
		d.ents.values().removeIf(e -> e.n == 0);
		return d;
	}
}
