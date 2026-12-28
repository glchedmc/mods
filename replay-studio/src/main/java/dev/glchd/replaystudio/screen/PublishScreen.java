package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.core.MusicLibrary;
import dev.glchd.replaystudio.core.MusicMix;
import dev.glchd.replaystudio.core.SaturnMeta;
import dev.glchd.replaystudio.saturn.SaturnBridge;
import dev.glchd.replaystudio.social.Accounts;
import dev.glchd.replaystudio.social.Categories;
import dev.glchd.replaystudio.social.Post;
import dev.glchd.replaystudio.social.UploadQueue;
import dev.glchd.replaystudio.ui.Ui;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Quick Publish / Post Everywhere: title, caption, one-click category chips, platform pills, privacy, music track picker
 * and mixer, live per-platform upload status, Post to All Selected and Send to Saturn Studio.
 */
public class PublishScreen extends Panel {
	private final Path media;
	private final String kind;
	private String title = "", caption = "", category = "highlights", tags = "";
	private String privacy = "public";
	private String subreddit = "";
	private String customCat = "";
	private final Map<String, Boolean> selected = new LinkedHashMap<>();
	private int typing; // 1 title, 2 caption, 3 tags, 4 subreddit, 5 music search, 6 custom category
	private String musicSearch = "";
	private List<MusicLibrary.Track> tracks = new ArrayList<>();
	private int musicIndex = -1, musicScroll;
	private final MusicMix.Choice mix = new MusicMix.Choice();
	private @Nullable Clip preview;
	private String saturnStatus = "";
	private int scroll;
	private int bodyScroll, bodyContent, bodyTop, bodyBottom;
	private int musicListX, musicListY, musicListW, musicListH;
	private boolean vertical;

	public PublishScreen(@Nullable Screen parent, Path media, String kind) {
		super("Post Everywhere", parent);
		this.media = media;
		this.kind = kind;
		loadMeta();
		for (String p : Accounts.PLATFORMS) selected.put(p, false);
		applyCategoryDefaults();
	}

	private void loadMeta() {
		try {
			Path sc = SaturnMeta.sidecarFor(media);
			if (Files.exists(sc)) {
				String j = Files.readString(sc);
				caption = SaturnBridge.str(j, "caption", "");
				title = SaturnBridge.str(j, "title", "");
				category = Categories.id(SaturnBridge.str(j, "category", "highlights"));
				vertical = j.contains("\"aspect\": \"9:16\"");
				var m = java.util.regex.Pattern.compile("\"duration\":\\s*([0-9.]+)").matcher(j);
				if (m.find()) duration = Double.parseDouble(m.group(1));
				var pv = java.util.regex.Pattern.compile("\"label\":\\s*\"([^\"]*)\"").matcher(j);
				if (pv.find()) pov = pv.group(1);
				var tg = java.util.regex.Pattern.compile("\"tags\":\\s*\\[([^\\]]*)\\]").matcher(j);
				if (tg.find()) {
					List<String> t = new ArrayList<>();
					for (String s : tg.group(1).split(",")) {
						s = s.trim().replace("\"", "");
						if (!s.isEmpty()) t.add(s);
					}
					tags = String.join(", ", t);
				}
			}
		} catch (Exception ignored) {
		}
		if (title.isBlank()) title = media.getFileName().toString().replaceAll("\\.[^.]+$", "").replace('_', ' ');
		subreddit = Accounts.s("reddit", "subreddit");
	}

	private double duration;
	private String pov = "";

	private void applyCategoryDefaults() {
		Map<String, Boolean> remembered = Accounts.categoryPlatforms(category);
		List<String> defs = remembered.isEmpty() ? Categories.get(category).platforms : new ArrayList<>(remembered.keySet());
		for (String p : Accounts.PLATFORMS) selected.put(p, defs.contains(p) && Accounts.connected(p));
		if (category.equals("shorts")) vertical = true;
	}

	@Override
	protected void init() {
		tracks = MusicLibrary.scan(Studio.root().resolve("music"));
	}

