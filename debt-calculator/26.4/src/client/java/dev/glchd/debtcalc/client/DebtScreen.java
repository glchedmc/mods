package dev.glchd.debtcalc.client;

import dev.glchd.debtcalc.client.Calculator.Entry;
import dev.glchd.debtcalc.client.Calculator.Pick;
import dev.glchd.debtcalc.client.Calculator.Result;
import dev.glchd.debtcalc.client.Calculator.Source;
import dev.glchd.debtcalc.client.ui.ThemedScreen;
import dev.glchd.debtcalc.client.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** The admin calculator: pick a player and offense, get their inventory and ender chest (server read or by hand), see what to ask for. */
public class DebtScreen extends ThemedScreen {
	private static final String[] TABS = {"Calculate", "Debts", "Offenses", "Item values", "Settings"};
	private int tab;
	// calculate tab state (kept while the screen is open)
	private String player = "";
	private int offenseIdx;
	private final List<Entry> inv = new ArrayList<>();
	private final List<Entry> ender = new ArrayList<>();
	private String contentsFrom = "";
	private int seenVersion = DebtCalcClient.contentsVersion;
	private boolean manualEnder;
	private String manualItem = "";
	private String manualCount = "1";
	private String manualMsg = "";
	private @Nullable Result result;
	private String savedNote = "";
	// other tabs
	private String newOffense = "";
	private String newValueItem = "";
	private String newValueWorth = "";
	private int editOffense = -1;
	private String editName = "";
	private int debtsScroll;

	public DebtScreen(@Nullable Screen parent) {
		super("Debt Calculator", parent);
	}

	public void setPlayer(String p) {
		this.player = p;
	}

	@Override
	protected void init() {
		if (!DebtCalcClient.isAdmin(minecraft)) {
			minecraft.gui.setScreen(parent);
			return;
		}
		super.init();
		if (DebtCalcClient.serverHasMod == null) {
			DebtCalcClient.hello();
		}
	}

	@Override
	protected int preferredWidth() {
		return 640;
	}

	@Override
	protected int preferredHeight() {
		return 380;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return tab == 0 ? Math.max(220, panelWidth * 42 / 100) : 0;
	}

	@Override
	protected String subtitle() {
		Boolean s = DebtCalcClient.serverHasMod;
		return "admin tool  ·  " + (s == null ? "checking server..." : s ? "server has Debt Calculator: can read players" : "server lacks the mod: enter items by hand");
	}

	@Override
	protected String footerLeft() {
		return "/debt [player]   ·   Esc close";
	}

	@Override
	protected String footerRight() {
		long unpaid = DebtData.get().debts.stream().filter(d -> !d.paid).count();
		return unpaid + " unpaid debt" + (unpaid == 1 ? "" : "s");
	}

	@Override
	protected void save() {
		DebtData.save();
	}

	private void refresh() {
		rebuildWidgets();
	}

	@Override
	protected void build() {
		pullServerContents();
		Section tabs = section("");
		segmented(tabs, "Page", TABS, () -> tab, v -> {
			tab = v;
			refresh();
		}, null);
		switch (tab) {
			case 1 -> buildDebts();
			case 2 -> buildOffenses();
			case 3 -> buildValues();
			case 4 -> buildSettings();
			default -> buildCalculate();
		}
	}

	private void pullServerContents() {
		if (seenVersion != DebtCalcClient.contentsVersion) {
			seenVersion = DebtCalcClient.contentsVersion;
			inv.clear();
			ender.clear();
			inv.addAll(Calculator.entries(DebtCalcClient.lastInventory, Source.INVENTORY));
			ender.addAll(Calculator.entries(DebtCalcClient.lastEnder, Source.ENDER_CHEST));
			if (DebtCalcClient.lastPlayer != null) {
				player = DebtCalcClient.lastPlayer;
			}
			contentsFrom = "server";
			result = null;
			savedNote = "";
		}
	}

	// ============================================================================================ calculate
	private List<DebtData.Offense> offenses() {
		return DebtData.get().offenses;
	}

