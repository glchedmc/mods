package dev.glchd.wrapped.client;

import dev.glchd.wrapped.client.ui.ThemedScreen;
import dev.glchd.wrapped.client.ui.Ui;
import dev.glchd.wrapped.core.DataAggregator;
import dev.glchd.wrapped.core.Instance;
import dev.glchd.wrapped.core.MinecraftScanner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark ui-kit settings: scan status and re-scan, timeframe, options, extra folders, and every folder that was found. */
public final class WrappedSettingsScreen extends ThemedScreen {
	private static final Map<String, Integer> LAUNCHER_COLORS = Map.ofEntries(
		Map.entry("Official", 0xFF62C462), Map.entry("CurseForge", 0xFFF16436), Map.entry("Modrinth", 0xFF1BD96A),
		Map.entry("Prism", 0xFF7F6CFF), Map.entry("MultiMC", 0xFF9AA0A6), Map.entry("PolyMC", 0xFF9AA0A6),
		Map.entry("ATLauncher", 0xFF5DA9E9), Map.entry("GDLauncher", 0xFFE66E3D), Map.entry("Lunar", 0xFF5A8CFF),
		Map.entry("Badlion", 0xFFE34A4A), Map.entry("Feather", 0xFF7EC8FF), Map.entry("Technic", 0xFFE0A030),
		Map.entry("FTB", 0xFFE04848), Map.entry("TLauncher", 0xFF3CB4E6), Map.entry("Saturn", 0xFFB27CFF),
		Map.entry(MinecraftScanner.CURRENT, 0xFFFFD24A), Map.entry(MinecraftScanner.CUSTOM, 0xFFB0B0C4));

	private String pendingFolder = "";
	private int listScroll;
	private int listContent;
	private int seenVersion = -1;
	private String folderMsg = "";

	public WrappedSettingsScreen(@Nullable Screen parent) {
		super("Minecraft Wrapped", parent);
	}

