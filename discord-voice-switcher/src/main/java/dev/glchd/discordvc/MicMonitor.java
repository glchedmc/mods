package dev.glchd.discordvc;

import dev.glchd.discordvc.core.LevelMeter;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Read-only live input meter: opens the default microphone in shared mode and measures the level.
 * Used for the "Test input" button and the HUD input meter. Never records or stores audio.
 */
public final class MicMonitor {
	public final LevelMeter meter = new LevelMeter();
	private volatile boolean running;
	private volatile String status = "off";
	private Thread thread;
	private volatile TargetDataLine line;

	public synchronized void start() {
		if (running) {
			return;
		}
		running = true;
		thread = new Thread(this::loop, "discordvc-mic-meter");
		thread.setDaemon(true);
		thread.start();
	}

	public synchronized void stop() {
		running = false;
		TargetDataLine l = line;
		if (l != null) {
			l.close();
		}
		status = "off";
	}

	public boolean running() {
		return running;
	}

	public String status() {
		return status;
	}

	private void loop() {
		AudioFormat fmt = new AudioFormat(48000f, 16, 1, true, false);
		while (running) {
			TargetDataLine l = null;
			try {
				l = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, fmt));
				l.open(fmt, 4800 * 2);
				l.start();
				line = l;
				status = "listening";
				byte[] buf = new byte[960 * 2];
				while (running) {
					int n = l.read(buf, 0, buf.length);
					if (n <= 0) {
						break;
					}
					short[] s = new short[n / 2];
					for (int i = 0; i < s.length; i++) {
						s[i] = (short) ((buf[i * 2] & 0xFF) | (buf[i * 2 + 1] << 8));
					}
					meter.feed(s);
				}
			} catch (Throwable t) {
				status = "mic not available: " + t.getClass().getSimpleName();
			} finally {
				if (l != null) {
					l.close();
				}
				line = null;
			}
			if (running) {
				try {
					Thread.sleep(5000);
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}
}