	private void buildCalculate() {
		Section p = section("PLAYER");
		textField(p, "Player name", () -> player, v -> player = v.trim(), "name (online or offline)", 16, "Type the player's name");
		if (!DebtCalcClient.onlinePlayers.isEmpty()) {
			List<String> names = DebtCalcClient.onlinePlayers;
			for (int i = 0; i < names.size(); i += 3) {
				List<String> rowNames = names.subList(i, Math.min(names.size(), i + 3));
				row(p, 17, (g, x, y, w) -> {
					int bw = (w - 16 - 6) / 3;
					for (int j = 0; j < rowNames.size(); j++) {
						String n = rowNames.get(j);
						chip(g, x + 8 + j * (bw + 3), y + 1, bw, 14, n, n.equalsIgnoreCase(player), () -> {
							player = n;
							refresh();
						}, "Pick " + n);
					}
				});
			}
		}
		buttons(p, new String[] {"Read from server", "Refresh player list"}, new Runnable[] {
			() -> {
				if (player.isEmpty()) {
					DebtCalcClient.status = "Type or pick a player first.";
				} else if (Boolean.FALSE.equals(DebtCalcClient.serverHasMod)) {
					DebtCalcClient.status = "This server does not have Debt Calculator. Use manual entry below.";
				} else {
					DebtCalcClient.requestRead(player);
				}
				refresh();
			},
			() -> DebtCalcClient.hello()
		}, new String[] {"Ask the server for this player's inventory and ender chest (admins only)", "Ask the server which players are online"});
		row(p, 24, (g, x, y, w) -> {
			List<String> ls = wrap(DebtCalcClient.status.isEmpty() ? "Read from server works when the server has Debt Calculator. Otherwise use manual entry." : DebtCalcClient.status, w - 16);
			for (int i = 0; i < Math.min(2, ls.size()); i++) {
				g.text(font, ls.get(i), x + 8, y + 2 + i * 10, 0xFF9A9AB0, false);
			}
		});

		Section o = section("OFFENSE");
		List<DebtData.Offense> offs = offenses();
		if (offenseIdx >= offs.size()) {
			offenseIdx = Math.max(0, offs.size() - 1);
		}
		for (int i = 0; i < offs.size(); i += 2) {
			int a = i;
			row(o, 17, (g, x, y, w) -> {
				int bw = (w - 16 - 3) / 2;
				for (int j = 0; j < 2 && a + j < offs.size(); j++) {
					int idx = a + j;
					DebtData.Offense of = offs.get(idx);
					chip(g, x + 8 + j * (bw + 3), y + 1, bw, 14, of.name + "  (" + DebtData.fmt(of.amount) + ")", idx == offenseIdx, () -> {
						offenseIdx = idx;
						result = null;
						refresh();
					}, "Amends: " + DebtData.fmt(of.amount) + " worth");
				}
			});
		}

		Section m = section("MANUAL ENTRY (inventory and ender chest)");
		segmented(m, "Add to", new String[] {"Inventory", "Ender chest"}, () -> manualEnder ? 1 : 0, v -> manualEnder = v == 1, null);
		textField(m, "Item", () -> manualItem, v -> manualItem = v, "e.g. diamond or minecraft:diamond", 64, "Item id or name");
		row(m, 30, (g, x, y, w) -> {
			List<Item> sug = suggestions(manualItem);
			if (sug.isEmpty()) {
				g.text(font, manualItem.isEmpty() ? "Start typing to see items" : "No matching item", x + 8, y + 4, 0xFF6C6C84, false);
				return;
			}
			int bw = (w - 16 - 3 * (sug.size() - 1)) / sug.size();
			for (int j = 0; j < sug.size(); j++) {
				Item it = sug.get(j);
				String id = BuiltInRegistries.ITEM.getKey(it).toString();
				chip(g, x + 8 + j * (bw + 3), y + 1, bw, 26, "", id.equals(normalize(manualItem)), () -> {
					manualItem = id;
					refresh();
				}, new ItemStack(it).getHoverName().getString());
				g.item(new ItemStack(it), x + 8 + j * (bw + 3) + (bw - 16) / 2, y + 6);
			}
		});
		textField(m, "Count", () -> manualCount, v -> manualCount = v, "1", 6, null);
		buttons(m, new String[] {"Add item", "Remove item", "Clear both lists"}, new Runnable[] {this::addManual, this::removeManual, () -> {
			inv.clear();
			ender.clear();
			contentsFrom = "";
			result = null;
			manualMsg = "Cleared.";
			refresh();
		}}, null);
		if (!manualMsg.isEmpty()) {
			note(m, manualMsg);
		}

		Section c = section("WHAT THEY HAVE" + (contentsFrom.isEmpty() ? "" : contentsFrom.equals("server") ? " (read from server)" : " (entered by hand)"));
		listEntries(c, "Inventory", inv);
		listEntries(c, "Ender chest", ender);
	}

