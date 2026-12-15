package dev.glchd.enemyinfo;

import dev.glchd.enemyinfo.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class EnemyScreen extends ThemedScreen {
	public EnemyScreen(@Nullable Screen parent) {
		super("Enemy Info Card", parent);
	}

	@Override
	protected String subtitle() {
		return "armor, hands and health of the player you look at";
	}

	@Override
	protected void build() {
		EnemyConfig c = EnemyConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + EnemyMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var card = section("CARD");
		toggle(card, "Health", () -> c.showHealth, v -> c.showHealth = v, "Shown when the client has it; many PvP servers hide other players' health");
		toggle(card, "Armor pieces", () -> c.showArmor, v -> c.showArmor = v, "Helmet, chest, legs and boots, with an enchant glint mark");
		toggle(card, "Held items", () -> c.showHands, v -> c.showHands = v, "Main hand and offhand");
		toggle(card, "Durability", () -> c.showDurability, v -> c.showDurability = v,
			"Only when the server sent a damaged stack; some servers hide remaining durability");
		toggle(card, "Distance", () -> c.showDistance, v -> c.showDistance = v, null);
		toggle(card, "Include yourself", () -> c.includeSelf, v -> c.includeSelf = v, "Show the card when you look at your own player in F5");
		slider(card, "Max distance", 8, 128, 4, () -> c.maxDistance, v -> c.maxDistance = (int) v, " blocks", null);
		slider(card, "Opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		slider(card, "Offset X", -200, 200, 2, () -> c.panelOffsetX, v -> c.panelOffsetX = (int) v, " px", "From the crosshair");
		slider(card, "Offset Y", -150, 150, 2, () -> c.panelOffsetY, v -> c.panelOffsetY = (int) v, " px", null);
		color(card, "Accent", () -> c.accentColor, v -> c.accentColor = v & 0xFFFFFF, 0xFF4A40, null);
		color(card, "Healthy", () -> c.okColor, v -> c.okColor = v & 0xFFFFFF, 0x60F070, null);
		color(card, "Warning", () -> c.warnColor, v -> c.warnColor = v & 0xFFFFFF, 0xFFD84A, null);

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", EnemyMod.TOGGLE);
		note(keys, "Open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		EnemyConfig.save();
	}

	@Override
	protected String footerLeft() {
		return EnemyMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return EnemyConfig.get().enabled ? "on" : "off";
	}
}
