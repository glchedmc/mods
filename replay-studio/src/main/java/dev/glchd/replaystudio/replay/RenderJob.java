package dev.glchd.replaystudio.replay;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.core.Pixels;
import dev.glchd.replaystudio.core.Project;
import dev.glchd.replaystudio.core.RenderPreset;
import dev.glchd.replaystudio.core.ReplayData;
import dev.glchd.replaystudio.core.ShortsEdit;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.jspecify.annotations.Nullable;

/**
 * Offline render of the in..out range. Time does not run in real time: every rendered frame is one output frame at the
 * next step of the (speed-remapped) timeline, captured before the GUI is drawn and written in order to ffmpeg (raw RGB ->
 * H.264 MP4) or to numbered PNGs. The editor UI is drawn after the capture point, so it never appears in the output.
 */
public final class RenderJob {
	private static @Nullable Job J;

	static final class Job {
		final double[] times;
		final int fps, format, preset;
		final boolean half, vertical;
		final Path out;
		final @Nullable ShortsEdit shorts;
		final @Nullable ReplayData data;
		final double[] smoothState = {Double.NaN, Double.NaN, Double.NaN};
		int idx;
		final AtomicInteger pending = new AtomicInteger();
		final AtomicInteger written = new AtomicInteger();
		final ConcurrentSkipListMap<Integer, byte[]> ready = new ConcurrentSkipListMap<>();
		int next;
		int sw, sh, ow, oh, cx, cy, cw, ch;
		@Nullable Process proc;
		@Nullable OutputStream os;
		volatile boolean cancelled;
		volatile @Nullable String error;
		final ExecutorService w = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "Replay Studio render writer");
			t.setDaemon(true);
			return t;
		});
		final long started = System.currentTimeMillis();

		Job(double[] times, int fps, int format, int preset, boolean half, boolean vertical, Path out, @Nullable ShortsEdit shorts, @Nullable ReplayData data) {
			this.times = times;
			this.fps = fps;
			this.format = format;
			this.preset = preset;
			this.half = half;
			this.vertical = vertical;
			this.out = out;
			this.shorts = shorts;
			this.data = data;
		}
	}

	private RenderJob() {
	}

	public static boolean active() {
		return J != null;
	}

	public static double time() {
		Job j = J;
		return j == null ? 0 : j.times[Math.min(j.idx, j.times.length - 1)];
	}

	public static float progress() {
		Job j = J;
		return j == null ? 0 : (float) j.written.get() / Math.max(1, j.times.length);
	}

	public static String status() {
		Job j = J;
		if (j == null) {
			return "";
		}
		long el = System.currentTimeMillis() - j.started;
		int done = j.written.get();
		String eta = done > 5 ? " - about " + Studio.fmtTime((double) el / done * (j.times.length - done) / 1000.0).replaceAll("\\.\\d+$", "") + " left" : "";
		return "Rendering frame " + done + " / " + j.times.length + eta + "  (Esc cancels)";
	}

	/** Starts rendering the project's in..out range. Returns an error message or null. */
	public static @Nullable String start(Project p) {
		if (J != null) {
			return "Already rendering";
		}
		double[] times = p.frameTimes(p.renderFps, 60 * 60 * 60);
		if (times.length < 2) {
			return "Set an in and out point first";
		}
		boolean mp4 = p.renderFormat == 0 && Studio.hasFfmpeg();
		String base = "Render_" + Studio.stamp() + (p.renderVertical ? "_9x16" : "");
		Path out = mp4 ? Studio.unique(Studio.renders(), base, ".mp4") : Studio.unique(Studio.renders(), base + "_png", "");
		Playback.Session sess = Playback.session();
		boolean vert = p.renderVertical || p.renderPreset == RenderPreset.SHORTS_9_16.ordinal() || (p.shorts != null && p.shorts.enabled);
		J = new Job(times, p.renderFps, mp4 ? 0 : 1, p.renderPreset, p.renderHalf, vert, out, p.shorts, sess == null ? null : sess.data);
		Hud.toast(mp4 ? "Rendering to " + out.getFileName() : (p.renderFormat == 0 ? "ffmpeg not found: rendering PNG frames" : "Rendering PNG frames"), Hud.INFO);
		return null;
	}

	public static void cancel() {
		Job j = J;
		if (j == null) {
			return;
		}
		j.cancelled = true;
		J = null;
		j.w.execute(() -> {
			try {
				if (j.os != null) j.os.close();
			} catch (IOException ignored) {
			}
			if (j.proc != null) j.proc.destroy();
		});
		j.w.shutdown();
		Hud.toast("Render cancelled", Hud.WARN);
	}

	/** GameRendererMixin, before the GUI: grab this frame (if the writer keeps up) and step the timeline. */
	public static void capture(RenderTarget target) {
		Job j = J;
		if (j == null || j.cancelled) {
			return;
		}
		if (j.error != null) {
			J = null;
			j.w.shutdown();
			Hud.toast("Render failed: " + j.error, Hud.BAD);
			return;
		}
		if (j.idx >= j.times.length) {
			if (j.written.get() >= j.times.length) {
				J = null;
				j.w.execute(() -> finish(j));
				j.w.shutdown();
			}
			return;
		}
		if (j.pending.get() >= 4) {
			return; // writer is behind: render this same moment again next frame
		}
		final int i = j.idx;
		j.pending.incrementAndGet();
		if (Ver.readback(target, (data, w, h) -> {
			byte[] b = new byte[w * h * 4];
			data.get(0, b, 0, Math.min(b.length, data.capacity()));
			j.w.execute(() -> write(j, i, b, w, h));
		})) {
			j.idx++;
		} else {
			j.pending.decrementAndGet();
		}
	}

	private static void setup(Job j, int w, int h) throws IOException {
		j.sw = w;
		j.sh = h;
		j.cx = 0;
		j.cy = 0;
		j.cw = w;
		j.ch = h;
		if (j.vertical) {
			int[] v = Pixels.vertical(w, h);
			j.cx = v[0];
			j.cy = v[1];
			j.cw = v[2];
			j.ch = v[3];
		}
		int[] dims = RenderPreset.byIndex(j.preset).dimensions(w, h, j.vertical, j.half);
		j.ow = dims[0];
		j.oh = dims[1];
		if (j.format == 0) {
			List<String> a = new ArrayList<>(List.of(Studio.ffmpeg(), "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s",
				j.ow + "x" + j.oh, "-framerate", Integer.toString(j.fps), "-i", "-", "-c:v", "libx264", "-preset", "medium", "-crf", "17", "-pix_fmt", "yuv420p",
				"-movflags", "+faststart", j.out.toString()));
			j.proc = new ProcessBuilder(a).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(Studio.ffmpegLog())).start();
			j.os = j.proc.getOutputStream();
		} else {
			Files.createDirectories(j.out);
			try {
				Files.writeString(j.out.resolve("render_to_mp4.txt"), RenderPreset.ffmpegCommand(j.out, j.fps) + "\n");
			} catch (Exception ignored) {
			}
		}
	}

	private static void write(Job j, int i, byte[] rgba, int w, int h) {
		if (j.cancelled) {
			return;
		}
		j.ready.put(i, rgba);
		try {
			while (!j.ready.isEmpty() && j.ready.firstKey() == j.next) {
				byte[] f = j.ready.pollFirstEntry().getValue();
				if (j.next == 0) {
					setup(j, w, h);
				}
				double frameT = j.times[Math.min(j.next, j.times.length - 1)];
				int srcH = Math.min(j.sh, f.length / 4 / Math.max(1, j.sw));
				int fcx = j.cx, fcy = j.cy, fcw = j.cw, fch = j.ch;
				if (j.vertical && j.shorts != null) {
					double[] cur = j.data != null ? j.data.cursorAt(frameT) : null;
					double[] sc = j.shorts.sampleCrop(frameT, cur, j.smoothState);
					int[] r = ShortsEdit.cropRect(j.sw, srcH, sc[0], sc[1], sc[2], j.shorts.edgeClamp);
					fcx = r[0]; fcy = r[1]; fcw = r[2]; fch = r[3];
				}
				List<ShortsEdit.Caption> caps = j.shorts != null ? j.shorts.activeCaptions(frameT) : List.of();
				if (j.format == 0 && caps.isEmpty()) {
					byte[] rgb = new byte[j.ow * j.oh * 3];
					Pixels.convert(f, j.sw, srcH, fcx, fcy, fcw, fch, rgb, j.ow, j.oh, false);
					j.os.write(rgb);
					if (j.next == j.times.length / 2) {
						Capture.writeThumb(Capture.toImage(f, j.sw, j.sh, 360, j.vertical), j.out);
					}
				} else {
					BufferedImage img = new BufferedImage(j.ow, j.oh, BufferedImage.TYPE_3BYTE_BGR);
					byte[] bgr = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
					Pixels.convert(f, j.sw, srcH, fcx, fcy, fcw, fch, bgr, j.ow, j.oh, true);
					if (!caps.isEmpty()) {
						drawCaptions(img, caps);
					}
					if (j.format == 0) {
						byte[] rgb = new byte[bgr.length];
						for (int k = 0; k < bgr.length; k += 3) {
							rgb[k] = bgr[k + 2];
							rgb[k + 1] = bgr[k + 1];
							rgb[k + 2] = bgr[k];
						}
						j.os.write(rgb);
					} else {
						ImageIO.write(img, "png", j.out.resolve(String.format(Locale.ROOT, "frame_%05d.png", j.next + 1)).toFile());
					}
					if (j.next == j.times.length / 2) {
						Capture.writeThumb(img, j.out);
					}
				}
				j.next++;
				j.pending.decrementAndGet();
				j.written.incrementAndGet();
			}
		} catch (Throwable t) {
			ReplayStudio.LOG.warn("Replay Studio render write failed", t);
			j.error = t.getMessage() == null ? t.toString() : t.getMessage();
		}
	}


	private static void drawCaptions(BufferedImage img, List<ShortsEdit.Caption> caps) {
		java.awt.Graphics2D g2 = img.createGraphics();
		g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		int w = img.getWidth(), h = img.getHeight();
		int fontSize = Math.max(18, h / 22);
		g2.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, fontSize));
		java.awt.FontMetrics fm = g2.getFontMetrics();
		int[] offsets = {0, 0, 0};
		for (ShortsEdit.Caption c : caps) {
			int pos = Math.max(0, Math.min(2, c.position));
			int tw = fm.stringWidth(c.text);
			int tx = Math.max(8, (w - tw) / 2);
			int baseY = switch (pos) {
				case ShortsEdit.POS_TOP -> (int) (h * 0.16) + offsets[0];
				case ShortsEdit.POS_CENTER -> (h / 2) + offsets[1];
				default -> (int) (h * 0.74) - offsets[2];
			};
			offsets[pos] += fm.getHeight() + 6;
			g2.setColor(new java.awt.Color(0, 0, 0, 170));
			g2.fillRoundRect(tx - 10, baseY - fm.getAscent() - 4, tw + 20, fm.getHeight() + 8, 12, 12);
			g2.setColor(java.awt.Color.BLACK);
			g2.drawString(c.text, tx + 2, baseY + 2);
			g2.setColor(new java.awt.Color(c.color, true));
			g2.drawString(c.text, tx, baseY);
		}
		g2.dispose();
	}

	private static void finish(Job j) {
		try {
			if (j.os != null) {
				j.os.close();
			}
			if (j.proc != null) {
				if (!j.proc.waitFor(10, TimeUnit.MINUTES) || j.proc.exitValue() != 0) {
					Hud.toast("ffmpeg failed (see replaystudio/ffmpeg.log)", Hud.BAD);
					return;
				}
			}
			dev.glchd.replaystudio.saturn.ClipMeta.writeRender(j.out);
			Hud.toast("Render finished: " + j.out.getFileName(), Hud.GOOD);
		} catch (Exception e) {
			Hud.toast("Render failed: " + e.getMessage(), Hud.BAD);
		}
	}
}
