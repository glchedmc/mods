package com.glchd.playeresp;

import com.glchd.playeresp.PlayerEspClient.Target;
import com.glchd.playeresp.ui.ThemedScreen;
import com.glchd.playeresp.ui.Ui;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Player and Item ESP menu, fully in the Entity ESP style. Left: settings cards. Right: item filter search, quick buttons,
 * target tiles (click = toggle, right-click = colour) and a live list of nearby dropped items (click one to add it to the filter).
 */
public class EspConfigScreen extends ThemedScreen {
	private static final int TILE_H = 34;
	private static final int ROW_H = 18;
	private EditBox search;
	private EditBox mobSearch;
	private int listScroll, listContent, listY, listH;
	private int mobScroll;
	private List<MobTypes.Entry> sortedMobs;
	/** Right pane tab: false = items, true = mob list. Kept while the game runs. */
	private static boolean mobTab = false;

	public EspConfigScreen(@Nullable Screen parent) {
		super("Player and Item ESP", parent);
	}

	@Override
	protected String subtitle() {
		return "players, mobs and dropped items";
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return Math.max(150, panelWidth - 16 - 8 - Math.max(150, Math.min(196, panelWidth * 40 / 100)));
	}

	@Override
	protected void build() {
		PespConfig c = PespConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch" + (PlayerEspClient.TOGGLE_ALL.isUnbound() ? "" : " (" + PlayerEspClient.TOGGLE_ALL.getTranslatedKeyMessage().getString() + ")"));

		Section gen = section("GENERAL");
		slider(gen, "Range", 8, 256, 8, () -> c.radius, v -> c.radius = v, " m", "How far away dropped items (and HUD counts) reach");
		toggle(gen, "Range limits players & mobs", () -> c.rangeLimitsEntities, v -> c.rangeLimitsEntities = v,
			"Off: players and mobs are boxed at any loaded distance (the original behaviour)");

		Section who = section("WHO");
		for (Target t : Target.values()) {
			toggleColor(who, t.label, () -> c.on(t), v -> c.set(t, v), () -> c.color(t), v -> c.setColor(t, v), defaultColor(t), tipFor(t));
		}

		Section mobs = section("MOBS");
		info(mobs, "Mob types picked", () -> {
			int[] n = c.groupCount(null);
			return n[0] + " of " + n[1];
		});
		buttons(mobs, new String[]{"Open mob list"}, new Runnable[]{() -> setMobTab(true)},
			new String[]{"Pick exactly which mobs get a box, label and tracer"});
		toggle(mobs, "Mobs targeting you", () -> c.mobsTargetingMe, v -> c.mobsTargetingMe = v,
			"Also highlight any mob that is attacking you, even if its type isn't picked");

		Section pl = section("PLAYERS & MOBS");
		slider(pl, "Player box width", 0.5, 6, 0.5, () -> c.playerBoxWidth, v -> c.playerBoxWidth = (float) v, " px", null);
		slider(pl, "Mob box width", 0.5, 6, 0.5, () -> c.mobBoxWidth, v -> c.mobBoxWidth = (float) v, " px", null);
		toggle(pl, "Player tracers", () -> c.playerTracers, v -> c.playerTracers = v, "Line from your eyes to every player");
		toggle(pl, "Mob tracers", () -> c.mobTracers, v -> c.mobTracers = v, "Lines to highlighted mobs too");
		color(pl, "Player tracer color", () -> c.tracerColor, v -> c.tracerColor = v & 0xFFFFFF, 0x55FF55, null);
		slider(pl, "Tracer width", 0.5, 5, 0.5, () -> c.tracerWidth, v -> c.tracerWidth = (float) v, " px", null);

		Section lb = section("LABELS");
		toggle(lb, "Player labels", () -> c.playerLabels, v -> c.playerLabels = v, "Name, health and distance above every player, through walls");
		toggle(lb, "Mob labels", () -> c.mobLabels, v -> c.mobLabels = v, "Mob name (or its name tag), health and distance above highlighted mobs");
		toggle(lb, "Item labels", () -> c.itemLabels, v -> c.itemLabels = v, "\"Diamond x3  12m\" above each dropped stack");
		slider(lb, "Label size", 0.5, 1.5, 0.05, () -> c.labelScale, v -> c.labelScale = (float) v, "x", "Labels also shrink a little with distance");
		slider(lb, "Max labels", 5, 200, 5, () -> c.maxLabels, v -> c.maxLabels = (int) v, "", "Only the nearest ones are labelled");

		Section st = section("TAG STACKING");
		toggle(st, "Enable tag stacking", () -> c.tagStacking, v -> c.tagStacking = v,
			"When many of the same mob are in one spot, show one tag with a count, like \"Zombie x12\"");
		slider(st, "Cluster distance", 0.5, 16, 0.5, () -> c.clusterDistance, v -> c.clusterDistance = (float) v, " m",
			"Mobs of the same type within this distance share one tag");
		slider(st, "Min count to stack", 2, 20, 1, () -> c.minStackCount, v -> c.minStackCount = (int) v, "",
			"A cluster needs at least this many to merge into one tag");
		toggle(st, "Cluster by on-screen overlap", () -> c.clusterByOverlap, v -> c.clusterByOverlap = v,
			"Also merge tags of the same type when they would pile up on your screen");
		toggle(st, "Use full name", () -> c.stackFullName, v -> c.stackFullName = v,
			"On: \"Zombie x12\". Off: just \"x12\"");
		toggle(st, "Stack item tags", () -> c.stackItems, v -> c.stackItems = v,
			"Merge dropped stacks of the same item: \"Diamond x5 (3 stacks)\"");
		toggle(st, "Stack player tags", () -> c.stackPlayers, v -> c.stackPlayers = v,
			"Off by default, so player names stay separate");
		toggle(st, "Cluster box & tracer", () -> c.stackCountOnBox, v -> c.stackCountOnBox = v,
			"Draw one box around a stacked group and one tracer to its center");

		Section it = section("ITEMS");
		toggle(it, "Item tracers", () -> c.itemTracers, v -> c.itemTracers = v, null);
		toggle(it, "Rare / enchanted only", () -> c.itemRareOnly, v -> c.itemRareOnly = v, null);
		toggle(it, "Color by rarity", () -> c.itemColorByRarity, v -> c.itemColorByRarity = v, "Uncommon yellow, rare aqua, epic magenta, enchanted purple");
		slider(it, "Max items drawn", 10, 500, 10, () -> c.maxItemsDrawn, v -> c.maxItemsDrawn = (int) v, "", "Only the nearest stacks are drawn, so item farms don't tank FPS");

		Section hud = section("HUD");
		toggle(hud, "Show HUD", () -> c.hud, v -> c.hud = v, "The status panel on screen while playing");
		toggle(hud, "Nearby counts", () -> c.hudCounts, v -> c.hudCounts = v, null);
		toggle(hud, "Key hints", () -> c.hudKeys, v -> c.hudKeys = v, null);
		segmented(hud, "Corner", new String[]{"Top L", "Top R", "Bot L", "Bot R"}, () -> c.hudCorner.ordinal(), i -> c.hudCorner = PespConfig.HudCorner.values()[i], null);
		slider(hud, "Background", 0, 100, 5, () -> Math.round(c.hudOpacity * 100), v -> c.hudOpacity = (float) (v / 100.0), " %", null);

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", PlayerEspClient.OPEN_MENU);
		keyInfo(keys, "Toggle hostile", PlayerEspClient.TOGGLE_HOSTILE);
		keyInfo(keys, "Toggle passive", PlayerEspClient.TOGGLE_PASSIVE);
		keyInfo(keys, "Toggle neutral", PlayerEspClient.TOGGLE_NEUTRAL);
		keyInfo(keys, "Toggle items", PlayerEspClient.TOGGLE_ITEMS);
		keyInfo(keys, "Master switch", PlayerEspClient.TOGGLE_ALL);
		note(keys, "Many servers don't allow ESP. Use it in singleplayer or where it's allowed.");
	}

