package dev.glchd.sortstorm;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SortStormMod implements ClientModInitializer {
	public static final String MOD_ID = "sort_storm";
	public static final Logger LOGGER = LoggerFactory.getLogger("SortStorm");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping SORT;
	public static KeyMapping ORGANIZE;
	public static KeyMapping CYCLE_PRESET;
	public static KeyMapping OPEN_MENU;
	public static KeyMapping SEARCH_FOCUS;
	public static KeyMapping SEARCH_SETTINGS;
	/** Numpad / (SDL scancode 84). */
	public static final int KEY_NUMPAD_DIVIDE = 84;

	@Override
	public void onInitializeClient() {
		SortStormConfig.load();
		SORT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.sort", InputConstants.KEY_NUMPAD1, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.open_menu", InputConstants.KEY_NUMPAD2, CATEGORY));
		ORGANIZE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.organize", InputConstants.KEY_NUMPAD7, CATEGORY));
		CYCLE_PRESET = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.cycle_preset", InputConstants.KEY_NUMPAD8, CATEGORY));
		SEARCH_FOCUS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.search_focus", KEY_NUMPAD_DIVIDE, CATEGORY));
		SEARCH_SETTINGS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sort_storm.search_settings", InputConstants.KEY_MULTIPLY, CATEGORY));
		dev.glchd.sortstorm.search.LegacyGuard.init();
		ClientTickEvents.END_CLIENT_TICK.register(SortStormMod::onTick);
		LOGGER.info("Inventory & Chest Sorter ready. Organize with Numpad 7, cycle presets with Numpad 8, sort chests with Numpad 1 or middle mouse, settings with Numpad 2 or Mod Hub (F8). Search: just type in any container, click the bar, Ctrl+F, Cmd+F or Numpad / focuses it, Numpad * opens the search settings.");
	}

	private static void onTick(Minecraft mc) {
		try {
			while (OPEN_MENU.consumeClick()) {
				if (mc.gui.screen() == null && mc.player != null) {
					mc.gui.setScreen(new SortStormScreen(null));
				}
			}
			while (SEARCH_SETTINGS.consumeClick()) {
				if (mc.gui.screen() == null && mc.player != null) {
					mc.gui.setScreen(new SortStormScreen(null, SortStormScreen.TAB_SEARCH));
				}
			}
			// The focus key does its work inside container screens (see SearchHooks), so drain stray presses elsewhere.
			if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
				while (SEARCH_FOCUS.consumeClick()) {
				}
			}
			while (CYCLE_PRESET.consumeClick()) {
				if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
					SortButtons.cyclePreset();
				}
			}
			while (ORGANIZE.consumeClick()) {
				if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
					SortEngine.startOrganize(mc);
				}
			}
			// SORT / organize / cycle on a container screen are handled in the mixin so they are not started twice.
			while (SORT.consumeClick()) {
			}
			SortEngine.tick(mc);
		} catch (Exception e) {
			LOGGER.debug("Tick failed: {}", e.toString());
		}
	}
}
