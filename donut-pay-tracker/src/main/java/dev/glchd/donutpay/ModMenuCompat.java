package dev.glchd.donutpay;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu / Mod Hub "Config" button (only loaded when Mod Menu is installed). */
public final class ModMenuCompat implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return DonutPaySettingsScreen::new;
	}
}
