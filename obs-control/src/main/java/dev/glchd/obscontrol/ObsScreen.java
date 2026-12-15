package dev.glchd.obscontrol;

import dev.glchd.obscontrol.ObsClient.State;
import dev.glchd.obscontrol.ui.ThemedScreen;
import dev.glchd.obscontrol.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** The dark config menu: connection, clipping, auto-clips, scene rules, automation, HUD and the Shorts helper. */
public class ObsScreen extends ThemedScreen {
	private @Nullable String openDropdown;
	private String sig = "";

	public ObsScreen(@Nullable Screen parent) {
		super("OBS Studio Control", parent);
		ObsConfig.reloadIfChanged();
	}

	private static ObsConfig c() {
		return ObsConfig.get();
	}

	private static ObsClient o() {
		return ObsClient.I;
	}

	@Override
	protected String subtitle() {
		return "recording, clipping and scenes";
	}

	@Override
	protected String footerRight() {
		return o().statusText();
	}

	@Override
	protected int preferredWidth() {
		return 540;
	}

	@Override
	protected int preferredHeight() {
		return 332;
	}

	@Override
	protected void save() {
		ObsConfig.save();
	}

	private String signature() {
		State st = o().state;
		return o().replayMsg + "|" + o().scenesVersion + "|" + Clips.version + "|" + (st == State.CONNECTED) + "|" + (st == State.AUTH_FAILED);
	}

	@Override
	public void tick() {
		super.tick();
		// rebuild when the data behind the cards changed, but never while a text box is being typed in
		if (!signature().equals(sig) && !(getFocused() instanceof EditBox b && b.isFocused())) {
			rebuildWidgets();
		}
	}

	// ============================================================================================ small widgets
	private void statusRow(Section s) {
		row(s, 16, (g, x, y, w) -> {
			State st = o().state;
			int col = switch (st) {
				case CONNECTED -> Ui.C_GOOD;
				case CONNECTING, AUTHENTICATING -> Ui.C_WARN;
				case AUTH_FAILED -> Ui.C_BAD;
				default -> Ui.C_SUB;
			};
			Ui.rr(g, x + 8, y + 4, 8, 8, 4, col);
			g.text(font, clip(o().statusText(), w - 34), x + 22, y + 4, Ui.C_TEXT, false);
			Hit h = hit(x + 2, y, w - 4, 16);
			if (h != null) {
				h.tip = List.of("Connection to OBS Studio. It reconnects by itself, so you can start OBS before or after Minecraft.");
			}
		});
	}

	/** Wrapped coloured message that sizes itself (rebuilt when the text changes). */
	private void message(Section s, String text, int color) {
		row(s, 4 + 10 * Math.max(1, wrap(text, 150).size()), (g, x, y, w) -> {
			List<String> ls = wrap(text, w - 16);
			for (int i = 0; i < ls.size(); i++) {
				g.text(font, ls.get(i), x + 8, y + 2 + i * 10, color, false);
			}
		});
	}

	private List<String> options(String cur) {
		List<String> l = new ArrayList<>();
		l.add("");
		l.addAll(o().scenes);
		if (!cur.isEmpty() && !l.contains(cur)) {
			l.add(cur);
		}
		return l;
	}

	private String shown(String v) {
		if (v.isEmpty()) {
			return "(do nothing)";
		}
		List<String> sc = o().scenes;
		return sc.isEmpty() || sc.contains(v) ? v : v + " (not in OBS)";
	}

