package dev.glchd.autoominous;

import dev.glchd.autoominous.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class AutoOminousScreen extends ThemedScreen {
	public AutoOminousScreen(@Nullable Screen parent) {
		super("Auto Ominous Bottle", parent);
	}

	@Override
	protected String subtitle() {
		return "drinks an ominous bottle when the raid is over";
	}

	@Override
	protected int preferredWidth() {
		return 470;
	}

	@Override
	protected int preferredHeight() {
		return 400;
	}

	@Override
	protected void build() {
		AutoOminousConfig c = AutoOminousConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + AutoOminousMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var when = section("WHEN TO DRINK");
		slider(when, "Wait after the raid ends", 0, AutoOminousConfig.MAX_DELAY_SECONDS, 1, () -> c.delaySeconds, v -> c.delaySeconds = (int) v,
			v -> AutoOminousConfig.formatSeconds((int) v),
			"While a raid is going it does nothing. When the raid finishes it plays the sound, waits this long, then drinks. 0s drinks right away, up to 5m. Default 10s.");
		toggle(when, "Any end counts (defeat too)", () -> c.anyEnd, v -> c.anyEnd = v,
			"Off: only a Victory starts the next raid. On: a defeat, or the raid bar disappearing, counts as the end too.");
		toggle(when, "Drink when I turn it on", () -> c.drinkOnEnable, v -> c.drinkOnEnable = v,
			"Kick off the first raid: when you switch the mod on and you have no omen and no raid is running, it drinks a bottle.");

		var bottle = section("BOTTLE");
		slider(bottle, "Hotbar slot for inventory bottles", 1, 9, 1, () -> c.hotbarSlot, v -> c.hotbarSlot = (int) v, "",
			"If no bottle is in your hotbar or offhand, one is swapped from the inventory into this hotbar slot with a normal click (only when no screen is open).");
		toggle(bottle, "Put things back afterwards", () -> c.restoreItems, v -> c.restoreItems = v,
			"After drinking, swap your item back and select the hotbar slot you were holding.");

		var fin = section("RAID FINISHED SOUND");
		toggle(fin, "Play a sound when a raid finishes", () -> c.finishSoundOn, v -> c.finishSoundOn = v,
			"Plays every time a raid ends, before the wait. This is separate from the out-of-bottles warning.");
		segmented(fin, "Sound", Sounds.labels(Sounds.FINISH), () -> c.finishSound, v -> c.finishSound = v, null);
		slider(fin, "Volume", 0, 100, 5, () -> c.finishVolume, v -> c.finishVolume = (int) v, " %", null);
		buttons(fin, new String[]{"Test sound"}, new Runnable[]{() -> Sounds.playFinish(c)}, new String[]{"Play the raid finished sound now."});

		var warn = section("OUT OF BOTTLES WARNING");
		toggle(warn, "Play a warning sound", () -> c.warnSoundOn, v -> c.warnSoundOn = v,
			"Plays when it runs out of ominous bottles, or gives up. It stops and does nothing more until you switch it off and on.");
		segmented(warn, "Sound", Sounds.labels(Sounds.WARN), () -> c.warnSound, v -> c.warnSound = v, null);
		slider(warn, "Volume", 0, 100, 5, () -> c.warnVolume, v -> c.warnVolume = (int) v, " %", null);
		buttons(warn, new String[]{"Test sound"}, new Runnable[]{() -> Sounds.playWarn(c)}, new String[]{"Play the warning sound now."});
		segmented(warn, "Messages", new String[]{"Off", "Action bar", "Chat"}, () -> c.messageMode, v -> c.messageMode = v,
			"Where it tells you about each drink and when it is out of bottles.");

		var hud = section("HUD");
		segmented(hud, "Show", new String[]{"Off", "On"}, () -> c.hudMode, v -> c.hudMode = v,
			"A small card with the status (waiting, drinking in Xs, out of bottles), raids this session and bottles left.");
		color(hud, "Color", () -> c.hudColor, v -> c.hudColor = v & 0xFFFFFF, 0xB48CFF, "Accent color of the card.");
		slider(hud, "Size", 50, 300, 5, () -> Math.round(c.hudSize * 100), v -> c.hudSize = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);

		var stat = section("STATUS");
		info(stat, "Now", AutoOminousMod::status);
		info(stat, "Raids finished this session", () -> String.valueOf(AutoOminousMod.raidsFinished));
		info(stat, "Bottles drunk this session", () -> String.valueOf(AutoOminousMod.drinks));

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", AutoOminousMod.TOGGLE);
		keyInfo(keys, "Open this menu", AutoOminousMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");

		var note = section("NOTE");
		note(note, "Only vanilla use-item, hotbar and inventory click packets are sent, and it never attacks. You must stand in a village for a bottle to start a raid. Some servers ban AFK farming or auto-clickers, so check the rules first.");
	}

	@Override
	protected void save() {
		AutoOminousConfig.save();
	}

	@Override
	protected String footerLeft() {
		return AutoOminousMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + AutoOminousMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return AutoOminousConfig.get().enabled ? "on" : "off";
	}
}