	private static int defaultColor(Target t) {
		return switch (t) {
			case PLAYERS -> 0x00FFFF;
			case HOSTILE -> 0xFF5555;
			case PASSIVE -> 0x55FF55;
			case NEUTRAL -> 0xFFFF55;
			case ITEMS -> 0xFFD24A;
		};
	}

	private static String tipFor(Target t) {
		return switch (t) {
			case PLAYERS -> "Box every other player";
			case HOSTILE -> "Every hostile mob type on / off (pick single mobs in the Mobs tab)";
			case PASSIVE -> "Every passive mob type on / off: animals, villagers, fish…";
			case NEUTRAL -> "Every neutral mob type on / off: endermen, wolves, bees, piglins, golems…";
			case ITEMS -> "Dropped item stacks (uses the filter on the right)";
		};
	}

	private static ItemStack icon(Target t) {
		return new ItemStack(switch (t) {
			case PLAYERS -> Items.PLAYER_HEAD;
			case HOSTILE -> Items.ZOMBIE_HEAD;
			case PASSIVE -> Items.WHEAT;
			case NEUTRAL -> Items.BONE;
			case ITEMS -> Items.DIAMOND;
		});
	}

	@Override
	protected void initRightPane() {
		PespConfig c = PespConfig.get();
		search = new EditBox(font, rx + 16, ry + 4, rw - 34, 10, Component.literal("Item filter"));
		search.setBordered(false);
		search.setMaxLength(256);
		search.setHint(Component.literal("Filter items… diamond, totem").withStyle(ChatFormatting.DARK_GRAY));
		search.setValue(c.itemFilter);
		search.setResponder(s -> {
			c.itemFilter = s;
			listScroll = 0;
			save();
		});
		addRenderableWidget(search);
		mobSearch = new EditBox(font, rx + 16, ry + 22, rw - 34, 10, Component.literal("Mob search"));
		mobSearch.setBordered(false);
		mobSearch.setMaxLength(64);
		mobSearch.setHint(Component.literal("Search mobs… zombie, cow").withStyle(ChatFormatting.DARK_GRAY));
		mobSearch.setResponder(s -> mobScroll = 0);
		addRenderableWidget(mobSearch);
		search.setY(ry + 22);
		setMobTab(mobTab);
	}

