package mc.glched.arcmark;

import mc.glched.arcmark.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Projectile Landing Marker settings in the Entity ESP style. */
public class ArcMarkScreen extends ThemedScreen {
	public ArcMarkScreen(@Nullable Screen parent) {
		super("Projectile Landing Marker", parent);
	}

	@Override
	protected String subtitle() {
		return "projectile landing markers";
	}

	@Override
	protected int preferredWidth() {
		return 420;
	}

	@Override
	protected int preferredHeight() {
		return 270;
	}

	@Override
	protected void build() {
		master(() -> ArcMarkConfig.enabled, v -> ArcMarkConfig.enabled = v, "Landing markers (" + ArcMarkClient.toggleKey.getTranslatedKeyMessage().getString() + ")");

		Section what = section("WHAT TO PREDICT");
		toggle(what, "Your aimed shot", () -> ArcMarkConfig.showAimed, v -> ArcMarkConfig.showAimed = v,
			"Bows, crossbows, tridents, pearls, snowballs, potions, wind charges…");
		toggle(what, "Projectiles in flight", () -> ArcMarkConfig.showInFlight, v -> ArcMarkConfig.showInFlight = v,
			"Arrows and throwables already flying, from anyone");
		toggle(what, "Draw the arc", () -> ArcMarkConfig.showArc, v -> ArcMarkConfig.showArc = v, "Off: only the landing marker");
		toggle(what, "Mark entity hits", () -> ArcMarkConfig.highlightEntityHits, v -> ArcMarkConfig.highlightEntityHits = v,
			"Use the entity-hit color when the shot would hit a mob or player");

		Section look = section("LOOK");
		color(look, "Aimed color", () -> ArcMarkConfig.aimColor, v -> ArcMarkConfig.aimColor = v & 0xFFFFFF, 0xFFC14D, null);
		color(look, "In-flight color", () -> ArcMarkConfig.flightColor, v -> ArcMarkConfig.flightColor = v & 0xFFFFFF, 0x44DDFF, null);
		color(look, "Entity-hit color", () -> ArcMarkConfig.entityColor, v -> ArcMarkConfig.entityColor = v & 0xFFFFFF, 0xFF6B6B, null);
		slider(look, "Arc opacity", 10, 100, 5, () -> Math.round(ArcMarkConfig.arcOpacity * 100), v -> ArcMarkConfig.arcOpacity = (float) (v / 100.0), " %", null);
		slider(look, "Arc width", 0.5, 5, 0.5, () -> ArcMarkConfig.arcWidth, v -> ArcMarkConfig.arcWidth = (float) v, " px", null);
		slider(look, "Marker size", 0.5, 3, 0.1, () -> ArcMarkConfig.markerScale, v -> ArcMarkConfig.markerScale = (float) v, "x", null);

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", ArcMarkClient.menuKey);
		keyInfo(keys, "Toggle markers", ArcMarkClient.toggleKey);
	}

	@Override
	protected void save() {
		ArcMarkConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ArcMarkClient.menuKey.matches(event);
	}

	@Override
	protected boolean extraKey(KeyEvent event) {
		if (ArcMarkClient.toggleKey.matches(event)) {
			ArcMarkConfig.enabled = !ArcMarkConfig.enabled;
			save();
			return true;
		}
		return false;
	}

	@Override
	protected String footerLeft() {
		return ArcMarkClient.menuKey.getTranslatedKeyMessage().getString() + " close   ·   " + ArcMarkClient.toggleKey.getTranslatedKeyMessage().getString() + " toggle   ·   Esc";
	}
}
