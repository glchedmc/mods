package dev.glchd.discordvc.core;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Discord IPC framing: [int32 LE opcode][int32 LE length][UTF-8 JSON payload]. */
public final class IpcFrame {
	public static final int HANDSHAKE = 0;
	public static final int FRAME = 1;
	public static final int CLOSE = 2;
	public static final int PING = 3;
	public static final int PONG = 4;
	public static final int MAX_LENGTH = 16 * 1024 * 1024;

	public final int opcode;
	public final String payload;

	public IpcFrame(int opcode, String payload) {
		this.opcode = opcode;
		this.payload = payload == null ? "" : payload;
	}

	public static byte[] encode(int opcode, String payload) {
		byte[] body = (payload == null ? "" : payload).getBytes(StandardCharsets.UTF_8);
		ByteBuffer b = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
		b.putInt(opcode);
		b.putInt(body.length);
		b.put(body);
		return b.array();
	}

	/** Reads one whole frame, blocking until it is complete. */
	public static IpcFrame read(InputStream in) throws IOException {
		byte[] head = readFully(in, 8);
		ByteBuffer b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
		int op = b.getInt();
		int len = b.getInt();
		if (len < 0 || len > MAX_LENGTH) {
			throw new IOException("Bad Discord IPC frame length " + len);
		}
		byte[] body = readFully(in, len);
		return new IpcFrame(op, new String(body, StandardCharsets.UTF_8));
	}

	private static byte[] readFully(InputStream in, int n) throws IOException {
		byte[] out = new byte[n];
		int off = 0;
		while (off < n) {
			int r = in.read(out, off, n - off);
			if (r < 0) {
				throw new EOFException("Discord IPC closed");
			}
			off += r;
		}
		return out;
	}
}