	private Post buildPost() {
		Post p = new Post();
		p.media = media;
		p.kind = kind;
		p.title = title;
		p.caption = caption;
		p.category = category;
		for (String t : tags.split(",")) if (!t.trim().isEmpty()) p.tags.add(t.trim());
		p.pov = pov;
		p.vertical = vertical;
		p.duration = duration;
		p.privacy = privacy;
		p.subreddit = subreddit;
		return p;
	}

	private List<String> chosen() {
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, Boolean> e : selected.entrySet()) if (e.getValue()) out.add(e.getKey());
		return out;
	}

	private void postAll() {
		List<String> c = chosen();
		if (c.isEmpty()) {
			Hud.toast("Pick at least one connected platform", Hud.WARN);
			return;
		}
		saveMeta();
		Accounts.saveCategoryPlatforms(category, c);
		MusicMix.Choice mc = new MusicMix.Choice();
		mc.music = mix.music;
		mc.musicVolume = mix.musicVolume;
		mc.offsetSec = mix.offsetSec;
		mc.gameVolume = mix.gameVolume;
		mc.voiceVolume = mix.voiceVolume;
		mc.micVolume = mix.micVolume;
		UploadQueue.submit(buildPost(), c, mc);
		Hud.toast("Posting to " + c.size() + (c.size() == 1 ? " platform..." : " platforms..."), Hud.INFO);
	}

	private void saveMeta() {
		stopPreview();
		Thread th = new Thread(() -> {
			saturnStatus = SaturnBridge.send(media, kind, caption, category, title.isBlank() ? null : title);
			if (mix.music != null) writeMusic();
		}, "Replay Studio publish metadata");
		th.setDaemon(true);
		th.start();
	}

	private void writeMusic() {
		try {
			Path sc = SaturnMeta.sidecarFor(media);
			if (!Files.exists(sc)) return;
			String j = Files.readString(sc);
			j = j.replaceAll(",\\n  \"music\": \\{[^}]*\\}", "");
			String block = ",\n  \"music\": {\n    \"file\": \"" + SaturnMeta.escape(mix.music.getFileName().toString()) + "\",\n    \"volume\": "
				+ String.format(Locale.ROOT, "%.2f", mix.musicVolume) + ",\n    \"offsetSec\": " + String.format(Locale.ROOT, "%.2f", mix.offsetSec) + "\n  }";
			int end = j.lastIndexOf('}');
			j = j.substring(0, end).stripTrailing() + block + "\n}\n";
			Files.writeString(sc, j);
		} catch (Exception ignored) {
		}
	}

	private void sendToSaturn() {
		saveMeta();
		Hud.toast("Sending to Saturn Studio...", Hud.INFO);
	}

	// ------------------------------------------------------------------ music preview
	private void togglePreview() {
		if (preview != null) {
			stopPreview();
			return;
		}
		if (musicIndex < 0) return;
		Path src = tracks.get(musicIndex).path();
		Thread th = new Thread(() -> {
			try {
				Path wav = src;
				Path tmp = null;
				if (!src.toString().toLowerCase(Locale.ROOT).endsWith(".wav")) {
					String ff = Studio.ffmpeg();
					if (ff == null) {
						Hud.toast("Preview of this format needs ffmpeg", Hud.WARN);
						return;
					}
					tmp = Files.createTempFile("rs-preview-", ".wav");
					new ProcessBuilder(ff, "-hide_banner", "-loglevel", "error", "-y", "-ss", String.format(Locale.ROOT, "%.2f", mix.offsetSec), "-i", src.toString(),
						"-t", "30", "-ac", "2", "-ar", "44100", tmp.toString()).redirectErrorStream(true).start().waitFor();
					wav = tmp;
				}
				try (AudioInputStream in = AudioSystem.getAudioInputStream(wav.toFile())) {
					Clip c = AudioSystem.getClip();
					c.open(in);
					if (tmp == null) c.setMicrosecondPosition((long) (mix.offsetSec * 1_000_000));
					if (c.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
						FloatControl g = (FloatControl) c.getControl(FloatControl.Type.MASTER_GAIN);
						float db = (float) (20 * Math.log10(Math.max(0.001, mix.musicVolume)));
						g.setValue(Math.max(g.getMinimum(), Math.min(g.getMaximum(), db)));
					}
					c.start();
					preview = c;
				}
				if (tmp != null) tmp.toFile().deleteOnExit();
			} catch (Exception e) {
				Hud.toast("Can't preview: " + e.getMessage(), Hud.WARN);
			}
		}, "Replay Studio music preview");
		th.setDaemon(true);
		th.start();
	}

	private void stopPreview() {
		Clip c = preview;
		preview = null;
		if (c != null) {
			c.stop();
			c.close();
		}
	}

	// ------------------------------------------------------------------ drawing
	private void field(GuiGraphicsExtractor g, int x, int y, int w, String value, String hint, int id) {
		Ui.rrb(g, x, y, w, 15, 5, 0xFF10131C, typing == id ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		boolean empty = value.isEmpty();
		String shown = empty && typing != id ? hint : value + (typing == id && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		label(g, clipText(shown, w - 8), x + 4, y + 4, empty && typing != id ? Ui.C_SUB : Ui.C_TEXT);
		Hit h = hit(x, y, w, 15);
		if (h != null) h.left = () -> typing = id;
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xE0060609);
		int pw = Math.min(width - 12, 600), ph = Math.min(height - 8, 350);
		int px = (width - pw) / 2, py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		g.text(font, Component.literal("Post Everywhere").withStyle(ChatFormatting.BOLD), px + 12, py + 8, Ui.C_TEXT, false);
		label(g, clipText((kind.equals("photo") ? "Photo  " : "Clip  ") + media.getFileName(), pw - 260), px + 100, py + 8, Ui.C_SUB);
		button(g, px + pw - 92, py + 5, 68, 14, "Accounts", false, true, () -> Minecraft.getInstance().gui.setScreen(new AccountsScreen(this)),
			"Connect or manage Discord, YouTube, X, Instagram, TikTok, Twitch, Bluesky, Reddit and webhooks");
		button(g, px + pw - 20, py + 5, 14, 14, "x", false, true, this::onClose, "Close (Esc)");

		int top = py + 24, bottom = py + ph - 26;
		bodyTop = top;
		bodyBottom = bottom;
		bodyScroll = Math.max(0, Math.min(bodyScroll, Math.max(0, bodyContent - (bottom - top))));
		g.enableScissor(px + 1, top - 2, px + pw - 1, bottom);
		clip(px + 1, top - 2, px + pw - 1, bottom);
		int colW = (pw - 30) / 2;
		int lx = px + 10, rx = lx + colW + 10;

		// left column: text + categories + platforms
		int y = top - bodyScroll;
		int leftTop = y;
		header(g, lx, y, colW, "Title");
		y += 11;
		field(g, lx, y, colW, title, "Title", 1);
		y += 19;
		header(g, lx, y, colW, "Caption");
		y += 11;
		field(g, lx, y, colW, caption, "Write a caption...", 2);
		y += 17;
		label(g, clipText("+ " + String.join(" ", Categories.hashtags(category)), colW), lx + 2, y, Ui.C_SUB);
		y += 12;
		header(g, lx, y, colW, "Category");
		y += 11;
		List<Categories.Preset> cats = Categories.all();
		int cx = lx, cy = y;
		for (Categories.Preset c : cats) {
			int cw = font.width(c.label) + 10;
			if (cx + cw > lx + colW) {
				cx = lx;
				cy += 16;
			}
			final String id = c.id;
			button(g, cx, cy, cw, 14, c.label, category.equals(id), true, () -> {
				category = id;
				applyCategoryDefaults();
			}, "Hashtags " + String.join(" ", c.hashtags) + "  •  YouTube: " + Categories.youtubeName(c.youtubeId));
			cx += cw + 3;
		}
		int addW = font.width("+ Custom") + 10;
		if (cx + addW > lx + colW) {
			cx = lx;
			cy += 16;
		}
		button(g, cx, cy, addW, 14, "+ Custom", typing == 6, true, () -> typing = 6, "Type a new category name, then press Enter");
		y = cy + 17;
		if (typing == 6) {
			field(g, lx, y, colW - 44, customCat, "New category", 6);
			button(g, lx + colW - 42, y, 42, 15, "Add", true, !customCat.isBlank(), this::addCustom, null);
			y += 18;
		}
		header(g, lx, y, colW, "Tags");
		y += 11;
		field(g, lx, y, colW, tags, "smp, clutch, ...", 3);
		y += 19;
		header(g, lx, y, colW, "Platforms");
		y += 11;
		int cols = 3, bw = (colW - (cols - 1) * 3) / cols;
		for (int i = 0; i < Accounts.PLATFORMS.length; i++) {
			final String p = Accounts.PLATFORMS[i];
			boolean conn = Accounts.connected(p);
			String lab = (selected.get(p) ? "✓ " : "") + Accounts.LABELS[i];
			int bx = lx + (i % cols) * (bw + 3), byy = y + (i / cols) * 17;
			button(g, bx, byy, bw, 15, lab, selected.get(p), true, () -> {
				if (!conn) {
					Minecraft.getInstance().gui.setScreen(new AccountsScreen(this, p));
					return;
				}
				selected.put(p, !selected.get(p));
			}, conn ? "Connected. Click to toggle." : "Not connected. Click to set up " + Accounts.LABELS[i]);
			// connection status badge: green dot = connected, amber ring = not connected
			if (conn) Ui.rr(g, bx + bw - 7, byy + 3, 4, 4, 2, Ui.C_GOOD);
			else {
				Ui.rr(g, bx + bw - 8, byy + 2, 6, 6, 3, Ui.C_WARN);
				Ui.rr(g, bx + bw - 7, byy + 3, 4, 4, 2, 0xFF1E1E2A);
			}
		}
		y += 17 * ((Accounts.PLATFORMS.length + cols - 1) / cols) + 3;
		int hw = (colW - 3) / 2;
		String[] pv = {"public", "unlisted", "private"};
		int pw3 = (hw - 4) / 3;
		for (int i = 0; i < 3; i++) {
			final String v = pv[i];
			String pl = v.substring(0, 1).toUpperCase() + v.substring(1);
			if (font.width(pl) > pw3 - 4) pl = pl.substring(0, 3);
			button(g, lx + i * (pw3 + 2), y, pw3, 14, pl, privacy.equals(v), true, () -> privacy = v, "Privacy: " + v);
		}
		field(g, lx + hw + 3, y, hw, subreddit, "subreddit", 4);
		y += 17;
		toggle(g, lx, y, colW, vertical ? "Vertical 9:16 (Shorts / Reels)" : "Widescreen 16:9", vertical, () -> vertical = !vertical, "Marks the post as vertical: adds #Shorts on YouTube");

		int leftEnd = y + 14;
		// right column: music + queue
		y = top - bodyScroll;
		header(g, rx, y, colW, "Music track");
		y += 11;
		field(g, rx, y, colW - 62, musicSearch, "Search music...", 5);
		button(g, rx + colW - 60, y, 28, 15, preview != null ? "Stop" : "Play", preview != null, musicIndex >= 0, this::togglePreview, "Preview the selected track from the start offset");
		button(g, rx + colW - 30, y, 30, 15, "None", mix.music == null, true, () -> {
			mix.music = null;
			musicIndex = -1;
			stopPreview();
		}, "No music");
		y += 18;
		List<MusicLibrary.Track> shown = MusicLibrary.search(tracks, musicSearch);
		int listH = 62;
		Ui.rrb(g, rx, y, colW, listH, 4, Ui.C_CARD, Ui.C_CARD_BORDER);
		if (shown.isEmpty()) {
			label(g, clipText(tracks.isEmpty() ? "Put .mp3/.wav/.ogg/.m4a in replaystudio/music" : "No matches", colW - 8), rx + 4, y + 5, Ui.C_SUB);
		}
		int rows = listH / 12;
		musicScroll = Math.max(0, Math.min(musicScroll, Math.max(0, shown.size() - rows)));
		clip(rx, Math.max(y, top - 2), rx + colW, Math.min(y + listH, bottom));
		g.enableScissor(rx + 1, Math.max(y + 1, top - 2), rx + colW - 1, Math.max(Math.max(y + 1, top - 2) + 1, Math.min(y + listH - 1, bottom)));
		musicListX = rx;
		musicListY = y;
		musicListW = colW;
		musicListH = listH;
		for (int i = musicScroll; i < shown.size() && i < musicScroll + rows; i++) {
			MusicLibrary.Track t = shown.get(i);
			int ry = y + 2 + (i - musicScroll) * 12;
			boolean sel = mix.music != null && mix.music.equals(t.path());
			if (sel) Ui.rr(g, rx + 2, ry - 1, colW - 4, 12, 2, 0x554F8CFF);
			label(g, clipText((sel ? "♪ " : "  ") + t.name(), colW - 44), rx + 3, ry + 1, sel ? Ui.C_TEXT : 0xFFC8C8D8);
			label(g, t.source(), rx + colW - 38, ry + 1, Ui.C_SUB);
			Hit h = hit(rx + 2, ry - 1, colW - 4, 12);
			if (h != null) h.left = () -> {
				stopPreview();
				mix.music = t.path();
				musicIndex = tracks.indexOf(t);
			};
		}
		g.disableScissor();
		g.enableScissor(px + 1, top - 2, px + pw - 1, bottom);
		clip(px + 1, top - 2, px + pw - 1, bottom);
		Hit lh = hit(rx, y, colW, listH);
		if (lh != null) lh.tip = "Scroll to see more tracks";
		y += listH + 4;
		slider(g, rx, y, colW, "Music volume", 0, 1.5, 0.05, mix.musicVolume, pct(mix.musicVolume), v -> mix.musicVolume = (float) v, null);
		y += 21;
		slider(g, rx, y, colW, "Track start offset", 0, 120, 0.5, mix.offsetSec, String.format(Locale.ROOT, "%.1fs", mix.offsetSec), v -> mix.offsetSec = v, "Where in the song the music starts");
		y += 21;
		int tw = (colW - 6) / 3;
		slider(g, rx, y, tw, "Game", 0, 2, 0.05, mix.gameVolume, pct(mix.gameVolume), v -> mix.gameVolume = (float) v, "Game audio volume");
		slider(g, rx + tw + 3, y, tw, "Voice", 0, 2, 0.05, mix.voiceVolume, pct(mix.voiceVolume), v -> mix.voiceVolume = (float) v, "Simple Voice Chat volume");
		slider(g, rx + (tw + 3) * 2, y, tw, "Mic", 0, 2, 0.05, mix.micVolume, pct(mix.micVolume), v -> mix.micVolume = (float) v, "Microphone volume");
		y += 23;
		header(g, rx, y, colW, "Uploads");
		y += 11;
		List<UploadQueue.Job> jobs = UploadQueue.jobs();
		int maxRows = Math.max(1, (bottom - y) / 13);
		int start = Math.max(0, jobs.size() - maxRows);
		if (jobs.isEmpty()) label(g, "No uploads yet", rx + 2, y + 1, Ui.C_SUB);
		for (int i = start; i < jobs.size(); i++) {
			UploadQueue.Job j = jobs.get(i);
			int col = switch (j.state) {
				case POSTED -> Ui.C_GOOD;
				case ERROR -> Ui.C_BAD;
				case QUEUED -> Ui.C_SUB;
				default -> Ui.C_WARN;
			};
			Ui.rr(g, rx, y + 9, colW, 2, 1, Ui.C_TRACK);
			Ui.rr(g, rx, y + 9, (int) (colW * (j.state == UploadQueue.State.POSTED ? 1 : j.progress)), 2, 1, col);
			label(g, clipText(j.line(), colW - 4), rx + 2, y, col);
			if (j.state == UploadQueue.State.POSTED && j.link.startsWith("http")) {
				Hit h = hit(rx, y, colW, 11);
				if (h != null) {
					h.tip = "Open " + j.link;
					h.left = () -> openLink(j.link);
				}
			}
			y += 13;
		}

		bodyContent = Math.max(leftEnd, y) - (top - bodyScroll) + 2;
		g.disableScissor();
		clip(0, 0, width, height);
		int viewH = bottom - top;
		if (bodyContent > viewH) {
			int knobH = Math.max(14, viewH * viewH / bodyContent);
			int knobY = top + (viewH - knobH) * bodyScroll / Math.max(1, bodyContent - viewH);
			Ui.rr(g, px + pw - 5, top, 3, viewH, 1, Ui.C_TRACK);
			Ui.rr(g, px + pw - 5, knobY, 3, knobH, 1, Ui.C_ACCENT);
		}

		// footer
		int fy = py + ph - 22;
		g.fill(px + 8, fy - 3, px + pw - 8, fy - 2, Ui.C_CARD_BORDER);
		int n = chosen().size();
		button(g, px + 10, fy, 130, 17, "Post to All Selected" + (n > 0 ? " (" + n + ")" : ""), true, n > 0, this::postAll, "Upload in the background to every selected platform");
		button(g, px + 144, fy, 120, 17, "Send to Saturn Studio", false, true, this::sendToSaturn, "Save caption, category, title and music into the Saturn sidecar");
		if (!saturnStatus.isEmpty()) label(g, clipText(saturnStatus, pw - 280), px + 270, fy + 5, Ui.C_GOOD);
	}

	private void addCustom() {
		if (customCat.isBlank()) return;
		Accounts.addCustomCategory(customCat);
		category = Categories.id(customCat);
		customCat = "";
		typing = 0;
		applyCategoryDefaults();
	}

	private static String pct(float v) {
		return Math.round(v * 100) + "%";
	}

	static void openLink(String url) {
		try {
			dev.glchd.replaystudio.social.OAuthLoopback.browse(url);
		} catch (Throwable t) {
			dev.glchd.replaystudio.social.OAuthLoopback.browse(url);
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		if (x >= musicListX && x < musicListX + musicListW && y >= musicListY && y < musicListY + musicListH) {
			musicScroll = Math.max(0, musicScroll - (int) Math.signum(sy));
			return true;
		}
		bodyScroll = Math.max(0, bodyScroll - (int) Math.round(sy * 18));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (typing != 0) {
				typing = 0;
				return true;
			}
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_TAB) {
			typing = typing >= 5 ? 1 : typing + 1;
			return true;
		}
		if (typing == 6 && (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER)) {
			addCustom();
			return true;
		}
		if (typing != 0 && k == InputConstants.KEY_BACKSPACE) {
			switch (typing) {
				case 1 -> title = cut(title);
				case 2 -> caption = cut(caption);
				case 3 -> tags = cut(tags);
				case 4 -> subreddit = cut(subreddit);
				case 5 -> musicSearch = cut(musicSearch);
				case 6 -> customCat = cut(customCat);
				default -> {
				}
			}
			return true;
		}
		if (typing != 0 && (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER)) {
			typing = 0;
			return true;
		}
		return super.keyPressed(event);
	}

	private static String cut(String s) {
		return s.isEmpty() ? s : s.substring(0, s.offsetByCodePoints(s.length(), -1));
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (typing == 0) return super.charTyped(event);
		int cp = event.codepoint();
		if (cp < 32) return true;
		String add = new String(Character.toChars(cp));
		switch (typing) {
			case 1 -> { if (title.length() < 100) title += add; }
			case 2 -> { if (caption.length() < 2000) caption += add; }
			case 3 -> { if (tags.length() < 200) tags += add; }
			case 4 -> { if (subreddit.length() < 40) subreddit += add; }
			case 5 -> { if (musicSearch.length() < 40) musicSearch += add; }
			case 6 -> { if (customCat.length() < 24) customCat += add; }
			default -> { }
		}
		return true;
	}

	@Override
	public void onClose() {
		stopPreview();
		if (typing == 4 && !subreddit.isBlank()) {
			Accounts.set("reddit", "subreddit", subreddit);
			Accounts.save();
		}
		super.onClose();
	}
}