	private void listEntries(Section s, String title, List<Entry> list) {
		row(s, 14, (g, x, y, w) -> g.text(font, title + " (" + list.size() + ")", x + 8, y + 3, Ui.C_TEXT, false));
		if (list.isEmpty()) {
			note(s, "Nothing listed.");
		}
		for (Entry e : list) {
			row(s, 18, (g, x, y, w) -> {
				if (e.icon != null && !e.icon.isEmpty()) {
					g.item(e.icon, x + 6, y + 1);
				}
				String right = DebtData.fmt(e.unit()) + " each";
				g.text(font, clip(e.count + "x " + e.name, w - 40 - font.width(right)), x + 26, y + 5, e.unit() > 0 ? Ui.C_TEXT : 0xFF8A8A9E, false);
				g.text(font, right, x + w - 8 - font.width(right), y + 5, e.unit() > 0 ? Ui.C_SUB : 0xFF5C5C70, false);
			});
		}
	}

	private static String normalize(String s) {
		s = s.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		return s.contains(":") ? s : "minecraft:" + s;
	}

	private static List<Item> suggestions(String text) {
		List<Item> out = new ArrayList<>();
		String q = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (q.startsWith("minecraft:")) {
			q = q.substring(10);
		}
		if (q.isEmpty()) {
			return out;
		}
		List<Item> contains = new ArrayList<>();
		for (Item it : BuiltInRegistries.ITEM) {
			if (it == Items.AIR) {
				continue;
			}
			Identifier id = BuiltInRegistries.ITEM.getKey(it);
			String path = id.getPath();
			if (path.startsWith(q)) {
				out.add(it);
			} else if (path.contains(q)) {
				contains.add(it);
			}
		}
		out.addAll(contains);
		return out.subList(0, Math.min(4, out.size()));
	}

