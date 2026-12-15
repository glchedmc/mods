package dev.glchd.modhub.getmods;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.modhub.ModHubClient;
import dev.glchd.modhub.ui.ThemedScreen;
import dev.glchd.modhub.ui.Ui;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Get Mods: search Modrinth, CurseForge (with your own key) and Google Drive folders, install into the mods folder,
 * check installed mods for updates, and stage removals. Fabric can't load mods while the game runs, so every change
 * shows "Restart required" with a Quit button.
 */
public class GetModsScreen extends ThemedScreen {
	public static final String[] TABS = {"Modrinth", "CurseForge", "Google Drive", "Installed", "Settings"};
	public static final int T_MODRINTH = 0, T_CURSEFORGE = 1, T_DRIVE = 2, T_INSTALLED = 3, T_SETTINGS = 4;
	private static final int RES_H = 38;
	private static final int JAR_H = 24;
	private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "mod_hub-get-mods");
		t.setDaemon(true);
		return t;
	});

	// state kept across reopen within a session
	private static int tab = T_MODRINTH;
	private static String mrQuery = "";
	private static String cfQuery = "";
	private static List<ModResult> mrResults = new ArrayList<>();
	private static List<ModResult> cfResults = new ArrayList<>();
	private static final Map<Integer, DriveClient.Listing> driveListings = new HashMap<>();
	private static int driveFolder = 0;
	private static final Set<String> installedKeys = new HashSet<>();
	private static final Map<String, ModrinthClient.Version> updates = new HashMap<>();

	public enum Stage { NONE, RESOLVING, CONFIRM, DOWNLOADING, CONFLICT }

	public volatile Stage stage = Stage.NONE;
	public @Nullable Plan plan;
	public String status = "";
	public int statusColor = Ui.C_SUB;
	public volatile boolean busy;
	private String newFolder = "";
	private List<ModsFolder.Jar> jars = new ArrayList<>();
	/** GUI-space centres of every button drawn this frame, by key (used by the client test to click real positions). */
	public final Map<String, int[]> buttons = new HashMap<>();

	public GetModsScreen(@Nullable Screen parent) {
		super("Get Mods", parent);
	}

	public static int tab() {
		return tab;
	}

	public static void resetSession() {
		tab = T_MODRINTH;
		mrQuery = "";
		cfQuery = "";
		mrResults = new ArrayList<>();
		cfResults = new ArrayList<>();
		driveListings.clear();
		driveFolder = 0;
		installedKeys.clear();
		updates.clear();
	}

	public List<ModResult> results() {
		return switch (tab) {
			case T_MODRINTH -> mrResults;
			case T_CURSEFORGE -> cfResults;
			case T_DRIVE -> driveResults();
			default -> List.of();
		};
	}

	@Override
	protected String subtitle() {
		return "Modrinth · CurseForge · Google Drive  ·  Minecraft " + ModsFolder.mcVersion() + " Fabric";
	}

	@Override
	protected int preferredWidth() {
		return 470;
	}

	@Override
	protected int preferredHeight() {
		return 440;
	}

	// ------------------------------------------------------------------ async helper
	private <T> void async(String msg, Callable<T> work, Consumer<T> done) {
		busy = true;
		status(msg, Ui.C_SUB);
		POOL.execute(() -> {
			try {
				T v = work.call();
				Minecraft.getInstance().execute(() -> {
					busy = false;
					done.accept(v);
					refresh();
				});
			} catch (Throwable t) {
				ModHubClient.LOGGER.info("Get Mods: {} failed: {}", msg, t.toString());
				String m = t.getMessage() == null ? t.toString() : t.getMessage();
				Minecraft.getInstance().execute(() -> {
					busy = false;
					if (stage == Stage.RESOLVING || stage == Stage.DOWNLOADING) {
						stage = Stage.NONE;
						plan = null;
					}
					status(m, Ui.C_BAD);
					refresh();
				});
			}
		});
	}

	private void status(String s, int color) {
		status = s;
		statusColor = color;
	}

	/** Rebuild rows (heights depend on results and plan); keeps text-field values through their suppliers. */
	public void refresh() {
		if (Minecraft.getInstance().gui.screen() == this) {
			rebuildWidgets();
		}
	}

	// ------------------------------------------------------------------ actions
	public void setTab(int t) {
		tab = t;
		stage = Stage.NONE;
		if (plan != null) {
			Installer.cancel(plan);
		}
		plan = null;
		status("", Ui.C_SUB);
		if (t == T_INSTALLED) {
			jars = ModsFolder.list();
		}
		if (t == T_DRIVE && !driveListings.containsKey(driveFolder)) {
			loadDrive();
		}
		refresh();
	}

	public void search() {
		String mc = ModsFolder.mcVersion();
		if (tab == T_MODRINTH) {
			String q = mrQuery.trim();
			async("Searching Modrinth for \"" + q + "\"…", () -> {
				List<ModResult> r = ModrinthClient.search(q, mc);
				markInstalled(r);
				return r;
			}, r -> {
				mrResults = r;
				status(r.isEmpty() ? "No Fabric " + mc + " mods match \"" + q + "\" on Modrinth." : r.size() + " Fabric " + mc + " mods on Modrinth", r.isEmpty() ? Ui.C_WARN : Ui.C_SUB);
			});
		} else if (tab == T_CURSEFORGE) {
			if (!CurseForgeClient.hasKey()) {
				status("Add your free CurseForge API key in Settings first.", Ui.C_WARN);
				return;
			}
			String q = cfQuery.trim();
			async("Searching CurseForge for \"" + q + "\"…", () -> {
				List<ModResult> r = CurseForgeClient.search(q, mc);
				markInstalled(r);
				return r;
			}, r -> {
				cfResults = r;
				status(r.isEmpty() ? "No Fabric " + mc + " mods match \"" + q + "\" on CurseForge." : r.size() + " Fabric " + mc + " mods on CurseForge", r.isEmpty() ? Ui.C_WARN : Ui.C_SUB);
			});
		}
	}

	private static void markInstalled(List<ModResult> rs) {
		Map<String, String> projects = Installer.installedProjects();
		Set<String> keys = new HashSet<>();
		for (ModResult r : rs) {
			boolean have = switch (r.source) {
				case "Modrinth" -> projects.containsKey(r.id) || Installer.presentBySlug(r.slug);
				case "CurseForge" -> Installer.presentBySlug(r.slug);
				default -> r.fileName != null && ModsFolder.list().stream().anyMatch(j -> j.file().equals(r.fileName) && !Pending.isStagedForRemoval(j.file()));
			};
			if (have) {
				keys.add(r.source + ":" + r.id);
			}
		}
		synchronized (installedKeys) {
			for (ModResult r : rs) {
				installedKeys.remove(r.source + ":" + r.id);
			}
			installedKeys.addAll(keys);
		}
	}

	public boolean isInstalled(ModResult r) {
		synchronized (installedKeys) {
			return installedKeys.contains(r.source + ":" + r.id);
		}
	}

	public List<String[]> driveFolders() {
		List<String[]> out = new ArrayList<>();
		GetModsConfig cfg = GetModsConfig.get();
		if (cfg.glchdFolder) {
			out.add(new String[] {GetModsConfig.GLCHD_FOLDER, "GLCHD Mods"});
		}
		int n = 1;
		for (String link : cfg.driveFolders) {
			String id = DriveClient.folderId(link);
			if (id != null) {
				out.add(new String[] {id, "Folder " + (++n)});
			}
		}
		return out;
	}

	public void loadDrive() {
		List<String[]> fs = driveFolders();
		if (fs.isEmpty()) {
			status("No Drive folders. Add one in Settings.", Ui.C_WARN);
			return;
		}
		int idx = Math.min(driveFolder, fs.size() - 1);
		String[] f = fs.get(idx);
		String mc = ModsFolder.mcVersion();
		async("Listing " + f[1] + " on Google Drive…", () -> {
			DriveClient.Listing l = DriveClient.listForVersion(f[0], f[1], mc);
			markInstalled(toResults(l));
			return l;
		}, l -> {
			driveListings.put(idx, l);
			status(l.jars().size() + " jars for Minecraft " + mc + " · " + l.note(), l.jars().isEmpty() ? Ui.C_WARN : Ui.C_SUB);
		});
	}

	private static List<ModResult> toResults(DriveClient.Listing l) {
		List<ModResult> out = new ArrayList<>();
		for (DriveClient.Entry e : l.jars()) {
			String title = e.name().replaceAll("(?i)\\.jar$", "");
			ModResult r = new ModResult("Google Drive", e.id(), "", title, "", 0, l.folderName(), null, "https://drive.google.com/file/d/" + e.id() + "/view");
			r.fileName = e.name();
			out.add(r);
		}
		return out;
	}

	private List<ModResult> driveResults() {
		DriveClient.Listing l = driveListings.get(driveFolder);
		return l == null ? List.of() : toResults(l);
	}

	public void install(ModResult r) {
		if (busy) {
			return;
		}
		if (r.source.equals("CurseForge") && !r.thirdPartyAllowed) {
			openLink(r.pageUrl);
			return;
		}
		stage = Stage.RESOLVING;
		async("Checking " + r.title + " and what it needs…", () -> switch (r.source) {
			case "Modrinth" -> Installer.modrinth(r.id, r.title);
			case "CurseForge" -> Installer.curseforge(r);
			default -> Installer.drive(r);
		}, p -> {
			plan = p;
			stage = Stage.CONFIRM;
			status(p.toInstall().isEmpty() ? r.title + " is already installed." : "Check the files below, then press Install.", p.toInstall().isEmpty() ? Ui.C_GOOD : Ui.C_SUB);
		});
	}

	public void installUpdate(ModsFolder.Jar jar, ModrinthClient.Version v) {
		if (busy) {
			return;
		}
		stage = Stage.RESOLVING;
		String title = jar.label();
		async("Checking the update for " + title + "…", () -> Installer.modrinthFromVersion(v.projectId(), title, v), p -> {
			plan = p;
			stage = Stage.CONFIRM;
			status("Update " + title + " to " + v.number() + "? Check the files below.", Ui.C_SUB);
		});
	}

	public void confirm() {
		Plan p = plan;
		if (p == null || busy) {
			return;
		}
		if (p.toInstall().isEmpty()) {
			cancelPlan();
			return;
		}
		stage = Stage.DOWNLOADING;
		async("Downloading and checking " + p.toInstall().size() + " file(s)…", () -> {
			Installer.download(p);
			return p;
		}, done -> {
			if (!done.conflicts().isEmpty()) {
				stage = Stage.CONFLICT;
				status("A different version is already installed. Replace it?", Ui.C_WARN);
			} else {
				commit(false);
			}
		});
	}

	public void commit(boolean replace) {
		Plan p = plan;
		if (p == null) {
			return;
		}
		try {
			List<String> done = Installer.commit(p, replace);
			status(done.isEmpty() ? "Nothing to install." : "Done: " + String.join(", ", done) + ". Restart Minecraft to load it.", done.isEmpty() ? Ui.C_SUB : Ui.C_GOOD);
		} catch (Exception e) {
			Installer.cancel(p);
			status("Install failed: " + e.getMessage(), Ui.C_BAD);
		}
		plan = null;
		stage = Stage.NONE;
		jars = ModsFolder.list();
		List<ModResult> all = new ArrayList<>(mrResults);
		all.addAll(cfResults);
		all.addAll(driveResults());
		POOL.execute(() -> {
			markInstalled(all);
			Minecraft.getInstance().execute(this::refresh);
		});
		refresh();
	}

	public void cancelPlan() {
		if (plan != null) {
			Installer.cancel(plan);
		}
		plan = null;
		stage = Stage.NONE;
		status("Cancelled. Nothing was installed.", Ui.C_SUB);
		refresh();
	}

	public void checkUpdates() {
		String mc = ModsFolder.mcVersion();
		async("Checking Modrinth for updates…", () -> {
			List<ModsFolder.Jar> js = ModsFolder.list();
			Map<String, ModsFolder.Jar> byHash = new HashMap<>();
			for (ModsFolder.Jar j : js) {
				byHash.put(Installer.sha512(j), j);
			}
			Map<String, ModrinthClient.Version> found = new HashMap<>();
			for (Map.Entry<String, ModrinthClient.Version> e : ModrinthClient.updates(new ArrayList<>(byHash.keySet()), mc).entrySet()) {
				ModsFolder.Jar j = byHash.get(e.getKey());
				ModrinthClient.Version v = e.getValue();
				if (j != null && v.sha512() != null && !v.sha512().equalsIgnoreCase(e.getKey())) {
					found.put(j.file(), v);
				}
			}
			return found;
		}, found -> {
			updates.clear();
			updates.putAll(found);
			jars = ModsFolder.list();
			status(found.isEmpty() ? "Everything Modrinth knows about is up to date." : found.size() + " update(s) available.", found.isEmpty() ? Ui.C_GOOD : Ui.C_WARN);
		});
	}

	public void toggleRemove(ModsFolder.Jar j) {
		if (Pending.isStagedForRemoval(j.file())) {
			Pending.unstageRemoval(j.file());
			status("Kept " + j.file() + ".", Ui.C_SUB);
		} else {
			Pending.stageRemoval(j.file());
			status(j.file() + " will be removed when you restart.", Ui.C_WARN);
		}
		Installer.invalidate();
		refresh();
	}

	public void addFolder() {
		String id = DriveClient.folderId(newFolder);
		if (id == null) {
			status("That doesn't look like a Google Drive folder link.", Ui.C_BAD);
			return;
		}
		GetModsConfig cfg = GetModsConfig.get();
		if (!cfg.driveFolders.contains(newFolder.trim())) {
			cfg.driveFolders.add(newFolder.trim());
			cfg.save();
		}
		newFolder = "";
		status("Added folder " + id + ". Open the Google Drive tab to browse it.", Ui.C_GOOD);
		refresh();
	}

	public static void quitGame() {
		Minecraft mc = Minecraft.getInstance();
		ModHubClient.LOGGER.info("Get Mods: quitting so {} pending change(s) can apply", Pending.count());
		if (mc.level != null) {
			mc.disconnectWithSavingScreen();
		}
		mc.stop();
	}

	private void openLink(String url) {
		try {
			ConfirmLinkScreen.confirmLinkNow(this, URI.create(url));
		} catch (Exception e) {
			status("Open " + url + " in your browser.", Ui.C_WARN);
		}
	}

	// ------------------------------------------------------------------ layout
	@Override
	protected void build() {
		clearWidgets();
		Section s = section("GET MODS");
		row(s, 22, this::drawTabs);
		if (Pending.count() > 0) {
			row(s, 48, this::drawRestart);
		}
		switch (tab) {
			case T_MODRINTH -> {
				textField(s, "Search Modrinth (Fabric " + ModsFolder.mcVersion() + ")", () -> mrQuery, v -> mrQuery = v, "e.g. sodium, minimap, shaders…", 80, "Press Enter or Search");
				row(s, 20, (g, x, y, w) -> btn("search", g, x + 8, y + 2, 70, 15, busy ? "…" : "Search", false, this::search, "Search Modrinth"));
				searchBody(s);
			}
			case T_CURSEFORGE -> {
				if (!CurseForgeClient.hasKey()) {
					note(s, "CurseForge needs an API key, and its rules give each person or app their own (sharing one isn't allowed), so none is built in. A personal key is free: sign in at console.curseforge.com, open API Keys, copy yours, and paste it in Settings.");
					row(s, 20, (g, x, y, w) -> btn("openSettings", g, x + 8, y + 2, 110, 15, "Open Settings", false, () -> setTab(T_SETTINGS), null));
				} else {
					textField(s, "Search CurseForge (Fabric " + ModsFolder.mcVersion() + ")", () -> cfQuery, v -> cfQuery = v, "e.g. jei, journeymap…", 80, "Press Enter or Search");
					row(s, 20, (g, x, y, w) -> btn("search", g, x + 8, y + 2, 70, 15, busy ? "…" : "Search", false, this::search, "Search CurseForge"));
					searchBody(s);
				}
			}
			case T_DRIVE -> {
				row(s, 20, this::drawDriveFolders);
				searchBody(s);
				note(s, "Drive folders are read without a Google sign-in, so a folder must be shared as \"Anyone with the link\". Jars are matched to this Minecraft version automatically.");
			}
			case T_INSTALLED -> {
				row(s, 20, (g, x, y, w) -> {
					btn("checkUpdates", g, x + 8, y + 2, 120, 15, "Check for updates", false, this::checkUpdates, "Ask Modrinth which of these jars have newer Fabric " + ModsFolder.mcVersion() + " versions");
					btn("refreshInstalled", g, x + 132, y + 2, 60, 15, "Refresh", false, () -> {
						jars = ModsFolder.list();
						refresh();
					}, null);
				});
				statusRow(s);
				planRows(s);
				note(s, "Removing a mod waits for a restart (the game has the jar open). Updates replace the old jar on restart, too.");
				if (jars.isEmpty()) {
					jars = ModsFolder.list();
				}
				row(s, Math.max(1, jars.size()) * JAR_H + 2, this::drawJars);
			}
			case T_SETTINGS -> {
				GetModsConfig cfg = GetModsConfig.get();
				textField(s, "Your CurseForge API key", () -> cfg.curseforgeKey, v -> cfg.curseforgeKey = v.trim(), "paste your key from console.curseforge.com", 200, "Saved only on this computer (config/mod_hub/get-mods.json)");
				note(s, "Why paste a key? CurseForge's API only works with a key, and its terms don't let apps share one, so Get Mods uses yours. It's free: console.curseforge.com > API Keys. Mods whose authors turned off downloads in other apps show \"Open on CurseForge\" instead of Install.");
				toggle(s, "Show the GLCHD Mods folder", () -> cfg.glchdFolder, v -> {
					cfg.glchdFolder = v;
					driveListings.clear();
				}, "The shared GLCHD Mods folder on Google Drive");
				textField(s, "Add a Google Drive folder link", () -> newFolder, v -> newFolder = v, "https://drive.google.com/drive/folders/…", 300, "Press Enter or Add folder");
				row(s, 20, (g, x, y, w) -> btn("addFolder", g, x + 8, y + 2, 80, 15, "Add folder", false, this::addFolder, null));
				for (String link : new ArrayList<>(cfg.driveFolders)) {
					row(s, 18, (g, x, y, w) -> {
						g.text(font, clip(link, w - 90), x + 8, y + 5, Ui.C_SUB, false);
						btn("removeFolder:" + link, g, x + w - 70, y + 2, 62, 14, "Remove", false, () -> {
							cfg.driveFolders.remove(link);
							cfg.save();
							driveListings.clear();
							driveFolder = 0;
							refresh();
						}, null);
					});
				}
				statusRow(s);
			}
			default -> {
			}
		}
	}

	private void searchBody(Section s) {
		statusRow(s);
		planRows(s);
		List<ModResult> rs = results();
		row(s, Math.max(1, rs.size()) * RES_H + 2, this::drawResults);
	}

	private void statusRow(Section s) {
		row(s, 14, (g, x, y, w) -> {
			if (!status.isEmpty()) {
				g.text(font, clip(status, w - 16), x + 8, y + 3, statusColor, false);
				Hit h = hit(x + 8, y, w - 16, 12);
				if (h != null && font.width(status) > w - 16) {
					h.tip = wrap(status, 260);
				}
			}
		});
	}

	public List<String> planLines() {
		List<String> out = new ArrayList<>();
		Plan p = plan;
		if (p == null) {
			return out;
		}
		if (stage == Stage.CONFLICT) {
			for (Plan.Item it : p.conflicts()) {
				ModsFolder.Jar old = it.conflict;
				String oldV = old.meta() == null ? old.file() : old.meta().name() + " " + old.meta().version();
				String newV = it.meta == null ? it.fileName : it.meta.version();
				out.add(oldV + " (" + old.file() + ") is already installed.");
				out.add("Replace it with " + newV + " (" + it.fileName + ")? The old file is removed when you restart.");
			}
			return out;
		}
		out.add("From " + p.source + ":");
		for (Plan.Item it : p.items) {
			if (it.skip != null) {
				out.add("  ✓ " + it.title + " — " + it.skip + (it.dependency ? " (required)" : ""));
			} else {
				out.add("  + " + it.label() + "  ·  " + it.fileName + (it.size > 0 ? "  ·  " + ModsFolder.size(it.size) : "") + (it.dependency ? "  (required)" : ""));
			}
		}
		out.addAll(p.notes);
		out.add("Saves to: " + ModsFolder.dir());
		return out;
	}

	private void planRows(Section s) {
		if (plan == null || (stage != Stage.CONFIRM && stage != Stage.CONFLICT && stage != Stage.DOWNLOADING)) {
			return;
		}
		List<String> lines = planLines();
		row(s, 8 + lines.size() * 11 + 22, (g, x, y, w) -> {
			int h = 8 + lines.size() * 11 + 18;
			Ui.rrb(g, x + 6, y, w - 12, h, 4, 0xFF111118, stage == Stage.CONFLICT ? Ui.C_WARN : Ui.C_ACCENT);
			for (int i = 0; i < lines.size(); i++) {
				String l = lines.get(i);
				int c = l.startsWith("  ✓") ? 0xFF7A7A90 : l.startsWith("  +") ? Ui.C_TEXT : Ui.C_SUB;
				g.text(font, clip(l, w - 28), x + 12, y + 5 + i * 11, c, false);
			}
			int by = y + 6 + lines.size() * 11;
			if (stage == Stage.CONFIRM) {
				boolean any = plan != null && !plan.toInstall().isEmpty();
				btn("confirm", g, x + 12, by, 70, 14, any ? "Install" : "OK", true, this::confirm, any ? "Download, check the hash, then put it in your mods folder" : null);
				btn("cancel", g, x + 86, by, 60, 14, "Cancel", false, this::cancelPlan, null);
			} else if (stage == Stage.CONFLICT) {
				btn("replace", g, x + 12, by, 70, 14, "Replace", true, () -> commit(true), "Install the new one; the old jar is removed on restart");
				btn("keep", g, x + 86, by, 70, 14, "Keep old", false, () -> commit(false), "Don't replace it");
			} else {
				g.text(font, "Downloading…", x + 12, by + 3, Ui.C_SUB, false);
			}
		});
	}

	// ------------------------------------------------------------------ drawing
	private void btn(String key, GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean sel, Runnable run, @Nullable String tip) {
		Hit hh = chip(g, x, y, w, h, label, sel, run, tip);
		if (hh != null) {
			buttons.put(key, new int[] {x + w / 2, y + h / 2});
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		buttons.clear();
		super.extractBackground(g);
	}

	private void drawTabs(GuiGraphicsExtractor g, int x, int y, int w) {
		int n = TABS.length;
		int bw = (w - 16 - (n - 1) * 3) / n;
		for (int i = 0; i < n; i++) {
			final int t = i;
			String label = TABS[i];
			if (i == T_INSTALLED && Pending.count() > 0) {
				label = label + " •";
			}
			btn("tab:" + TABS[i], g, x + 8 + i * (bw + 3), y + 3, bw, 15, label, tab == i, () -> setTab(t), null);
		}
	}

	private void drawRestart(GuiGraphicsExtractor g, int x, int y, int w) {
		Ui.rrb(g, x + 6, y + 1, w - 12, 44, 4, 0xFF221E10, Ui.C_WARN);
		int n = Pending.count();
		g.text(font, "Restart required", x + 12, y + 6, Ui.C_WARN, false);
		g.text(font, clip(n + (n == 1 ? " change waits" : " changes wait") + " for a restart. Minecraft can't load or remove mods while it's running.", w - 120), x + 12, y + 18, Ui.C_TEXT, false);
		g.text(font, "Hover for the list", x + 12, y + 30, 0xFF8A846A, false);
		Hit list = hit(x + 12, y + 28, 90, 12);
		if (list != null) {
			list.tip = Pending.lines();
		}
		btn("quit", g, x + w - 98, y + 15, 86, 16, "Quit game now", true, GetModsScreen::quitGame, "Saves your world and closes Minecraft. Start it again to use the new mods.");
	}

	private void drawDriveFolders(GuiGraphicsExtractor g, int x, int y, int w) {
		List<String[]> fs = driveFolders();
		int bx = x + 8;
		for (int i = 0; i < fs.size() && bx < x + w - 80; i++) {
			final int idx = i;
			int bw = Math.max(60, font.width(fs.get(i)[1]) + 12);
			btn("drive:" + i, g, bx, y + 2, bw, 15, fs.get(i)[1], driveFolder == i, () -> {
				driveFolder = idx;
				if (!driveListings.containsKey(idx)) {
					loadDrive();
				}
				refresh();
			}, fs.get(i)[0]);
			bx += bw + 3;
		}
		btn("driveRefresh", g, x + w - 70, y + 2, 62, 15, "Refresh", false, () -> {
			driveListings.remove(driveFolder);
			loadDrive();
		}, null);
	}

	private void drawResults(GuiGraphicsExtractor g, int x, int y, int w) {
		List<ModResult> rs = results();
		if (rs.isEmpty()) {
			String msg = busy ? "Loading…" : tab == T_DRIVE ? "Nothing listed yet." : "Type a search and press Enter.";
			g.text(font, msg, x + 10, y + 6, Ui.C_SUB, false);
			return;
		}
		for (int i = 0; i < rs.size(); i++) {
			ModResult r = rs.get(i);
			int ry = y + i * RES_H;
			int rx = x + 4, rw = w - 8;
			boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + RES_H - 2;
			Ui.rrb(g, rx, ry, rw, RES_H - 2, 4, hover ? 0xFF1C1C27 : 0xFF14141C, hover ? 0xFF33334A : Ui.C_CARD_BORDER);
			// icon (or a letter tile while it loads)
			Identifier icon = IconCache.get(r.iconUrl);
			if (icon != null) {
				IconCache.draw(g, icon, rx + 4, ry + 4, 28);
			} else {
				int c = 0xFF000000 | (r.title.hashCode() & 0x5F5F5F) | 0x202030;
				Ui.rr(g, rx + 4, ry + 4, 28, 28, 4, c);
				String l = r.source.equals("Google Drive") ? "▣" : r.title.isEmpty() ? "?" : r.title.substring(0, 1).toUpperCase(Locale.ROOT);
				g.text(font, l, rx + 18 - font.width(l) / 2, ry + 14, 0xFFFFFFFF, false);
			}
			boolean have = isInstalled(r);
			boolean cfBlocked = r.source.equals("CurseForge") && !r.thirdPartyAllowed;
			String label = cfBlocked ? "Open on CurseForge" : have ? "Installed" : "Install";
			int bw = cfBlocked ? 100 : 54;
			int bx = rx + rw - 6 - bw;
			int tx = rx + 38;
			int tmax = bx - tx - 6;
			String by = r.author.isEmpty() ? "" : " by " + r.author;
			g.text(font, clip(r.title, tmax), tx, ry + 4, Ui.C_TEXT, false);
			int tw = Math.min(font.width(r.title), tmax);
			if (!by.isEmpty() && tw + font.width(by) < tmax) {
				g.text(font, by, tx + tw, ry + 4, Ui.C_SUB, false);
			}
			String meta = r.source.equals("Google Drive") ? (r.fileName == null ? "" : r.fileName) : "↓ " + ModsFolder.downloads(r.downloads) + " downloads · " + r.source;
			g.text(font, clip(meta, tmax), tx, ry + 15, 0xFF7C7C96, false);
			g.text(font, clip(r.description, tmax), tx, ry + 26, 0xFF9A9AB0, false);
			final ModResult target = r;
			if (have && !cfBlocked) {
				Ui.rrb(g, bx, ry + 11, bw, 14, 4, 0xFF17221B, 0xFF2F5A3C);
				g.text(font, label, bx + (bw - font.width(label)) / 2, ry + 14, Ui.C_GOOD, false);
				Hit hh = hit(bx, ry + 11, bw, 14);
				if (hh != null) {
					hh.left = () -> install(target);
					hh.tip = List.of("Already in your mods folder", "Click to check for a different version");
					buttons.put("install:" + r.id, new int[] {bx + bw / 2, ry + 18});
				}
			} else {
				btn((cfBlocked ? "open:" : "install:") + r.id, g, bx, ry + 11, bw, 14, label, false, () -> install(target),
					cfBlocked ? "The author turned off downloads in other apps; this opens the mod's page" : "Install the newest Fabric " + ModsFolder.mcVersion() + " build from " + r.source);
			}
		}
	}

	private void drawJars(GuiGraphicsExtractor g, int x, int y, int w) {
		if (jars.isEmpty()) {
			g.text(font, "Your mods folder is empty: " + ModsFolder.dir(), x + 10, y + 6, Ui.C_SUB, false);
			return;
		}
		for (int i = 0; i < jars.size(); i++) {
			ModsFolder.Jar j = jars.get(i);
			int ry = y + i * JAR_H;
			int rx = x + 4, rw = w - 8;
			boolean staged = Pending.isStagedForRemoval(j.file());
			Ui.rrb(g, rx, ry, rw, JAR_H - 2, 4, staged ? 0xFF201416 : 0xFF14141C, staged ? 0xFF5A2D35 : Ui.C_CARD_BORDER);
			ModrinthClient.Version up = updates.get(j.file());
			int rmW = 58;
			int rmX = rx + rw - 6 - rmW;
			int upW = 80;
			int upX = rmX - 4 - upW;
			int tmax = (up != null ? upX : rmX) - (rx + 8) - 6;
			String name = j.label() + (j.meta() != null ? "  " + j.meta().version() : "");
			g.text(font, clip(name, tmax), rx + 8, ry + 3, staged ? 0xFF9A7A80 : Ui.C_TEXT, false);
			g.text(font, clip((staged ? "removed on restart · " : "") + j.file() + "  " + ModsFolder.size(j.size()), tmax), rx + 8, ry + 12, 0xFF6C6C84, false);
			final ModsFolder.Jar target = j;
			btn((staged ? "undo:" : "remove:") + j.file(), g, rmX, ry + 4, rmW, 14, staged ? "Undo" : "Remove", false, () -> toggleRemove(target),
				staged ? "Keep this mod" : "Remove this jar when you restart");
			if (up != null && !staged) {
				final ModrinthClient.Version v = up;
				btn("update:" + j.file(), g, upX, ry + 4, upW, 14, "Update " + v.number(), true, () -> installUpdate(target, v), "Newer Fabric " + ModsFolder.mcVersion() + " version on Modrinth: " + v.fileName());
			}
		}
	}

	// ------------------------------------------------------------------ keys + misc
	@Override
	public boolean keyPressed(KeyEvent event) {
		if ((event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) && getFocused() instanceof EditBox b && b.isFocused()) {
			String label = b.getMessage().getString();
			if (label.startsWith("Search")) {
				search();
				return true;
			}
			if (label.startsWith("Add a Google Drive")) {
				addFolder();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	protected void save() {
		GetModsConfig.get().save();
	}

	@Override
	public void removed() {
		super.removed();
		if (plan != null && stage != Stage.DOWNLOADING) {
			Installer.cancel(plan);
			plan = null;
			stage = Stage.NONE;
		}
	}

	@Override
	protected String footerLeft() {
		return "Esc back to Mod Hub   ·   installs go to " + ModsFolder.dir().getFileName() + "/";
	}

	@Override
	protected String footerRight() {
		int n = Pending.count();
		return n == 0 ? "no pending changes" : n + " pending · restart to apply";
	}

	public List<ModsFolder.Jar> jars() {
		return jars;
	}

	public static Map<String, ModrinthClient.Version> updatesFound() {
		return updates;
	}
}
