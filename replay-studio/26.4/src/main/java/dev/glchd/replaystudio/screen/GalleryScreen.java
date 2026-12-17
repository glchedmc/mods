package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Recorder;
import dev.glchd.replaystudio.ui.Ui;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Clips & Replays: thumbnails grid with details, open in the editor, open the file or folder, delete. */
public class GalleryScreen extends Panel {
	private static final String[] TABS = {"Clips", "Replays", "Renders"};
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault());
	private static int tab = 0;
	private final List<Item> items = new ArrayList<>();
	private final Map<Path, Ver.Img> thumbs = new HashMap<>();
	private @Nullable Item selected;
	private int scroll;
	private long deleteArmed;
	private long scannedAt;

	record Item(Path path, String name, boolean folder, long size, long modified) {
	}

	public GalleryScreen(@Nullable Screen parent) {
		super("Clips & Replays", parent);
	}

	@Override
	protected void init() {
		rescan();
	}

	private Path dir() {
		return switch (tab) {
			case 1 -> Studio.replays();
			case 2 -> Studio.renders();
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

	private void rescan() {
		items.clear();
		scannedAt = System.currentTimeMillis();
		try (Stream<Path> s = Files.list(dir())) {
			s.forEach(p -> {
				String n = p.getFileName().toString();
				boolean folder = Files.isDirectory(p);
				boolean ok = tab == 1 ? n.endsWith(".rsr") : folder ? (n.endsWith("_frames") || n.endsWith("_png")) : (n.endsWith(".mp4") || n.endsWith(".mov"));
				if (ok) {
					items.add(new Item(p, n, folder, size(p), p.toFile().lastModified()));
				}
			});
		} catch (Exception ignored) {
		}
		items.sort(Comparator.comparingLong(Item::modified).reversed());
		if (selected != null && items.stream().noneMatch(i -> i.path().equals(selected.path()))) {
			selected = null;
		}
	}

	private Ver.Img thumb(Path p) {
		Ver.Img t = thumbs.get(p);
		if (t != null) {
			return t;
		}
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
		for (Ver.Img i : thumbs.values()) {
			Ver.release(i);
		}
		thumbs.clear();
	}

	@Override
	public void tick() {
		if (System.currentTimeMillis() - scannedAt > 3000) {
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
		int pw = Math.min(width - 10, 560), ph = Math.min(height - 10, 340);
		int px = (width - pw) / 2, py = (height - ph) / 2;
		Ui.rrb(g, px - 1, py - 1, pw + 2, ph + 2, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		Ui.rr(g, px + 8, py + 8, 3, 12, 1, Ui.C_ACCENT);
		Component t = Component.literal("Clips & Replays").withStyle(ChatFormatting.BOLD);
		g.text(font, t, px + 16, py + 10, Ui.C_TEXT, false);
		int bx = px + pw - 22;
		button(g, bx, py + 6, 14, 14, "x", false, true, this::onClose, "Close (Esc)");
		bx -= 58;
		button(g, bx, py + 6, 54, 14, "Settings", false, true, () -> Minecraft.getInstance().gui.setScreen(new ConfigScreen(this)), null);
		bx -= 76;
		button(g, bx, py + 6, 72, 14, Recorder.recording() ? "Stop replay" : "Record replay", Recorder.recording(), Minecraft.getInstance().level != null,
			Recorder::toggle, "Start or stop recording a replay of what you see.");
		int tx = px + 16 + font.width(t) + 12;
		for (int i = 0; i < TABS.length; i++) {
			final int k = i;
			button(g, tx, py + 6, 54, 14, TABS[i], tab == i, true, () -> {
				tab = k;
				selected = null;
				scroll = 0;
				rescan();
			}, null);
			tx += 58;
		}

		int gx = px + 8, gy = py + 28, gw = pw - 16, gh = ph - 28 - 52;
		int cols = Math.max(2, gw / 170);
		int cw = (gw - (cols - 1) * 6) / cols, th = cw * 9 / 16, ch = th + 24;
		int rows = (items.size() + cols - 1) / cols;
		int total = rows * (ch + 6);
		scroll = Math.max(0, Math.min(Math.max(0, total - gh), scroll));
		g.enableScissor(gx, gy, gx + gw, gy + gh);
		clip(gx, gy, gx + gw, gy + gh);
		if (items.isEmpty()) {
			String msg = switch (tab) {
				case 1 -> "No replays yet. Press ' in game (or Record replay) to start one.";
				case 2 -> "No renders yet. Open a replay and press Render.";
				default -> "No clips yet. Press F6 to save the last seconds, F10 to record.";
			};
			centered(g, msg, gx + gw / 2, gy + gh / 2 - 4, Ui.C_SUB);
		}
		for (int i = 0; i < items.size(); i++) {
			Item it = items.get(i);
			int cx = gx + (i % cols) * (cw + 6), cy = gy + (i / cols) * (ch + 6) - scroll;
			if (cy + ch < gy || cy > gy + gh) {
				continue;
			}
			boolean sel = selected != null && selected.path().equals(it.path());
			boolean hov = hover(cx, cy, cw, ch);
			Ui.rrb(g, cx, cy, cw, ch, 4, hov ? 0xFF1F1F2B : Ui.C_CARD, sel ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			Ver.Img img = thumb(it.path());
			if (img.id() != null) {
				Ver.draw(g, img, cx + 2, cy + 2, cw - 4, th - 2);
			} else {
				g.fill(cx + 2, cy + 2, cx + cw - 2, cy + th, 0xFF0D0D13);
				centered(g, tab == 1 ? "REPLAY" : it.folder() ? "FRAMES" : "VIDEO", cx + cw / 2, cy + th / 2 - 4, 0xFF4A4A60);
			}
			if (tab == 1) {
				Ui.rr(g, cx + 5, cy + 5, 36, 10, 3, 0xCC000000);
				g.text(font, "\u25B6 3D", cx + 9, cy + 6, Ui.C_GOOD, false);
			}
			g.text(font, clipText(it.name().replace(".rsr", "").replace(".mp4", ""), cw - 8), cx + 5, cy + th + 3, Ui.C_TEXT, false);
			g.text(font, DATE.format(Instant.ofEpochMilli(it.modified())) + "  " + Studio.fmtSize(it.size()), cx + 5, cy + th + 13, Ui.C_SUB, false);
			Hit h = hit(cx, cy, cw, ch);
			if (h != null) {
				h.left = () -> {
					if (selected != null && selected.path().equals(it.path()) && System.currentTimeMillis() - lastClick < 400) {
						primary(it);
					}
					selected = it;
					lastClick = System.currentTimeMillis();
				};
			}
		}
		g.disableScissor();
		clip(0, 0, width, height);
		if (total > gh) {
			int bh = Math.max(14, gh * gh / total);
			int by = gy + (int) ((long) (gh - bh) * scroll / Math.max(1, total - gh));
			Ui.rr(g, gx + gw + 2, by, 3, bh, 1, 0xFF5A5A72);
		}

		// details / actions
		int dy = py + ph - 48;
		g.fill(px + 8, dy, px + pw - 8, dy + 1, 0xFF2A2A38);
		if (selected == null) {
			label(g, "Select a " + (tab == 1 ? "replay" : "clip") + " (double-click opens it).", px + 12, dy + 8, Ui.C_SUB);
		} else {
			Item it = selected;
			label(g, clipText(it.name(), pw - 24), px + 12, dy + 6, Ui.C_TEXT);
			label(g, Studio.fmtSize(it.size()) + "  -  " + DATE.format(Instant.ofEpochMilli(it.modified())) + "  -  " + it.path().getParent(), px + 12, dy + 17,
				Ui.C_SUB);
			int ax = px + 12, ay = dy + 30;
			if (tab == 1) {
				boolean inWorld = Minecraft.getInstance().level != null;
				button(g, ax, ay, 104, 14, "Open in editor", true, inWorld, () -> primary(it),
					inWorld ? "Plays back in the world you're in now; stand where you recorded." : "Join the world where you recorded first.");
				ax += 108;
			} else {
				button(g, ax, ay, 70, 14, it.folder() ? "Open frames" : "Play", true, true, () -> Studio.open(it.path()), null);
				ax += 74;
			}
			button(g, ax, ay, 80, 14, "Show folder", false, true, () -> Studio.open(it.path().getParent()), null);
			ax += 84;
			boolean armed = System.currentTimeMillis() - deleteArmed < 3000;
			button(g, ax, ay, 70, 14, armed ? "Sure?" : "Delete", armed, true, () -> {
				if (System.currentTimeMillis() - deleteArmed < 3000) {
					delete(it);
					deleteArmed = 0;
				} else {
					deleteArmed = System.currentTimeMillis();
				}
			}, "Deletes the file from your computer (click twice).");
		}
		label(g, Studio.ffmpegStatus(), px + pw - 8 - Math.min(font.width(Studio.ffmpegStatus()), 250), py + ph - 12, Studio.hasFfmpeg() ? 0xFF5E7A68 : Ui.C_WARN);
	}

	private long lastClick;

	private void primary(Item it) {
		if (tab == 1) {
			if (Minecraft.getInstance().level == null) {
				Hud.toast("Join the world where you recorded first", Hud.WARN);
				return;
			}
			Playback.open(it.path(), parent);
		} else {
			Studio.open(it.path());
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
			if (t != null) {
				Ver.release(t);
			}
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
		return super.keyPressed(event);
	}
}
