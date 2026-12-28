package dev.glchd.replaystudio.capture;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.core.ClipRing;
import dev.glchd.replaystudio.core.Pixels;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.RenderJob;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Built-in clipping. Every captured frame is read back from the GPU asynchronously, then downscaled and JPEG-compressed on
 * worker threads into a ring buffer bounded by seconds and megabytes. Save Clip encodes the last N seconds to MP4 with the
 * system ffmpeg (constant frame rate, real-time speed), or writes the JPEG frames plus instructions when ffmpeg is missing.
 * Manual video recording streams the same frames straight into ffmpeg.
 */
public final class Capture {
	private static final ClipRing RING = new ClipRing(600L << 20, 120_000_000_000L);
	private static final ThreadPoolExecutor ENC = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
		Thread t = new Thread(r, "Replay Studio encoder");
		t.setDaemon(true);
		t.setPriority(Thread.NORM_PRIORITY - 1);
		return t;
	});
	private static final ExecutorService SAVE = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Replay Studio clip saver");
		t.setDaemon(true);
		return t;
	});
	private static final AtomicInteger INFLIGHT = new AtomicInteger();
	private static final AtomicInteger SAVING = new AtomicInteger();
	private static long lastCapture;
	private static final List<Consumer<BufferedImage>> STILLS = new ArrayList<>();
	private static @Nullable VideoOut video;
	private static long clipCooldownUntil;

	private Capture() {
	}

	public static int saving() {
		return SAVING.get();
	}

	public static ClipRing ring() {
		return RING;
	}

	public static void tick() {
		Config c = Config.get();
		RING.limits((long) c.maxBufferMb << 20, c.clipSeconds * 1_000_000_000L + 1_000_000_000L);
		if (!c.clipBuffer && video == null) {
			RING.clear();
		}
	}

	public static void tickDisabled() {
		RING.clear();
	}

	/** One frame grab for thumbnails (full frame incl. HUD, delivered on a worker thread). */
	public static void still(Consumer<BufferedImage> cb) {
		synchronized (STILLS) {
			STILLS.add(cb);
		}
	}

	/** Called by GameRendererMixin: once before the GUI is drawn and once at the end of the frame. */
	public static void onFrame(RenderTarget target, boolean afterGui) {
		try {
			if (!afterGui && RenderJob.active()) {
				RenderJob.capture(target);
			}
			if (afterGui) {
				List<Consumer<BufferedImage>> stills;
				synchronized (STILLS) {
					stills = STILLS.isEmpty() ? List.of() : new ArrayList<>(STILLS);
					STILLS.clear();
				}
				if (!stills.isEmpty()) {
					Ver.readback(target, (data, w, h) -> {
						byte[] copy = copy(data, w, h);
						ENC.execute(() -> {
							BufferedImage img = toImage(copy, w, h, 360, false);
							for (Consumer<BufferedImage> s : stills) {
								s.accept(img);
							}
						});
					});
				}
			}
			Config c = Config.get();
			if (!c.enabled || Playback.active() || RenderJob.active()) {
				return;
			}
			boolean want = c.clipBuffer || video != null;
			if (!want || afterGui != c.clipIncludeHud) {
				return;
			}
			long now = System.nanoTime();
			int fps = video != null ? video.fps : c.clipFps;
			if (now - lastCapture < 1_000_000_000L / fps - 2_000_000L) {
				return;
			}
			if (INFLIGHT.get() >= 3 || ENC.getQueue().size() > 6) {
				return; // encoder is behind: drop this frame rather than stall the game
			}
			lastCapture = now;
			int maxH = Config.QUALITY_H[c.clipQuality];
			float q = Config.QUALITY_JPEG[c.clipQuality];
			float[] cur = Ver.cursor(Minecraft.getInstance());
			float mx = cur[0], my = cur[1];
			boolean mclk = cur[2] > 0.5f;
			INFLIGHT.incrementAndGet();
			if (!Ver.readback(target, (data, w, h) -> {
				INFLIGHT.decrementAndGet();
				byte[] copy = copy(data, w, h);
				ENC.execute(() -> encode(copy, w, h, maxH, q, now, mx, my, mclk));
			})) {
				INFLIGHT.decrementAndGet();
			}
		} catch (Throwable t) {
			ReplayStudio.LOG.warn("Replay Studio capture error", t);
		}
	}

	static byte[] copy(java.nio.ByteBuffer data, int w, int h) {
		byte[] b = new byte[w * h * 4];
		data.get(0, b, 0, Math.min(b.length, data.capacity()));
		return b;
	}

	public static BufferedImage toImage(byte[] rgba, int w, int h, int maxH, boolean vertical) {
		int cx = 0, cy = 0, cw = w, ch = h;
		if (vertical) {
			int[] v = Pixels.vertical(w, h);
			cx = v[0];
			cy = v[1];
			cw = v[2];
			ch = v[3];
		}
		int[] sz = Pixels.fit(cw, ch, maxH);
		BufferedImage img = new BufferedImage(sz[0], sz[1], BufferedImage.TYPE_3BYTE_BGR);
		byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
		Pixels.convert(rgba, w, h, cx, cy, cw, ch, dst, sz[0], sz[1], true);
		return img;
	}

	static byte[] jpeg(BufferedImage img, float quality) throws IOException {
		ImageWriter wr = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bos = new ByteArrayOutputStream(img.getWidth() * img.getHeight() / 6);
		try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bos)) {
			wr.setOutput(out);
			ImageWriteParam p = wr.getDefaultWriteParam();
			p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			p.setCompressionQuality(quality);
			wr.write(null, new IIOImage(img, null, null), p);
		} finally {
			wr.dispose();
		}
		return bos.toByteArray();
	}

	private static void encode(byte[] rgba, int w, int h, int maxH, float q, long nanos, float mx, float my, boolean mclk) {
		try {
			BufferedImage img = toImage(rgba, w, h, maxH, false);
			ClipRing.Frame f = new ClipRing.Frame(nanos, jpeg(img, q), img.getWidth(), img.getHeight(), mx, my, mclk);
			if (Config.get().clipBuffer) {
				RING.add(f);
			}
			VideoOut v = video;
			if (v != null) {
				v.offer(f);
			}
		} catch (Throwable t) {
			ReplayStudio.LOG.warn("Replay Studio: frame encode failed", t);
		}
	}

	// ============================================================================================ clips
	/** Saves the last N seconds. reason is added to the file name (e.g. "kill"); manual = from the key. */
	public static void saveClip(String reason, boolean manual) {
		saveClipAt(reason, manual, System.nanoTime());
	}

	/** Saves the clipSeconds of footage captured BEFORE triggerNanos (retrospective, like an OBS replay buffer). */
	public static void saveClipAt(String reason, boolean manual, long triggerNanos) {
		Config c = Config.get();
		if (!c.clipBuffer) {
			Hud.toast("Clip buffer is off (turn it on in settings)", Hud.WARN);
			return;
		}
		long now = System.currentTimeMillis();
		if (!manual && now < clipCooldownUntil) {
			return;
		}
		clipCooldownUntil = now + c.autoCooldown * 1000L;
		long window = c.clipSeconds * 1_000_000_000L;
		if (RING.snapshotBefore(triggerNanos, window).size() < 2 && !RING.hasFrameAfter(triggerNanos)) {
			Hud.toast("Nothing buffered yet", Hud.WARN);
			return;
		}
		String base = "Clip_" + Studio.stamp() + (reason.isEmpty() ? "" : "_" + Studio.safe(reason));
		int fps = c.clipFps;
		boolean vertical = c.clipVertical;
		SAVING.incrementAndGet();
		Hud.toast("Saving clip" + (reason.isEmpty() ? "" : " (" + reason + ")") + "...", Hud.INFO);
		long trigger = triggerNanos;
		SAVE.execute(() -> {
			try {
				// Frames captured just before the trigger may still be encoding: wait briefly for them, but only keep
				// frames with capture time <= trigger, so nothing recorded after the press gets in.
				long deadline = System.currentTimeMillis() + 400;
				while (INFLIGHT.get() > 0 && System.currentTimeMillis() < deadline && !RING.hasFrameAfter(trigger)) {
					try {
						Thread.sleep(10);
					} catch (InterruptedException ignored) {
						break;
					}
				}
				List<ClipRing.Frame> frames = RING.snapshotBefore(trigger, window);
				if (frames.size() < 2) {
					Hud.toast("Nothing buffered before the clip", Hud.WARN);
					return;
				}
				Path out = writeFrames(frames, fps, vertical, Studio.clips(), base);
				long first = frames.get(0).nanos();
				long last = frames.get(frames.size() - 1).nanos() + 1_000_000_000L / fps;
				dev.glchd.replaystudio.saturn.ClipMeta.writeClip(out, frames, fps, vertical, first, last, reason, "clip");
				Hud.toast("Clip saved: " + out.getFileName() + (dev.glchd.replaystudio.Config.get().recordAudio ? " (with audio)" : ""), Hud.GOOD);
			} catch (Throwable t) {
				ReplayStudio.LOG.warn("Replay Studio: clip save failed", t);
				Hud.toast("Clip failed: " + t.getMessage(), Hud.BAD);
			} finally {
				SAVING.decrementAndGet();
			}
		});
	}

	static List<String> ffmpegJpegArgs(String ff, int fps, boolean vertical, Path out) {
		List<String> a = new ArrayList<>(List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-f", "image2pipe", "-c:v", "mjpeg", "-framerate",
			Integer.toString(fps), "-i", "-"));
		addTail(a, vertical, "veryfast", 20, out);
		return a;
	}

	static void addTail(List<String> a, boolean vertical, String preset, int crf, Path out) {
		a.add("-vf");
		a.add((vertical ? "crop=trunc(ih*9/16/2)*2:ih," : "") + "scale=trunc(iw/2)*2:trunc(ih/2)*2");
		a.addAll(List.of("-c:v", "libx264", "-preset", preset, "-crf", Integer.toString(crf), "-pix_fmt", "yuv420p", "-movflags", "+faststart", out.toString()));
	}

	static Process startFfmpeg(List<String> args) throws IOException {
		Studio.root().toFile().mkdirs();
		ProcessBuilder pb = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(Studio.ffmpegLog()));
		return pb.start();
	}

	/** MP4 through ffmpeg, else a folder of JPEG frames with a how-to file. Returns the written path. */
	static Path writeFrames(List<ClipRing.Frame> frames, int fps, boolean vertical, Path dir, String base) throws Exception {
		long[] ns = new long[frames.size()];
		for (int i = 0; i < ns.length; i++) {
			ns[i] = frames.get(i).nanos();
		}
		int[] plan = ClipRing.cfr(ns, fps);
		String ff = Studio.ffmpeg();
		if (ff != null) {
			Path out = Studio.unique(dir, base, ".mp4");
			Process p = startFfmpeg(ffmpegJpegArgs(ff, fps, vertical, out));
			try (OutputStream os = p.getOutputStream()) {
				for (int idx : plan) {
					os.write(frames.get(idx).data());
				}
			} catch (IOException e) {
				// ffmpeg quit early; its exit code below tells us
			}
			if (!p.waitFor(10, TimeUnit.MINUTES) || p.exitValue() != 0 || !Files.exists(out)) {
				p.destroyForcibly();
				throw new IOException("ffmpeg failed (see replaystudio/ffmpeg.log)");
			}
			thumb(frames.get(frames.size() / 2).data(), out);
			writeCursorTrack(frames, out);
			return out;
		}
		Path folder = Studio.unique(dir, base + "_frames", "");
		Files.createDirectories(folder);
		for (int i = 0; i < plan.length; i++) {
			Files.write(folder.resolve(String.format(Locale.ROOT, "frame_%05d.jpg", i + 1)), frames.get(plan[i]).data());
		}
		Files.writeString(folder.resolve("MAKE-MP4.txt"), "ffmpeg wasn't found, so this clip was saved as JPEG frames at " + fps + " fps.\n\n"
			+ "Install ffmpeg (Mac: brew install ffmpeg) and restart Minecraft to get MP4 clips directly, or turn these frames into a video:\n\n"
			+ "  cd \"" + folder.toAbsolutePath() + "\"\n  ffmpeg -framerate " + fps + " -i frame_%05d.jpg " + (vertical ? "-vf crop=trunc(ih*9/16/2)*2:ih " : "")
			+ "-c:v libx264 -pix_fmt yuv420p ../" + base + ".mp4\n\nYou can also set a custom ffmpeg path in Replay and Clip Studio settings.\n");
		thumb(frames.get(frames.size() / 2).data(), folder);
		Hud.toast("ffmpeg not found: saved JPEG frames + MAKE-MP4.txt", Hud.WARN);
		return folder;
	}

	/** Saves the recorded cursor positions ({t seconds, x, y, click}) next to the clip for follow-cursor Shorts cropping. */
	static void writeCursorTrack(List<ClipRing.Frame> frames, Path out) {
		try {
			long t0 = frames.get(0).nanos();
			StringBuilder b = new StringBuilder("[");
			for (int i = 0; i < frames.size(); i++) {
				ClipRing.Frame f = frames.get(i);
				if (i > 0) b.append(',');
				b.append(String.format(Locale.ROOT, "[%.3f,%.4f,%.4f,%d]", (f.nanos() - t0) / 1e9, f.cursorX(), f.cursorY(), f.cursorClick() ? 1 : 0));
			}
			b.append(']');
			Files.writeString(out.resolveSibling(out.getFileName() + ".cursor.json"), b.toString());
		} catch (Exception ignored) {
		}
	}

	static void thumb(byte[] jpeg, Path forFile) {
		try {
			BufferedImage src = ImageIO.read(new ByteArrayInputStream(jpeg));
			writeThumb(src, forFile);
		} catch (Exception ignored) {
		}
	}

	public static void writeThumb(BufferedImage src, Path forFile) {
		try {
			int tw = 256, th = Math.max(1, src.getHeight() * tw / Math.max(1, src.getWidth()));
			BufferedImage t = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
			java.awt.Graphics2D g = t.createGraphics();
			g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(src, 0, 0, tw, th, null);
			g.dispose();
			ImageIO.write(t, "png", Studio.thumbFor(forFile).toFile());
		} catch (Exception ignored) {
		}
	}

	// ============================================================================================ manual video
	public static boolean videoRecording() {
		return video != null;
	}

	public static double videoSeconds() {
		VideoOut v = video;
		return v == null ? 0 : (System.nanoTime() - v.started) / 1e9;
	}

	public static void toggleVideo() {
		if (video != null) {
			stopVideo();
		} else {
			startVideo();
		}
	}

	public static void startVideo() {
		if (video != null) {
			return;
		}
		Config c = Config.get();
		try {
			video = new VideoOut(c.clipFps, c.clipVertical, "Recording_" + Studio.stamp());
			Hud.toast(Studio.hasFfmpeg() ? "Video recording started" : "Recording frames (ffmpeg not found)", Hud.BAD);
		} catch (Exception e) {
			Hud.toast("Could not start recording: " + e.getMessage(), Hud.BAD);
		}
	}

	public static void stopVideo() {
		VideoOut v = video;
		if (v == null) {
			return;
		}
		video = null;
		SAVING.incrementAndGet();
		SAVE.execute(() -> {
			try {
				Path p = v.finish();
				dev.glchd.replaystudio.saturn.ClipMeta.writeClip(p, null, v.fps, false, v.started, System.nanoTime(), "", "clip");
				Hud.toast("Recording saved: " + p.getFileName(), Hud.GOOD);
			} catch (Throwable t) {
				Hud.toast("Recording failed: " + t.getMessage(), Hud.BAD);
			} finally {
				SAVING.decrementAndGet();
			}
		});
	}

	/** Streams frames into ffmpeg at a constant frame rate (repeating/dropping to keep real time), or JPEGs into a folder. */
	static final class VideoOut {
		final int fps;
		final long started = System.nanoTime();
		final Path out;
		final @Nullable Process proc;
		final @Nullable OutputStream os;
		final LinkedBlockingQueue<ClipRing.Frame> queue = new LinkedBlockingQueue<>(240);
		final Thread writer;
		volatile boolean done;
		long written;
		byte @Nullable [] mid;
		@Nullable IOException error;

		VideoOut(int fps, boolean vertical, String base) throws IOException {
			this.fps = fps;
			String ff = Studio.ffmpeg();
			if (ff != null) {
				out = Studio.unique(Studio.clips(), base, ".mp4");
				proc = startFfmpeg(ffmpegJpegArgs(ff, fps, vertical, out));
				os = proc.getOutputStream();
			} else {
				out = Studio.unique(Studio.clips(), base + "_frames", "");
				Files.createDirectories(out);
				proc = null;
				os = null;
			}
			writer = new Thread(this::run, "Replay Studio video writer");
			writer.setDaemon(true);
			writer.start();
		}

		void offer(ClipRing.Frame f) {
			if (!queue.offer(f)) {
				ReplayStudio.LOG.debug("video writer behind, frame dropped");
			}
		}

		private void run() {
			try {
				while (!done || !queue.isEmpty()) {
					ClipRing.Frame f = queue.poll(100, TimeUnit.MILLISECONDS);
					if (f == null) {
						continue;
					}
					long target = Math.max(1, (f.nanos() - started) * fps / 1_000_000_000L + 1);
					if (written == 0) {
						target = 1;
					}
					while (written < target) {
						if (os != null) {
							os.write(f.data());
						} else {
							Files.write(out.resolve(String.format(Locale.ROOT, "frame_%06d.jpg", written + 1)), f.data());
						}
						written++;
						if (written == fps * 2L || mid == null) {
							mid = f.data();
						}
					}
				}
			} catch (IOException e) {
				error = e;
			} catch (InterruptedException ignored) {
			}
		}

		Path finish() throws Exception {
			done = true;
			writer.join(60_000);
			if (os != null && proc != null) {
				try {
					os.close();
				} catch (IOException ignored) {
				}
				if (!proc.waitFor(10, TimeUnit.MINUTES) || proc.exitValue() != 0) {
					proc.destroyForcibly();
					throw new IOException("ffmpeg failed (see replaystudio/ffmpeg.log)");
				}
			} else {
				Files.writeString(out.resolve("MAKE-MP4.txt"), "Frames at " + fps + " fps. With ffmpeg installed:\n  ffmpeg -framerate " + fps
					+ " -i frame_%06d.jpg -c:v libx264 -pix_fmt yuv420p recording.mp4\n");
			}
			if (error != null) {
				throw error;
			}
			if (mid != null) {
				thumb(mid, out);
			}
			return out;
		}
	}
}