	private @Nullable Item resolveItem(String text) {
		String n = normalize(text);
		Identifier id = Identifier.tryParse(n);
		if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
			Item it = BuiltInRegistries.ITEM.getValue(id);
			if (it != Items.AIR) {
				return it;
			}
		}
		List<Item> s = suggestions(text);
		return s.isEmpty() ? null : s.get(0);
	}

	private int manualCountValue() {
		try {
			return Math.max(1, Integer.parseInt(manualCount.trim()));
		} catch (Exception e) {
			return 1;
		}
	}

	private void addManual() {
		Item it = resolveItem(manualItem);
		if (it == null) {
			manualMsg = "Unknown item: " + manualItem;
			refresh();
			return;
		}
		ItemStack st = new ItemStack(it, manualCountValue());
		List<Entry> list = manualEnder ? ender : inv;
		String id = Calculator.idOf(st);
		Entry found = null;
		for (Entry e : list) {
			if (e.id.equals(id)) {
				found = e;
			}
		}
		if (found != null) {
			found.count += st.getCount();
		} else {
			list.add(new Entry(id, st.getHoverName().getString(), manualEnder ? Source.ENDER_CHEST : Source.INVENTORY, st.getCount(), st.copyWithCount(1)));
		}
		manualMsg = "Added " + st.getCount() + "x " + st.getHoverName().getString() + " to " + (manualEnder ? "ender chest" : "inventory") + ".";
		contentsFrom = "manual";
		result = null;
		refresh();
	}

	private void removeManual() {
		Item it = resolveItem(manualItem);
		List<Entry> list = manualEnder ? ender : inv;
		if (it != null) {
			String id = Calculator.idOf(new ItemStack(it));
			list.removeIf(e -> {
				if (!e.id.equals(id)) {
					return false;
				}
				e.count -= manualCountValue();
				return e.count <= 0;
			});
			manualMsg = "Removed from " + (manualEnder ? "ender chest" : "inventory") + ".";
		}
		result = null;
		refresh();
	}

	// ============================================================================================ right pane: result
	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		int x = rx, y = ry, w = rw;
		Ui.rrb(g, x, y, w, rh, 6, Ui.C_CARD, Ui.C_CARD_BORDER);
		int cy = y + 8;
		g.text(font, "AMENDS", x + 8, cy, Ui.C_SUB, false);
		cy += 13;
		List<DebtData.Offense> offs = offenses();
		DebtData.Offense of = offs.isEmpty() ? new DebtData.Offense("None", 0) : offs.get(Math.min(offenseIdx, offs.size() - 1));
		g.text(font, clip((player.isEmpty() ? "(no player)" : player) + "  ·  " + of.name, w - 16), x + 8, cy, Ui.C_TEXT, false);
		cy += 11;
		g.text(font, "Owes " + DebtData.fmt(of.amount) + " worth (1 = one diamond)", x + 8, cy, Ui.C_SUB, false);
		cy += 16;
		chip(g, x + 8, cy, w - 16, 16, "Calculate", true, () -> {
			List<Entry> all = new ArrayList<>(inv);
			all.addAll(ender);
			result = Calculator.suggest(all, of.amount);
			savedNote = "";
		}, "Work out what they should hand over");
		cy += 22;
		Result r = result;
		if (r == null) {
			for (String l : wrap("Get their inventory and ender chest (Read from server, or manual entry), pick the offense, then press Calculate.", w - 16)) {
				g.text(font, l, x + 8, cy, 0xFF6C6C84, false);
				cy += 10;
			}
			return;
		}
		if (r.enough) {
			g.text(font, "They should give (" + DebtData.fmt(r.total) + " worth):", x + 8, cy, Ui.C_GOOD, false);
		} else {
			g.text(font, "Not enough. Short by " + DebtData.fmt(r.shortfall()) + ".", x + 8, cy, Ui.C_BAD, false);
			cy += 10;
			g.text(font, "Everything of worth they have (" + DebtData.fmt(r.total) + "):", x + 8, cy, Ui.C_WARN, false);
		}
		cy += 13;
		int bottom = y + rh - 50;
		Source last = null;
		for (Pick p : r.picks) {
			if (cy > bottom - 12) {
				g.text(font, "...", x + 8, cy, Ui.C_SUB, false);
				break;
			}
			if (p.entry.source != last) {
				last = p.entry.source;
				g.text(font, last == Source.ENDER_CHEST ? "From ender chest:" : "From inventory:", x + 8, cy, Ui.C_SUB, false);
				cy += 11;
			}
			if (p.entry.icon != null) {
				g.item(p.entry.icon, x + 12, cy - 4);
			}
			String worth = DebtData.fmt(p.entry.unit() * p.count);
			g.text(font, clip(p.count + "x " + p.entry.name, w - 44 - font.width(worth)), x + 32, cy, Ui.C_TEXT, false);
			g.text(font, worth, x + w - 8 - font.width(worth), cy, Ui.C_SUB, false);
			cy += 18;
		}
		if (r.picks.isEmpty()) {
			g.text(font, r.owed <= 0 ? "Nothing owed." : "Nothing of worth listed.", x + 8, cy, Ui.C_SUB, false);
		}
		int by = y + rh - 42;
		chip(g, x + 8, by, w - 16, 16, "Record as debt", false, () -> {
			if (player.isEmpty()) {
				savedNote = "Type the player name first.";
				return;
			}
			DebtData.Debt d = new DebtData.Debt();
			d.player = player;
			d.offense = of.name;
			d.owed = of.amount;
			d.payment = Calculator.describe(r) + (r.enough ? "" : " (short by " + DebtData.fmt(r.shortfall()) + ")");
			d.time = System.currentTimeMillis();
			DebtData.get().debts.add(0, d);
			DebtData.save();
			savedNote = "Recorded for " + player + ".";
		}, "Save this debt in the Debts page");
		g.text(font, clip(savedNote.isEmpty() ? "Only lists what to ask for; never takes items." : savedNote, w - 16), x + 8, by + 22, savedNote.isEmpty() ? 0xFF6C6C84 : Ui.C_GOOD, false);
	}

	// ============================================================================================ debts
	private void buildDebts() {
		Section s = section("RECORDED DEBTS");
		List<DebtData.Debt> debts = DebtData.get().debts;
		if (debts.isEmpty()) {
			note(s, "No debts recorded yet. Calculate one and press Record as debt.");
		}
		for (DebtData.Debt d : new ArrayList<>(debts)) {
			row(s, 40, (g, x, y, w) -> {
				g.text(font, clip(d.player + "  ·  " + d.offense + "  ·  " + DebtData.fmt(d.owed), w - 90), x + 8, y + 3, Ui.C_TEXT, false);
				String st = d.paid ? "PAID" : "UNPAID";
				g.text(font, st, x + w - 8 - font.width(st), y + 3, d.paid ? Ui.C_GOOD : Ui.C_WARN, false);
				List<String> ls = wrap("Give: " + d.payment, w - 16);
				for (int i = 0; i < Math.min(1, ls.size()); i++) {
					g.text(font, clip(ls.get(i) + (ls.size() > 1 ? " ..." : ""), w - 16), x + 8, y + 14, Ui.C_SUB, false);
				}
				int bw = 70;
				chip(g, x + 8, y + 25, bw, 13, d.paid ? "Mark unpaid" : "Mark paid", false, () -> {
					d.paid = !d.paid;
					DebtData.save();
					refresh();
				}, null);
				chip(g, x + 12 + bw, y + 25, 50, 13, "Delete", false, () -> {
					debts.remove(d);
					DebtData.save();
					refresh();
				}, null);
			});
		}
	}

	// ============================================================================================ offenses
	private void buildOffenses() {
		Section s = section("OFFENSES AND AMENDS (worth)");
		List<DebtData.Offense> offs = offenses();
		for (int i = 0; i < offs.size(); i++) {
			int idx = i;
			DebtData.Offense of = offs.get(i);
			if (editOffense == idx) {
				textField(s, "Rename " + of.name, () -> editName, v -> editName = v, of.name, 32, null);
				buttons(s, new String[] {"Save name", "Cancel"}, new Runnable[] {() -> {
					if (!editName.trim().isEmpty()) {
						of.name = editName.trim();
					}
					editOffense = -1;
					refresh();
				}, () -> {
					editOffense = -1;
					refresh();
				}}, null);
			}
			slider(s, of.name, 0, 512, 1, () -> of.amount, v -> of.amount = v, "", "Drag to change the amends value");
			buttons(s, new String[] {"-1", "+1", "+10", "Rename", "Delete"}, new Runnable[] {
				() -> of.amount = Math.max(0, of.amount - 1),
				() -> of.amount += 1,
				() -> of.amount += 10,
				() -> {
					editOffense = idx;
					editName = of.name;
					refresh();
				},
				() -> {
					offs.remove(of);
					editOffense = -1;
					refresh();
				}
			}, null);
		}
		Section a = section("ADD OFFENSE");
		textField(a, "New offense name", () -> newOffense, v -> newOffense = v, "e.g. Spawn killing", 32, null);
		buttons(a, new String[] {"Add offense", "Reset defaults"}, new Runnable[] {() -> {
			if (!newOffense.trim().isEmpty()) {
				offs.add(new DebtData.Offense(newOffense.trim(), 10));
				newOffense = "";
			}
			refresh();
		}, () -> {
			DebtData.get().defaultOffenses();
			refresh();
		}}, null);
	}

	// ============================================================================================ item values
	private void buildValues() {
		DebtData d = DebtData.get();
		Section a = section("ADD OR CHANGE A VALUE");
		textField(a, "Item", () -> newValueItem, v -> newValueItem = v, "e.g. diamond", 64, null);
		textField(a, "Worth per item (1 = one diamond)", () -> newValueWorth, v -> newValueWorth = v, "e.g. 1 or 0.5", 12, null);
		buttons(a, new String[] {"Set value", "Reset defaults"}, new Runnable[] {() -> {
			Item it = resolveItem(newValueItem);
			try {
				double v = Double.parseDouble(newValueWorth.trim());
				if (it != null && v >= 0) {
					d.values.put(Calculator.idOf(new ItemStack(it)), v);
				}
			} catch (Exception ignored) {
			}
			refresh();
		}, () -> {
			d.defaultValues();
			refresh();
		}}, null);
		Section s = section("ITEM WORTH TABLE");
		for (String id : new ArrayList<>(d.values.keySet())) {
			row(s, 18, (g, x, y, w) -> {
				Identifier rid = Identifier.tryParse(id);
				ItemStack icon = rid != null && BuiltInRegistries.ITEM.containsKey(rid) ? new ItemStack(BuiltInRegistries.ITEM.getValue(rid)) : ItemStack.EMPTY;
				if (!icon.isEmpty()) {
					g.item(icon, x + 6, y + 1);
				}
				String label = icon.isEmpty() ? id : icon.getHoverName().getString();
				g.text(font, clip(label, w - 120), x + 26, y + 5, Ui.C_TEXT, false);
				double v = d.values.getOrDefault(id, 0.0);
				chip(g, x + w - 92, y + 2, 16, 14, "-", false, () -> {
					d.values.put(id, Math.max(0, Math.round((v - step(v)) * 1000) / 1000.0));
					DebtData.save();
				}, null);
				String vs = DebtData.fmt(v);
				g.text(font, vs, x + w - 72 + (28 - font.width(vs)) / 2, y + 5, Ui.C_TEXT, false);
				chip(g, x + w - 42, y + 2, 16, 14, "+", false, () -> {
					d.values.put(id, Math.round((v + step(v)) * 1000) / 1000.0);
					DebtData.save();
				}, null);
				chip(g, x + w - 22, y + 2, 16, 14, "x", false, () -> {
					d.values.remove(id);
					DebtData.save();
					refresh();
				}, "Remove from the table");
			});
		}
	}

	private static double step(double v) {
		return v < 1 ? 0.05 : v < 10 ? 0.5 : 1;
	}

	// ============================================================================================ settings
	private void buildSettings() {
		DebtData d = DebtData.get();
		master(() -> d.enabled, v -> d.enabled = v, "Mod Hub on/off. The calculator still opens for admins with /debt.");
		Section s = section("CALCULATION");
		toggle(s, "Count items inside shulker boxes and bundles", () -> d.countContents, v -> {
			d.countContents = v;
			contentsFrom = "";
		}, "Applies to items read from the server");
		slider(s, "Worth of items not in the table", 0, 5, 0.05, () -> d.defaultWorth, v -> d.defaultWorth = v, "", "0 means unlisted items are not suggested");
		note(s, "Only server operators (permission level 2, gamemaster, or higher) can open this screen or use /debt. The server checks again before sending anyone's inventory or ender chest. Nothing is ever taken from players.");
		Section k = section("OPENING");
		note(k, "Open with /debt or /debt <player>, or from Mod Hub (F8) or Mod Menu. No keybind, so nothing clashes with your other mods.");
	}
}
