package dev.glchd.sortstorm;

import dev.glchd.sortstorm.search.ItemMatcher;
import dev.glchd.sortstorm.search.LegacyGuard;
import dev.glchd.sortstorm.search.SearchConfig;
import dev.glchd.sortstorm.ui.ThemedScreen;
import dev.glchd.sortstorm.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

public class SortStormScreen extends ThemedScreen {
	public static final int TAB_GENERAL = 0;
	public static final int TAB_SEARCH = 1;
	private static final String[] TABS = {"Sorting", "Search"};
	private int tab;

	public SortStormScreen(@Nullable Screen parent) {
		this(parent, TAB_GENERAL);
	}

	public SortStormScreen(@Nullable Screen parent, int tab) {
		super("Inventory & Chest Sorter", parent);
		this.tab = tab;
	}

	public int tab() {
		return tab;
	}

	@Override
	protected String[] tabs() {
		return TABS;
	}

	@Override
	protected int currentTab() {
		return tab;
	}

	@Override
	protected void selectTab(int index) {
		tab = index;
	}

	@Override
	protected String subtitle() {
		return "organizer, chest sorting and search";
	}

	@Override
	protected int preferredWidth() {
		return 520;
	}

	@Override
	protected int preferredHeight() {
		return 455;
	}

	@Override
	protected int rightPaneWidth(int panelWidth) {
		return tab == TAB_SEARCH ? 0 : 150;
	}

	@Override
	protected void build() {
		SortStormConfig c = SortStormConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Turns the whole mod off: sorting, buttons, hotkeys and search");
		if (tab == TAB_SEARCH) {
			buildSearch();
			return;
		}

		var org = section("ORGANIZER");
		segmented(org, "Preset", SortStormConfig.PresetId.values(), () -> c.preset, v -> c.preset = v,
			"PvP puts sword, axe, bow, pearls, gapples, potions, a water bucket and a totem on the hotbar and a totem in the offhand. Building fills the hotbar with blocks and parks tools next to it. Normal keeps tools, food and a block slot on the left. Custom starts like Normal. Each preset keeps its own edits; Reset brings back the factory layout.");
		buttons(org, new String[] {"Edit inventory layout…", "Reset this preset"},
			new Runnable[] {() -> minecraft.gui.setScreen(new dev.glchd.sortstorm.editor.LayoutEditorScreen(this)), () -> c.resetPreset(c.preset)},
			new String[] {"Choose the item, gear type, material and enchantments for every slot, armor and offhand included",
				"Restore the factory layout and zone order for " + c.preset.label});
		toggle(org, "Auto armor and offhand", () -> c.includeArmorOffhand, v -> c.includeArmorOffhand = v,
			"Off by default. When on, armor and offhand slots without their own rule get your best armor and a totem or shield. Slots with a rule always follow it");
		note(org, "Click a group to include or skip it when organizing. Disabled groups are not placed on the hotbar and settle last.");
		row(org, 52, (g, x, y, w) -> {
			g.text(font, "Groups", x + 8, y + 3, Ui.C_TEXT, false);
			int cx = x + 8;
			int cy = y + 14;
			int i = 0;
			for (ItemCategory cat : ItemCategory.ZONES) {
				boolean on = c.categoryEnabled(cat);
				String lab = cat.label;
				int cw = font.width(lab) + 10;
				if (cx + cw > x + w - 8) {
					cx = x + 8;
					cy += 16;
				}
				chip(g, cx, cy, cw, 14, lab, on, () -> {
					c.setCategoryEnabled(cat, !c.categoryEnabled(cat));
					save();
				}, on ? "Included in " + cat.label.toLowerCase() : "Skipped when organizing");
				cx += cw + 3;
				i++;
			}
		});

		var sort = section("CHEST SORT");
		segmented(sort, "Order", SortStormConfig.SortMode.values(), () -> c.sortMode, v -> c.sortMode = v,
			"Used when you press the Sort button or Numpad 1 on a chest. Category groups items by creative tab. Name is A–Z. Count puts bigger stacks first. Item id uses the registry name.");
		toggle(sort, "Player inventory button", () -> c.includePlayerInventory, v -> c.includePlayerInventory = v,
			"Show a Sort button on the Inventory label of chest screens, and let Numpad 1 sort your inventory when the mouse is over it");
		toggle(sort, "Sort hotbar (simple sort)", () -> c.sortHotbar, v -> c.sortHotbar = v,
			"The simple chest Sort can also rearrange the hotbar. Organize always uses the preset hotbar");
		slider(sort, "Clicks per tick", 1, 20, 1, () -> c.clicksPerTick, v -> c.clicksPerTick = (int) v, "",
			"How many clicks Sort and Organize send each tick. The whole move is planned first, so most sorts take only a few ticks. 6 is the default; lower it if a server complains");
		slider(sort, "Pause between batches", 0, 5, 1, () -> c.clickDelay, v -> c.clickDelay = (int) v, " ticks",
			"Extra ticks to wait after each batch of clicks. 0 is the default");

		var button = section("BUTTONS");
		toggle(button, "Show Sort button", () -> c.showSortButton, v -> c.showSortButton = v,
			"Sort chest and Sort inv buttons floating to the right of chest screens");
		toggle(button, "Show Organize button", () -> c.showOrganizeButton, v -> c.showOrganizeButton = v,
			"Organize, preset and Layout buttons floating to the right of your inventory. Hotkeys still work if this is off");
		color(button, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x6CB6FF, "The bar on the buttons");

		var keys = section("KEYS");
		keyInfo(keys, "Sort under the mouse", SortStormMod.SORT);
		keyInfo(keys, "Organize inventory", SortStormMod.ORGANIZE);
		keyInfo(keys, "Cycle preset", SortStormMod.CYCLE_PRESET);
		keyInfo(keys, "Open this menu", SortStormMod.OPEN_MENU);
		note(keys, "Middle mouse also sorts a chest in Survival, and is left alone in Creative so pick-block still works. Organize works in the world or with your inventory open. Every move is planned first and sent as normal left-clicks and number-key swaps, a few per tick, so it works on servers. Close the container before opening this menu, or the chest will close. You can also open this menu from Mod Hub (F8) or Mod Menu.");
	}

