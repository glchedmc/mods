package mc.glched.clearskies;

import mc.glched.clearskies.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** No Weather settings in the Entity ESP style. */
public class ClearSkiesScreen extends ThemedScreen {
	public ClearSkiesScreen(@Nullable Screen parent) {
		super("No Weather", parent);
	}

	@Override
	protected String subtitle() {
		return "no weather";
	}

	@Override
	protected int preferredWidth() {
		return 420;
	}

	@Override
	protected int preferredHeight() {
		return 230;
	}

	@Override
	protected void build() {
		master(() -> ClearSkiesConfig.enabled, v -> ClearSkiesConfig.enabled = v, "Off = vanilla weather everywhere");

		Section world = section("WORLD WEATHER");
		toggle(world, "Stop rain & thunder", () -> ClearSkiesConfig.stopWorldWeather, v -> ClearSkiesConfig.stopWorldWeather = v,
			"Singleplayer, LAN host, or servers running No Weather. /weather rain does nothing.");
		toggle(world, "No lightning", () -> ClearSkiesConfig.noLightning, v -> ClearSkiesConfig.noLightning = v,
			"Only matters when rain is allowed above");
		note(world, "On a server this follows the server's own config/clear-skies.json.");

		Section screen = section("YOUR SCREEN");
		toggle(screen, "Hide rain & snow", () -> ClearSkiesConfig.hideVisuals, v -> ClearSkiesConfig.hideVisuals = v,
			"Particles and dark sky stay hidden even on servers where it rains");
		toggle(screen, "Mute rain sounds", () -> ClearSkiesConfig.muteSounds, v -> ClearSkiesConfig.muteSounds = v, null);

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", ClearSkiesClient.menuKey);
		info(keys, "Weather right now", () -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null) {
				return "-";
			}
			return mc.level.isThundering() ? "Thunder" : mc.level.isRaining() ? "Rain" : "Clear";
		});
	}

	@Override
	protected void save() {
		ClearSkiesConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return ClearSkiesClient.menuKey.matches(event);
	}

	@Override
	protected String footerLeft() {
		return ClearSkiesClient.menuKey.getTranslatedKeyMessage().getString() + " close   ·   Esc";
	}
}
