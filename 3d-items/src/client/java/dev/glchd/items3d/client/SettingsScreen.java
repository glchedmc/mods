package dev.glchd.items3d.client;

import dev.glchd.items3d.client.ui.ThemedScreen;
import dev.glchd.items3d.core.Items3dConfig;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark clickable settings screen for 3D Items. */
public final class SettingsScreen extends ThemedScreen {
	public SettingsScreen(@Nullable Screen parent) {
		super("3D Items", parent);
	}

	private static Items3dConfig c() {
		return Items3dClient.config();
	}

	@Override
	protected String subtitle() {
		return "Custom 3D models & 3D thickness for every item";
	}

	@Override
	protected String footerRight() {
		return "config/items3d.json";
	}

	@Override
	protected int preferredWidth() {
		return 480;
	}

	@Override
	protected int preferredHeight() {
		return 340;
	}

	@Override
	protected void save() {
		Items3dClient.saveConfig();
	}

	@Override
	protected void build() {
		master(() -> c().enabled, v -> c().enabled = v, "Turns all 3D Items effects on or off (also controlled by Mod Hub).");

		Section custom = section("Custom 3D Models");
		toggle(custom, "Custom 3D models", () -> c().customModels, v -> c().customModels = v, "Use the handcrafted 3D models for buckets, boats, the mace, minecarts, potions, weapons, tools and hero items.");
		toggle(custom, "Buckets & Mob Buckets", () -> c().buckets, v -> c().buckets = v, "3D buckets, water/lava/milk/powder snow buckets and mob buckets with the mob peeking out.");
		toggle(custom, "Boats & Chest Boats", () -> c().boats, v -> c().boats = v, "3D boats, rafts and chest boats with a 3D chest.");
		toggle(custom, "Mace & Tools", () -> c().mace, v -> c().mace = v, "3D mace, trident, bow, crossbow, brush, spyglass and other tools, and 3D thickness for swords, pickaxes, axes, shovels, hoes and spears.");
		toggle(custom, "Minecarts", () -> c().minecarts, v -> c().minecarts = v, "3D minecarts with their chest, furnace, hopper or TNT cargo.");
		toggle(custom, "Potions & Bottles", () -> c().potions, v -> c().potions = v, "3D potion flasks and bottles. Potion colours stay as in vanilla.");
		toggle(custom, "Hero Items", () -> c().hero, v -> c().hero = v, "3D lanterns, campfires, torches, totem, compass, clock, gems, ingots, books, apples, chests (while falling), music discs, bundles, frames, signs, doors and more.");

		Section fall = section("Falling Reactions");
		toggle(fall, "Falling Reactions", () -> c().fallingReactions(), v -> c().fallingReactions = v,
			"While you are falling, held chests, chest boats and the chest minecart fling their lids open and scream, and the axolotl in an axolotl bucket goes wide-eyed. Back to normal when you land.");
		toggle(fall, "Chest Fall Scream Sound", () -> c().chestScreamSound(), v -> c().chestScreamSound = v,
			"Play a comical scream when you start falling while holding a chest, chest boat or chest minecart.");

		Section thick = section("Universal 3D Thickness");
		toggle(thick, "Thicken all other flat items", () -> c().thickness, v -> c().thickness = v, "Gives every other flat item extra 3D depth.");
		slider(thick, "3D Thickness", Items3dConfig.MIN_THICKNESS, Items3dConfig.MAX_THICKNESS, 0.1, () -> c().thicknessMultiplier, v -> c().thicknessMultiplier = (float) v, "x",
			"How much thicker than vanilla flat items become (1.0x = vanilla).");

		Section where = section("Where to Apply");
		toggle(where, "Inventory / GUI", () -> c().applyGui, v -> c().applyGui = v, "Apply 3D items in inventories, the hotbar and other GUI slots.");
		toggle(where, "Hand, Ground & Item Frames", () -> c().applyWorld, v -> c().applyWorld = v, "Apply 3D items in first and third person hands, dropped items, item frames and on heads.");

		Section reset = section("Reset");
		buttons(reset, new String[] {"Reset Defaults"}, new Runnable[] {() -> { c().resetDefaults(); save(); }}, new String[] {"Restore every setting to its default."});

		Section help = section("Commands & Keybinds");
		note(help, "/3ditems and /3ditems settings open this screen. Changes apply immediately, with no resource reload needed.");
		keyInfo(help, "Open Settings", Items3dClient.SETTINGS_KEY);
	}
}
