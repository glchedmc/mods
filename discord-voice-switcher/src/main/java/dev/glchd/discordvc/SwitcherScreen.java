package dev.glchd.discordvc;

import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.core.MicMode;
import dev.glchd.discordvc.core.RpcMessages.Device;
import dev.glchd.discordvc.discord.AppVolume;
import dev.glchd.discordvc.discord.DiscordRpc;
import dev.glchd.discordvc.ui.ThemedScreen;
import dev.glchd.discordvc.ui.Ui;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

public class SwitcherScreen extends ThemedScreen {
	private String testResult = "";
	private long testUntil;
	private boolean testingOutput;

	public SwitcherScreen(@Nullable Screen parent) {
		super("Discord Voice Chat Switcher", parent);
	}

	@Override
	protected String subtitle() {
		return "Discord + Simple Voice Chat, one key to switch mics";
	}

	private static DvcConfig c() {
		return DiscordVoiceSwitcher.config();
	}

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	@Override
	protected void build() {
		DvcConfig c = c();
		DiscordRpc rpc = DiscordVoiceSwitcher.rpc();
		master(() -> c.enabled, on -> {
			c.enabled = on;
			if (!on) {
				SvcBridge.release();
			}
		}, "Master switch: off = the mod stops touching Discord and Simple Voice Chat");

		var mic = section("MIC");
		segmented(mic, "Talk on", MicMode.LABELS, () -> DiscordVoiceSwitcher.mode().ordinal(), i -> DiscordVoiceSwitcher.set(mc(), MicMode.values()[i]),
			"Discord = only Discord hears you. Voice Chat = only the game hears you. Both = everyone. Muted = nobody.");
		buttons(mic, new String[]{"Discord", "Voice Chat", "Both", "Muted"}, new Runnable[]{
			() -> DiscordVoiceSwitcher.set(mc(), MicMode.DISCORD),
			() -> DiscordVoiceSwitcher.set(mc(), MicMode.VOICE_CHAT),
			() -> DiscordVoiceSwitcher.set(mc(), MicMode.BOTH),
			() -> DiscordVoiceSwitcher.set(mc(), MicMode.MUTED)}, null);
		info(mic, "Now talking on", () -> DiscordVoiceSwitcher.mode().label + (DiscordVoiceSwitcher.machine().holding() ? " (push-to-switch held)" : ""));
		segmented(mic, "Start mode", new String[]{"Last used", "Discord", "VC", "Both", "Muted"}, () -> c.rememberMode ? 0 : MicMode.parse(c.startMode, MicMode.BOTH).ordinal() + 1, i -> {
			c.rememberMode = i == 0;
			if (i > 0) {
				c.startMode = MicMode.values()[i - 1].name();
			}
		}, "Which mic mode the game starts in");
		segmented(mic, "Push-to-switch goes to", new String[]{"Other", "Discord", "VC", "Both", "Muted"}, () -> c.holdTarget.equals("AUTO") ? 0 : MicMode.parse(c.holdTarget, MicMode.DISCORD).ordinal() + 1, i -> c.holdTarget = i == 0 ? "AUTO" : MicMode.values()[i - 1].name(),
			"While the push-to-switch key is held. Other = Discord <-> Voice Chat.");
		toggle(mic, "Cycle key includes Muted", () -> c.cycleIncludesMuted, v -> c.cycleIncludesMuted = v, null);
		toggle(mic, "Show message when switching", () -> c.switchMessage, v -> c.switchMessage = v, null);

		var keys = section("KEYS");
		keyInfo(keys, "Switch mic (cycle)", DiscordVoiceSwitcher.CYCLE);
		keyInfo(keys, "Push to switch (hold)", DiscordVoiceSwitcher.HOLD);
		keyInfo(keys, "Discord only", DiscordVoiceSwitcher.DISCORD_ONLY);
		keyInfo(keys, "Voice Chat only", DiscordVoiceSwitcher.VC_ONLY);
		keyInfo(keys, "Quick mute", DiscordVoiceSwitcher.QUICK_MUTE);
		keyInfo(keys, "Open this menu", DiscordVoiceSwitcher.MENU);
		note(keys, "Change keys in Options > Controls > Key Binds > Discord Voice Chat Switcher. Unbound keys can be set there.");

		var st = section("STATUS");
		info(st, "Discord", rpc::statusText);
		info(st, "Discord control", () -> DiscordVoiceSwitcher.discord().method(c));
		info(st, "Discord call", () -> rpc.inCall() ? "In a call" + (rpc.channelName().isEmpty() ? "" : ": " + rpc.channelName()) + (rpc.memberCount() > 0 ? " (" + rpc.memberCount() + " people)" : "") : "Not in a call");
		info(st, "Speaking in Discord", () -> {
			List<String> s = rpc.speakers();
			return s.isEmpty() ? "-" : String.join(", ", s);
		});
		info(st, "Simple Voice Chat", SvcBridge::status);
		row(st, 30, this::drawMeters);

		var setup = section("DISCORD SETUP");
		note(setup, "Zero setup: leave this empty and the mod uses Simple Voice Chat plus Discord's own mute hotkey. For full control (mute, deafen, volumes, devices, who's speaking), make an app at discord.com/developers, turn on RPC, and paste its Client ID and Secret.");
		textField(setup, "Discord App Client ID", () -> c.clientId, s -> c.clientId = s, "optional", 32, "From the Discord Developer Portal, your app's OAuth2 page");
		textField(setup, "Discord App Client Secret", () -> c.clientSecret, s -> c.clientSecret = s, "optional", 64, "Kept only in your local config file");
		segmented(setup, "Discord control", new String[]{"Auto", "RPC", "Hotkey"}, () -> c.discordControl.equals("RPC") ? 1 : c.discordControl.equals("HOTKEY") ? 2 : 0, i -> c.discordControl = i == 1 ? "RPC" : i == 2 ? "HOTKEY" : "AUTO", null);
		buttons(setup, new String[]{"Authorize Discord", "Forget login", "Reconnect"}, new Runnable[]{
			() -> rpc.requestAuthorize(),
			() -> rpc.forgetAuth(),
			() -> rpc.requestAuthorize()}, new String[]{"Discord shows a prompt: click Authorize there", "Removes the saved Discord login", "Try the Discord connection again"});
		textField(setup, "Discord mute hotkey (fallback)", () -> c.discordMuteHotkey, s -> c.discordMuteHotkey = s, "e.g. ctrl+shift+m", 32, "Set the same Mute keybind in Discord > Settings > Keybinds");
		textField(setup, "Discord deafen hotkey (fallback)", () -> c.discordDeafenHotkey, s -> c.discordDeafenHotkey = s, "e.g. ctrl+shift+d", 32, null);
		buttons(setup, new String[]{"Discord is muted now", "Discord is live now"}, new Runnable[]{
			() -> DiscordVoiceSwitcher.discord().assumeMuted(true),
			() -> DiscordVoiceSwitcher.discord().assumeMuted(false)}, new String[]{"Tell the hotkey fallback the current Discord mute state", "Tell the hotkey fallback the current Discord mute state"});

		var audio = section("DISCORD AUDIO");
		info(audio, "Discord mic", () -> {
			Boolean m = DiscordVoiceSwitcher.discord().discordMuted(c);
			return m == null ? "unknown" : m ? "Muted" : "Live";
		});
		slider(audio, "Discord input volume", 0, 100, 1, () -> rpc.ready() && rpc.voiceKnown() ? rpc.voice().inputVolume : c.discordInputVolume, v -> DiscordVoiceSwitcher.discord().setInputVolume(c, v), "%", "Needs Discord RPC");
		slider(audio, "Discord output volume", 0, 200, 1, () -> rpc.ready() && rpc.voiceKnown() ? rpc.voice().outputVolume : c.discordOutputVolume, v -> DiscordVoiceSwitcher.discord().setOutputVolume(c, v), "%", "RPC, or the system mixer on Windows/Linux");
		toggle(audio, "Deafen Discord", () -> rpc.ready() && rpc.voiceKnown() ? rpc.voice().deaf : c.discordDeafen, v -> DiscordVoiceSwitcher.discord().setDeafen(c, v), "Stops hearing Discord");
		info(audio, "Discord input device", () -> rpc.voiceKnown() ? deviceName(rpc.voice().inputDevices, rpc.voice().inputDevice) : "-");
		info(audio, "Discord output device", () -> rpc.voiceKnown() ? deviceName(rpc.voice().outputDevices, rpc.voice().outputDevice) : "-");
		buttons(audio, new String[]{"Next input device", "Next output device"}, new Runnable[]{
			() -> nextDevice(true),
			() -> nextDevice(false)}, new String[]{"Needs Discord RPC", "Needs Discord RPC"});
		buttons(audio, new String[]{"Test input", "Test output"}, new Runnable[]{
			() -> {
				testingOutput = false;
				testUntil = System.currentTimeMillis() + 5000;
				if (!DiscordVoiceSwitcher.MIC_MONITOR.running()) {
					DiscordVoiceSwitcher.MIC_MONITOR.start();
				}
				testResult = "Talk now: the input meter should move";
			},
			() -> {
				testingOutput = true;
				testUntil = System.currentTimeMillis() + 3000;
				rpc.refreshVoiceSettings();
				testResult = rpc.ready() ? "Discord output volume: " + Math.round(rpc.voice().outputVolume) + "%" : AppVolume.supported() ? "Output check: " + AppVolume.status() : "Output levels need Discord RPC on macOS";
			}}, new String[]{"Watches your microphone level for 5 seconds", "Reads Discord's output level"});
		info(audio, "Test", () -> System.currentTimeMillis() < testUntil || !testResult.isEmpty() ? testResult : "-");
		info(audio, "Mic monitor", () -> DiscordVoiceSwitcher.MIC_MONITOR.status());
		toggle(audio, "Live mic input meter", () -> c.micMeter, v -> c.micMeter = v, "Listens to your microphone level only; nothing is recorded");

		var duck = section("DUCKING");
		toggle(duck, "Lower Discord when VC talks", () -> c.duckDiscordOnVc, v -> c.duckDiscordOnVc = v, "Turns Discord down while someone talks in Simple Voice Chat");
		toggle(duck, "Lower VC when Discord talks", () -> c.duckVcOnDiscord, v -> c.duckVcOnDiscord = v, "Turns Simple Voice Chat down while someone talks in Discord");
		slider(duck, "Duck amount", 0, 100, 5, () -> c.duckAmount, v -> c.duckAmount = v, "%", null);
		slider(duck, "Duck hold", 0, 3000, 100, () -> c.duckHoldMs, v -> c.duckHoldMs = (int) v, " ms", null);
		toggle(duck, "Silence VC frames when VC mic off", () -> c.silenceSvcFrames, v -> c.silenceSvcFrames = v, null);

		var hud = section("HUD");
		toggle(hud, "Show HUD pill", () -> c.hudEnabled, v -> c.hudEnabled = v, null);
		segmented(hud, "Corner", new String[]{"Top L", "Top R", "Bottom L", "Bottom R"}, () -> c.hudCorner, i -> c.hudCorner = i, null);
		slider(hud, "Offset X", 0, 200, 1, () -> c.hudOffsetX, v -> c.hudOffsetX = (int) v, "", null);
		slider(hud, "Offset Y", 0, 200, 1, () -> c.hudOffsetY, v -> c.hudOffsetY = (int) v, "", null);
		toggle(hud, "Show Discord speakers", () -> c.hudShowSpeakers, v -> c.hudShowSpeakers = v, null);
		toggle(hud, "Show audio meters", () -> c.hudShowMeters, v -> c.hudShowMeters = v, null);
		toggle(hud, "Only while in a Discord call", () -> c.hudOnlyInCall, v -> c.hudOnlyInCall = v, null);
		color(hud, "Accent color", () -> c.hudColor, v -> c.hudColor = v, 0x5865F2, null);
	}

