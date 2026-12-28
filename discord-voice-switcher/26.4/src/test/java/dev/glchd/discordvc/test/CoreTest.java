package dev.glchd.discordvc.test;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import dev.glchd.discordvc.core.Ducking;
import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.core.IpcFrame;
import dev.glchd.discordvc.core.MicMode;
import dev.glchd.discordvc.core.RpcMessages;
import dev.glchd.discordvc.core.SwitchMachine;
import dev.glchd.discordvc.discord.AppVolume;
import dev.glchd.discordvc.discord.HotkeySender;
import dev.glchd.discordvc.discord.IpcConnector;
import dev.glchd.discordvc.discord.IpcTransport;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

public class CoreTest {
	@Test
	void ipcFramingRoundTrip() throws Exception {
		String json = RpcMessages.handshake("1234567890");
		byte[] enc = IpcFrame.encode(IpcFrame.HANDSHAKE, json);
		assertEquals(0, enc[0]);
		assertEquals(json.length(), enc[4]);
		assertEquals(0, enc[5]);
		IpcFrame f = IpcFrame.read(new ByteArrayInputStream(enc));
		assertEquals(IpcFrame.HANDSHAKE, f.opcode);
		assertEquals(json, f.payload);
		// unicode survives
		byte[] u = IpcFrame.encode(IpcFrame.FRAME, "{\"name\":\"caf\u00e9 \u2603\"}");
		assertEquals("{\"name\":\"caf\u00e9 \u2603\"}", IpcFrame.read(new ByteArrayInputStream(u)).payload);
	}

	@Test
	void ipcFramingRejectsBadLength() {
		byte[] bad = {1, 0, 0, 0, -1, -1, -1, 0x7f};
		assertThrows(Exception.class, () -> IpcFrame.read(new ByteArrayInputStream(bad)));
	}

	@Test
	void rpcMessages() {
		JsonObject set = RpcMessages.parse(RpcMessages.setMute(true, "n1"));
		assertEquals("SET_VOICE_SETTINGS", RpcMessages.str(set, "cmd"));
		assertEquals("n1", RpcMessages.str(set, "nonce"));
		assertTrue(RpcMessages.bool(RpcMessages.obj(set, "args"), "mute", false));
		JsonObject vol = RpcMessages.parse(RpcMessages.setOutputVolume(500, "n2"));
		assertEquals(200.0, RpcMessages.num(RpcMessages.obj(RpcMessages.obj(vol, "args"), "output"), "volume", -1));
		JsonObject sub = RpcMessages.parse(RpcMessages.subscribe("SPEAKING_START", "42", "n3"));
		assertEquals("SUBSCRIBE", RpcMessages.str(sub, "cmd"));
		assertEquals("SPEAKING_START", RpcMessages.str(sub, "evt"));
		assertEquals("42", RpcMessages.str(RpcMessages.obj(sub, "args"), "channel_id"));
		JsonObject auth = RpcMessages.parse(RpcMessages.authorize("77", "n4"));
		assertTrue(RpcMessages.obj(auth, "args").getAsJsonArray("scopes").toString().contains("rpc.voice.write"));

		String resp = "{\"cmd\":\"GET_VOICE_SETTINGS\",\"data\":{\"mute\":true,\"deaf\":false,\"input\":{\"volume\":80.5,\"device_id\":\"default\",\"available_devices\":[{\"id\":\"default\",\"name\":\"Default\"}]},\"output\":{\"volume\":150,\"device_id\":\"spk\"},\"mode\":{\"type\":\"VOICE_ACTIVITY\"}}}";
		RpcMessages.VoiceSettings vs = RpcMessages.VoiceSettings.from(RpcMessages.obj(RpcMessages.parse(resp), "data"));
		assertTrue(vs.mute);
		assertFalse(vs.deaf);
		assertEquals(80.5, vs.inputVolume);
		assertEquals(150, vs.outputVolume);
		assertEquals("spk", vs.outputDevice);
		assertEquals(1, vs.inputDevices.size());
		assertEquals("VOICE_ACTIVITY", vs.mode);
		assertEquals("a=b%26c&d=e+f", RpcMessages.form("a", "b&c", "d", "e f"));
	}

