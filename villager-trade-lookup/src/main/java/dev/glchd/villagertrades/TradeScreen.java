package dev.glchd.villagertrades;

import dev.glchd.villagertrades.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class TradeScreen extends ThemedScreen {
	public TradeScreen(@Nullable Screen parent) {
		super("Villager Trade Lookup", parent);
	}

	@Override
	protected String subtitle() {
		return "profession, level and cached trades of the villager you look at";
	}

	@Override
	protected void build() {
		TradeConfig c = TradeConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + TradeMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var card = section("CARD");
		toggle(card, "Show trades", () -> c.showTrades, v -> c.showTrades = v, "Cached after you open that villager's menu once");
		toggle(card, "Uses left", () -> c.showUses, v -> c.showUses = v, "How many times the trade can be used before a restock");
		toggle(card, "Last seen", () -> c.showLastSeen, v -> c.showLastSeen = v, "When you last opened this villager's trades");
		slider(card, "Max distance", 2, 32, 1, () -> c.maxDistance, v -> c.maxDistance = (int) v, " blocks", null);
		slider(card, "Trades shown", 4, 32, 1, () -> c.maxTradesShown, v -> c.maxTradesShown = (int) v, "", null);
		slider(card, "Opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		slider(card, "Offset X", -200, 200, 2, () -> c.panelOffsetX, v -> c.panelOffsetX = (int) v, " px", "From the crosshair");
		slider(card, "Offset Y", -150, 150, 2, () -> c.panelOffsetY, v -> c.panelOffsetY = (int) v, " px", null);
		color(card, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0x5AC8FA, null);
		color(card, "In stock", () -> c.okColor, v -> c.okColor = v & 0xFFFFFF, 0x60F070, null);
		color(card, "Low uses", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFFD84A, null);
		color(card, "Out of stock", () -> c.stockColor, v -> c.stockColor = v & 0xFFFFFF, 0xFF4A40, null);

		var cache = section("CACHE");
		info(cache, "Remembered villagers", () -> String.valueOf(TradeCache.size()));
		buttons(cache, new String[] {"Clear this world's cache"}, new Runnable[] {TradeCache::clearAll},
			new String[] {"Forgets learned trades for the current world or server. Open a villager again to re-learn them."});
		note(cache, "The client only receives trades when you open the villager's menu. After that, they are saved per world or server.");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", TradeMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		TradeConfig.save();
		TradeCache.save();
	}

	@Override
	protected String footerLeft() {
		return TradeMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return TradeConfig.get().enabled ? "on" : "off";
	}
}