	private void setMobTab(boolean mobs) {
		mobTab = mobs;
		if (search != null) {
			search.setVisible(!mobs);
			search.setFocused(false);
		}
		if (mobSearch != null) {
			mobSearch.setVisible(mobs);
			mobSearch.setFocused(false);
		}
		setFocused(null);
	}

	@Override
	protected void save() {
		PespConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return PlayerEspClient.OPEN_MENU.matches(event);
	}

	@Override
	protected boolean extraKey(KeyEvent event) {
		Target t = null;
		if (PlayerEspClient.TOGGLE_HOSTILE.matches(event)) t = Target.HOSTILE;
		else if (PlayerEspClient.TOGGLE_PASSIVE.matches(event)) t = Target.PASSIVE;
		else if (PlayerEspClient.TOGGLE_NEUTRAL.matches(event)) t = Target.NEUTRAL;
		else if (PlayerEspClient.TOGGLE_ITEMS.matches(event)) t = Target.ITEMS;
		if (t != null) {
			PlayerEspClient.toggle(t);
			return true;
		}
		return false;
	}

	@Override
	protected String footerLeft() {
		return PlayerEspClient.OPEN_MENU.getTranslatedKeyMessage().getString() + " close   ·   H/P/N/I toggle   ·   Esc";
	}

	@Override
	protected String footerRight() {
		PespConfig c = PespConfig.get();
		int on = 0;
		for (Target t : Target.values()) {
			if (c.on(t)) on++;
		}
		return on + " of 5 groups on";
	}

