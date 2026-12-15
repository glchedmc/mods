package dev.glchd.modhub;

import dev.glchd.modhub.getmods.GetModsScreen;
import dev.glchd.modhub.getmods.Pending;
import dev.glchd.modhub.ui.ThemedScreen;
import dev.glchd.modhub.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mod Hub: one dark list of only GLCHD's mods. Each row has a status dot, the plain name,
 * a Settings button (opens that mod's own menu) and an ON/OFF switch (the mod's master switch,
 * the same flag its toggle key flips).
 */
public class HubScreen extends ThemedScreen {
	private static final int ROW_H = 22;

	private final List<ControlDiscovery.Entry> mods;
	private String query = "";
	/** GUI-space centres of each visible row's switch and Settings button, by mod id (used by the client test). */
	public final java.util.Map<String, int[]> switchCentres = new java.util.HashMap<>();
	public final java.util.Map<String, int[]> settingsCentres = new java.util.HashMap<>();
	/** GUI-space centre of the Get Mods button (used by the client test). */
	public int @Nullable [] getModsCentre;

	public HubScreen(@Nullable Screen parent) {
		super("Mod Hub", parent);
		this.mods = ControlDiscovery.discover();
		ModHubClient.LOGGER.info("Mod Hub lists {} of your mods ({} with a switch)", mods.size(),
			mods.stream().filter(m -> m.control() != null).count());
	}

	@Override
	protected String subtitle() {
		return "your mods: switch on/off or open settings";
	}

	@Override
	protected int preferredWidth() {
		return 420;
	}

	@Override
	protected int preferredHeight() {
		return Math.min(420, 28 + 20 + 22 + 22 + 24 + Math.max(1, mods.size()) * ROW_H + 40);
	}

	@Override
	protected void build() {
		clearWidgets();
		Section section = section("YOUR MODS");
		row(section, 22, this::drawGetMods);
		textField(section, "Search", () -> query, v -> query = v, "Filter by name…", 64, null);
		buttons(section, new String[] {"Enable all", "Disable all"},
			new Runnable[] {() -> setAll(true), () -> setAll(false)},
			new String[] {"Turn on every mod in the list (or the filtered list)", "Turn off every mod in the list (or the filtered list)"});
		row(section, Math.max(1, mods.size()) * ROW_H + 2, this::drawRows);
	}

	public void openGetMods() {
		Minecraft.getInstance().gui.setScreen(new GetModsScreen(this));
	}

	private void drawGetMods(GuiGraphicsExtractor g, int x, int y, int w) {
		getModsCentre = null;
		Hit h = chip(g, x + 8, y + 3, 84, 15, "Get Mods", true, this::openGetMods, "Find and install mods from Modrinth, CurseForge or Google Drive");
		if (h != null) {
			getModsCentre = new int[] {x + 8 + 42, y + 10};
		}
		int n = Pending.count();
		if (n > 0) {
			String t = n + " pending · restart to apply";
			int bw = font.width(t) + 14;
			int bx = x + 8 + 84 + 8;
			Ui.rrb(g, bx, y + 4, bw, 13, 6, 0xFF2A2412, Ui.C_WARN);
			Ui.rr(g, bx + 4, y + 8, 4, 4, 2, Ui.C_WARN);
			g.text(font, t, bx + 10, y + 7, Ui.C_WARN, false);
			Hit b = hit(bx, y + 4, bw, 13);
			if (b != null) {
				List<String> tip = new ArrayList<>();
				tip.add("Waiting for a restart:");
				tip.addAll(Pending.lines());
				tip.add("Click to open Get Mods");
				b.tip = tip;
				b.left = this::openGetMods;
			}
		} else {
			g.text(font, "Modrinth · CurseForge · Google Drive", x + 8 + 84 + 8, y + 7, 0xFF5E5E76, false);
		}
	}

	public List<ControlDiscovery.Entry> entries() {
		return mods;
	}

	public void setAll(boolean on) {
		for (ControlDiscovery.Entry e : filtered()) {
			if (e.control() != null) {
				e.control().setEnabled(on);
			}
		}
	}