	@Test
	void stateMachine() {
		SwitchMachine m = new SwitchMachine();
		assertEquals(MicMode.BOTH, m.mode());
		assertEquals(MicMode.MUTED, m.cycle());
		assertEquals(MicMode.DISCORD, m.cycle());
		assertEquals(MicMode.VOICE_CHAT, m.cycle());
		assertEquals(MicMode.BOTH, m.cycle());
		m.set(MicMode.DISCORD);
		m.quickMute();
		assertEquals(MicMode.MUTED, m.mode());
		m.quickMute();
		assertEquals(MicMode.DISCORD, m.mode());
		// hold: Discord -> Voice Chat, release -> Discord
		m.holdStart(null);
		assertEquals(MicMode.VOICE_CHAT, m.mode());
		assertTrue(m.holding());
		m.holdEnd();
		assertEquals(MicMode.DISCORD, m.mode());
		// hold from Voice Chat -> Discord
		m.set(MicMode.VOICE_CHAT);
		m.holdStart(null);
		assertEquals(MicMode.DISCORD, m.mode());
		m.holdEnd();
		assertEquals(MicMode.VOICE_CHAT, m.mode());
		// configured target
		m.holdStart(MicMode.BOTH);
		assertEquals(MicMode.BOTH, m.mode());
		m.holdEnd();
		assertEquals(MicMode.VOICE_CHAT, m.mode());
		// manual change while holding wins
		m.holdStart(null);
		m.set(MicMode.MUTED);
		m.holdEnd();
		assertEquals(MicMode.MUTED, m.mode());
		assertEquals(MicMode.VOICE_CHAT, MicMode.parse("vc", null));
		assertEquals(MicMode.MUTED, MicMode.parse("mute", null));
		assertNull(MicMode.parse("nope", null));
		assertTrue(MicMode.DISCORD.discordLive && !MicMode.DISCORD.vcLive);
		assertTrue(!MicMode.VOICE_CHAT.discordLive && MicMode.VOICE_CHAT.vcLive);
		assertTrue(MicMode.BOTH.discordLive && MicMode.BOTH.vcLive);
		assertTrue(!MicMode.MUTED.discordLive && !MicMode.MUTED.vcLive);
	}

	@Test
	void configPersistence() throws Exception {
		Path dir = Files.createTempDirectory("dvc");
		Path f = dir.resolve("discord-voice-switcher.json");
		DvcConfig c = DvcConfig.load(f, s -> fail(s));
		assertTrue(c.enabled);
		c.clientId = " 123 ";
		c.lastMode = "discord";
		c.duckAmount = 500;
		c.hudCorner = 9;
		c.discordControl = "weird";
		DvcConfig.save(f, c, s -> fail(s));
		DvcConfig r = DvcConfig.load(f, s -> fail(s));
		assertEquals("123", r.clientId);
		assertEquals("DISCORD", r.lastMode);
		assertEquals(100, r.duckAmount);
		assertEquals(3, r.hudCorner);
		assertEquals("AUTO", r.discordControl);
		// broken file falls back to defaults
		Files.writeString(f, "{not json");
		boolean[] warned = {false};
		DvcConfig d = DvcConfig.load(f, s -> warned[0] = true);
		assertTrue(warned[0]);
		assertTrue(d.enabled);
	}

	@Test
	void ducking() {
		Ducking d = new Ducking();
		long t = 100000;
		assertEquals(1f, d.gain(t, true, 60, 600), 1e-6);
		d.markActive(t);
		float g = 1f;
		for (int i = 1; i <= 20; i++) {
			g = d.gain(t + i * 20, true, 60, 600);
		}
		assertEquals(0.4f, g, 0.01f);
		for (int i = 1; i <= 60; i++) {
			g = d.gain(t + 400 + i * 20, true, 60, 600);
		}
		assertEquals(1f, g, 0.01f);
		assertEquals(1f, d.gain(t + 5000, false, 60, 600), 1e-6);
	}