	private void buildSearch() {
		SearchConfig c = SearchConfig.get();
		var on = section("SEARCH");
		toggle(on, "Search in inventories and chests", () -> c.enabled, v -> c.enabled = v,
			"On: type in any inventory or chest and matching items light up while the rest dim. Off: search does nothing. The switch at the top right turns the whole mod off, search included.");
		if (LegacyGuard.oldModInstalled()) {
			note(on, "The old standalone Inventory and Chest Search mod is also installed. This built-in search is used and the old one is switched off. You can delete the old inventory-and-chest-search jar.");
		}

		var start = section("STARTING A SEARCH");
		toggle(start, "Start typing anywhere", () -> c.typeToSearch, v -> c.typeToSearch = v,
			"On: just start typing while an inventory or chest is open. Off: only a click on the bar, Ctrl+F, Cmd+F (Mac) or the focus key starts a search. Keys the container already uses (E, Q, F, 1-9 over a slot) still do their normal job when you press them first, so click the bar or press Ctrl+F / Cmd+F first for words that start with them.");
		toggle(start, "Ctrl+F / Cmd+F focuses the bar", () -> c.ctrlF, v -> c.ctrlF = v,
			"Ctrl+F (Control on a Mac) or Cmd+F starts typing in the search bar, same as the focus key. Clicking the bar always works too.");
		toggle(start, "Keep search when reopening", () -> c.keepSearch, v -> c.keepSearch = v,
			"Remember the last search text when you open another container");
		note(start, "While typing: Enter stops typing but keeps the highlight. Esc clears the search (press Esc again to close). Backspace down to nothing clears it. Delete clears it at once. Ctrl+V pastes. Right-click the bar to clear.");

		var match = section("WHAT TO MATCH");
		toggle(match, "Item name", () -> c.matchName, v -> c.matchName = v, "The name you see, including renamed items");
		toggle(match, "Item ID", () -> c.matchItemId, v -> c.matchItemId = v, "Match the id too, like diamond_sword or a mod's name");
		toggle(match, "Enchantments", () -> c.matchEnchants, v -> c.matchEnchants = v, "Including enchanted book contents, like sharpness or mending");
		toggle(match, "Potions and effects", () -> c.matchPotions, v -> c.matchPotions = v, "Potion, splash, lingering and tipped arrow effects, like speed or healing");
		toggle(match, "Lore", () -> c.matchLore, v -> c.matchLore = v, "The extra text lines on named or custom items");
		toggle(match, "Full tooltip text", () -> c.matchTooltip, v -> c.matchTooltip = v, "Everything in the hover tooltip, like attack damage or durability. Off by default");
		toggle(match, "Inside shulker boxes and bundles", () -> c.matchContents, v -> c.matchContents = v, "A box or bundle with a match inside gets a lighter outline");
		toggle(match, "Component tags (NBT)", () -> c.matchComponents, v -> c.matchComponents = v, "Raw item data like custom_data or unbreakable. Off by default");
		note(match, "Words are separated by spaces and all must match. Put a minus in front to leave something out (-stone). Use quotes for a phrase (\"efficiency v\").");

		var where = section("WHERE TO LOOK");
		toggle(where, "Container", () -> c.searchContainer, v -> c.searchContainer = v, "Chests, barrels, shulkers, ender chests, hoppers, furnaces and the rest");
		toggle(where, "Your inventory", () -> c.searchPlayerInventory, v -> c.searchPlayerInventory = v, "Your own inventory and hotbar, shown at the same time as the container");

		var look = section("LOOK");
		toggle(look, "Hide non-matches", () -> c.hideNonMatches, v -> c.hideNonMatches = v, "On: items that do not match disappear. Off: they are dimmed");
		segmented(look, "Highlight", SearchConfig.HighlightStyle.values(), () -> c.highlightStyle, v -> c.highlightStyle = v, "How a match is marked");
		color(look, "Highlight color", () -> c.highlightColor, v -> c.highlightColor = v & 0xFFFFFF, 0xFFD24A, "Color of the match outline and glow");
		color(look, "Dim color", () -> c.dimColor, v -> c.dimColor = v & 0xFFFFFF, 0x000000, "Color laid over items that do not match");
		slider(look, "Dim strength", 0, 100, 5, () -> c.dimStrength, v -> c.dimStrength = (int) v, "%", "How strongly non-matches are dimmed. 100 hides them behind the dim color");

		var bar = section("SEARCH BAR");
		toggle(bar, "Always show the bar", () -> c.showBar, v -> c.showBar = v, "Keep the search bar visible all the time. Off: it only shows once you start typing");
		toggle(bar, "Show match count", () -> c.showMatchCount, v -> c.showMatchCount = v, "Show how many items matched on the bar");
		segmented(bar, "Position", SearchConfig.BarPosition.values(), () -> c.barPosition, v -> c.barPosition = v, "Above or below the container. It moves to the other side when there is no room, and always stays clear of the Sort and Organize buttons");
		toggle(bar, "Sounds", () -> c.sounds, v -> c.sounds = v, "Quiet clicks when you start or clear a search, and a low note when nothing matches. Off by default");

		var keys = section("KEYS");
		keyInfo(keys, "Focus the search bar", SortStormMod.SEARCH_FOCUS);
		keyInfo(keys, "Open search settings", SortStormMod.SEARCH_SETTINGS);
		note(keys, "Purely client-side: it only draws on your screen and sends nothing to the server, so it is safe on any server. It stays out of anvils, signs, books, command blocks, chat and the creative menu, and when a text box like the recipe book search is active. Open these settings from the world, or from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void drawRightPane(GuiGraphicsExtractor g) {
		SortStormConfig c = SortStormConfig.get();
		SortStormConfig.PresetLayout layout = c.layout();
		g.text(font, "LAYOUT", rx + 2, ry + 2, Ui.C_SUB, false);
		g.text(font, layout.name, rx + rw - 2 - font.width(layout.name), ry + 2, Ui.C_TEXT, false);
		int y = ry + 16;
		for (int i = 0; i < 9; i++) {
			SortStormConfig.SlotRule rule = layout.rule(i);
			boolean hov = mouseX >= rx && mouseX < rx + rw && mouseY >= y && mouseY < y + 18;
			int fill = hov ? Ui.mix(Ui.C_CARD, 0xFFFFFFFF, 0.08f) : Ui.C_CARD;
			Ui.rrb(g, rx, y, rw, 18, 4, fill, Ui.C_CARD_BORDER);
			g.text(font, String.valueOf(i + 1), rx + 6, y + 5, Ui.C_SUB, false);
			String lab = clip(SlotRules.describe(rule), rw - 20);
			g.text(font, lab, rx + rw - 6 - font.width(lab), y + 5, rule == null ? Ui.C_SUB : Ui.C_TEXT, false);
			final int slot = i;
			Hit hit = hit(rx, y, rw, 18);
			if (hit != null) {
				hit.left = () -> {
					var ed = new dev.glchd.sortstorm.editor.LayoutEditorScreen(this);
					ed.selectSlot(slot);
					minecraft.gui.setScreen(ed);
				};
				hit.tip = java.util.List.of("Click to edit hotbar slot " + (slot + 1) + " for " + c.preset.label);
			}
			y += 20;
		}
		SortStormConfig.SlotRule off = layout.rule(40);
		boolean hov = mouseX >= rx && mouseX < rx + rw && mouseY >= y && mouseY < y + 18;
		Ui.rrb(g, rx, y, rw, 18, 4, hov ? Ui.mix(Ui.C_CARD, 0xFFFFFFFF, 0.08f) : Ui.C_CARD, Ui.C_CARD_BORDER);
		g.text(font, "Off", rx + 6, y + 5, Ui.C_SUB, false);
		String ol = clip(SlotRules.describe(off), rw - 30);
		g.text(font, ol, rx + rw - 6 - font.width(ol), y + 5, off == null ? Ui.C_SUB : Ui.C_TEXT, false);
		Hit oh = hit(rx, y, rw, 18);
		if (oh != null) {
			oh.left = () -> {
				var ed = new dev.glchd.sortstorm.editor.LayoutEditorScreen(this);
				ed.selectSlot(40);
				minecraft.gui.setScreen(ed);
			};
		}
		y += 22;
		boolean eh = mouseX >= rx && mouseX < rx + rw && mouseY >= y && mouseY < y + 18;
		Ui.rrb(g, rx, y, rw, 18, 4, eh ? Ui.C_ACCENT : 0xFF1E1E2A, eh ? 0xFF7FAAFF : Ui.C_CARD_BORDER);
		String el = "Edit all slots…";
		g.text(font, el, rx + (rw - font.width(el)) / 2, y + 5, 0xFFFFFFFF, false);
		Hit ehit = hit(rx, y, rw, 18);
		if (ehit != null) {
			ehit.left = () -> minecraft.gui.setScreen(new dev.glchd.sortstorm.editor.LayoutEditorScreen(this));
			ehit.tip = java.util.List.of("Every inventory, armor and offhand slot");
		}
	}

	@Override
	protected void save() {
		SortStormConfig.save();
		ItemMatcher.clearCache();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SortStormMod.OPEN_MENU.matches(event) || SortStormMod.SEARCH_SETTINGS.matches(event);
	}

	@Override
	protected String footerLeft() {
		if (tab == TAB_SEARCH) {
			return SortStormMod.SEARCH_FOCUS.getTranslatedKeyMessage().getString() + " search   ·   Esc";
		}
		return SortStormMod.ORGANIZE.getTranslatedKeyMessage().getString() + " organize   ·   "
			+ SortStormMod.CYCLE_PRESET.getTranslatedKeyMessage().getString() + " preset   ·   Esc";
	}

	@Override
	protected String footerRight() {
		SortStormConfig c = SortStormConfig.get();
		if (tab == TAB_SEARCH) {
			return !c.enabled ? "off" : c.search.enabled ? (c.search.hideNonMatches ? "hide" : "dim") + " non-matches" : "search off";
		}
		return (c.enabled ? "on" : "off") + " · " + c.preset.label;
	}
}
