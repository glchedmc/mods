package dev.glchd.spotifyvc.selftest;

import dev.glchd.spotifyvc.core.AudioHub;
import dev.glchd.spotifyvc.core.DeviceRank;
import dev.glchd.spotifyvc.core.LoopbackAudioCapture;
import dev.glchd.spotifyvc.core.Mixer;
import dev.glchd.spotifyvc.core.Pcm;
import dev.glchd.spotifyvc.core.RingBuffer;
import dev.glchd.spotifyvc.core.SpotifyBridge;
import dev.glchd.spotifyvc.core.SpotifyParse;
import dev.glchd.spotifyvc.core.SvcConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Plain-Java self-test (no Minecraft). */
public final class SelfTest {
	static int pass, fail;

	static void check(String name, boolean ok) {
		if (ok) {
			pass++;
			System.out.println("PASS " + name);
		} else {
			fail++;
			System.out.println("FAIL " + name);
		}
	}

	static short[] ramp(int start, int n) {
		short[] a = new short[n];
		for (int i = 0; i < n; i++) a[i] = (short) (start + i);
		return a;
	}

	public static void main(String[] args) throws Exception {
		// ---- ring buffer
		RingBuffer r = new RingBuffer(16);
		check("ring capacity pow2", r.capacity() == 16);
		r.push(ramp(1, 10));
		short[] out = new short[4];
		check("ring pop count", r.pop(out, 4) == 4 && out[0] == 1 && out[3] == 4);
		r.push(ramp(11, 10)); // 6 left + 10 = 16 exactly
		check("ring full", r.available() == 16);
		short[] all = new short[16];
		r.pop(all, 16);
		boolean seq = true;
		for (int i = 0; i < 16; i++) seq &= all[i] == 5 + i;
		check("ring wraparound keeps order", seq);
		r.push(ramp(100, 12));
		r.push(ramp(200, 8)); // overflow by 4
		check("ring overflow drops oldest", r.available() == 16 && r.dropped() == 4);
		short[] o2 = new short[16];
		r.pop(o2, 16);
		check("ring overflow content", o2[0] == 104 && o2[7] == 111 && o2[8] == 200 && o2[15] == 207);
		short[] u = new short[8];
		Arrays.fill(u, (short) 7);
		r.push(new short[]{1, 2, 3});
		int got = r.pop(u, 8);
		check("ring underrun returns partial", got == 3);
		check("ring underrun fills silence", u[0] == 1 && u[2] == 3 && u[3] == 0 && u[7] == 0);
		check("ring empty pop", r.pop(u, 8) == 0 && u[0] == 0);

		// ---- PCM
		// stereo: L=1000 R=3000 -> 2000 ; L=-500 R=500 -> 0
		byte[] st = { (byte) 0xE8, 0x03, (byte) 0xB8, 0x0B, 0x0C, (byte) 0xFE, (byte) 0xF4, 0x01 };
		short[] mono = new short[4];
		int n = Pcm.bytesToMono(st, st.length, 2, mono);
		check("stereo bytes downmix", n == 2 && mono[0] == 2000 && mono[1] == 0);
		byte[] mbytes = { 0x10, 0x00, (byte) 0xF0, (byte) 0xFF };
		n = Pcm.bytesToMono(mbytes, 4, 1, mono);
		check("mono bytes decode little-endian", n == 2 && mono[0] == 16 && mono[1] == -16);
		n = Pcm.downmix(new short[]{100, 300, -1000, 1000, 30000, 30000}, 6, 2, mono);
		check("stereo shorts downmix", n == 3 && mono[0] == 200 && mono[1] == 0 && mono[2] == 30000);
		short[] loud = new short[100];
		Arrays.fill(loud, (short) 32767);
		check("rms full scale ~1", Math.abs(Pcm.rms(loud, 100) - 1) < 0.001);
		check("rms silence 0", Pcm.rms(new short[10], 10) == 0);
		check("meter bounds", Pcm.meter(0) == 0 && Pcm.meter(1) == 1 && Pcm.meter(0.1) > 0.6 && Pcm.meter(0.1) < 0.7);
		short[] chime = Pcm.chime();
		int peak = 0;
		for (short s : chime) peak = Math.max(peak, Math.abs(s));
		check("chime length ~1.2s", chime.length == 57600);
		check("chime gentle peak", peak > 3000 && peak < 16000);
		check("chime starts near silence", Math.abs(chime[0]) < 50);

		// ---- mixer
		check("soft clip linear small", Mixer.softClip(1000) == 1000 && Mixer.softClip(-20000) == -20000);
		check("soft clip limits loud", Mixer.softClip(60000) <= 32767 && Mixer.softClip(60000) > 26000);
		check("soft clip limits negative", Mixer.softClip(-90000) >= -32768 && Mixer.softClip(-90000) < -26000);
		check("soft clip monotonic", Mixer.softClip(40000) < Mixer.softClip(50000) && Mixer.softClip(50000) <= Mixer.softClip(90000));
		short[] mic = new short[4], mus = new short[4];
		Arrays.fill(mic, (short) 1000);
		Arrays.fill(mus, (short) 2000);
		short[] m = Mixer.mix(mic, mus, 4, 100, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("mix with mic adds", m[0] == 3000);
		m = Mixer.mix(mic, mus, 4, 50, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("volume 50% scales music", m[0] == 2000);
		m = Mixer.mix(mic, mus, 4, 200, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("volume 200% doubles music", m[0] == 5000);
		m = Mixer.mix(mic, mus, 4, 0, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("volume 0% mutes music", m[0] == 1000);
		m = Mixer.mix(mic, mus, 4, 100, Mixer.Mode.MUSIC_ONLY, false, true, 0.3);
		check("music only drops mic", m[0] == 2000);
		m = Mixer.mix(null, mus, 4, 100, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("null mic (not talking) gives music", m[0] == 2000);
		m = Mixer.mix(mic, mus, 4, 100, Mixer.Mode.MIX_WITH_MIC, true, true, 0.3);
		check("ducking attenuates music while talking", m[0] == 1600);
		m = Mixer.mix(mic, mus, 4, 100, Mixer.Mode.MIX_WITH_MIC, true, false, 0.3);
		check("no ducking while silent", m[0] == 3000);
		m = Mixer.mix(mic, mus, 4, 100, Mixer.Mode.MUSIC_ONLY, true, true, 0.3);
		check("ducking ignored in music only", m[0] == 2000);
		short[] big1 = new short[4], big2 = new short[4];
		Arrays.fill(big1, (short) 30000);
		Arrays.fill(big2, (short) 30000);
		m = Mixer.mix(big1, big2, 4, 200, Mixer.Mode.MIX_WITH_MIC, false, false, 0.3);
		check("mix soft-clips instead of wrapping", m[0] > 30000 && m[0] <= 32767);

		// ---- AudioHub frame logic
		SvcConfig cfg = new SvcConfig();
		boolean[] paused = {false};
		AudioHub hub = new AudioHub(() -> cfg, () -> paused[0], s -> {});
		short[] tone = new short[960 * 3];
		Arrays.fill(tone, (short) 4000);
		check("hub idle -> nothing merged", hub.musicForFrame(960, false) == null);
		cfg.broadcast = true;
		check("hub broadcast but no audio -> nothing", hub.musicForFrame(960, false) == null && hub.pauseReason.equals("No audio from device"));
		hub.music.push(tone);
		short[] f = hub.musicForFrame(960, false);
		check("hub broadcast sends music at volume", f != null && f[0] == 3200 && hub.sendingMusic);
		paused[0] = true;
		f = hub.musicForFrame(960, false);
		check("auto-pause stops broadcast when Spotify paused", f == null && hub.pauseReason.equals("Spotify paused"));
		cfg.autoPause = false;
		check("auto-pause off keeps broadcasting", hub.musicForFrame(960, false) != null);
		cfg.broadcast = false;
		hub.capture.playChime();
		f = hub.musicForFrame(960, false);
		check("test chime is sent even with broadcast off", f != null && hub.lastWasTestOnly());
		check("test chime keeps mic (no music-only replace)", hub.musicOnly(f) == null);
		hub.test.clear();
		hub.music.clear();
		cfg.broadcast = true;
		cfg.broadcastMode = 1;
		hub.music.push(tone);
		f = hub.musicForFrame(960, true);
		short[] only = hub.musicOnly(f);
		check("music only replacement", only != null && only[0] == f[0] && only != f);
		cfg.broadcastMode = 0;
		check("mix mode keeps merged frame", hub.musicOnly(f) == null);
		cfg.enabled = false;
		check("mod disabled -> nothing", hub.musicForFrame(960, false) == null);

		// ---- device ranking
		check("score BlackHole", DeviceRank.score("BlackHole 2ch") == 100);
		check("score ordering", DeviceRank.score("BlackHole 2ch") > DeviceRank.score("Loopback Audio")
			&& DeviceRank.score("Loopback Audio") > DeviceRank.score("Soundflower (2ch)")
			&& DeviceRank.score("CABLE Output (VB-Audio Virtual Cable)") > DeviceRank.score("Stereo Mix (Realtek)")
			&& DeviceRank.score("Stereo Mix (Realtek)") > DeviceRank.score("Monitor of Built-in Audio"));
		check("mic scores zero", DeviceRank.score("MacBook Pro Microphone") == 0 && !DeviceRank.isLoopback("MacBook Pro Microphone"));
		List<String> devs = List.of("MacBook Pro Microphone", "Stereo Mix", "BlackHole 2ch", "USB Mic");
		check("best loopback", DeviceRank.bestLoopback(devs) == 2);
		check("no loopback -> -1", DeviceRank.bestLoopback(List.of("Mic A", "Mic B")) == -1);
		List<Integer> ord = DeviceRank.order(devs);
		check("device order puts loopbacks first", ord.get(0) == 2 && ord.get(1) == 1 && ord.get(2) == 0 && ord.get(3) == 3);
		List<LoopbackAudioCapture.Device> listed = LoopbackAudioCapture.listDevices();
		System.out.println("INFO input devices on this box: " + listed.size());

		// ---- AppleScript parser
		String d = "\u001F";
		SpotifyParse.Track t = SpotifyParse.parseAppleScript("playing" + d + "Blinding Lights" + d + "The Weeknd" + d + "After Hours" + d + "200040" + d + "74.5" + d + "60" + d + "spotify:track:abc");
		check("applescript playing", t.known && t.playing && t.title.equals("Blinding Lights") && t.artist.equals("The Weeknd") && t.album.equals("After Hours"));
		check("applescript duration/position", t.durationMs == 200040 && t.positionMs == 74500 && t.volume == 60 && t.uri.equals("spotify:track:abc"));
		t = SpotifyParse.parseAppleScript("paused" + d + "Song" + d + "Artist" + d + "Album" + d + "1000" + d + "1,5" + d + "50" + d + "x\n");
		check("applescript paused + comma decimal", t.known && !t.playing && t.positionMs == 1500);
		check("applescript not running", !SpotifyParse.parseAppleScript("not running\n").known);
		check("applescript stopped", !SpotifyParse.parseAppleScript("stopped\n").known);
		check("applescript garbage", !SpotifyParse.parseAppleScript("execution error").known && !SpotifyParse.parseAppleScript(null).known);

		// ---- Web API JSON parser
		String cp = "{\"timestamp\":1,\"progress_ms\":74000,\"is_playing\":true,\"item\":{\"name\":\"Levitating\",\"duration_ms\":203064,\"uri\":\"spotify:track:xyz\",\"artists\":[{\"name\":\"Dua Lipa\"},{\"name\":\"DaBaby\"}],\"album\":{\"name\":\"Future Nostalgia\"}}}";
		t = SpotifyParse.parseCurrentlyPlaying(cp);
		check("web currently-playing", t.known && t.playing && t.title.equals("Levitating") && t.artist.equals("Dua Lipa, DaBaby") && t.album.equals("Future Nostalgia"));
		check("web progress/duration/uri", t.positionMs == 74000 && t.durationMs == 203064 && t.uri.equals("spotify:track:xyz"));
		t = SpotifyParse.parseCurrentlyPlaying(cp.replace("\"is_playing\":true", "\"is_playing\":false"));
		check("web paused", t.known && !t.playing);
		check("web empty body", !SpotifyParse.parseCurrentlyPlaying("").known);
		check("web null item", !SpotifyParse.parseCurrentlyPlaying("{\"is_playing\":false,\"item\":null}").known);
		check("web invalid json", !SpotifyParse.parseCurrentlyPlaying("{oops").known);
		List<SpotifyParse.Track> res = SpotifyParse.parseSearch("{\"tracks\":{\"items\":[{\"name\":\"A\",\"uri\":\"spotify:track:1\",\"duration_ms\":1000,\"artists\":[{\"name\":\"X\"}],\"album\":{\"name\":\"AL\"}},null,{\"name\":\"B\",\"uri\":\"spotify:track:2\",\"artists\":[]}]}}");
		check("web search parse", res.size() == 2 && res.get(0).title.equals("A") && res.get(0).artist.equals("X") && res.get(1).uri.equals("spotify:track:2"));
		check("web search bad json", SpotifyParse.parseSearch("[]").isEmpty());
		check("uri passthrough", SpotifyParse.toUri("spotify:track:abc").equals("spotify:track:abc"));
		check("uri from link", SpotifyParse.toUri("https://open.spotify.com/track/4abc?si=123").equals("spotify:track:4abc"));
		check("uri from intl playlist link", SpotifyParse.toUri("https://open.spotify.com/intl-de/playlist/37i9").equals("spotify:playlist:37i9"));
		check("plain text unchanged", SpotifyParse.toUri(" daft punk ").equals("daft punk"));
		check("search uri", SpotifyParse.searchUri("daft punk").equals("spotify:search:daft%20punk"));
		check("fmt time", SpotifyParse.fmtTime(74000).equals("1:14") && SpotifyParse.fmtTime(222000).equals("3:42") && SpotifyParse.fmtTime(0).equals("0:00"));
		check("pkce challenge known vector", SpotifyBridge.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
		check("callback param", "abc".equals(SpotifyBridge.param("code=abc&state=z", "code")) && SpotifyBridge.param(null, "code") == null);

		// ---- config
		Path dir = Files.createTempDirectory("svc");
		Path file = dir.resolve("spotify_voice_chat.json");
		SvcConfig def = SvcConfig.load(file);
		check("config defaults", !def.broadcast && def.musicVolume == 80 && def.micDucking && def.autoPause && def.accentColor == 0x1DB954);
		def.broadcast = true;
		def.musicVolume = 150;
		def.audioDevice = "BlackHole 2ch";
		def.broadcastMode = 1;
		def.addRecent("spotify:track:1");
		def.save(file);
		SvcConfig ld = SvcConfig.load(file);
		check("config save/load", ld.broadcast && ld.musicVolume == 150 && ld.audioDevice.equals("BlackHole 2ch") && ld.broadcastMode == 1 && ld.recentUris.equals(List.of("spotify:track:1")));
		Files.writeString(file, "{\"musicVolume\": 999, \"broadcastMode\": -1, \"corner\": 9, \"duckLevel\": 5, \"audioDevice\": null}");
		ld = SvcConfig.load(file);
		check("config clamps volume", ld.musicVolume == 200);
		check("config clamps modes/corner", ld.broadcastMode == 1 && ld.corner >= 0 && ld.corner < 4);
		check("config clamps duck + null string", ld.duckLevel == 1 && ld.audioDevice.isEmpty());
		Files.writeString(file, "not json");
		check("config corrupt -> defaults", SvcConfig.load(file).musicVolume == 80);

		System.out.println("RESULT " + pass + "/" + (pass + fail) + " passed");
		if (fail > 0) System.exit(1);
	}
}
