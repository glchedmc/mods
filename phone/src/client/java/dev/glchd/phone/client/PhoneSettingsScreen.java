package dev.glchd.phone.client;

import dev.glchd.phone.client.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Mod Menu / Mod Hub settings page, in the shared dark menu style. */
public class PhoneSettingsScreen extends ThemedScreen {
	public PhoneSettingsScreen(@Nullable Screen parent) {
		super("Phone", parent);
	}

	@Override
	protected String subtitle() {
		return "texting and FaceTime with friends who have the mod";
	}

	@Override
	protected void build() {
		PhoneData d = PhoneData.get();
		master(() -> d.enabled, on -> d.enabled = on, "Master switch: off = the key does nothing and phone messages are no longer hidden from chat");

		var gen = section("PHONE");
		info(gen, "Open key", PhoneClient::keyName);
		toggle(gen, "Skip the lock screen", () -> d.skipLock, v -> d.skipLock = v, "Open straight on the home screen");
		toggle(gen, "Walking bob on held phone", () -> d.heldBob, v -> d.heldBob = v, "Off (default): the held phone stays perfectly still. On: it sways while you walk");
		toggle(gen, "Full-screen phone (instead of held in your hand)", () -> d.fullscreen, v -> d.fullscreen = v, "Off: G raises the phone in your offhand corner and you keep moving. On: the old full-screen phone");
		buttons(gen, new String[]{"Reset held phone position"}, new Runnable[]{() -> {
			d.resetHeldPosition();
			PhoneData.save();
		}}, new String[]{"Anchors the held phone back to the default bottom-left corner"});
		segmented(gen, "Phone colour", new String[]{"Black", "Silver", "Glacier", "Burgundy"}, () -> d.phoneColor, v -> d.phoneColor = v, null);
		toggle(gen, "24-hour clock", () -> d.use24h, v -> d.use24h = v, null);
		segmented(gen, "Wallpaper", new String[]{"Blue", "Sunset", "Forest", "Night", "Rose", "Black"}, () -> d.wallpaper, v -> d.wallpaper = v, null);

		var alerts = section("ALERTS");
		toggle(alerts, "Pop-up notifications", () -> d.toasts, v -> d.toasts = v, "Small pop-up for new messages, friend requests and calls");
		toggle(alerts, "Sounds", () -> d.sounds, v -> d.sounds = v, null);

		var net = section("MESSAGES");
		segmented(net, "Private message command", new String[]{"/msg", "/w", "/tell", "/m"}, () -> d.whisperCmd, v -> d.whisperCmd = v,
			"Phone messages travel as private messages. Pick the command your server uses.");
		toggle(net, "Strict sender check", () -> d.strictSender, v -> d.strictSender = v,
			"Only accept a phone message if the chat line names just the sender, so nobody can fake a friend's message in public chat");
		info(net, "Friends", () -> String.valueOf(d.friends.size()));
		note(net, "Phone only talks to players who have this mod and are on your friends list. Messages, friend requests and calls are sent as private messages, are rate limited, and the lines are hidden from your chat. Nothing is needed on the server.");
	}

	@Override
	protected void save() {
		PhoneData.get().touch();
		PhoneData.save();
	}
}
