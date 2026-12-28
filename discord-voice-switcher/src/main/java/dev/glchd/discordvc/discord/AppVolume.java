package dev.glchd.discordvc.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Zero-setup "audio device routing" fallback for Discord's output volume: changes the Discord app's own playback
 * volume in the OS mixer (PulseAudio / PipeWire via pactl on Linux, per-app session volume on Windows).
 * macOS has no per-app volume, so there this is only available through Discord RPC.
 */
public final class AppVolume {
	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "discordvc-appvolume");
		t.setDaemon(true);
		return t;
	});
	private static volatile String lastStatus = "not used yet";

	private AppVolume() {
	}

	public static String status() {
		return lastStatus;
	}

	public static boolean supported() {
		String os = HotkeySender.os();
		return os.equals("linux") || os.equals("windows");
	}

	/** percent 0..200 (100 = normal). Runs in the background. */
	public static void setDiscordOutputAsync(double percent) {
		EXEC.submit(() -> lastStatus = setDiscordOutput(percent));
	}

	static String setDiscordOutput(double percent) {
		try {
			return switch (HotkeySender.os()) {
				case "linux" -> linux(percent);
				case "windows" -> windows(percent);
				default -> "Per-app volume is not available on macOS without Discord RPC";
			};
		} catch (Exception e) {
			return "Could not change Discord volume: " + e.getMessage();
		}
	}

	private static String run(List<String> cmd) throws Exception {
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String out = new String(p.getInputStream().readAllBytes());
		p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
		return out;
	}

	private static String linux(double percent) throws Exception {
		String list = run(List.of("pactl", "list", "sink-inputs"));
		List<String> ids = parseSinkInputs(list);
		if (ids.isEmpty()) {
			return "No Discord audio stream found in the system mixer";
		}
		int pct = (int) Math.round(Math.max(0, Math.min(200, percent)));
		for (String id : ids) {
			run(List.of("pactl", "set-sink-input-volume", id, pct + "%"));
		}
		return "Discord output " + pct + "% (system mixer)";
	}

	/** Sink input ids whose application name / binary mentions Discord. */
	public static List<String> parseSinkInputs(String pactlOutput) {
		List<String> ids = new ArrayList<>();
		String cur = null;
		boolean match = false;
		for (String raw : pactlOutput.split("\\R")) {
			String line = raw.trim();
			if (line.startsWith("Sink Input #")) {
				if (cur != null && match) {
					ids.add(cur);
				}
				cur = line.substring("Sink Input #".length()).trim();
				match = false;
			} else if (line.toLowerCase(Locale.ROOT).startsWith("application.name") || line.toLowerCase(Locale.ROOT).startsWith("application.process.binary")) {
				if (line.toLowerCase(Locale.ROOT).contains("discord")) {
					match = true;
				}
			}
		}
		if (cur != null && match) {
			ids.add(cur);
		}
		return ids;
	}

	private static String windows(double percent) throws Exception {
		// Uses the Windows Core Audio session API through PowerShell + a tiny C# helper.
		double scalar = Math.max(0, Math.min(1, percent / 100.0));
		String cs = """
			using System; using System.Runtime.InteropServices; using System.Diagnostics;
			[ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumerator {}
			[ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface IMMDeviceEnumerator { int NotImpl1(); [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device); }
			[ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface IMMDevice { [PreserveSig] int Activate(ref Guid id, int clsCtx, IntPtr p, [MarshalAs(UnmanagedType.IUnknown)] out object o); }
			[ComImport, Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface IAudioSessionManager2 { int n1(); int n2(); [PreserveSig] int GetSessionEnumerator(out IAudioSessionEnumerator e); }
			[ComImport, Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface IAudioSessionEnumerator { [PreserveSig] int GetCount(out int c); [PreserveSig] int GetSession(int i, out IAudioSessionControl2 s); }
			[ComImport, Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface IAudioSessionControl2 { int n1(); int n2(); int n3(); int n4(); int n5(); int n6(); int n7(); int n8(); int n9(); [PreserveSig] int GetProcessId(out uint pid); }
			[ComImport, Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
			interface ISimpleAudioVolume { [PreserveSig] int SetMasterVolume(float level, ref Guid ctx); [PreserveSig] int GetMasterVolume(out float level); }
			public class DvcVol {
			  public static int Set(float v) {
			    var en = (IMMDeviceEnumerator)(new MMDeviceEnumerator()); IMMDevice dev; en.GetDefaultAudioEndpoint(0, 1, out dev);
			    Guid g = typeof(IAudioSessionManager2).GUID; object o; dev.Activate(ref g, 23, IntPtr.Zero, out o);
			    var mgr = (IAudioSessionManager2)o; IAudioSessionEnumerator se; mgr.GetSessionEnumerator(out se); int n; se.GetCount(out n); int hit = 0;
			    for (int i = 0; i < n; i++) { IAudioSessionControl2 s; se.GetSession(i, out s); uint pid; s.GetProcessId(out pid);
			      try { if (Process.GetProcessById((int)pid).ProcessName.ToLower().Contains("discord")) { Guid c = Guid.Empty; ((ISimpleAudioVolume)s).SetMasterVolume(v, ref c); hit++; } } catch {} }
			    return hit; } }
			""";
		String script = "Add-Type -TypeDefinition @'\\n" + cs + "\\n'@; [DvcVol]::Set(" + String.format(Locale.ROOT, "%.3f", scalar) + ")";
		String out = run(List.of("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script)).trim();
		return out.matches("\\d+") && !out.equals("0") ? "Discord output " + Math.round(percent) + "% (Windows mixer)" : "No Discord audio session found (" + out + ")";
	}
}