	private void dropdown(Section s, String label, Supplier<String> get, Consumer<String> set, String tip) {
		final boolean open = label.equals(openDropdown);
		row(s, 18, (g, x, y, w) -> {
			String cur = get.get();
			g.text(font, clip(label, w / 2 - 12), x + 8, y + 5, Ui.C_TEXT, false);
			int bx = x + w / 2 - 6, bw = w - (w / 2 - 6) - 8;
			Hit h = hit(bx, y + 1, bw, 16);
			boolean hov = h != null && h.contains(mouseX, mouseY);
			Ui.rrb(g, bx, y + 1, bw, 16, 4, hov || open ? 0xFF2B2B3B : 0xFF1E1E2A, open ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			g.text(font, clip(shown(cur), bw - 18), bx + 5, y + 5, cur.isEmpty() ? Ui.C_SUB : Ui.C_TEXT, false);
			g.text(font, open ? "^" : "v", bx + bw - 9, y + 5, Ui.C_SUB, false);
			if (h != null) {
				h.left = () -> {
					openDropdown = open ? null : label;
					rebuildWidgets();
				};
				h.tip = List.of(tip);
			}
		});
		if (open) {
			for (String opt : options(get.get())) {
				row(s, 14, (g, x, y, w) -> {
					boolean sel = opt.equals(get.get());
					Hit h = hit(x + 10, y, w - 20, 14);
					if (sel) {
						Ui.rr(g, x + 10, y, w - 20, 14, 3, 0x334F8CFF);
					} else if (h != null && h.contains(mouseX, mouseY)) {
						Ui.rr(g, x + 10, y, w - 20, 14, 3, Ui.C_HOVER);
					}
					g.text(font, clip(shown(opt), w - 36), x + 16, y + 3, sel ? Ui.C_ACCENT : opt.isEmpty() ? Ui.C_SUB : Ui.C_TEXT, false);
					if (h != null) {
						h.left = () -> {
							set.accept(opt);
							save();
							openDropdown = null;
							rebuildWidgets();
						};
						h.tip = List.of("Switch OBS to this scene when: " + label);
					}
				});
			}
		}
	}

	private void keyRow(Section s, String label, KeyMapping key) {
		keyInfo(s, label, key);
	}

	// ============================================================================================ layout
	@Override
	protected void build() {
		sig = signature();
		ObsConfig cfg = c();
		master(() -> c().enabled, on -> c().enabled = on, "Master switch. Off = no connection to OBS, no keys, no HUD, no automation.");

		// ---- connection
		var conn = section("CONNECTION");
		statusRow(conn);
		if (o().state != State.CONNECTED && o().state != State.AUTH_FAILED) {
			note(conn, "In OBS: Tools > WebSocket Server Settings > Enable WebSocket server, then copy the password here. It connects by itself as soon as OBS is open.");
		} else if (o().state == State.AUTH_FAILED) {
			note(conn, "Copy the password from OBS: Tools > WebSocket Server Settings > Show Connect Info.");
		}
		textField(conn, "Host", () -> c().host, v -> c().host = v, "localhost", 64, "Where OBS runs. localhost = this computer.");
		textField(conn, "Port", () -> String.valueOf(c().port), v -> {
			try {
				int p = Integer.parseInt(v.trim());
				if (p > 0 && p < 65536) {
					c().port = p;
				}
			} catch (NumberFormatException ignored) {
			}
		}, "4455", 5, "OBS's WebSocket server port (default 4455).");
		textField(conn, "Password", () -> c().password, v -> c().password = v, "OBS WebSocket password", 128, "The password from OBS's WebSocket Server Settings. Saved in config/obs-control.json only.", true);
		note(conn, "The password is stored in plain text in config/obs-control.json and nowhere else.");
		toggle(conn, "Connect automatically", () -> c().autoConnect, v -> c().autoConnect = v, "Keep trying to connect in the background, quietly, until OBS is there.");
		buttons(conn, new String[]{"Connect now", "Disconnect"}, new Runnable[]{() -> o().connectNow(), () -> o().disconnectNow()},
			new String[]{"Connect (or retry) right away with the settings above.", "Disconnect and stay disconnected until you press Connect now."});

		// ---- clipping
		var clip = section("CLIPPING (last " + cfg.replaySeconds + " seconds)");
		info(clip, "Replay buffer", () -> o().isConnected() ? (o().replayActive ? "running" : "not running") : "-");
		if (!o().replayMsg.isEmpty()) {
			message(clip, o().replayMsg, Ui.C_WARN);
		}
		toggle(clip, "Start the replay buffer for me", () -> c().replayAutoStart, v -> c().replayAutoStart = v, "When connected, start OBS's replay buffer if it is not running, so a clip is always ready.");
		toggle(clip, "Set the replay length for me", () -> c().replaySetLength, v -> c().replaySetLength = v, "Write the length below into OBS (the buffer is stopped and restarted once to apply it).");
		slider(clip, "Replay length", 15, 300, 5, () -> c().replaySeconds, v -> {
			c().replaySeconds = (int) Math.round(v);
			ReplayBuffer.lengthChanged();
		}, " s", "How many seconds back a clip reaches. 120 = the last 2 minutes. Applied to OBS a moment after you stop dragging.");
		buttons(clip, new String[]{"Clip now", "Apply to OBS now"}, new Runnable[]{Clips::manual, () -> ReplayBuffer.ensure(true)},
			new String[]{"Save the replay buffer right now (same as the clip key).", "Set the length in OBS and start the replay buffer now."});
		keyRow(clip, "Clip key", ObsControlMod.CLIP);

		// ---- auto clips
		var auto = section("AUTO-CLIPS");
		toggle(auto, "Clip important moments", () -> c().autoClips, v -> c().autoClips = v, "Master switch for the events below. Each one saves the replay buffer by itself.");
		slider(auto, "Delay after the event", 0, 30, 1, () -> c().clipDelay, v -> c().clipDelay = (int) Math.round(v), " s", "Wait this long before saving so the clip includes the aftermath.");
		slider(auto, "Cooldown between clips", 0, 120, 5, () -> c().clipCooldown, v -> c().clipCooldown = (int) Math.round(v), " s", "Events that happen during the cooldown are skipped, so a fight does not make ten clips.");
		for (ClipEvent e : ClipEvent.values()) {
			toggle(auto, e.label, () -> c().eventOn(e), v -> c().clipEvents.put(e.id, v), e.tip);
		}
		slider(auto, "Low health limit", 1, 9, 1, () -> c().lowHealthHearts, v -> c().lowHealthHearts = (int) Math.round(v), " hearts", "Close call clips when your health falls to this many hearts or less and you survive.");

		// ---- recent clips
		var recent = section("RECENT CLIPS");
		if (Clips.LIST.isEmpty()) {
			note(recent, "Nothing yet. Press the clip key or wait for an event.");
		} else {
			int shownCount = 0;
			for (Clips.Clip cl : Clips.LIST) {
				if (shownCount++ >= 8) {
					break;
				}
				row(recent, 14, (g, x, y, w) -> {
					int col = cl.state == 2 ? Ui.C_BAD : cl.state == 0 ? Ui.C_WARN : Ui.C_GOOD;
					Hit h = hit(x + 2, y, w - 4, 14);
					if (h != null && h.contains(mouseX, mouseY)) {
						Ui.rr(g, x + 2, y, w - 4, 14, 3, Ui.C_HOVER);
					}
					Ui.rr(g, x + 8, y + 5, 4, 4, 2, col);
					String left = cl.clock() + "  " + cl.label;
					g.text(font, clip(left, w * 3 / 5), x + 17, y + 3, Ui.C_TEXT, false);
					String right = cl.state == 2 ? "failed" : cl.fileName();
					int rw2 = w - 24 - Math.min(font.width(left), w * 3 / 5);
					String r = clip(right, Math.max(20, rw2));
					g.text(font, r, x + w - 8 - font.width(r), y + 3, Ui.C_SUB, false);
					if (h != null) {
						h.left = () -> Clips.openFolder(cl);
						h.tip = List.of(cl.path.isEmpty() ? "Waiting for OBS to report the file." : cl.path, "Click to open the folder.");
					}
				});
			}
		}
		buttons(recent, new String[]{"Open clips folder"}, new Runnable[]{() -> Clips.openFolder(Clips.last)},
			new String[]{"Open the folder OBS saved the latest clip in (it has to be on this computer)."});

		// ---- recording and streaming
		var rec = section("RECORDING AND STREAMING");
		buttons(rec, new String[]{"Start / stop", "Pause", "Stream"}, new Runnable[]{() -> o().toggleRecord(), () -> o().pauseRecord(), () -> o().toggleStream()},
			new String[]{"Start or stop recording in OBS.", "Pause or resume the recording.", "Start or stop streaming."});
		buttons(rec, new String[]{"Previous scene", "Next scene", "Mic mute"}, new Runnable[]{() -> o().sceneStep(-1), () -> o().sceneStep(1), () -> o().toggleMic()},
			new String[]{"Switch OBS to the previous scene.", "Switch OBS to the next scene.", "Mute or unmute your microphone in OBS."});
		textField(rec, "Microphone name (blank = OBS's default mic)", () -> c().micInput, v -> c().micInput = v, "Mic/Aux", 64, "Only needed if the mic key says no microphone was found. Type the input's name exactly as in OBS.");
		keyRow(rec, "Start / stop recording", ObsControlMod.RECORD);
		keyRow(rec, "Pause recording", ObsControlMod.PAUSE);
		keyRow(rec, "Start / stop streaming", ObsControlMod.STREAM);
		keyRow(rec, "Next scene", ObsControlMod.NEXT_SCENE);
		keyRow(rec, "Previous scene", ObsControlMod.PREV_SCENE);
		keyRow(rec, "Toggle mic mute", ObsControlMod.MIC);
		keyRow(rec, "Toggle Shorts frame", ObsControlMod.SHORTS);
		keyRow(rec, "Open this menu", ObsControlMod.MENU);

		// ---- scene rules
		var scenes = section("AUTO SCENE SWITCHING");
		toggle(scenes, "Switch scenes by situation", () -> c().autoScenes, v -> c().autoScenes = v, "Switch OBS to the scene you pick for what is happening in the game.");
		toggle(scenes, "Only while recording", () -> c().scenesOnlyWhileRecording, v -> c().scenesOnlyWhileRecording = v, "Leave OBS alone unless it is recording.");
		if (!o().isConnected()) {
			note(scenes, "Connect to OBS to pick from your real scenes. Saved choices still work.");
		}
		for (Situation sit : Situation.values()) {
			dropdown(scenes, sit.label, () -> c().sceneFor(sit), v -> c().sceneRules.put(sit.id, v), "Scene for: " + sit.label.toLowerCase() + ". Priority: dead, paused, inventory, Nether or End, then in a world. A situation with no scene is skipped.");
		}

		// ---- automation
		var autos = section("AUTOMATION");
		toggle(autos, "Record when I launch the game", () -> c().autoRecordOnLaunch, v -> c().autoRecordOnLaunch = v, "Start recording the first time OBS is connected after the game starts.");
		toggle(autos, "Record while I'm in a world", () -> c().autoRecordOnJoin, v -> c().autoRecordOnJoin = v, "Start recording when you join a world or server, stop when you leave.");
		toggle(autos, "Hide Minecraft's HUD while recording", () -> c().hideMinecraftHudWhileRecording, v -> c().hideMinecraftHudWhileRecording = v, "Same as pressing F1 for you, and back again when the recording stops. This also hides the REC dot.");

		// ---- HUD
		var hud = section("HUD");
		toggle(hud, "REC dot", () -> c().showRec, v -> c().showRec = v, "Show a red dot while OBS is recording.");
		toggle(hud, "Recording timer", () -> c().showTimer, v -> c().showTimer = v, "Show the elapsed recording time next to the dot.");
		toggle(hud, "Streaming indicator", () -> c().showStream, v -> c().showStream = v, "Show LIVE while OBS is streaming.");
		toggle(hud, "Clip toasts", () -> c().showClipToast, v -> c().showClipToast = v, "Show Clipped: <event> when a clip is saved.");
		buttons(hud, new String[]{"Move HUD elements", "Reset positions"}, new Runnable[]{() -> Minecraft.getInstance().gui.setScreen(new HudEditScreen(this)), HudEditScreen::resetPositions},
			new String[]{"Drag the REC dot, LIVE and the toast where you want them.", "Put them back where they started."});

		// ---- shorts
		var shorts = section("SHORTS HELPER");
		toggle(shorts, "9:16 frame", () -> c().shortsFrame, v -> c().shortsFrame = v, "Draw a vertical 9:16 frame in the middle of the screen so you can line up a Short. It only shows up in a recording if OBS captures your whole window.");
		toggle(shorts, "Hide while recording", () -> c().shortsHideWhileRecording, v -> c().shortsHideWhileRecording = v, "Hide the frame whenever OBS is recording, so it never ends up in the video.");
		toggle(shorts, "Rule-of-thirds grid", () -> c().shortsThirds, v -> c().shortsThirds = v, "Faint thirds lines inside the frame.");
		toggle(shorts, "YouTube UI zones", () -> c().shortsUiZones, v -> c().shortsUiZones = v, "Shade the bottom and right edges where YouTube puts the title and buttons.");
		slider(shorts, "Dim outside the frame", 0, 90, 5, () -> c().shortsDim, v -> c().shortsDim = (int) Math.round(v), " %", "How dark the area outside the frame is.");
	}
}
