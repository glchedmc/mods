package dev.glchd.replaystudio.screen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.core.ClipEdit;
import dev.glchd.replaystudio.ui.Ui;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** In-game Clip Editor for saved clips/videos: preview, trim, speed, 9:16 Shorts crop + follow cursor, captions, undo/redo, export. */
public class ClipEditorScreen extends Panel {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final double PREVIEW_FPS = 10;
	private final Path file;
	private ClipEdit edit = new ClipEdit();
	private final Deque<String> undo = new ArrayDeque<>();
	private final Deque<String> redo = new ArrayDeque<>();
	private final List<Ver.Img> frames = new ArrayList<>();
	private volatile String loadStatus = "Loading preview...";
	private volatile boolean loaded;
	private int srcW = 1920, srcH = 1080;
	private double t;
	private boolean playing;
	private long lastNanos = System.nanoTime();
	private int selectedCaption = -1;
	private boolean typing;
	private boolean exportVerticalFrames;
	private volatile String exportStatus = "";
	private volatile boolean exporting;
	private int tlX0, tlX1, tlY;
	private int dragHandle; // 1 in, 2 out, 3 playhead
	// Saturn posting metadata (1.3.0)
	private String postCaption = "";
	private String postTitle = "";
	private String postCategory = "highlights";
	private int typingField; // 0 none, 1 caption, 2 title
	private int sideScroll, sideContent, sideX, sideY, sideH, sideWi;

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (mx >= sideX && mx < sideX + sideWi && my >= sideY && my < sideY + sideH) {
			sideScroll = Math.max(0, sideScroll - (int) Math.round(sy * 18));
			return true;
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}
	private float @Nullable [] wave;
	private volatile String saturnStatus = "";

	public ClipEditorScreen(@Nullable Screen parent, Path file) {
		super("Clip Editor", parent);
		this.file = file;
	}

	static Path sidecar(Path f) {
		return f.resolveSibling(f.getFileName() + ".edit.json");
	}

	@Override
	protected void init() {
		if (loaded) return;
		Thread th = new Thread(this::load, "Replay Studio clip editor loader");
		th.setDaemon(true);
		th.start();
	}

