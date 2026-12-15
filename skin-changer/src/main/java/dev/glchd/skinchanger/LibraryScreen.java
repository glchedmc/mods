package dev.glchd.skinchanger;

import com.mojang.blaze3d.Blaze3D;
import dev.glchd.skinchanger.ui.ThemedScreen;
import dev.glchd.skinchanger.ui.Ui;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;

/** The skin library: pick a skin, preview it turning in 3D, edit it, apply it for real, or preview it on yourself only. */
public class LibraryScreen extends ThemedScreen {
	public static @Nullable String selected;
	public final View3D view = new View3D("library_view");
	private final Map<String, Tex> thumbs = new HashMap<>();
	private String fetchName = "";
	private boolean rotating;
	private double lastX, lastY;
	private long lastTime = System.currentTimeMillis();
	public static volatile List<MojangApi.Cape> capes;
	private static volatile boolean fetching;
	/** bumped when the library changes from a background thread */
	private static volatile int libVersion;
	private int seenLib = -1;

	public LibraryScreen(@Nullable Screen parent) {
		super("Skin Changer", parent);
		Library.reload();
		seenLib = libVersion;
	}

	@Override
	protected String subtitle() {
		return "your skins";
	}

	@Override
	protected String footerLeft() {
		return "Esc close · drag the model to turn it";
	}

	@Override
	protected int preferredWidth() {
		return 600;
	}

	@Override
	protected int preferredHeight() {
		return 350;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return (int) (panelWidth * 0.36);
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SkinChanger.OPEN != null && SkinChanger.OPEN.matches(event);
	}

	@Override
	protected void save() {
		Cfg.save();
	}

	public static Library.@Nullable Entry selectedEntry() {
		Library.Entry e = selected == null ? null : Library.byFile(selected);
		return e != null && e.pixels != null ? e : null;
	}

	@Override
	protected void build() {
		Cfg c = Cfg.get();
		master(() -> c.enabled, v -> HubControl.setEnabled(v), "Master switch: off stops the local preview and the menu key");
		Minecraft mc = Minecraft.getInstance();

		var me = section("YOUR SKIN");
		info(me, "On your screen", () -> switch (SkinOverride.kind()) {
			case NONE -> "your Mojang skin";
			case APPLIED -> "the skin you just applied";
			case LOCAL -> "local preview (only you)";
		});
		keyInfo(me, "Open this menu", SkinChanger.OPEN);
		bigButtons(me,
			new Btn("load_mine", () -> fetching ? "Loading..." : "Load my current skin", () -> fetch(mc.getUser().getName(), true), () -> !fetching, null, "Downloads your current Mojang skin into the library so you can edit it"),
			new Btn("stop_preview", () -> "Stop local preview", Actions::stopPreview, () -> SkinOverride.kind() == SkinOverride.Kind.LOCAL, null, "Go back to showing your real skin"));

		var get = section("GET A SKIN");
		textField(get, "Player name", () -> fetchName, v -> fetchName = v, "e.g. Dream", 16, "Any Java player's name");
		bigButtons(get, new Btn("fetch", () -> fetching ? "Fetching..." : "Fetch their skin", () -> fetch(fetchName, false), () -> !fetching && !fetchName.isBlank(), null, "Downloads that player's skin into your library"));
		bigButtons(get,
			Btn.of("new_blank", "New blank skin", () -> mc.gui.setScreen(new EditorScreen(this, "new_skin", SkinImage.blank(0x7E57C2), false)), "Starts the editor with a plain purple skin"),
			Btn.of("open_folder", "Open skins folder", () -> Blaze3D.openPath(Cfg.skinsDir()), "Drop PNG skins in here, then press Refresh"),
			Btn.of("refresh", "Refresh", () -> {
				Library.reload();
				rebuildWidgets();
			}, "Re-reads the skins folder"));

		var lib = section("LIBRARY (" + Library.entries.size() + ")");
		if (Library.entries.isEmpty()) {
			note(lib, "No skins yet. Fetch one by name, load your own, make a new one, or put PNG files in config/skin-changer/skins.");
		}
		for (Library.Entry e : Library.entries) {
			row(lib, 22, (g, x, y, w) -> drawEntry(g, x, y, w, e));
		}

		Library.Entry sel = selectedEntry();
		if (sel != null) {
			var s = section("SELECTED: " + sel.name);
			segmented(s, "Arms", new String[]{"Classic (4 px)", "Slim (3 px)"}, () -> sel.slim ? 1 : 0, i -> Library.setSlim(sel.file, i == 1), "Must match how the skin was drawn");
			bigButtons(s, Btn.of("edit", "Edit in 3D", () -> mc.gui.setScreen(new EditorScreen(this, sel.name, sel.pixels, sel.slim)), "Opens the 3D painter"));
			bigButtons(s, new Btn("apply", () -> Actions.busy ? "Uploading..." : "Apply to my account", () -> Actions.apply(sel.pixels, sel.slim), () -> !Actions.busy, null,
				"Changes your REAL skin through Mojang. Works on every server; others see it after you rejoin"));
			bigButtons(s, Btn.of("preview", "Local preview (only me)", () -> Actions.preview(sel.pixels, sel.slim, sel.file), "Shows it on your own screen only. Nothing is uploaded"));
		}

		var cape = section("CAPE");
		if (capes == null) {
			bigButtons(cape, new Btn("load_capes", () -> fetching ? "Loading..." : "Load my capes", this::loadCapes, () -> !fetching, null, "Asks Mojang which capes your account owns"));
			note(cape, "Only capes your account owns can be shown. Capes are left alone unless you pick one here.");
		} else {
			if (capes.isEmpty()) {
				note(cape, "Your account doesn't own any capes.");
			}
			for (MojangApi.Cape k : capes) {
				bigButtons(cape, new Btn("cape:" + k.alias(), () -> k.alias() + (k.active() ? "  (wearing)" : ""), () -> setCape(k.id()), () -> !fetching, k::active, "Wear this cape"));
			}
			bigButtons(cape, new Btn("cape:none", () -> "No cape", () -> setCape(null), () -> !fetching, null, "Hide your cape"));
		}

		var st = section("STATUS");
		row(st, 34, (g, x, y, w) -> {
			String t = Actions.status.isEmpty() ? "Pick a skin, then Apply (real skin, needs a Microsoft account) or Local preview (just you)." : Actions.status;
			List<String> ls = wrap(t, w - 16);
			for (int i = 0; i < Math.min(3, ls.size()); i++) {
				g.text(font, ls.get(i), x + 8, y + 2 + i * 10, Ui.C_SUB, false);
			}
		});
	}