	@Override
	protected void build() {
		WrappedConfig cfg = WrappedConfig.get();
		seenVersion = WrappedManager.version();
		master(() -> cfg.enabled, v -> cfg.enabled = v, "Master switch (same as Mod Hub). Off: no menu buttons, /wrapped is disabled.");

		Section scan = section("Scan");
		info(scan, "Status", this::status);
		info(scan, "Found", () -> {
			MinecraftScanner.Progress p = WrappedManager.progress();
			return p.launchers.get() + " launchers, " + p.instances.get() + " folders, " + p.files.get() + " files";
		});
		buttons(scan, new String[] {"Re-scan Computer", "Open Wrapped"}, new Runnable[] {
			WrappedManager::startScan,
			() -> Minecraft.getInstance().gui.setScreen(new WrappedScreen(this))
		}, new String[] {"Search the whole computer again for Minecraft data (runs in the background).", "Play the Wrapped slideshow."});

		if (MacPermissions.isMac()) {
			Section mac = section("Mac Permissions");
			info(mac, "Folder access", () -> {
				if (!MacPermissions.probed()) {
					return "Checking...";
				}
				List<String> b = MacPermissions.blockedFolders();
				return b.isEmpty() ? "OK: protected folders can be read" : "Blocked: " + MacPermissions.shortList();
			});
			note(mac, "macOS asks before apps can read Documents, Desktop, Downloads and some Library folders. If launchers there are missing, allow access, then re-scan.");
			buttons(mac, new String[] {"Grant Mac Permission", "Re-scan Now"}, new Runnable[] {
				() -> MacPermissions.requestAccess(() -> Minecraft.getInstance().execute(WrappedManager::startScan)),
				WrappedManager::startScan
			}, new String[] {"Checks the protected folders, which makes macOS show its own allow question, then re-scans.", "Search again after allowing access."});
			buttons(mac, new String[] {"Open Full Disk Access", "Open Files & Folders"}, new Runnable[] {
				() -> MacPermissions.openFullDiskAccess(),
				() -> MacPermissions.openFilesAndFolders()
			}, new String[] {"Opens System Settings > Privacy & Security > Full Disk Access.", "Opens System Settings > Privacy & Security > Files & Folders."});
			note(mac, "Turn on the app that runs Minecraft (your launcher, e.g. Saturn Client) or its Java, then press Re-scan Now.");
			toggle(mac, "Show permission banner in Wrapped", () -> !cfg.hideMacPermissionBanner, v -> cfg.hideMacPermissionBanner = !v, null);
		}

		Section tf = section("Timeframe");
		List<Integer> years = new ArrayList<>(WrappedManager.timeframes());
		// keep the segmented control short: this year, up to 3 more years with data, All Time
		List<Integer> shown = new ArrayList<>();
		for (Integer y : years) {
			if (y == 0 || shown.size() < 4) {
				shown.add(y);
			}
		}
		int sel = WrappedManager.selectedYear();
		if (!shown.contains(sel)) {
			shown.add(shown.size() - 1, sel);
		}
		String[] labels = new String[shown.size()];
		for (int i = 0; i < labels.length; i++) {
			labels[i] = WrappedManager.label(shown.get(i));
		}
		segmented(tf, "Year", labels, () -> Math.max(0, shown.indexOf(WrappedManager.selectedYear())), i -> {
			int y = shown.get(i);
			cfg.year = y == WrappedManager.currentYear() ? -1 : y;
		}, "Which year the Wrapped covers. Also switchable in the slideshow (Timeframe button).");

		Section opt = section("Options");
		toggle(opt, "Deep Home Scan", () -> cfg.deepScan, v -> cfg.deepScan = v,
			"Besides the known launcher folders, walk your home folder (Documents, Desktop, Downloads, Games, Application Support...) "
				+ "for any folder that looks like Minecraft. Skips caches, Library, Music, Movies, node_modules, .git and the Trash.");
		slider(opt, "Deep scan depth", 2, 10, 1, () -> cfg.deepDepth, v -> cfg.deepDepth = (int) Math.round(v), " folders",
			"How many folders deep the home scan goes. Higher finds more but takes longer. Re-scan to apply.");
		toggle(opt, "Auto-advance Slides", () -> cfg.autoAdvance, v -> cfg.autoAdvance = v, "Move to the next slide by itself (Space pauses).");
		slider(opt, "Seconds per slide", 3, 20, 1, () -> cfg.slideSeconds, v -> cfg.slideSeconds = (int) Math.round(v), " s", null);
		toggle(opt, "Wrapped button on Title & Pause", () -> cfg.menuButtons, v -> cfg.menuButtons = v,
			"The small Wrapped button in the top-left corner of the title screen and pause menu.");

		Section mus = section("Music");
		java.util.List<String> ids = new java.util.ArrayList<>(WrappedMusic.TRACKS.keySet());
		buttons(mus, new String[] {"< Previous track", "Next track >"}, new Runnable[] {
			() -> shiftTrack(ids, -1),
			() -> shiftTrack(ids, 1)
		}, new String[] {"Pick the music disc played during the Wrapped slideshow.", "Pick the music disc played during the Wrapped slideshow."});
		info(mus, "Track", () -> WrappedMusic.name(cfg.musicTrack) + "  (" + (ids.indexOf(WrappedMusic.normalize(cfg.musicTrack)) + 1) + "/" + ids.size() + ")");
		slider(mus, "Music volume", 0, 100, 5, () -> Math.round(cfg.musicVolume * 100), v -> {
			cfg.musicVolume = (float) (Math.round(v) / 100.0);
			WrappedMusic.restart();
		}, "%", "Volume of the Wrapped music (also follows Minecraft's Music volume slider).");
		note(mus, "In the slideshow: click the music button to mute or unmute, right-click it to switch tracks.");

		Section ex = section("Extra Folders");
		note(ex, "Add any other folder with Minecraft data (a game folder, an instances folder or a whole drive folder).");
		textField(ex, "Folder", () -> pendingFolder, s -> pendingFolder = s, "/Users/you/Games/MyMinecraft", 512, "Paste a folder path. ~ means your home folder.");
		buttons(ex, new String[] {"Add folder"}, new Runnable[] {this::addFolder}, null);
		if (!folderMsg.isEmpty()) {
			note(ex, folderMsg);
		}
		for (String f : new ArrayList<>(cfg.extraFolders)) {
			row(ex, 17, (g, x, y, w) -> {
				g.text(font, clip(f, w - 70), x + 8, y + 5, Ui.C_TEXT, false);
				chip(g, x + w - 58, y + 1, 50, 14, "Remove", false, () -> {
					cfg.extraFolders.remove(f);
					save();
					rebuildWidgets();
				}, "Stop scanning this folder (re-scan to apply).");
			});
		}
	}