	private void load() {
		try {
			Path sc = sidecar(file);
			if (Files.exists(sc)) {
				ClipEdit e = GSON.fromJson(Files.readString(sc), ClipEdit.class);
				if (e != null) edit = e;
			}
			Path cursor = file.resolveSibling(file.getFileName() + ".cursor.json");
			if (Files.exists(cursor)) {
				try {
					double[][] arr = GSON.fromJson(Files.readString(cursor), double[][].class);
					if (arr != null) edit.cursorTrack = new ArrayList<>(List.of(arr));
				} catch (Exception ignored) {
				}
			}
			String ff = Studio.ffmpeg();
			if (ff == null) {
				loadStatus = "ffmpeg not found - install it (Mac: brew install ffmpeg) to preview and export clips";
				return;
			}
			String probe = ffprobe(ff);
			double dur = 0;
			for (String line : probe.split("\n")) {
				String[] kv = line.trim().split("=");
				if (kv.length != 2) continue;
				try {
					switch (kv[0]) {
						case "width" -> srcW = Integer.parseInt(kv[1]);
						case "height" -> srcH = Integer.parseInt(kv[1]);
						case "duration" -> dur = Double.parseDouble(kv[1]);
						default -> {
						}
					}
				} catch (NumberFormatException ignored) {
				}
			}
			if (dur <= 0) dur = 10;
			edit.duration = dur;
			edit.normalize();
			Path dir = Files.createTempDirectory("replaystudio-clipedit-");
			List<String> a = List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-i", file.toString(), "-vf",
				"fps=" + (int) PREVIEW_FPS + ",scale=-2:360", "-q:v", "4", dir.resolve("p_%05d.jpg").toString());
			Process p = new ProcessBuilder(a).redirectErrorStream(true).start();
			p.getInputStream().readAllBytes();
			p.waitFor(120, TimeUnit.SECONDS);
			List<Path> ps = new ArrayList<>();
			try (Stream<Path> s = Files.list(dir)) {
				s.filter(x -> x.toString().endsWith(".jpg")).sorted().forEach(ps::add);
			}
			loadWave(ff);
			loadPostMeta();
			Minecraft.getInstance().execute(() -> {
				for (Path x : ps) {
					try (InputStream in = Files.newInputStream(x)) {
						frames.add(Ver.upload(NativeImage.read(in)));
					} catch (Exception ignored) {
					}
				}
				loaded = true;
				loadStatus = frames.isEmpty() ? "Could not decode this clip" : "";
			});
			for (Path x : ps) Files.deleteIfExists(x);
			Files.deleteIfExists(dir);
		} catch (Exception e) {
			loadStatus = "Could not load clip: " + e.getMessage();
		}
	}

	private String ffprobe(String ff) throws Exception {
		Path probe = Path.of(ff).resolveSibling(ff.endsWith(".exe") ? "ffprobe.exe" : "ffprobe");
		List<String> a;
		if (Files.isRegularFile(probe)) {
			a = List.of(probe.toString(), "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height:format=duration",
				"-of", "default=noprint_wrappers=1", file.toString());
			Process p = new ProcessBuilder(a).redirectErrorStream(true).start();
			String out = new String(p.getInputStream().readAllBytes());
			p.waitFor(20, TimeUnit.SECONDS);
			return out;
		}
		Process p = new ProcessBuilder(ff, "-hide_banner", "-i", file.toString()).redirectErrorStream(true).start();
		String out = new String(p.getInputStream().readAllBytes());
		p.waitFor(20, TimeUnit.SECONDS);
		StringBuilder b = new StringBuilder();
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("Video:.*?(\\d{2,5})x(\\d{2,5})").matcher(out);
		if (m.find()) b.append("width=").append(m.group(1)).append("\nduration=0\nheight=").append(m.group(2)).append("\n");
		java.util.regex.Matcher d = java.util.regex.Pattern.compile("Duration: (\\d+):(\\d+):([\\d.]+)").matcher(out);
		if (d.find()) {
			double sec = Integer.parseInt(d.group(1)) * 3600 + Integer.parseInt(d.group(2)) * 60 + Double.parseDouble(d.group(3));
			b.append("duration=").append(sec).append("\n");
		}
		return b.toString();
	}

	@Override
	public void tick() {
		long now = System.nanoTime();
		double dt = Math.min(0.25, (now - lastNanos) / 1e9);
		lastNanos = now;
		if (playing) {
			t += dt * edit.speed;
			if (t >= edit.out) t = edit.in;
		}
		t = Math.max(0, Math.min(edit.duration, t));
	}

	private void checkpoint() {
		undo.addLast(GSON.toJson(edit));
		while (undo.size() > 50) undo.removeFirst();
		redo.clear();
	}

	private void restore(String json) {
		List<double[]> track = edit.cursorTrack;
		ClipEdit e = GSON.fromJson(json, ClipEdit.class);
		if (e != null) {
			edit = e;
			edit.cursorTrack = track;
			edit.normalize();
			selectedCaption = -1;
		}
	}

	private void doUndo() {
		if (undo.isEmpty()) return;
		redo.addLast(GSON.toJson(edit));
		restore(undo.removeLast());
	}

	private void doRedo() {
		if (redo.isEmpty()) return;
		undo.addLast(GSON.toJson(edit));
		restore(redo.removeLast());
	}

	private void loadWave(String ff) {
		try {
			Path wav = Files.createTempFile("replaystudio-wave-", ".wav");
			Process p = new ProcessBuilder(ff, "-hide_banner", "-loglevel", "error", "-y", "-i", file.toString(), "-vn", "-ac", "1", "-ar", "8000",
				"-c:a", "pcm_s16le", wav.toString()).redirectErrorStream(true).start();
			p.getInputStream().readAllBytes();
			p.waitFor(60, TimeUnit.SECONDS);
			if (Files.exists(wav) && Files.size(wav) > 44) {
				int[] info = new int[2];
				float[] pcm = dev.glchd.replaystudio.core.AudioPcm.readWav(wav, info);
				wave = dev.glchd.replaystudio.core.AudioPcm.peaks(pcm, Math.max(1, info[0]), 600);
			}
			Files.deleteIfExists(wav);
		} catch (Exception ignored) {
		}
		if (wave == null) {
			// no muxed audio: try the game stem
			try {
				Path stem = dev.glchd.replaystudio.saturn.SaturnBridge.stemFile(file, "game");
				if (!Files.exists(stem)) stem = dev.glchd.replaystudio.saturn.SaturnBridge.stemFile(file, "svc");
				if (Files.exists(stem)) {
					int[] info = new int[2];
					float[] pcm = dev.glchd.replaystudio.core.AudioPcm.readWav(stem, info);
					wave = dev.glchd.replaystudio.core.AudioPcm.peaks(pcm, Math.max(1, info[0]), 600);
				}
			} catch (Exception ignored) {
			}
		}
	}

	private void loadPostMeta() {
		try {
			Path sc = dev.glchd.replaystudio.core.SaturnMeta.sidecarFor(file);
			if (Files.exists(sc)) {
				String j = Files.readString(sc);
				postCaption = dev.glchd.replaystudio.saturn.SaturnBridge.str(j, "caption", "");
				postTitle = dev.glchd.replaystudio.saturn.SaturnBridge.str(j, "title", "");
				postCategory = dev.glchd.replaystudio.core.SaturnMeta.category(dev.glchd.replaystudio.saturn.SaturnBridge.str(j, "category", "highlights"));
			}
		} catch (Exception ignored) {
		}
	}

	private void sendToSaturn() {
		save();
		String kind = file.startsWith(Studio.renders()) ? "render" : "clip";
		Thread th = new Thread(() -> {
			String msg = dev.glchd.replaystudio.saturn.SaturnBridge.send(file, kind, postCaption, postCategory, postTitle.isBlank() ? null : postTitle);
			saturnStatus = msg;
			Hud.toast(msg, msg.startsWith("Sent") ? Hud.GOOD : Hud.BAD);
		}, "Replay Studio Saturn handoff");
		th.setDaemon(true);
		th.start();
	}

	private void save() {
		try {
			Files.writeString(sidecar(file), GSON.toJson(edit));
		} catch (Exception ignored) {
		}
	}

	private static String fmt(double s) {
		return Studio.fmtTime(s);
	}

	private double xToT(double x) {
		return Math.max(0, Math.min(edit.duration, (x - tlX0) / Math.max(1, tlX1 - tlX0) * edit.duration));
	}

	private int tToX(double tt) {
		return tlX0 + (int) Math.round(tt / Math.max(0.001, edit.duration) * (tlX1 - tlX0));
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xFF0B0B10);
		// top bar (responsive: drops the file name, then shortens button labels, so nothing overlaps on narrow windows)
		Ui.rrb(g, 4, 2, width - 8, 18, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		int x = 8;
		button(g, x, 4, 40, 14, "Close", false, true, this::onClose, "Save the edit and go back (Esc)");
		x += 44;
		Component title = Component.literal("Clip Editor").withStyle(ChatFormatting.BOLD);
		g.text(font, title, x, 7, Ui.C_TEXT, false);
		x += font.width(title) + 8;
		boolean narrow = width < 470;
		String saturnLab = narrow ? "Saturn" : "Send to Saturn Studio";
		String postLab = narrow ? "Post" : "Post Everywhere";
		int satW = Math.max(narrow ? 44 : 114, font.width(saturnLab) + 12);
		int postW = Math.max(narrow ? 36 : 88, font.width(postLab) + 12);
		int rx = width - 8 - satW;
		button(g, rx, 4, satW, 14, saturnLab, true, true, this::sendToSaturn, "Save caption, title and category into the Saturn sidecar so Saturn's Clips Studio can post it");
		rx -= 4 + postW;
		button(g, rx, 4, postW, 14, postLab, true, true, () -> {
			save();
			Minecraft.getInstance().gui.setScreen(new PublishScreen(this, file, file.startsWith(Studio.renders()) ? "render" : "clip"));
		}, "One-click post to YouTube, Instagram, X, TikTok, Twitch, Discord, Bluesky, Reddit and webhooks");
		rx -= 4 + 54;
		button(g, rx, 4, 54, 14, "Export", true, !exporting, this::export, "Render the trimmed clip with speed, 9:16 crop and captions (E)");
		rx -= 40;
		button(g, rx, 4, 38, 14, "Redo", false, !redo.isEmpty(), this::doRedo, "Ctrl+Y");
		rx -= 40;
		button(g, rx, 4, 38, 14, "Undo", false, !undo.isEmpty(), this::doUndo, "Ctrl+Z");
		if (rx - 8 > x + 24) label(g, clipText(file.getFileName().toString(), rx - 8 - x), x, 7, Ui.C_SUB);

		// layout
		int sideW = Math.min(190, width / 3);
		int px = 6, py = 24, pw = width - sideW - 16, ph = height - 24 - 62;
		int sx = width - sideW - 4;
		Ui.rrb(g, px, py, pw, ph, 5, 0xFF050508, Ui.C_PANEL_BORDER);

		// preview
		if (!frames.isEmpty()) {
			int idx = Math.max(0, Math.min(frames.size() - 1, (int) Math.floor(t * PREVIEW_FPS)));
			Ver.Img img = frames.get(idx);
			double aspect = srcW / (double) Math.max(1, srcH);
			int dw = pw - 4, dh = (int) (dw / aspect);
			if (dh > ph - 4) {
				dh = ph - 4;
				dw = (int) (dh * aspect);
			}
			int dx = px + (pw - dw) / 2, dy = py + (ph - dh) / 2;
			Ver.draw(g, img, dx, dy, dw, dh);
			if (edit.vertical || edit.preset == 3) {
				double[] fc = edit.focusAt(t);
				int[] r = ClipEdit.cropRect(srcW, srcH, fc[0], fc[1], fc[2]);
				double kx = dw / (double) srcW, ky = dh / (double) srcH;
				int cx = dx + (int) (r[0] * kx), cy = dy + (int) (r[1] * ky), cw = (int) (r[2] * kx), ch = (int) (r[3] * ky);
				g.fill(dx, dy, dx + dw, cy, 0x99000000);
				g.fill(dx, cy + ch, dx + dw, dy + dh, 0x99000000);
				g.fill(dx, cy, cx, cy + ch, 0x99000000);
				g.fill(cx + cw, cy, dx + dw, cy + ch, 0x99000000);
				g.outline(cx, cy, cw, ch, edit.followCursor ? 0xEE5CE1E6 : 0xCCFFFFFF);
				int topSafe = cy + (int) (ch * 0.12), botSafe = cy + (int) (ch * 0.78);
				g.fill(cx + 1, topSafe, cx + cw - 1, topSafe + 1, 0x55FFCC44);
				g.fill(cx + 1, botSafe, cx + cw - 1, botSafe + 1, 0x55FFCC44);
				Hit cropHit = hit(dx, dy, dw, dh);
				if (cropHit != null) {
					cropHit.tip = "Click to move the 9:16 crop here (follow cursor off)";
					final int fdx = dx, fdy = dy, fdw = dw, fdh = dh;
					cropHit.left = () -> {
						checkpoint();
						edit.followCursor = false;
						edit.cropX = ClipEdit.clamp((mouseX - fdx) / (double) fdw, 0, 1);
						edit.cropY = ClipEdit.clamp((mouseY - fdy) / (double) fdh, 0, 1);
					};
					cropHit.drag = (mx, my) -> {
						edit.cropX = ClipEdit.clamp((mx - fdx) / (double) fdw, 0, 1);
						edit.cropY = ClipEdit.clamp((my - fdy) / (double) fdh, 0, 1);
					};
				}
			}
			// captions overlay
			for (ClipEdit.Caption c : edit.captions) {
				if (!c.activeAt(t) || c.text.isBlank()) continue;
				String txt = clipText(c.text, dw - 12);
				int tw = font.width(txt);
				int tx = dx + (dw - tw) / 2;
				int ty = switch (c.position) {
					case 0 -> dy + (int) (dh * 0.12);
					case 1 -> dy + dh / 2 - 4;
					default -> dy + (int) (dh * 0.76) - 8;
				};
				Ui.rr(g, tx - 3, ty - 2, tw + 6, 12, 3, 0xAA000000);
				g.text(font, txt, tx, ty, 0xFF000000 | ClipEdit.COLORS[c.color], true);
			}
		} else {
			centered(g, loadStatus.isEmpty() ? "Loading preview..." : loadStatus, px + pw / 2, py + ph / 2 - 4, Ui.C_SUB);
		}

		// side panel (scrollable + clipped so nothing bleeds into the timeline on short windows)
		Ui.rrb(g, sx, py, sideW, ph, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		sideX = sx;
		sideY = py;
		sideH = ph;
		sideWi = sideW;
		int sideView = Math.max(20, ph - 8);
		sideScroll = Math.max(0, Math.min(sideScroll, Math.max(0, sideContent - sideView)));
		g.enableScissor(sx + 1, py + 1, sx + sideW - 1, py + ph - 1);
		clip(sx + 1, py + 1, sx + sideW - 1, py + ph - 1);
		int y = py + 6 - sideScroll, w = sideW - 16, lx = sx + 6;
		int sideTop = y;
		header(g, lx, y, w, "Trim");
		y += 13;
		label(g, "In " + fmt(edit.in) + "   Out " + fmt(edit.out), lx, y, Ui.C_SUB);
		y += 11;
		int hw = (w - 4) / 2;
		button(g, lx, y, hw, 14, "Set In (I)", false, true, () -> { checkpoint(); edit.in = Math.min(t, edit.out - 0.05); edit.normalize(); }, null);
		button(g, lx + hw + 4, y, hw, 14, "Set Out (O)", false, true, () -> { checkpoint(); edit.out = Math.max(t, edit.in + 0.05); edit.normalize(); }, null);
		y += 18;
		header(g, lx, y, w, "Speed");
		y += 13;
		int bw = (w - 6) / 4;
		for (int i = 0; i < ClipEdit.SPEEDS.length; i++) {
			final double sp = ClipEdit.SPEEDS[i];
			String lab = (sp == Math.floor(sp) ? String.format(Locale.ROOT, "%.0f", sp) : String.format(Locale.ROOT, "%s", sp)) + "x";
			button(g, lx + (i % 4) * (bw + 2), y + (i / 4) * 16, bw, 14, lab, Math.abs(edit.speed - sp) < 1e-6, true, () -> { checkpoint(); edit.speed = sp; }, null);
		}
		y += 34;
		header(g, lx, y, w, "Shorts 9:16");
		y += 13;
		toggle(g, lx, y, w, "Vertical 9:16 crop", edit.vertical, () -> { checkpoint(); edit.vertical = !edit.vertical; }, "Crop the clip to a vertical 9:16 frame.");
		y += 16;
		boolean hasCursor = edit.cursorTrack != null && !edit.cursorTrack.isEmpty();
		toggle(g, lx, y, w, "Follow cursor / mouse", edit.followCursor, () -> {
			checkpoint();
			edit.followCursor = !edit.followCursor;
			if (edit.followCursor) edit.vertical = true;
		}, hasCursor ? "Pan the 9:16 crop to follow the recorded mouse cursor." : "This clip has no recorded cursor track; click the preview to pan instead.");
		y += 16;
		slider(g, lx, y, w, "Zoom", 1, 4, 0.1, edit.zoom, String.format(Locale.ROOT, "%.1fx", edit.zoom), v -> edit.zoom = v, null);
		y += 24;
		label(g, "Click/drag the preview to pan", lx, y, Ui.C_SUB);
		y += 14;
		header(g, lx, y, w, "Text captions");
		y += 13;
		button(g, lx, y, w, 14, "+ Add caption here", false, true, () -> {
			checkpoint();
			edit.captions.add(new ClipEdit.Caption("Your text", t, Math.min(edit.duration, t + 3), 2, 0));
			edit.normalize();
			selectedCaption = edit.captions.size() - 1;
			typing = true;
		}, "Adds a 3-second caption starting at the playhead, then type its text.");
		y += 17;
		if (selectedCaption >= 0 && selectedCaption < edit.captions.size()) {
			ClipEdit.Caption c = edit.captions.get(selectedCaption);
			Ui.rrb(g, lx, y, w, 14, 5, 0xFF10131C, typing ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			label(g, clipText((typing ? "> " : "") + c.text + (typing ? "_" : ""), w - 6), lx + 3, y + 3, Ui.C_TEXT);
			Hit th = hit(lx, y, w, 14);
			if (th != null) th.left = () -> typing = true;
			y += 17;
			int cw3 = (w - 4) / 3;
			button(g, lx, y, cw3, 14, "Start", false, true, () -> { checkpoint(); c.start = t; edit.normalize(); selectedCaption = edit.captions.indexOf(c); }, "Caption starts at playhead");
			button(g, lx + cw3 + 2, y, cw3, 14, "End", false, true, () -> { checkpoint(); c.end = t; edit.normalize(); selectedCaption = edit.captions.indexOf(c); }, "Caption ends at playhead");
			String[] pos = {"Top", "Mid", "Bot"};
			button(g, lx + (cw3 + 2) * 2, y, cw3, 14, pos[c.position], false, true, () -> { checkpoint(); c.position = (c.position + 1) % 3; }, "Caption position");
			y += 17;
			int ccw = (w - 10) / 6;
			for (int i = 0; i < 6; i++) {
				final int ci = i;
				button(g, lx + i * (ccw + 2), y, ccw, 12, "", c.color == i, true, () -> { checkpoint(); c.color = ci; }, ClipEdit.COLOR_NAMES[i]);
				g.fill(lx + i * (ccw + 2) + 3, y + 3, lx + i * (ccw + 2) + ccw - 3, y + 9, 0xFF000000 | ClipEdit.COLORS[i]);
			}
			y += 15;
			button(g, lx, y, w, 14, "Delete caption", false, true, () -> { checkpoint(); edit.captions.remove(c); selectedCaption = -1; typing = false; }, null);
			y += 17;
		}
		for (int i = 0; i < edit.captions.size(); i++) {
			final int ci = i;
			ClipEdit.Caption c = edit.captions.get(i);
			if (ci == selectedCaption) continue;
			button(g, lx, y, w, 12, clipText(c.text + "  " + fmt(c.start) + "-" + fmt(c.end), w - 6), false, true, () -> { selectedCaption = ci; typing = false; }, null);
			y += 14;
		}

		{
			header(g, lx, y, w, "Post to Saturn");
			y += 13;
			field(g, lx, y, w, postTitle, "Title", typingField == 2, () -> typingField = 2);
			y += 17;
			field(g, lx, y, w, postCaption, "Caption", typingField == 1, () -> typingField = 1);
			y += 17;
			String[] cats = dev.glchd.replaystudio.core.SaturnMeta.CATEGORIES;
			int cbw = (w - 2 * 3) / 3;
			for (int i = 0; i < cats.length; i++) {
				final String cc = cats[i];
				String lab = Character.toUpperCase(cc.charAt(0)) + cc.substring(1);
				button(g, lx + (i % 3) * (cbw + 3), y + (i / 3) * 16, cbw, 14, lab, postCategory.equals(cc), true, () -> postCategory = cc, "Category: " + cc);
			}
			y += 34;
			if (!saturnStatus.isEmpty()) label(g, clipText(saturnStatus, w), lx, y, Ui.C_GOOD);
		}

		sideContent = (y + sideScroll) - sideTop + 4;
		g.disableScissor();
		clip(0, 0, width, height);
		if (sideContent > sideView) {
			int trackH = ph - 6;
			int knobH = Math.max(12, trackH * sideView / sideContent);
			int knobY = py + 3 + (trackH - knobH) * sideScroll / Math.max(1, sideContent - sideView);
			Ui.rr(g, sx + sideW - 5, py + 3, 3, trackH, 1, Ui.C_TRACK);
			Ui.rr(g, sx + sideW - 5, knobY, 3, knobH, 1, Ui.C_ACCENT);
		}

		// bottom timeline
		int by = height - 58;
		Ui.rrb(g, 4, by, width - 8, 54, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		tlX0 = 12;
		tlX1 = width - 12;
		tlY = by + 6;
		Ui.rr(g, tlX0, tlY, tlX1 - tlX0, 16, 4, 0xFF15151D);
		int ix = tToX(edit.in), ox = tToX(edit.out);
		// trimmed-away parts: dim rounded caps
		if (ix - tlX0 > 1) Ui.rr(g, tlX0, tlY, ix - tlX0, 16, 4, 0x99000000);
		if (tlX1 - ox > 1) Ui.rr(g, ox, tlY, tlX1 - ox, 16, 4, 0x99000000);
		float[] wv = wave;
		if (wv != null && wv.length > 0) {
			int mid = tlY + 8;
			for (int wx = tlX0 + 1; wx < tlX1 - 1; wx++) {
				int bi = (int) ((long) (wx - tlX0) * wv.length / Math.max(1, tlX1 - tlX0));
				float pk = wv[Math.max(0, Math.min(wv.length - 1, bi))];
				int hh = Math.max(1, Math.round(pk * 7));
				boolean inside = wx >= ix && wx <= ox;
				g.fill(wx, mid - hh, wx + 1, mid + hh, inside ? 0xCC7FB2FF : 0x554F6F9F);
			}
		} else {
			label(g, "no audio track", tlX0 + 6, tlY + 4, 0xFF55556A);
		}
		// selected range: soft rounded selection pill outline
		if (ox - ix >= 2) {
			Ui.rr(g, ix, tlY, ox - ix, 16, 3, 0x337DDC9A);
			g.fill(ix + 2, tlY, ox - 2, tlY + 1, 0xCC7DDC9A);
			g.fill(ix + 2, tlY + 15, ox - 2, tlY + 16, 0xCC7DDC9A);
		}
		// trim handles with grips; hovered / dragged handle grows and brightens
		boolean hovIn = Math.abs(mouseX - ix) <= 6 && mouseY >= tlY - 4 && mouseY <= tlY + 20;
		boolean hovOut = !hovIn && Math.abs(mouseX - ox) <= 6 && mouseY >= tlY - 4 && mouseY <= tlY + 20;
		boolean actIn = hovIn || (dragging != null && dragHandle == 1);
		boolean actOut = hovOut || (dragging != null && dragHandle == 2);
		int gi = actIn ? 8 : 6, go = actOut ? 8 : 6;
		Ui.rr(g, ix - gi / 2, tlY - 2, gi, 22, gi / 2, 0x40000000);
		Ui.rr(g, ox - go / 2 - 1, tlY - 2, go, 22, go / 2, 0x40000000);
		Ui.rr(g, ix - gi / 2 + 1, tlY - 3, gi, 22, gi / 2, actIn ? 0xFFB6F5C8 : Ui.C_GOOD);
		Ui.rr(g, ox - go / 2 - 1, tlY - 3, go, 22, go / 2, actOut ? 0xFFFFA3A3 : Ui.C_BAD);
		g.fill(ix - 1, tlY + 2, ix + 1, tlY + 4, 0xFF0B2A16);
		g.fill(ix - 1, tlY + 7, ix + 1, tlY + 9, 0xFF0B2A16);
		g.fill(ix - 1, tlY + 12, ix + 1, tlY + 14, 0xFF0B2A16);
		g.fill(ox - 1, tlY + 2, ox + 1, tlY + 4, 0xFF2A0B0B);
		g.fill(ox - 1, tlY + 7, ox + 1, tlY + 9, 0xFF2A0B0B);
		g.fill(ox - 1, tlY + 12, ox + 1, tlY + 14, 0xFF2A0B0B);
		if (actIn) label(g, "In " + fmt(edit.in), Math.max(tlX0, ix - 4), tlY - 12, Ui.C_GOOD);
		if (actOut) {
			String ol = "Out " + fmt(edit.out);
			label(g, ol, Math.min(tlX1 - font.width(ol), ox - font.width(ol) + 4), tlY - 12, Ui.C_BAD);
		}
		for (ClipEdit.Caption c : edit.captions) {
			int cs = tToX(c.start), ce = Math.max(cs + 2, tToX(c.end));
			Ui.rr(g, cs, tlY + 12, ce - cs, 3, 1, 0xFF000000 | ClipEdit.COLORS[c.color]);
		}
		int hx = tToX(t);
		g.fill(hx + 1, tlY - 1, hx + 2, tlY + 17, 0x55000000);
		g.fill(hx, tlY - 1, hx + 1, tlY + 17, 0xFFFFFFFF);
		// playhead head: small rounded knob
		Ui.rr(g, hx - 3, tlY - 6, 7, 6, 3, 0xFFFFFFFF);
		Ui.rr(g, hx - 1, tlY - 4, 3, 2, 1, Ui.C_ACCENT);
		Hit tl = hit(tlX0, tlY - 2, tlX1 - tlX0, 20);
		if (tl != null) {
			tl.tip = "Drag to scrub. Drag the green/red handles to trim.";
			tl.left = () -> {
				double tt = xToT(mouseX);
				if (Math.abs(mouseX - ix) <= 5) dragHandle = 1;
				else if (Math.abs(mouseX - ox) <= 5) dragHandle = 2;
				else dragHandle = 3;
				if (dragHandle != 3) checkpoint();
				scrub(tt);
			};
			tl.drag = (mx, my) -> scrub(xToT(mx));
		}
		int cx0 = 12, cy0 = by + 30;
		button(g, cx0, cy0, 22, 15, "|<", false, true, () -> t = edit.in, "Jump to In (Home)");
		cx0 += 24;
		button(g, cx0, cy0, 36, 15, playing ? "Pause" : "Play", playing, true, () -> { if (!playing && t >= edit.out - 0.01) t = edit.in; playing = !playing; }, "Play / pause (Space)");
		cx0 += 38;
		button(g, cx0, cy0, 22, 15, ">|", false, true, () -> t = edit.out, "Jump to Out (End)");
		cx0 += 28;
		String info = fmt(t) + " / " + fmt(edit.duration) + "   out " + fmt(edit.outputLength()) + " at " + String.format(Locale.ROOT, "%.2fx", edit.speed);
		label(g, info, cx0, cy0 + 4, Ui.C_TEXT);
		// audio stem cues: which separate stems this clip has (Game / Voice chat / Mic)
		int stx = width - 12;
		String[] stemIds = {"mic", "svc", "game"};
		String[] stemLabs = {"Mic", "Voice", "Game"};
		int[] stemCols = {0xFFFFB86B, 0xFF7DDC9A, 0xFF7FB2FF};
		for (int i = 0; i < 3; i++) {
			boolean has = Files.exists(dev.glchd.replaystudio.saturn.SaturnBridge.stemFile(file, stemIds[i]));
			int pw2 = font.width(stemLabs[i]) + 12;
			stx -= pw2;
			if (stx < cx0 + font.width(info) + 8) break;
			Ui.pill(g, stx, cy0 + 1, pw2 - 3, 13, has ? 0xFF1B2230 : 0xFF14141B, has ? Ui.alpha(stemCols[i], 0.55f) : 0xFF262633);
			Ui.rr(g, stx + 3, cy0 + 5, 4, 4, 2, has ? stemCols[i] : 0xFF44445A);
			label(g, stemLabs[i], stx + 9, cy0 + 4, has ? Ui.C_TEXT : 0xFF5A5A6E);
			stx -= 3;
		}
		if (!exportStatus.isEmpty()) {
			label(g, clipText(exportStatus, width - 24), 12, by - 11, exporting ? Ui.C_WARN : Ui.C_GOOD);
		}
	}

	private void field(GuiGraphicsExtractor g, int fx, int y, int w, String value, String hint, boolean active, Runnable focus) {
		Ui.rrb(g, fx, y, w, 15, 5, 0xFF10131C, active ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		boolean empty = value.isEmpty();
		String shown = empty && !active ? hint : value + (active && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		label(g, clipText(shown, w - 8), fx + 4, y + 4, empty && !active ? Ui.C_SUB : Ui.C_TEXT);
		Hit h = hit(fx, y, w, 15);
		if (h != null) h.left = focus;
	}

	private void scrub(double tt) {
		playing = false;
		if (dragHandle == 1) {
			edit.in = Math.min(tt, edit.out - 0.05);
			edit.normalize();
			t = edit.in;
		} else if (dragHandle == 2) {
			edit.out = Math.max(tt, edit.in + 0.05);
			edit.normalize();
			t = edit.out;
		} else {
			t = tt;
		}
	}

	private void export() {
		if (exporting) return;
		String ff = Studio.ffmpeg();
		edit.normalize();
		save();
		exporting = true;
		exportStatus = "Exporting...";
		ClipEdit e = GSON.fromJson(GSON.toJson(edit), ClipEdit.class);
		e.cursorTrack = edit.cursorTrack;
		Thread th = new Thread(() -> {
			try {
				String base = file.getFileName().toString().replaceAll("\\.(mp4|mov)$", "") + "_edit" + (e.vertical || e.preset == 3 ? "_9x16" : "");
				if (ff == null) {
					Path dir = Studio.unique(Studio.renders(), base + "_png", "");
					Files.createDirectories(dir);
					exportStatus = "ffmpeg not found - nothing exported";
					return;
				}
				Path out = Studio.unique(Studio.renders(), base, ".mp4");
				String graph = e.filterGraph(srcW, srcH, ClipEdit.findFont());
				List<String> a = List.of(ff, "-hide_banner", "-loglevel", "error", "-y", "-i", file.toString(), "-vf", graph, "-map", "0:v:0", "-map", "0:a?",
					"-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p", "-c:a", "aac", "-movflags", "+faststart");
				a = new ArrayList<>(a);
				a.addAll(List.of("-af", String.format(Locale.ROOT, "atrim=start=%.4f:end=%.4f,asetpts=PTS-STARTPTS,atempo=%.3f", e.in, e.out, e.speed)));
				a.add(out.toString());
				Process p = new ProcessBuilder(a).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(Studio.ffmpegLog())).start();
				p.waitFor(30, TimeUnit.MINUTES);
				if (p.exitValue() == 0 && Files.exists(out)) {
					exportStatus = "Exported: " + out.getFileName() + " (renders folder)";
					Hud.toast("Clip exported: " + out.getFileName(), Hud.GOOD);
				} else {
					exportStatus = "Export failed - see replaystudio/ffmpeg.log";
				}
			} catch (Exception ex) {
				exportStatus = "Export failed: " + ex.getMessage();
			} finally {
				exporting = false;
			}
		}, "Replay Studio clip export");
		th.setDaemon(true);
		th.start();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (typingField != 0) {
			if (k == InputConstants.KEY_ESCAPE || k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER || k == InputConstants.KEY_TAB) typingField = 0;
			else if (k == InputConstants.KEY_BACKSPACE) {
				if (typingField == 1 && !postCaption.isEmpty()) postCaption = postCaption.substring(0, postCaption.length() - 1);
				if (typingField == 2 && !postTitle.isEmpty()) postTitle = postTitle.substring(0, postTitle.length() - 1);
			}
			return true;
		}
		if (typing && selectedCaption >= 0 && selectedCaption < edit.captions.size()) {
			ClipEdit.Caption c = edit.captions.get(selectedCaption);
			if (k == InputConstants.KEY_ESCAPE || k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) typing = false;
			else if (k == InputConstants.KEY_BACKSPACE && !c.text.isEmpty()) c.text = c.text.substring(0, c.text.length() - 1);
			return true;
		}
		boolean ctrl = event.hasControlDown();
		boolean shift = event.hasShiftDown();
		if (k == InputConstants.KEY_ESCAPE) onClose();
		else if (k == InputConstants.KEY_SPACE) playing = !playing;
		else if (k == InputConstants.KEY_LEFT) { t -= shift ? 0.05 : 1; playing = false; }
		else if (k == InputConstants.KEY_RIGHT) { t += shift ? 0.05 : 1; playing = false; }
		else if (k == InputConstants.KEY_COMMA) { t -= 1 / PREVIEW_FPS; playing = false; }
		else if (k == InputConstants.KEY_PERIOD) { t += 1 / PREVIEW_FPS; playing = false; }
		else if (k == InputConstants.KEY_HOME) t = edit.in;
		else if (k == InputConstants.KEY_END) t = edit.out;
		else if (k == InputConstants.KEY_I) { checkpoint(); edit.in = Math.min(t, edit.out - 0.05); edit.normalize(); }
		else if (k == InputConstants.KEY_O) { checkpoint(); edit.out = Math.max(t, edit.in + 0.05); edit.normalize(); }
		else if (k == InputConstants.KEY_V) { checkpoint(); edit.vertical = !edit.vertical; }
		else if (k == InputConstants.KEY_E) export();
		else if (k == InputConstants.KEY_Z && ctrl) { if (shift) doRedo(); else doUndo(); }
		else if (k == InputConstants.KEY_Y && ctrl) doRedo();
		else if (k == InputConstants.KEY_DELETE && selectedCaption >= 0 && selectedCaption < edit.captions.size()) { checkpoint(); edit.captions.remove(selectedCaption); selectedCaption = -1; }
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (typingField != 0) {
			int cp = event.codepoint();
			if (cp >= 32) {
				String add = new String(Character.toChars(cp));
				if (typingField == 1 && postCaption.length() < 200) postCaption += add;
				if (typingField == 2 && postTitle.length() < 80) postTitle += add;
			}
			return true;
		}
		if (typing && selectedCaption >= 0 && selectedCaption < edit.captions.size()) {
			ClipEdit.Caption c = edit.captions.get(selectedCaption);
			int cp = event.codepoint();
			if (cp >= 32 && c.text.length() < 60) c.text += (char) cp;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		save();
		for (Ver.Img i : frames) Ver.release(i);
		frames.clear();
		loaded = false;
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
