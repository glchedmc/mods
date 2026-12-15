package dev.glchd.chaostools.client;

import dev.glchd.chaostools.ChaosConfig;
import dev.glchd.chaostools.Ench;
import dev.glchd.chaostools.client.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Dark config menu: master switch and one on/off toggle per enchantment. */
public class ChaosToolsScreen extends ThemedScreen {
	public ChaosToolsScreen(@Nullable Screen parent) {
		super("Chaos Tools", parent);
	}

	@Override
	protected String subtitle() {
		return "eleven chaotic enchantments";
	}

	@Override
	protected void build() {
		ChaosConfig c = ChaosConfig.get();
		master(() -> c.enabled, on -> c.enabled = on, "Master switch: off turns every Chaos Tools enchantment off. Items keep their enchantments; they just do nothing");

		var mining = section("MINING TOOLS");
		for (Ench e : new Ench[]{Ench.DEBT, Ench.PERMIT, Ench.GAMBLE, Ench.INTEREST, Ench.GRAVITY}) {
			toggle(mining, e.displayName, () -> c.isEnabled(e), on -> c.setEnabled(e, on), e.description);
		}
		var combat = section("WEAPONS AND ARMOR");
		for (Ench e : new Ench[]{Ench.DIET, Ench.ECHO, Ench.COLLATERAL, Ench.TARIFF, Ench.REBOUND}) {
			toggle(combat, e.displayName, () -> c.isEnabled(e), on -> c.setEnabled(e, on), e.description);
		}
		var other = section("COMPASS");
		toggle(other, Ench.CONSEQUENCE.displayName, () -> c.isEnabled(Ench.CONSEQUENCE), on -> c.setEnabled(Ench.CONSEQUENCE, on), Ench.CONSEQUENCE.description);

		var how = section("GOOD TO KNOW");
		Minecraft mc = Minecraft.getInstance();
		boolean hosting = mc.getSingleplayerServer() != null;
		note(how, hosting
			? "These switches apply to the world you are playing or hosting right now."
			: "You are on someone else's server. These switches only change your own game; the server uses its own config/chaos-tools.json.");
		note(how, "Chaos Tools runs on the server. In singleplayer and on a LAN world you host it just works; a dedicated server needs the mod installed. Enchantments appear in enchanting tables, villager trades and loot chests.");
	}

	@Override
	protected void save() {
		ChaosConfig.save();
	}

	@Override
	protected String footerRight() {
		return "config/chaos-tools.json";
	}
}