	private void drawRows(GuiGraphicsExtractor g, int x, int y, int w) {
		List<ControlDiscovery.Entry> visible = filtered();
		switchCentres.clear();
		settingsCentres.clear();
		if (visible.isEmpty()) {
			String msg = mods.isEmpty() ? "None of your mods are installed." : "No mods match \"" + query + "\".";
			g.text(font, msg, x + 8, y + 7, Ui.C_SUB, false);
			return;
		}
		for (int i = 0; i < visible.size(); i++) {
			ControlDiscovery.Entry e = visible.get(i);
			int ry = y + i * ROW_H;
			int rx = x + 4;
			int rw = w - 8;
			boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + ROW_H - 2;
			Ui.rrb(g, rx, ry, rw, ROW_H - 2, 4, hover ? 0xFF1C1C27 : 0xFF14141C, hover ? 0xFF33334A : Ui.C_CARD_BORDER);
			boolean has = e.control() != null;
			boolean on = has && e.control().isEnabled();
			int dot = !has ? Ui.C_WARN : on ? Ui.C_GOOD : 0xFF5A5A6E;
			Ui.rr(g, rx + 6, ry + 7, 6, 6, 3, dot);
			// right side: switch, then Settings chip
			int swX = rx + rw - 8 - 22;
			int chipW = 50;
			int chipX = swX - 8 - chipW;
			int nameMax = chipX - (rx + 18) - 6;
			String name = e.name();
			g.text(font, clip(name, nameMax), rx + 18, ry + 6, on || !has ? Ui.C_TEXT : 0xFF9A9AB0, false);
			int nw = Math.min(font.width(name), nameMax);
			String ver = shortVersion(e.version());
			if (nw + 6 + font.width(ver) < nameMax) {
				g.text(font, ver, rx + 18 + nw + 6, ry + 6, 0xFF5E5E76, false);
			}
			final ControlDiscovery.Entry target = e;
			switchCentres.put(e.modId(), new int[] {swX + 11, ry + 10});
			settingsCentres.put(e.modId(), new int[] {chipX + chipW / 2, ry + 10});
			if (e.settings() != null) {
				chip(g, chipX, ry + 3, chipW, ROW_H - 8, "Settings", false, () -> open(target), "Open " + e.name() + " settings");
			} else {
				Ui.rrb(g, chipX, ry + 3, chipW, ROW_H - 8, 4, 0xFF17171F, Ui.C_CARD_BORDER);
				String t = "Settings";
				g.text(font, t, chipX + (chipW - font.width(t)) / 2, ry + 6, 0xFF4A4A5E, false);
				Hit th = hit(chipX, ry + 3, chipW, ROW_H - 8);
				if (th != null) {
					th.tip = List.of("This mod has no settings screen");
				}
			}
			if (has) {
				drawSwitch(g, swX, ry + 5, on);
				Hit sh = hit(swX - 4, ry + 1, 30, ROW_H - 4);
				if (sh != null) {
					sh.left = () -> {
						boolean now = target.control().isEnabled();
						target.control().setEnabled(!now);
					};
					sh.tip = List.of(e.name() + ": " + (on ? "ON" : "OFF"), "Click to turn " + (on ? "off" : "on"));
				}
			} else {
				g.text(font, "n/a", swX + 3, ry + 6, 0xFF6C6C84, false);
				Hit sh = hit(swX - 4, ry + 1, 30, ROW_H - 4);
				if (sh != null) {
					sh.tip = List.of("No on/off switch in this version.", "Update the mod to get one.");
				}
			}
		}
	}

	private static String shortVersion(String v) {
		int plus = v.indexOf('+');
		return plus > 0 ? v.substring(0, plus) : v;
	}

	private List<ControlDiscovery.Entry> filtered() {
		String q = query.trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) {
			return mods;
		}
		List<ControlDiscovery.Entry> out = new ArrayList<>();
		for (ControlDiscovery.Entry mod : mods) {
			if (mod.name().toLowerCase(Locale.ROOT).contains(q) || mod.modId().toLowerCase(Locale.ROOT).contains(q)) {
				out.add(mod);
			}
		}
		return out;
	}

	private void open(ControlDiscovery.Entry mod) {
		Minecraft mc = Minecraft.getInstance();
		try {
			Screen screen = mod.settings().create(this);
			if (screen == null) {
				mc.gui.hud.setOverlayMessage(Component.literal("No settings screen for " + mod.name()), false);
				return;
			}
			mc.gui.setScreen(screen);
		} catch (Throwable t) {
			ModHubClient.LOGGER.warn("Failed to open settings for {}", mod.modId(), t);
			mc.gui.hud.setOverlayMessage(Component.literal("Couldn't open " + mod.name()), false);
		}
	}

	@Override
	protected void save() {
		// each mod saves its own config in setEnabled / its own screen
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ModHubClient.OPEN_HUB != null && ModHubClient.OPEN_HUB.matches(event);
	}

	@Override
	protected String footerLeft() {
		String key = ModHubClient.OPEN_HUB == null ? "F8" : ModHubClient.OPEN_HUB.getTranslatedKeyMessage().getString();
		return key + " close   ·   Esc";
	}

	@Override
	protected String footerRight() {
		List<ControlDiscovery.Entry> v = filtered();
		long on = v.stream().filter(m -> m.control() != null && m.control().isEnabled()).count();
		return on + " on · " + v.size() + (v.size() == 1 ? " mod" : " mods");
	}
}
