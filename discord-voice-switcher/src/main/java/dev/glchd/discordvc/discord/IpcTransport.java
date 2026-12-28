package dev.glchd.discordvc.discord;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** A connected Discord IPC pipe (Unix domain socket on macOS/Linux, named pipe on Windows). */
public interface IpcTransport extends Closeable {
	InputStream in() throws IOException;

	OutputStream out() throws IOException;

	String name();
}