	// ============================================================================================ right pane
	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		PespConfig c = PespConfig.get();
		// tabs
		int tabW = (rw - 3) / 2;
		int[] picked = c.groupCount(null);
		chip(g, rx, ry, tabW, 14, "Targets & items", !mobTab, () -> setMobTab(false), "Groups, item filter and nearby items");
		chip(g, rx + tabW + 3, ry, rw - tabW - 3, 14, "Mobs (" + picked[0] + "/" + picked[1] + ")", mobTab, () -> setMobTab(true),
			"Pick exactly which mob types are highlighted");
		if (mobTab) {
			drawMobList(g, c, ry + 18);
		} else {
			drawItemsPane(g, c, ry + 18);
		}
	}

	/** Search field chrome (same as Entity ESP) around an EditBox at top y. */
	private void searchChrome(GuiGraphicsExtractor g, EditBox box, int y, String clearTip) {
		Ui.rrb(g, rx, y, rw, 16, 5, 0xFF14141C, box.isFocused() ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		g.fill(rx + 6, y + 5, rx + 10, y + 6, Ui.C_SUB);
		g.fill(rx + 5, y + 6, rx + 6, y + 9, Ui.C_SUB);
		g.fill(rx + 10, y + 6, rx + 11, y + 9, Ui.C_SUB);
		g.fill(rx + 6, y + 9, rx + 10, y + 10, Ui.C_SUB);
		g.fill(rx + 10, y + 10, rx + 12, y + 12, Ui.C_SUB);
		if (!box.getValue().isEmpty()) {
			g.text(font, "×", rx + rw - 12, y + 4, Ui.C_SUB, false);
			Hit x = hit(rx + rw - 14, y, 14, 16);
			if (x != null) {
				x.left = () -> box.setValue("");
				x.tip(clearTip);
			}
		}
	}

	private void drawMobList(GuiGraphicsExtractor g, PespConfig c, int top) {
		searchChrome(g, mobSearch, top, "Clear the search");
		// quick buttons
		String[] names = {"All", "None", "Hostile", "Passive", "Neutral"};
		String[] tips = {"Pick every mob type", "Pick no mobs", "Pick only hostile mobs", "Pick only passive mobs", "Pick only neutral mobs"};
		Target[] groups = {null, null, Target.HOSTILE, Target.PASSIVE, Target.NEUTRAL};
		int bw = (rw - 12) / 5;
		for (int i = 0; i < 5; i++) {
			final int idx = i;
			chip(g, rx + i * (bw + 3), top + 20, i == 4 ? rw - 4 * (bw + 3) : bw, 14, names[i], false, () -> {
				c.pickOnly(groups[idx], idx == 0);
				save();
			}, tips[i]);
		}

		// matching types
		String q = mobSearch.getValue().trim().toLowerCase(Locale.ROOT);
		if (sortedMobs == null) {
			sortedMobs = new ArrayList<>(MobTypes.all());
			sortedMobs.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
		}
		List<MobTypes.Entry> list = new ArrayList<>();
		for (MobTypes.Entry e : sortedMobs) {
			if (q.isEmpty() || e.search().contains(q)) list.add(e);
		}
		Map<net.minecraft.world.entity.EntityType<?>, Integer> nearby = nearbyMobTypes();

		int hy = top + 40;
		int on = 0;
		for (MobTypes.Entry e : list) {
			if (c.mobOn(e.type())) on++;
		}
		g.text(font, "MOB TYPES", rx + 1, hy, Ui.C_SUB, false);
		String hint = on + " of " + list.size() + " on";
		g.text(font, hint, rx + rw - 6 - font.width(hint), hy, 0xFF666680, false);
		int y0 = hy + 12;
		int h = ry + rh - y0;
		int content = list.size() * ROW_H;
		listY = y0;
		listH = h;
		listContent = content;
		mobScroll = Math.max(0, Math.min(mobScroll, Math.max(0, content - h)));
		g.enableScissor(rx, y0, rx + rw, y0 + h);
		setClip(rx, y0, rx + rw, y0 + h);
		int y = y0 - mobScroll;
		int w = rw - (content > h ? 6 : 0);
		for (MobTypes.Entry e : list) {
			if (y + ROW_H > y0 && y < y0 + h) {
				boolean picked = c.mobOn(e.type());
				int col = 0xFF000000 | c.color(e.group());
				Hit hh = hit(rx, y, w, ROW_H - 2);
				boolean hov = hh != null && hh.contains(mouseX, mouseY);
				int fill = picked ? Ui.mix(0xFF181821, col, 0.16f) : (hov ? 0xFF222230 : 0xFF181821);
				Ui.rrb(g, rx, y, w, ROW_H - 2, 4, hov && picked ? Ui.mix(fill, 0xFFFFFFFF, 0.05f) : fill, picked ? Ui.mix(Ui.C_CARD_BORDER, col, 0.6f) : Ui.C_CARD_BORDER);
				g.item(e.icon(), rx + 1, y);
				// group colour swatch
				Ui.rr(g, rx + 20, y + 5, 5, 5, 2, picked ? col : Ui.alpha(col, 0.45f));
				Integer n = nearby.get(e.type());
				String cnt = n == null ? "" : String.valueOf(n);
				int right = w - 30 - (cnt.isEmpty() ? 0 : font.width(cnt) + 5);
				g.text(font, clip(e.name(), right - 30), rx + 29, y + 4, picked ? 0xFFFFFFFF : Ui.C_SUB, false);
				if (!cnt.isEmpty()) {
					g.text(font, cnt, rx + w - 30 - font.width(cnt), y + 4, 0xFF8D8DA3, false);
				}
				drawSwitch(g, rx + w - 26, y + 3, picked);
				if (hh != null) {
					hh.left = () -> {
						c.setMob(e, !c.mobOn(e.type()));
						save();
					};
					Target grp = e.group();
					hh.right = () -> openColor(grp.label + " color", () -> c.color(grp), v -> c.setColor(grp, v), () -> c.setColor(grp, defaultColor(grp)));
					hh.tip(e.name(), "§8" + e.id(), "§7" + e.group().label + (n == null ? "" : " · " + n + " nearby"),
						"§7Click: " + (picked ? "turn off" : "turn on") + "  ·  Right-click: " + e.group().label.toLowerCase(Locale.ROOT) + " color");
				}
			}
			y += ROW_H;
		}
		if (list.isEmpty()) {
			String t = "No mob matches \"" + mobSearch.getValue().trim() + "\"";
			g.text(font, clip(t, rw - 8), rx + (rw - Math.min(rw - 8, font.width(t))) / 2, y0 + 10, Ui.C_SUB, false);
		}
		g.disableScissor();
		scrollbar(g, rx + rw - 3, y0, h, content, mobScroll);
		setClip(rx, ry, rx + rw, ry + rh);
	}

	/** Live count of each mob type in range, for the mob list. */
	private static Map<net.minecraft.world.entity.EntityType<?>, Integer> nearbyMobTypes() {
		Map<net.minecraft.world.entity.EntityType<?>, Integer> out = new java.util.IdentityHashMap<>();
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || !(self.level() instanceof net.minecraft.client.multiplayer.ClientLevel level)) return out;
		double r2 = PespConfig.get().radius * PespConfig.get().radius;
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof net.minecraft.world.entity.Mob && e.isAlive() && self.distanceToSqr(e) <= r2) {
				out.merge(e.getType(), 1, Integer::sum);
			}
		}
		return out;
	}

	private void drawItemsPane(GuiGraphicsExtractor g, PespConfig c, int ry) {
		searchChrome(g, search, ry, "Clear the item filter");

		// quick buttons
		String[] names = {"Everything", "Players", "Items only", "Clear"};
		String[] tips = {"Turn every group on", "Only players", "Only dropped items", "Turn every group off"};
		int bw = (rw - 9) / 4;
		for (int i = 0; i < 4; i++) {
			final int idx = i;
			chip(g, rx + i * (bw + 3), ry + 20, bw, 14, names[i], false, () -> {
				for (Target t : Target.values()) {
					c.set(t, switch (idx) {
						case 0 -> true;
						case 1 -> t == Target.PLAYERS;
						case 2 -> t == Target.ITEMS;
						default -> false;
					});
				}
				save();
			}, tips[i]);
		}

		// target tiles
		int ty = ry + 40;
		g.text(font, "TARGETS", rx + 1, ty, Ui.C_SUB, false);
		ty += 11;
		LocalPlayer self = Minecraft.getInstance().player;
		int[] counts = self != null ? PlayerEspClient.countNearby(self) : new int[4];
		int[] mobCounts = self != null ? mobCounts(self) : new int[3];
		Target[] ts = Target.values();
		int tw = (rw - 4 * 3) / 5;
		for (int i = 0; i < ts.length; i++) {
			Target t = ts[i];
			int x = rx + i * (tw + 3);
			boolean on = c.on(t);
			int col = 0xFF000000 | c.color(t);
			Hit h = hit(x, ty, tw, TILE_H);
			boolean hov = h != null && h.contains(mouseX, mouseY);
			int fill = on ? Ui.mix(0xFF181821, col, 0.30f) : (hov ? 0xFF222230 : 0xFF181821);
			int border = on ? col : (hov ? 0xFF4A4A62 : Ui.C_CARD_BORDER);
			Ui.rrb(g, x, ty, tw, TILE_H, 4, fill, border);
			g.item(icon(t), x + (tw - 16) / 2, ty + 3);
			String lab = clip(t.label, tw - 4);
			g.text(font, lab, x + (tw - font.width(lab)) / 2, ty + 22, on ? 0xFFFFFFFF : Ui.C_SUB, false);
			if (!on) {
				Ui.rr(g, x + 1, ty + 1, tw - 2, 20, 3, 0x9A12121A);
			}
			int n = switch (t) {
				case PLAYERS -> counts[0];
				case HOSTILE -> mobCounts[0];
				case PASSIVE -> mobCounts[1];
				case NEUTRAL -> mobCounts[2];
				case ITEMS -> counts[2];
			};
			String cnt = String.valueOf(n);
			g.text(font, cnt, x + tw - 3 - font.width(cnt), ty + 2, 0xFF8D8DA3, false);
			if (h != null) {
				h.left = () -> PlayerEspClient.toggle(t);
				h.right = () -> openColor(t.label + " color", () -> c.color(t), v -> c.setColor(t, v), () -> c.setColor(t, defaultColor(t)));
				h.tip(t.label, "§8" + tipFor(t), (on ? "§aOn" : "§7Off") + " §7· " + n + " nearby", "§7Click: toggle  ·  Right-click: color");
			}
		}

		// nearby items list
		int hy = ty + TILE_H + 7;
		g.text(font, "NEARBY ITEMS", rx + 1, hy, Ui.C_SUB, false);
		String hint = c.itemFilter.isBlank() ? "click to filter" : "filtered";
		g.text(font, hint, rx + rw - 6 - font.width(hint), hy, 0xFF666680, false);
		listY = hy + 12;
		listH = this.ry + rh - listY;
		List<Agg> list = self != null ? nearbyItems(self) : List.of();
		listContent = list.size() * ROW_H;
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, listContent - listH)));
		g.enableScissor(rx, listY, rx + rw, listY + listH);
		setClip(rx, listY, rx + rw, listY + listH);
		int y = listY - listScroll;
		int lw2 = rw - (listContent > listH ? 6 : 0);
		for (Agg a : list) {
			if (y + ROW_H > listY && y < listY + listH) {
				Hit h = hit(rx, y, lw2, ROW_H - 2);
				boolean hov = h != null && h.contains(mouseX, mouseY);
				boolean filtered = inFilter(a.id);
				Ui.rrb(g, rx, y, lw2, ROW_H - 2, 4, hov ? 0xFF222230 : 0xFF181821, filtered ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				g.item(a.stack, rx + 1, y);
				String d = a.nearest + "m";
				String name = clip(a.name + (a.count > 1 ? " x" + a.count : ""), lw2 - 28 - font.width(d));
				g.text(font, name, rx + 20, y + 4, PlayerEspClient.itemColor(a.stack), false);
				g.text(font, d, rx + lw2 - 5 - font.width(d), y + 4, Ui.C_SUB, false);
				if (h != null) {
					h.left = () -> toggleFilter(a.id);
					h.tip(a.name, "§8" + a.id, "§7" + a.stacks + " stack(s), " + a.count + " total · nearest " + a.nearest + "m",
						filtered ? "§7Click: remove from filter" : "§7Click: add to filter");
				}
			}
			y += ROW_H;
		}
		if (list.isEmpty()) {
			String t = c.items ? (c.itemFilter.isBlank() ? "No dropped items in range" : "No items match the filter") : "Items are off";
			g.text(font, t, rx + (rw - font.width(t)) / 2, listY + 10, Ui.C_SUB, false);
		}
		g.disableScissor();
		scrollbar(g, rx + rw - 3, listY, listH, listContent, listScroll);
		setClip(rx, this.ry, rx + rw, this.ry + rh);
	}

	@Override
	protected boolean scrollRightPane(double x, double y, double amount) {
		if (mobTab) {
			if (y >= listY) {
				mobScroll = Math.max(0, Math.min(Math.max(0, listContent - listH), mobScroll + (int) Math.round(-amount * 18)));
				return true;
			}
			return false;
		}
		if (y >= listY) {
			listScroll = Math.max(0, Math.min(Math.max(0, listContent - listH), listScroll + (int) Math.round(-amount * 18)));
			return true;
		}
		return false;
	}

	private record Agg(String id, String name, ItemStack stack, int count, int stacks, int nearest) {
	}

	private static List<Agg> nearbyItems(LocalPlayer self) {
		PespConfig c = PespConfig.get();
		if (!c.items) {
			return List.of();
		}
		double r2 = c.radius * c.radius;
		Map<String, int[]> totals = new LinkedHashMap<>();
		Map<String, ItemStack> stacks = new LinkedHashMap<>();
		for (Entity e : self.level().getEntities(self, self.getBoundingBox().inflate(c.radius))) {
			if (!(e instanceof ItemEntity item) || !item.isAlive() || self.distanceToSqr(e) > r2 || !PlayerEspClient.matchesItemFilter(item.getItem())) {
				continue;
			}
			ItemStack st = item.getItem();
			String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
			int d = (int) Math.round(Math.sqrt(self.distanceToSqr(e)));
			int[] t = totals.computeIfAbsent(id, k -> new int[]{0, 0, Integer.MAX_VALUE});
			t[0] += st.getCount();
			t[1]++;
			t[2] = Math.min(t[2], d);
			stacks.putIfAbsent(id, st);
		}
		List<Agg> out = new ArrayList<>();
		for (Map.Entry<String, int[]> en : totals.entrySet()) {
			ItemStack st = stacks.get(en.getKey());
			out.add(new Agg(en.getKey(), st.getHoverName().getString(), st, en.getValue()[0], en.getValue()[1], en.getValue()[2]));
		}
		out.sort((a, b) -> Integer.compare(a.nearest, b.nearest));
		return out;
	}

	private static int[] mobCounts(LocalPlayer self) {
		int[] out = new int[3];
		double r2 = PespConfig.get().radius * PespConfig.get().radius;
		if (!(self.level() instanceof net.minecraft.client.multiplayer.ClientLevel level)) {
			return out;
		}
		for (Entity e : level.entitiesForRendering()) {
			if (e == self || !e.isAlive() || self.distanceToSqr(e) > r2) continue;
			Target t = PlayerEspClient.mobTarget(e);
			if (t == Target.HOSTILE) out[0]++;
			else if (t == Target.PASSIVE) out[1]++;
			else if (t == Target.NEUTRAL) out[2]++;
		}
		return out;
	}

	private static String shortId(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	private static List<String> filterParts() {
		List<String> parts = new ArrayList<>();
		for (String p : PespConfig.get().itemFilter.split(",")) {
			if (!p.trim().isEmpty()) parts.add(p.trim());
		}
		return parts;
	}

	private static boolean inFilter(String id) {
		String s = shortId(id).toLowerCase(Locale.ROOT);
		for (String p : filterParts()) {
			if (p.equalsIgnoreCase(s) || p.equalsIgnoreCase(id)) return true;
		}
		return false;
	}

	private void toggleFilter(String id) {
		List<String> parts = filterParts();
		String s = shortId(id);
		if (!parts.removeIf(p -> p.equalsIgnoreCase(s) || p.equalsIgnoreCase(id))) {
			parts.add(s);
		}
		search.setValue(String.join(", ", parts));
	}
}
