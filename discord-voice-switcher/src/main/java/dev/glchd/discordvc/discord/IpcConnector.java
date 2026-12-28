package dev.glchd.discordvc.discord;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Finds and opens discord-ipc-0 .. discord-ipc-9. */
public final class IpcConnector {
	private IpcConnector() {
	}

	public static boolean isWindows() {
		return System.getProperty("os.name", "").toLowerCase().contains("win");
	}

	/** Candidate directories that may hold the sockets, in search order. */
	public static List<Path> socketDirs() {
		Set<Path> dirs = new LinkedHashSet<>();
		addEnv(dirs, "XDG_RUNTIME_DIR");
		addEnv(dirs, "TMPDIR");
		addEnv(dirs, "TMP");
		addEnv(dirs, "TEMP");
		String tmp = System.getProperty("java.io.tmpdir");
		if (tmp != null) {
			dirs.add(Path.of(tmp));
		}
		dirs.add(Path.of("/tmp"));
		// sandboxed Discord builds (Flatpak / Snap) put the socket in a sub folder
		List<Path> base = new ArrayList<>(dirs);
		for (Path d : base) {
			dirs.add(d.resolve("app/com.discordapp.Discord"));
			dirs.add(d.resolve("app/com.discordapp.DiscordCanary"));
			dirs.add(d.resolve("snap.discord"));
			dirs.add(d.resolve("snap.discord-canary"));
		}
		return new ArrayList<>(dirs);
	}

	private static void addEnv(Set<Path> dirs, String env) {
		String v = System.getenv(env);
		if (v != null && !v.isBlank()) {
			dirs.add(Path.of(v));
		}
	}

	public static List<String> candidates() {
		List<String> out = new ArrayList<>();
		if (isWindows()) {
			for (int i = 0; i < 10; i++) {
				out.add("\\\\.\\pipe\\discord-ipc-" + i);
			}
			return out;
		}
		for (Path d : socketDirs()) {
			for (int i = 0; i < 10; i++) {
				out.add(d.resolve("discord-ipc-" + i).toString());
			}
		}
		return out;
	}

	/** Opens the first Discord IPC endpoint that accepts a connection, or null if Discord is not running. */
	public static IpcTransport connect() {
		if (isWindows()) {
			for (int i = 0; i < 10; i++) {
				String pipe = "\\\\.\\pipe\\discord-ipc-" + i;
				try {
					RandomAccessFile raf = new RandomAccessFile(pipe, "rw");
					return new PipeTransport(raf, pipe);
				} catch (IOException ignored) {
				}
			}
			return null;
		}
		for (String c : candidates()) {
			Path path = Path.of(c);
			try {
				if (!Files.exists(path)) {
					continue;
				}
				SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
				ch.connect(UnixDomainSocketAddress.of(path));
				return new SocketTransport(ch, c);
			} catch (IOException | RuntimeException ignored) {
			}
		}
		return null;
	}

	private record SocketTransport(SocketChannel ch, String name) implements IpcTransport {
		@Override
		public InputStream in() {
			return Channels.newInputStream(ch);
		}

		@Override
		public OutputStream out() {
			return Channels.newOutputStream(ch);
		}

		@Override
		public void close() throws IOException {
			ch.close();
		}
	}

	private static final class PipeTransport implements IpcTransport {
		private final RandomAccessFile raf;
		private final String name;

		PipeTransport(RandomAccessFile raf, String name) {
			this.raf = raf;
			this.name = name;
		}

		@Override
		public InputStream in() {
			return new InputStream() {
				@Override
				public int read() throws IOException {
					return raf.read();
				}

				@Override
				public int read(byte[] b, int off, int len) throws IOException {
					return raf.read(b, off, len);
				}
			};
		}

		@Override
		public OutputStream out() {
			return new OutputStream() {
				@Override
				public void write(int b) throws IOException {
					raf.write(b);
				}

				@Override
				public void write(byte[] b, int off, int len) throws IOException {
					raf.write(b, off, len);
				}
			};
		}

		@Override
		public String name() {
			return name;
		}

		@Override
		public void close() throws IOException {
			raf.close();
		}
	}

	static boolean unused(File f) {
		return f.exists();
	}
}