	private void drawEntry(GuiGraphicsExtractor g, int x, int y, int w, Library.Entry e) {
		boolean sel = e.file.equals(selected);
		Hit h = hit(x + 4, y + 1, w - 8, 20);
		boolean hov = h != null && h.contains(mouseX, mouseY);
		if (sel || hov) {
			Ui.rr(g, x + 4, y + 1, w - 8, 20, 4, sel ? 0xFF243156 : Ui.C_HOVER);
		}
		if (e.pixels != null) {
			Tex t = thumbs.computeIfAbsent(e.file, f -> {
				Tex nt = new Tex("thumb_" + Integer.toHexString(f.hashCode()), 64, 64);
				nt.upload(e.pixels);
				return nt;
			});
			g.blit(RenderPipelines.GUI_TEXTURED, t.id, x + 8, y + 3, 8, 8, 16, 16, 8, 8, 64, 64);
			g.blit(RenderPipelines.GUI_TEXTURED, t.id, x + 8, y + 3, 40, 8, 16, 16, 8, 8, 64, 64);
		} else {
			Ui.rr(g, x + 8, y + 3, 16, 16, 3, 0xFF3A2020);
		}
		g.text(font, clip(e.name, w - 90), x + 30, y + 7, Ui.C_TEXT, false);
		String tag = e.pixels == null ? "broken" : e.slim ? "slim" : "classic";
		g.text(font, tag, x + w - 10 - font.width(tag), y + 7, e.pixels == null ? Ui.C_BAD : Ui.C_SUB, false);
		if (h != null) {
			rect("skin:" + e.file, h.x, h.y, h.w, h.h);
			h.left = () -> {
				selected = e.file;
				rebuildWidgets();
			};
			h.tip = e.error != null ? List.of(e.error) : List.of("Select " + e.name);
		}
	}

