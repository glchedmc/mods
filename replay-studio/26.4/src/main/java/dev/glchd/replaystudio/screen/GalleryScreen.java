package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.core.ReplayMeta;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Recorder;
import dev.glchd.replaystudio.ui.Ui;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Replay Library, Clips & Renders: dark ui-kit cards with world/duration/keyframe metadata, Watch, Edit, Rename and Delete. */
public class GalleryScreen extends Panel {
	private static final String[] TABS = {"Clips", "Replays", "Renders", "Photos"};
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault());
	private static int tab = 1;
	private static final Map<String, ReplayMeta> META_CACHE = new ConcurrentHashMap<>();
	private final List<Item> items = new ArrayList<>();
	private final Map<Path, Ver.Img> thumbs = new HashMap<>();
	private @Nullable Item selected;
	private int scroll;
	private long deleteArmed;
	private long scannedAt;
	private long lastClick;
	private String categoryFilter = "";
	private boolean renaming;
	private String renameDraft = "";

	record Item(Path path, String name, boolean folder, long size, long modified) {
	}

	public GalleryScreen(@Nullable Screen parent) {
		super("Replay Studio", parent);
	}

	public GalleryScreen(@Nullable Screen parent, int initialTab) {
		super("Replay Studio", parent);
		tab = Math.max(0, Math.min(TABS.length - 1, initialTab));
	}

	@Override
	protected void init() {
		rescan();
	}

	private Path dir() {
		return switch (tab) {
			case 1 -> Studio.replays();
			case 2 -> Studio.renders();
			case 3 -> dev.glchd.replaystudio.saturn.SaturnBridge.photos();
			default -> Studio.clips();
		};
	}

	private static long size(Path p) {
		try {
			if (Files.isDirectory(p)) {
				try (Stream<Path> s = Files.list(p)) {
					return s.mapToLong(f -> f.toFile().length()).sum();
				}
			}
			return Files.size(p);
		} catch (Exception e) {
			return 0;
		}
	}

	private static ReplayMeta metaFor(Item it) {
		String key = it.path().toString() + ":" + it.modified() + ":" + it.size();
		Path pf = it.path().resolveSibling(it.name() + ".json");
		if (Files.exists(pf)) {
			key += ":" + pf.toFile().lastModified();
		}
		ReplayMeta cached = META_CACHE.get(key);
		if (cached != null) return cached;
		ReplayMeta m = ReplayMeta.read(it.path());
		if (META_CACHE.size() > 128) META_CACHE.clear();
		META_CACHE.put(key, m);
		return m;
	}

	private List<Item> visibleItems() {
		if (categoryFilter.isEmpty() || tab == 1) return items;
		List<Item> out = new ArrayList<>();
		for (Item it : items) {
			String cat = "";
			try {
				Path sc = dev.glchd.replaystudio.core.SaturnMeta.sidecarFor(it.path());
				if (Files.exists(sc)) cat = dev.glchd.replaystudio.social.Categories.id(dev.glchd.replaystudio.saturn.SaturnBridge.str(Files.readString(sc), "category", ""));
			} catch (Exception ignored) {
			}
			if (cat.equals(categoryFilter)) out.add(it);
		}
		return out;
	}

	private void rescan() {
		items.clear();
		scannedAt = System.currentTimeMillis();
		try (Stream<Path> s = Files.list(dir())) {
			s.forEach(p -> {
				String n = p.getFileName().toString();
				boolean folder = Files.isDirectory(p);
				boolean ok = tab == 1 ? n.endsWith(".rsr") : tab == 3 ? (!folder && (n.endsWith(".png") || n.endsWith(".jpg"))) : folder ? (n.endsWith("_frames") || n.endsWith("_png")) : (n.endsWith(".mp4") || n.endsWith(".mov"));
				if (ok) {
					items.add(new Item(p, n, folder, size(p), p.toFile().lastModified()));
				}
			});
		} catch (Exception ignored) {
		}
		items.sort(Comparator.comparingLong(Item::modified).reversed());
		if (selected != null && items.stream().noneMatch(i -> i.path().equals(selected.path()))) {
			selected = null;
			renaming = false;
		}
		if (selected == null && !items.isEmpty()) {
			selected = items.get(0);
		}
	}

	private Ver.Img thumb(Path p) {
		Ver.Img t = thumbs.get(p);
		if (t != null) return t;
		t = Ver.NONE;
		Path f = Studio.thumbFor(p);
		if (Files.exists(f)) {
			try (InputStream in = Files.newInputStream(f)) {
				t = Ver.upload(NativeImage.read(in));
			} catch (Exception ignored) {
			}
		}
		thumbs.put(p, t);
		return t;
	}

	@Override
	public void removed() {
		for (Ver.Img i : thumbs.values()) Ver.release(i);
		thumbs.clear();
	}

	@Override
	public void tick() {
		if (!renaming && System.currentTimeMillis() - scannedAt > 3000) {
			rescan();
			for (Ver.Img i : thumbs.values()) {
				if (i == Ver.NONE) {
					thumbs.clear();
					break;
				}
			}
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, Ui.C_DIM);
		int pw = Math.min(width - 10, 600), ph = Math.min(height - 10, 356);
		int px = (width - pw) / 2, py = (height - ph) / 2;
		Ui.rrb(g, px - 1, py - 1, pw + 2, ph + 2, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		Component title = Component.literal("Replay Studio").withStyle(ChatFormatting.BOLD);
		g.text(font, title, px + 16, py + 10, Ui.C_TEXT, false);

		int bx = px + pw - 22;
		button(g, bx, py + 6, 14, 14, "x", false, true, this::onClose, "Close (Esc)");
		boolean compactHead = pw < 470;
		int setW = compactHead ? 22 : 54;
		bx -= setW + 4;
		button(g, bx, py + 6, setW, 14, compactHead ? "Set" : "Settings", false, true, () -> Minecraft.getInstance().gui.setScreen(new ConfigScreen(this)), "Open Replay Studio settings (/replay settings)");
		boolean inWorld = Minecraft.getInstance().level != null;
		if (Recorder.recording()) {
			bx -= 48;
			button(g, bx, py + 6, 44, 14, Recorder.paused() ? "Resume" : "Pause", Recorder.paused(), true, Recorder::togglePause, "Pause or resume recording");
		}
		int photoW = compactHead ? 42 : 58;
		bx -= photoW + 4;
		button(g, bx, py + 6, photoW, 14, compactHead ? "Photo" : "Take Photo", false, inWorld, () -> {
			Minecraft.getInstance().gui.setScreen(null);
			Minecraft.getInstance().execute(dev.glchd.replaystudio.capture.PhotoCapture::request);
		}, "Snap a photo from the current POV (F7)");
		if (tab != 1) {
			int catW = compactHead ? 58 : 74;
			bx -= catW + 4;
			button(g, bx, py + 6, catW, 14, categoryFilter.isEmpty() ? (compactHead ? "Category" : "All categories") : dev.glchd.replaystudio.social.Categories.get(categoryFilter).label, !categoryFilter.isEmpty(), true, () -> {
				List<dev.glchd.replaystudio.social.Categories.Preset> cs = dev.glchd.replaystudio.social.Categories.all();
				int idx = -1;
				for (int i = 0; i < cs.size(); i++) if (cs.get(i).id.equals(categoryFilter)) idx = i;
				categoryFilter = idx + 1 >= cs.size() ? "" : cs.get(idx + 1).id;
				scroll = 0;
			}, "Filter this gallery by category (click to cycle)");
		}
		int recW = compactHead ? 60 : 82;
		bx -= recW + 4;
		button(g, bx, py + 6, recW, 14, Recorder.recording() ? (compactHead ? "■ Stop" : "■ Stop Replay") : (compactHead ? "● Record" : "● Start Replay"), Recorder.recording(), inWorld,
			Recorder::toggle, inWorld ? "Start or stop recording a replay (hotkey: ')" : "Join a world or server to record a replay.");

		// Tabs sit beside the title when there is room, otherwise on their own row under the header (narrow windows).
		int tx = px + 16 + font.width(title) + 12;
		int tabsW = TABS.length * 51 - 3;
		boolean tabsBelow = tx + tabsW + 6 > bx;
		int tabY = py + 6;
		if (tabsBelow) {
			tx = px + 8;
			tabY = py + 24;
		}
		int tabW = tabsBelow ? Math.min(64, (pw - 16 - (TABS.length - 1) * 3) / TABS.length) : 48;
		for (int i = 0; i < TABS.length; i++) {
			final int k = i;
			button(g, tx, tabY, tabW, 14, TABS[i], tab == i, true, () -> {
				tab = k;
				selected = null;
				renaming = false;
				scroll = 0;
				rescan();
			}, null);
			tx += tabW + 3;
		}

		int headH = tabsBelow ? 44 : 28;
		int gx = px + 8, gy = py + headH, gw = pw - 16, gh = ph - headH - 64;
		int cols = Math.max(2, gw / 176);
		int cw = (gw - (cols - 1) * 6) / cols, th = cw * 9 / 16, ch = th + (tab == 1 ? 34 : 24);
		List<Item> shownItems = visibleItems();
		int rows = (shownItems.size() + cols - 1) / cols;
		int total = rows * (ch + 6);
		scroll = Math.max(0, Math.min(Math.max(0, total - gh), scroll));
		g.enableScissor(gx, gy, gx + gw, gy + gh);
		clip(gx, gy, gx + gw, gy + gh);
		if (shownItems.isEmpty()) {
			String msg = switch (tab) {
				case 1 -> "No replays yet. Click ● Start Replay above, press ', or run /replay start.";
				case 2 -> "No renders yet. Open a replay in the Editor and click Render.";
				case 3 -> "No photos yet. Press F7, run /clipstudio photo, or click Take Photo above.";
				default -> "No clips yet. Press F6 to save the last seconds, F10 to record video.";
			};
			centered(g, msg, gx + gw / 2, gy + gh / 2 - 4, Ui.C_SUB);
		}
		for (int i = 0; i < shownItems.size(); i++) {
			Item it = shownItems.get(i);
			int cx = gx + (i % cols) * (cw + 6), cy = gy + (i / cols) * (ch + 6) - scroll;
			if (cy + ch < gy || cy > gy + gh) continue;
			boolean sel = selected != null && selected.path().equals(it.path());
			boolean hov = hover(cx, cy, cw, ch);
			Ui.rrb(g, cx, cy, cw, ch, 5, sel ? 0xFF1F283B : hov ? 0xFF1F1F2B : Ui.C_CARD, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			Ver.Img img = thumb(it.path());
			g.fill(cx + 2, cy + 2, cx + cw - 2, cy + th, 0xFF0A0A10);
			if (img.id() != null) {
				Ver.draw(g, img, cx + 2, cy + 2, cw - 4, th - 2);
			} else {
				centered(g, tab == 1 ? "REPLAY" : it.folder() ? "FRAMES" : "VIDEO", cx + cw / 2, cy + th / 2 - 4, 0xFF505064);
			}
			String cleanName = it.name().replace(".rsr", "").replace(".mp4", "").replace(".mov", "");
			label(g, clipText(cleanName, cw - 8), cx + 4, cy + th + 3, Ui.C_TEXT);
			if (tab == 1) {
				ReplayMeta m = metaFor(it);
				String dur = Studio.fmtTime(m.durationSeconds()).replaceAll("\\.\\d+$", "");
				String badge = dur + " • " + m.keyframeCount + " kf";
				int bw = font.width(badge) + 6;
				Ui.pill(g, cx + cw - bw - 4, cy + 4, bw, 11, 0xCC0D1018, 0);
				g.text(font, badge, cx + cw - bw - 1, cy + 6, Ui.C_ACCENT, false);
				label(g, clipText(m.world, cw - 8), cx + 4, cy + th + 13, 0xFFB0B8CC);
				label(g, DATE.format(Instant.ofEpochMilli(it.modified())) + "  •  " + Studio.fmtSize(it.size()), cx + 4, cy + th + 23, Ui.C_SUB);
			} else {
				label(g, DATE.format(Instant.ofEpochMilli(it.modified())) + "  •  " + Studio.fmtSize(it.size()), cx + 4, cy + th + 13, Ui.C_SUB);
			}
			Hit cardHit = hit(cx, cy, cw, ch);
			if (cardHit != null) {
				cardHit.tip = tab == 1 ? "Click to select, double-click to open in the Replay Editor" : "Click to select, double-click to open";
				cardHit.left = () -> {
					long now = System.currentTimeMillis();
					if (sel && now - lastClick < 350) {
						if (tab == 1) openReplay(it, true);
						else Studio.open(it.path());
					} else {
						selected = it;
						renaming = false;
						deleteArmed = 0;
					}
					lastClick = now;
				};
			}
		}
		g.disableScissor();
		clip(0, 0, width, height);

		// Bottom action bar
		int fy = py + ph - 58;
		g.fill(px + 8, fy, px + pw - 8, fy + 1, Ui.C_CARD_BORDER);
		Item it = selected;
		if (it == null) {
			label(g, "Tip: Use /replay start, press ', or click ● Start Replay on the Pause menu to record.", px + 10, fy + 12, Ui.C_SUB);
		} else if (renaming && tab == 1) {
			label(g, "Rename replay:", px + 10, fy + 7, Ui.C_TEXT);
			Ui.rrb(g, px + 92, fy + 4, 240, 15, 5, 0xFF10131C, Ui.C_ACCENT);
			label(g, clipText(renameDraft + "_", 232), px + 96, fy + 8, Ui.C_TEXT);
			button(g, px + 338, fy + 4, 52, 15, "Save", true, !renameDraft.isBlank(), () -> finishRename(it), "Save new name (Enter)");
			button(g, px + 394, fy + 4, 52, 15, "Cancel", false, true, () -> renaming = false, "Cancel rename (Esc)");
		} else {
			String info = it.name().replace(".rsr", "");
			if (tab == 1) {
				ReplayMeta m = metaFor(it);
				String dur = Studio.fmtTime(m.durationSeconds()).replaceAll("\\.\\d+$", "");
				info += "  •  " + m.world + "  •  " + dur + "  •  " + m.keyframeCount + " keyframes  •  " + Studio.fmtSize(it.size());
			} else {
				info += "  •  " + Studio.fmtSize(it.size());
			}
			label(g, clipText(info, pw - 20), px + 10, fy + 6, Ui.C_TEXT);
			int ax = px + 10, ay = fy + 20;
			boolean compactBar = pw < 520;
			// widths shrink on narrow windows so every action stays on one row inside the panel
			int wEdit = pw < 400 ? 40 : 56, wPlay = pw < 400 ? 40 : compactBar ? 48 : 72, wSat = pw < 400 ? 50 : compactBar ? 60 : 92;
			int wPost = pw < 400 ? 40 : 64, wFolder = pw < 400 ? 46 : compactBar ? 52 : 76, wDel = pw < 400 ? 50 : 66;
			int wWatch = pw < 400 ? 52 : 64, wRen = pw < 400 ? 50 : 58;
			int gap = compactBar ? 3 : 4;
			if (tab == 1) {
				button(g, ax, ay, wWatch, 15, "▶ Watch", true, inWorld, () -> openReplay(it, true), "Open in the clean Replay Viewer");
				ax += wWatch + gap;
				button(g, ax, ay, wWatch, 15, "Edit", true, inWorld, () -> openReplay(it, false), "Open in the Full Keyframe Replay Editor");
				ax += wWatch + gap;
				button(g, ax, ay, wRen, 15, "Rename", false, true, () -> {
					renaming = true;
					renameDraft = it.name().replace(".rsr", "");
				}, "Rename this replay file and its project");
				ax += wRen + gap;
			} else {
				if (!it.folder()) {
					button(g, ax, ay, wEdit, 15, "Edit", true, true, () -> Minecraft.getInstance().gui.setScreen(new ClipEditorScreen(this, it.path())),
						"Open this clip in the in-game Clip Editor (trim, speed, 9:16 Shorts, captions, export)");
					ax += wEdit + gap;
				}
				button(g, ax, ay, wPlay, 15, it.folder() ? (compactBar ? "Frames" : "Open frames") : "Play", false, true, () -> Studio.open(it.path()), "Open in your computer's video player");
				ax += wPlay + gap;
			}
			if (tab != 1) {
				final String kind = tab == 3 ? "photo" : tab == 2 ? "render" : "clip";
				button(g, ax, ay, wSat, 15, compactBar ? "Saturn" : "Send to Saturn", true, true, () -> {
					String msg = dev.glchd.replaystudio.saturn.SaturnBridge.send(it.path(), kind, null, null, null);
					Hud.toast(msg, msg.startsWith("Sent") ? Hud.GOOD : Hud.BAD);
				}, "Writes/refreshes the Saturn sidecar JSON so Saturn's Clips & Photo Studio can post it");
				ax += wSat + gap;
				if (!it.folder()) {
					button(g, ax, ay, wPost, 15, "Post", true, true, () -> Minecraft.getInstance().gui.setScreen(new PublishScreen(this, it.path(), kind)),
						"Quick Publish: one-click post to YouTube, Instagram, X, TikTok, Twitch, Discord, Bluesky, Reddit and webhooks");
					ax += wPost + gap;
				}
			}
			button(g, ax, ay, wFolder, 15, compactBar ? "Folder" : "Show folder", false, true, () -> Studio.open(it.path().getParent()), null);
			ax += wFolder + gap;
			boolean armed = System.currentTimeMillis() - deleteArmed < 3000;
			button(g, ax, ay, wDel, 15, armed ? "Sure?" : "Delete", armed, true, () -> {
				if (System.currentTimeMillis() - deleteArmed < 3000) {
					delete(it);
					deleteArmed = 0;
				} else {
					deleteArmed = System.currentTimeMillis();
				}
			}, "Deletes the file from your computer (click twice).");
		}
		String status = Studio.ffmpegStatus();
		label(g, clipText(status, pw - 20), px + 10, py + ph - 14, Studio.hasFfmpeg() ? 0xFF5E7A68 : Ui.C_WARN);
	}

	private void openReplay(Item it, boolean viewerMode) {
		if (Minecraft.getInstance().level == null) {
			Hud.toast("Join the world where you recorded first", Hud.WARN);
			return;
		}
		Playback.open(it.path(), parent, viewerMode);
	}

	private void finishRename(Item it) {
		String clean = Studio.safe(renameDraft.trim());
		if (clean.isEmpty()) {
			renaming = false;
			return;
		}
		Path target = it.path().resolveSibling(clean + ".rsr");
		if (target.equals(it.path())) {
			renaming = false;
			return;
		}
		if (Files.exists(target)) {
			Hud.toast("A replay named " + clean + " already exists", Hud.WARN);
			return;
		}
		try {
			Files.move(it.path(), target, StandardCopyOption.ATOMIC_MOVE);
			Path oldJson = it.path().resolveSibling(it.name() + ".json");
			if (Files.exists(oldJson)) {
				Files.move(oldJson, target.resolveSibling(target.getFileName() + ".json"), StandardCopyOption.REPLACE_EXISTING);
			}
			Path oldThumb = Studio.thumbFor(it.path());
			if (Files.exists(oldThumb)) {
				Files.move(oldThumb, Studio.thumbFor(target), StandardCopyOption.REPLACE_EXISTING);
			}
			META_CACHE.clear();
			renaming = false;
			selected = null;
			rescan();
			for (Item cand : items) {
				if (cand.path().equals(target)) {
					selected = cand;
					break;
				}
			}
			Hud.toast("Renamed to " + clean, Hud.GOOD);
		} catch (Exception e) {
			Hud.toast("Could not rename: " + e.getMessage(), Hud.BAD);
		}
	}

	private void delete(Item it) {
		try {
			if (it.folder()) {
				try (Stream<Path> s = Files.walk(it.path())) {
					s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
				}
			} else {
				Files.deleteIfExists(it.path());
				Files.deleteIfExists(it.path().resolveSibling(it.name() + ".json"));
			}
			Files.deleteIfExists(Studio.thumbFor(it.path()));
			Ver.Img t = thumbs.remove(it.path());
			if (t != null) Ver.release(t);
			META_CACHE.clear();
			selected = null;
			rescan();
		} catch (Exception e) {
			Hud.toast("Could not delete: " + e.getMessage(), Hud.BAD);
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		scroll -= (int) Math.round(sy * 24);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (renaming) {
			int k = event.key();
			if (k == InputConstants.KEY_ESCAPE) {
				renaming = false;
				return true;
			}
			if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
				if (selected != null) finishRename(selected);
				return true;
			}
			if (k == InputConstants.KEY_BACKSPACE && !renameDraft.isEmpty()) {
				renameDraft = renameDraft.substring(0, renameDraft.length() - 1);
				return true;
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (renaming) {
			int cp = event.codepoint();
			if (cp >= 32 && cp < 127 && renameDraft.length() < 40) {
				renameDraft += (char) cp;
			}
			return true;
		}
		return super.charTyped(event);
	}
}
