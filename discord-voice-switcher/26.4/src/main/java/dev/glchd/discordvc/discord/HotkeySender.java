package dev.glchd.discordvc.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Fallback Discord control without RPC: presses Discord's own global mute / deafen keybind at the OS level.
 * Discord keybinds only work globally if they are set in Discord (Settings > Keybinds) and, on macOS, if the game
 * has Accessibility permission to send keystrokes.
 * Formats: "ctrl+shift+m", "cmd+shift+m", "alt+f9", "f8".
 */
public final class HotkeySender {
	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "discordvc-hotkey");
		t.setDaemon(true);
		return t;
	});

	private HotkeySender() {
	}

	public static String os() {
		String n = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		return n.contains("mac") ? "mac" : n.contains("win") ? "windows" : "linux";
	}

	public static void pressAsync(String combo, Consumer<String> done) {
		EXEC.submit(() -> {
			String r = press(combo);
			if (done != null) {
				done.accept(r);
			}
		});
	}

	/** Returns "ok" or an error message. */
	public static String press(String combo) {
		List<String> parts = parse(combo);
		if (parts.isEmpty()) {
			return "No Discord mute hotkey set (set one in the setup panel and in Discord > Keybinds)";
		}
		try {
			return switch (os()) {
				case "mac" -> run(macCommand(parts));
				case "windows" -> run(windowsCommand(parts));
				default -> run(linuxCommand(parts));
			};
		} catch (Exception e) {
			return "Could not send the hotkey: " + e.getMessage();
		}
	}

	public static List<String> parse(String combo) {
		List<String> out = new ArrayList<>();
		if (combo == null) {
			return out;
		}
		for (String s : combo.toLowerCase(Locale.ROOT).split(Pattern.quote("+"))) {
			s = s.trim();
			if (!s.isEmpty() && s.matches("[a-z0-9]+")) {
				out.add(s);
			}
		}
		return out;
	}

	private static String run(List<String> cmd) throws Exception {
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String output = new String(p.getInputStream().readAllBytes()).trim();
		if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
			p.destroyForcibly();
			return "Hotkey command timed out";
		}
		return p.exitValue() == 0 ? "ok" : "Hotkey command failed: " + (output.isEmpty() ? "exit " + p.exitValue() : output);
	}

	public static List<String> macCommand(List<String> parts) {
		String key = parts.get(parts.size() - 1);
		List<String> mods = new ArrayList<>();
		for (String m : parts.subList(0, parts.size() - 1)) {
			switch (m) {
				case "cmd", "command", "meta", "win", "super" -> mods.add("command down");
				case "ctrl", "control" -> mods.add("control down");
				case "alt", "option", "opt" -> mods.add("option down");
				case "shift" -> mods.add("shift down");
				default -> {
				}
			}
		}
		String using = mods.isEmpty() ? "" : " using {" + String.join(", ", mods) + "}";
		String stroke;
		if (key.length() == 1) {
			stroke = "keystroke \"" + key + "\"";
		} else {
			int code = macKeyCode(key);
			stroke = code >= 0 ? "key code " + code : "keystroke \"" + key + "\"";
		}
		return List.of("osascript", "-e", "tell application \"System Events\" to " + stroke + using);
	}

	public static int macKeyCode(String key) {
		return switch (key) {
			case "f1" -> 122;
			case "f2" -> 120;
			case "f3" -> 99;
			case "f4" -> 118;
			case "f5" -> 96;
			case "f6" -> 97;
			case "f7" -> 98;
			case "f8" -> 100;
			case "f9" -> 101;
			case "f10" -> 109;
			case "f11" -> 103;
			case "f12" -> 111;
			case "space" -> 49;
			case "esc", "escape" -> 53;
			case "tab" -> 48;
			default -> -1;
		};
	}

	public static List<String> windowsCommand(List<String> parts) {
		StringBuilder sb = new StringBuilder();
		for (String m : parts.subList(0, parts.size() - 1)) {
			switch (m) {
				case "ctrl", "control" -> sb.append('^');
				case "alt" -> sb.append('%');
				case "shift" -> sb.append('+');
				default -> {
				}
			}
		}
		String key = parts.get(parts.size() - 1);
		sb.append(key.length() == 1 ? key : "{" + key.toUpperCase(Locale.ROOT) + "}");
		String script = "Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.SendKeys]::SendWait('" + sb + "')";
		return List.of("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script);
	}

	public static List<String> linuxCommand(List<String> parts) {
		List<String> keys = new ArrayList<>();
		for (String m : parts) {
			keys.add(switch (m) {
				case "ctrl", "control" -> "ctrl";
				case "alt" -> "alt";
				case "shift" -> "shift";
				case "cmd", "super", "win", "meta" -> "super";
				default -> m;
			});
		}
		return List.of("xdotool", "key", String.join("+", keys));
	}
}