	private void shiftTrack(java.util.List<String> ids, int d) {
		WrappedConfig cfg = WrappedConfig.get();
		int i = Math.max(0, ids.indexOf(WrappedMusic.normalize(cfg.musicTrack)));
		cfg.musicTrack = ids.get(Math.floorMod(i + d, ids.size()));
		save();
		WrappedMusic.restart();
	}

	private void addFolder() {
		WrappedConfig cfg = WrappedConfig.get();
		String s = pendingFolder.trim();
		Path p = WrappedManager.expand(s);
		if (p == null || !Files.isDirectory(p)) {
			folderMsg = "That folder does not exist: " + s;
		} else if (cfg.extraFolders.contains(s)) {
			folderMsg = "Already in the list.";
		} else {
			cfg.extraFolders.add(s);
			folderMsg = "Added. Re-scan Computer to include it.";
			pendingFolder = "";
			save();
		}
		rebuildWidgets();
	}

	private String status() {
		MinecraftScanner.Progress p = WrappedManager.progress();
		if (WrappedManager.scanning()) {
			return p.phase + " (" + p.dirs.get() + " folders)";
		}
		if (p.error != null) {
			return "Scan error: " + p.error;
		}
		DataAggregator.RawData raw = WrappedManager.raw();
		if (raw == null) {
			return "Not scanned yet";
		}
		return "Done in " + String.format("%.1f", WrappedManager.scanMs() / 1000.0) + "; " + raw.sessions.size() + " sessions, "
			+ raw.worlds.size() + " worlds";
	}

	@Override
	protected void save() {
		WrappedConfig.save();
	}

	@Override
	protected String subtitle() {
		return "Settings & Scan";
	}

	@Override
	protected String footerLeft() {
		return "/wrapped  \u00b7  /wrapped settings  \u00b7  Esc close";
	}

	@Override
	protected String footerRight() {
		return "Only reads files. Nothing leaves your computer.";
	}

	@Override
	protected int preferredWidth() {
		return 600;
	}

	@Override
	protected int preferredHeight() {
		return 340;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return panelWidth >= 460 ? (int) (panelWidth * 0.44) : 0;
	}

	@Override
	public void tick() {
		super.tick();
		if (seenVersion != WrappedManager.version()) {
			rebuildWidgets();
		}
	}

	@Override
	protected void init() {
		WrappedManager.ensureScanned();
		super.init();
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		List<Instance> list = WrappedManager.instances();
		Ui.rrb(g, rx, ry, rw, rh, 5, Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Discovered launchers & instances (" + list.size() + ")", rx + 8, ry + 6, Ui.C_TEXT, false);
		int top = ry + 20;
		int bottom = ry + rh - 4;
		setClip(rx, top, rx + rw, bottom);
		g.enableScissor(rx, top, rx + rw, bottom);
		int y = top - listScroll;
		if (list.isEmpty()) {
			g.text(font, WrappedManager.scanning() ? "Searching..." : "Nothing found yet.", rx + 8, y + 4, Ui.C_SUB, false);
		}
		for (Instance in : list) {
			int h = 34;
			if (y + h >= top && y <= bottom) {
				Ui.rr(g, rx + 4, y, rw - 12, h - 3, 4, 0xFF1E1E2A);
				int c = LAUNCHER_COLORS.getOrDefault(in.launcher, 0xFFB0B0C4);
				int tagW = font.width(in.launcher) + 8;
				Ui.rr(g, rx + 8, y + 3, tagW, 11, 3, Ui.withAlpha(c, 0x40));
				g.text(font, in.launcher, rx + 12, y + 5, c, false);
				g.text(font, clip(in.name, rw - 24 - tagW), rx + 12 + tagW, y + 5, Ui.C_TEXT, false);
				String counts = in.worlds + " worlds \u00b7 " + in.logs + " logs \u00b7 " + in.mods + " mods \u00b7 " + in.screenshots + " shots";
				g.text(font, clip(counts, rw - 24), rx + 8, y + 15, Ui.C_SUB, false);
				g.text(font, clip(in.dir.toString(), rw - 24), rx + 8, y + 24, 0xFF6C6C84, false);
			}
			y += h;
		}
		listContent = list.size() * 34;
		g.disableScissor();
		scrollbar(g, rx + rw - 5, top, bottom - top, listContent, listScroll);
		setClip(0, 0, width, height);
	}

	@Override
	protected boolean scrollRightPane(double x, double y, double amount) {
		int view = rh - 24;
		listScroll = Math.max(0, Math.min(Math.max(0, listContent - view), listScroll + (int) Math.round(-amount * 20)));
		return true;
	}
}