	@Test
	void helpers() {
		assertEquals(List.of("ctrl", "shift", "m"), HotkeySender.parse("Ctrl + Shift + M"));
		assertTrue(HotkeySender.macCommand(List.of("cmd", "shift", "m")).get(2).contains("command down"));
		assertTrue(HotkeySender.windowsCommand(List.of("ctrl", "shift", "m")).get(5).contains("^"));
		assertEquals("ctrl+shift+m", HotkeySender.linuxCommand(List.of("ctrl", "shift", "m")).get(2));
		String pactl = "Sink Input #12\n\tDriver: x\n\tapplication.name = \"Firefox\"\nSink Input #15\n\tapplication.name = \"Discord\"\n\tapplication.process.binary = \"Discord\"\nSink Input #16\n\tapplication.name = \"java\"\n";
		assertEquals(List.of("15"), AppVolume.parseSinkInputs(pactl));
		assertFalse(IpcConnector.candidates().isEmpty());
		assertTrue(IpcConnector.candidates().get(0).contains("discord-ipc-0"));
	}

	/** Fake Discord IPC server over pipes: handshake -> READY, then answer GET_VOICE_SETTINGS. */
	@Test
	void fakeIpcServerExchange() throws Exception {
		PipedInputStream clientIn = new PipedInputStream(65536);
		PipedOutputStream serverOut = new PipedOutputStream(clientIn);
		PipedInputStream serverIn = new PipedInputStream(65536);
		PipedOutputStream clientOut = new PipedOutputStream(serverIn);
		IpcTransport fake = new IpcTransport() {
			public InputStream in() { return clientIn; }
			public OutputStream out() { return clientOut; }
			public String name() { return "fake"; }
			public void close() {}
		};
		Thread server = new Thread(() -> {
			try {
				IpcFrame hs = IpcFrame.read(serverIn);
				assertEquals(IpcFrame.HANDSHAKE, hs.opcode);
				assertEquals("1234", RpcMessages.str(RpcMessages.parse(hs.payload), "client_id"));
				serverOut.write(IpcFrame.encode(IpcFrame.FRAME, "{\"cmd\":\"DISPATCH\",\"evt\":\"READY\",\"data\":{\"v\":1}}"));
				serverOut.write(IpcFrame.encode(IpcFrame.PING, "p"));
				IpcFrame pong = IpcFrame.read(serverIn);
				assertEquals(IpcFrame.PONG, pong.opcode);
				IpcFrame get = IpcFrame.read(serverIn);
				assertEquals("GET_VOICE_SETTINGS", RpcMessages.str(RpcMessages.parse(get.payload), "cmd"));
				serverOut.write(IpcFrame.encode(IpcFrame.FRAME, "{\"cmd\":\"GET_VOICE_SETTINGS\",\"data\":{\"mute\":false}}"));
				serverOut.flush();
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		});
		server.start();
		fake.out().write(IpcFrame.encode(IpcFrame.HANDSHAKE, RpcMessages.handshake("1234")));
		IpcFrame ready = IpcFrame.read(fake.in());
		assertEquals("READY", RpcMessages.str(RpcMessages.parse(ready.payload), "evt"));
		IpcFrame ping = IpcFrame.read(fake.in());
		assertEquals(IpcFrame.PING, ping.opcode);
		fake.out().write(IpcFrame.encode(IpcFrame.PONG, ping.payload));
		fake.out().write(IpcFrame.encode(IpcFrame.FRAME, RpcMessages.command("GET_VOICE_SETTINGS", null, "vs")));
		IpcFrame vs = IpcFrame.read(fake.in());
		assertFalse(RpcMessages.VoiceSettings.from(RpcMessages.obj(RpcMessages.parse(vs.payload), "data")).mute);
		server.join(5000);
		assertFalse(server.isAlive());
		ByteArrayOutputStream unused = new ByteArrayOutputStream();
		assertEquals(0, unused.size());
	}
}