	private void fetch(String name, boolean mine) {
		if (fetching) {
			return;
		}
		fetching = true;
		Actions.status = "Asking Mojang for " + name + "'s skin...";
		Thread t = new Thread(() -> {
			try {
				MojangApi.Fetched f = mine
					? MojangApi.fetchById(Minecraft.getInstance().getUser().getProfileId().toString(), name)
					: MojangApi.fetchByName(name);
				Minecraft.getInstance().execute(() -> {
					try {
						String file = Library.save(mine ? f.name() + "_current" : f.name(), f.pixels(), f.slim());
						selected = file;
						Actions.status = "Got " + f.name() + "'s skin (" + (f.slim() ? "slim" : "classic") + " arms). It's in your library now.";
					} catch (Exception e) {
						Actions.status = "Couldn't save it: " + e.getMessage();
					}
					libVersion++;
				});
			} catch (MojangApi.ApiException e) {
				Actions.status = e.getMessage();
			} catch (Throwable e) {
				Actions.status = "Fetch failed: " + e.getClass().getSimpleName();
			} finally {
				fetching = false;
			}
		}, "skin-changer-fetch");
		t.setDaemon(true);
		t.start();
	}

	private void loadCapes() {
		fetching = true;
		Actions.status = "Asking Mojang which capes you own...";
		Thread t = new Thread(() -> {
			try {
				capes = MojangApi.capes();
				Actions.status = capes.size() + " cape(s) found.";
			} catch (MojangApi.ApiException e) {
				Actions.status = e.getMessage();
			} finally {
				fetching = false;
				libVersion++;
			}
		}, "skin-changer-capes");
		t.setDaemon(true);
		t.start();
	}

	private void setCape(@Nullable String id) {
		fetching = true;
		Actions.status = id == null ? "Hiding your cape..." : "Changing your cape...";
		Thread t = new Thread(() -> {
			try {
				MojangApi.setCape(id);
				capes = MojangApi.capes();
				Actions.status = "Cape changed. Other players see it after you rejoin.";
			} catch (MojangApi.ApiException e) {
				Actions.status = e.getMessage();
			} finally {
				fetching = false;
				libVersion++;
			}
		}, "skin-changer-cape");
		t.setDaemon(true);
		t.start();
	}

	@Override
	public void tick() {
		super.tick();
		if (seenLib != libVersion) {
			seenLib = libVersion;
			Library.reload();
			closeThumbs();
			rebuildWidgets();
		}
	}

	private void closeThumbs() {
		thumbs.values().forEach(Tex::close);
		thumbs.clear();
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		long now = System.currentTimeMillis();
		float dt = Math.min(0.1f, (now - lastTime) / 1000f);
		lastTime = now;
		if (!rotating) {
			view.raster.yaw += dt * 0.8f;
		}
		view.x = rx;
		view.y = ry;
		view.w = rw;
		view.h = rh;
		Library.Entry e = selectedEntry();
		int[] px;
		boolean slim;
		String label;
		if (e != null) {
			px = e.pixels;
			slim = e.slim;
			label = e.name;
		} else if (SkinOverride.pixels() != null) {
			px = SkinOverride.pixels();
			slim = false;
			label = "on your screen now";
		} else {
			px = SkinImage.blank(0x7E57C2);
			slim = false;
			label = "pick a skin";
		}
		Model m = slim ? SLIM : WIDE;
		boolean[] all = {true, true, true, true, true, true};
		view.draw(g, m, px, 0, true, true, -1, all, -1, 0f);
		Ui.rrb(g, rx, ry, rw, rh, 4, 0x00000000, Ui.C_CARD_BORDER);
		g.text(font, clip(label, rw - 10), rx + 6, ry + 5, Ui.C_SUB, false);
	}

	private static final Model WIDE = new Model(false), SLIM = new Model(true);

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!popupOpen() && view.contains(event.x(), event.y())) {
			rotating = true;
			lastX = event.x();
			lastY = event.y();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (rotating) {
			view.rotate(event.x() - lastX, event.y() - lastY);
			lastX = event.x();
			lastY = event.y();
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (rotating) {
			rotating = false;
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (!popupOpen() && view.contains(x, y)) {
			view.zoomBy(scrollY);
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public void removed() {
		super.removed();
		view.close();
		closeThumbs();
	}

	@Override
	protected void init() {
		closeThumbs();
		super.init();
	}
}