	private static String deviceName(List<Device> list, String id) {
		for (Device d : list) {
			if (d.id().equals(id)) {
				return d.name();
			}
		}
		return id == null || id.isEmpty() ? "-" : id;
	}

	private static void nextDevice(boolean input) {
		DiscordRpc rpc = DiscordVoiceSwitcher.rpc();
		if (!rpc.ready() || !rpc.voiceKnown()) {
			return;
		}
		List<Device> list = input ? rpc.voice().inputDevices : rpc.voice().outputDevices;
		if (list.isEmpty()) {
			return;
		}
		String cur = input ? rpc.voice().inputDevice : rpc.voice().outputDevice;
		int idx = 0;
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).id().equals(cur)) {
				idx = i;
			}
		}
		String next = list.get((idx + 1) % list.size()).id();
		if (input) {
			rpc.setInputDevice(next);
		} else {
			rpc.setOutputDevice(next);
		}
		rpc.refreshVoiceSettings();
	}

	private void drawMeters(GuiGraphicsExtractor g, int x, int y, int w) {
		DvcConfig c = c();
		meter(g, "Input", x + 8, y + 3, w - 16, SwitcherHud.inputLevel(c));
		meter(g, "Output", x + 8, y + 15, w - 16, SwitcherHud.outputLevel());
	}

	private void meter(GuiGraphicsExtractor g, String label, int x, int y, int w, float v) {
		g.text(font, label, x, y, Ui.C_SUB, false);
		int bx = x + 40, bw = w - 40;
		Ui.rr(g, bx, y + 2, bw, 6, 3, Ui.C_TRACK);
		int fill = (int) (bw * Math.max(0, Math.min(1, v)));
		if (fill > 2) {
			Ui.rr(g, bx, y + 2, fill, 6, 3, v > 0.9f ? Ui.C_BAD : v > 0.7f ? Ui.C_WARN : Ui.C_GOOD);
		}
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return DiscordVoiceSwitcher.MENU.matches(event);
	}

	@Override
	protected void save() {
		DiscordVoiceSwitcher.save();
	}

	@Override
	protected String footerLeft() {
		return DiscordVoiceSwitcher.CYCLE.getTranslatedKeyMessage().getString() + " switch mic   ·   /discordvc   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return String.format(Locale.ROOT, "Mic: %s", DiscordVoiceSwitcher.mode().label);
	}
}
