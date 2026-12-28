package dev.glchd.discordvc.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.core.IpcFrame;
import dev.glchd.discordvc.core.RpcMessages;
import dev.glchd.discordvc.core.RpcMessages.VoiceSettings;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Discord desktop app client over local RPC / IPC. Runs its own threads; never blocks the game.
 *
 * Discord only allows voice commands after the app is authorized (AUTHORIZE -> code -> token -> AUTHENTICATE),
 * which needs a Discord application Client ID + Secret that the user pastes in the setup panel.
 * Without that, the connection still tells us whether Discord is running.
 */
public final class DiscordRpc {
	public enum State { OFF, NOT_RUNNING, CONNECTED, NEEDS_AUTH, AUTHORIZING, READY, ERROR }

	private final Supplier<DvcConfig> cfg;
	private final Runnable save;
	private final Consumer<String> log;

	private volatile State state = State.OFF;
	private volatile String statusText = "Not started";
	private volatile boolean running;
	private Thread loop;
	private volatile IpcTransport transport;
	private volatile OutputStream out;
	private final Object writeLock = new Object();

	private volatile boolean authed;
	private volatile VoiceSettings voice = new VoiceSettings();
	private volatile boolean voiceKnown;
	private volatile String channelId;
	private volatile String channelName = "";
	private volatile String connectionStatus = "";
	private final Map<String, String> members = new ConcurrentHashMap<>();
	private final Map<String, Long> speaking = new ConcurrentHashMap<>();
	private volatile long lastVoicePoll;
	private volatile boolean authorizeRequested;
	private volatile String selfId = "";

	public DiscordRpc(Supplier<DvcConfig> cfg, Runnable save, Consumer<String> log) {
		this.cfg = cfg;
		this.save = save;
		this.log = log;
	}

	public State state() {
		return state;
	}

	public String statusText() {
		return statusText;
	}

	public boolean ready() {
		return state == State.READY && authed;
	}

	public boolean discordRunning() {
		State s = state;
		return s == State.CONNECTED || s == State.NEEDS_AUTH || s == State.AUTHORIZING || s == State.READY;
	}

	public VoiceSettings voice() {
		return voice;
	}

	public boolean voiceKnown() {
		return voiceKnown;
	}

	public boolean inCall() {
		return channelId != null || "VOICE_CONNECTED".equals(connectionStatus);
	}

	public String channelName() {
		return channelName;
	}

	public String connectionStatus() {
		return connectionStatus;
	}

	public synchronized void start() {
		if (running) {
			return;
		}
		running = true;
		loop = new Thread(this::runLoop, "discordvc-rpc");
		loop.setDaemon(true);
		loop.start();
	}

	public synchronized void stop() {
		running = false;
		closeTransport();
	}

	/** Ask Discord to show the authorization prompt (user clicks "Authorize" in the setup panel). */
	public void requestAuthorize() {
		authorizeRequested = true;
		// reconnect so a fresh handshake with the (possibly new) client id happens
		closeTransport();
	}

	public void forgetAuth() {
		DvcConfig c = cfg.get();
		c.accessToken = "";
		c.refreshToken = "";
		c.tokenExpiresAt = 0;
		save.run();
		authed = false;
		closeTransport();
	}

	private void closeTransport() {
		IpcTransport t = transport;
		if (t != null) {
			try {
				t.close();
			} catch (IOException ignored) {
			}
		}
	}

	private void runLoop() {
		while (running) {
			try {
				session();
			} catch (Throwable t) {
				log.accept("Discord RPC session ended: " + t);
			}
			authed = false;
			voiceKnown = false;
			channelId = null;
			speaking.clear();
			if (running) {
				if (state != State.NOT_RUNNING && state != State.ERROR) {
					state = State.NOT_RUNNING;
				}
				sleep(3000);
			}
		}
		state = State.OFF;
	}

	private void session() throws IOException {
		DvcConfig c = cfg.get();
		IpcTransport t = IpcConnector.connect();
		if (t == null) {
			state = State.NOT_RUNNING;
			statusText = "Discord desktop app not found (is it running?)";
			return;
		}
		transport = t;
		InputStream in = t.in();
		out = t.out();
		String clientId = c.clientId.isEmpty() ? "0" : c.clientId;
		write(IpcFrame.HANDSHAKE, RpcMessages.handshake(clientId));
		state = State.CONNECTED;
		statusText = "Connected to Discord (" + t.name() + ")";
		boolean triedToken = false;
		while (running) {
			IpcFrame f = IpcFrame.read(in);
			if (f.opcode == IpcFrame.PING) {
				write(IpcFrame.PONG, f.payload);
				continue;
			}
			if (f.opcode == IpcFrame.CLOSE) {
				JsonObject o = RpcMessages.parse(f.payload);
				statusText = "Discord closed the connection: " + RpcMessages.str(o, "message");
				if (c.clientId.isEmpty()) {
					statusText = "Discord is running. Add a Client ID in the setup panel for full voice control.";
				}
				state = c.clientId.isEmpty() ? State.NEEDS_AUTH : State.ERROR;
				return;
			}
			if (f.opcode != IpcFrame.FRAME) {
				continue;
			}
			JsonObject o = RpcMessages.parse(f.payload);
			String cmd = RpcMessages.str(o, "cmd");
			String evt = RpcMessages.str(o, "evt");
			JsonObject data = RpcMessages.obj(o, "data");
			if ("DISPATCH".equals(cmd) && "READY".equals(evt)) {
				JsonObject user = RpcMessages.obj(data, "user");
				if (user != null && RpcMessages.str(user, "id") != null) {
					selfId = RpcMessages.str(user, "id");
				}
				if (c.clientId.isEmpty()) {
					state = State.NEEDS_AUTH;
					statusText = "Discord is running. Add a Client ID + Secret for voice control, or use the hotkey fallback.";
					continue;
				}
				if (!c.accessToken.isEmpty() && !triedToken) {
					triedToken = true;
					send(RpcMessages.authenticate(c.accessToken, "auth"));
				} else if (authorizeRequested) {
					beginAuthorize();
				} else {
					state = State.NEEDS_AUTH;
					statusText = "Discord connected. Click Authorize in the setup panel.";
				}
				continue;
			}
			if ("AUTHENTICATE".equals(cmd)) {
				if ("ERROR".equals(evt)) {
					c.accessToken = "";
					save.run();
					if (!c.refreshToken.isEmpty() && refresh()) {
						send(RpcMessages.authenticate(c.accessToken, "auth"));
					} else if (authorizeRequested) {
						beginAuthorize();
					} else {
						state = State.NEEDS_AUTH;
						statusText = "Discord login expired. Click Authorize again.";
					}
				} else {
					onAuthenticated();
				}
				continue;
			}
			if ("AUTHORIZE".equals(cmd)) {
				authorizeRequested = false;
				if ("ERROR".equals(evt)) {
					state = State.NEEDS_AUTH;
					statusText = "Authorize failed: " + (data != null ? RpcMessages.str(data, "message") : "unknown") + " (check the Client ID, and that the app allows RPC)";
					continue;
				}
				String code = data != null ? RpcMessages.str(data, "code") : null;
				if (code != null && exchange(code)) {
					send(RpcMessages.authenticate(c.accessToken, "auth"));
				} else {
					state = State.NEEDS_AUTH;
					statusText = "Could not exchange the Discord code. Check the Client Secret.";
				}
				continue;
			}
			if ("ERROR".equals(evt)) {
				String msg = data != null ? RpcMessages.str(data, "message") : "";
				log.accept("Discord RPC error for " + cmd + ": " + msg);
				continue;
			}
			handle(cmd, evt, data);
		}
	}

	private void beginAuthorize() {
		state = State.AUTHORIZING;
		statusText = "Waiting for you to click Authorize in the Discord app...";
		send(RpcMessages.authorize(cfg.get().clientId, "authorize"));
	}

	private void onAuthenticated() {
		authed = true;
		state = State.READY;
		statusText = "Discord voice control ready";
		send(RpcMessages.command("GET_VOICE_SETTINGS", null, "vs"));
		send(RpcMessages.command("GET_SELECTED_VOICE_CHANNEL", null, "ch"));
		send(RpcMessages.subscribe("VOICE_SETTINGS_UPDATE", null, RpcMessages.nonce()));
		send(RpcMessages.subscribe("VOICE_CHANNEL_SELECT", null, RpcMessages.nonce()));
		send(RpcMessages.subscribe("VOICE_CONNECTION_STATUS", null, RpcMessages.nonce()));
	}

	private void handle(String cmd, String evt, JsonObject data) {
		if ("GET_VOICE_SETTINGS".equals(cmd) || "SET_VOICE_SETTINGS".equals(cmd) || "VOICE_SETTINGS_UPDATE".equals(evt)) {
			if (data != null) {
				voice = VoiceSettings.from(data);
				voiceKnown = true;
			}
			return;
		}
		if ("GET_SELECTED_VOICE_CHANNEL".equals(cmd)) {
			setChannel(data);
			return;
		}
		if ("VOICE_CHANNEL_SELECT".equals(evt)) {
			String id = data != null ? RpcMessages.str(data, "channel_id") : null;
			if (id == null) {
				setChannel(null);
			} else {
				send(RpcMessages.command("GET_SELECTED_VOICE_CHANNEL", null, "ch"));
			}
			return;
		}
		if ("VOICE_CONNECTION_STATUS".equals(evt)) {
			connectionStatus = data != null && RpcMessages.str(data, "state") != null ? RpcMessages.str(data, "state") : "";
			return;
		}
		if ("SPEAKING_START".equals(evt) && data != null) {
			String u = RpcMessages.str(data, "user_id");
			if (u != null) {
				speaking.put(u, System.currentTimeMillis());
			}
			return;
		}
		if ("SPEAKING_STOP".equals(evt) && data != null) {
			String u = RpcMessages.str(data, "user_id");
			if (u != null) {
				speaking.remove(u);
			}
			return;
		}
		if (("VOICE_STATE_DELETE".equals(evt)) && data != null) {
			JsonObject user = RpcMessages.obj(data, "user");
			if (user != null && RpcMessages.str(user, "id") != null) {
				members.remove(RpcMessages.str(user, "id"));
				speaking.remove(RpcMessages.str(user, "id"));
			}
			return;
		}
		if (("VOICE_STATE_CREATE".equals(evt) || "VOICE_STATE_UPDATE".equals(evt)) && data != null) {
			addMember(data);
		}
	}

	private void setChannel(JsonObject data) {
		String old = channelId;
		if (old != null) {
			send(RpcMessages.unsubscribe("SPEAKING_START", old, RpcMessages.nonce()));
			send(RpcMessages.unsubscribe("SPEAKING_STOP", old, RpcMessages.nonce()));
			send(RpcMessages.unsubscribe("VOICE_STATE_CREATE", old, RpcMessages.nonce()));
			send(RpcMessages.unsubscribe("VOICE_STATE_UPDATE", old, RpcMessages.nonce()));
			send(RpcMessages.unsubscribe("VOICE_STATE_DELETE", old, RpcMessages.nonce()));
		}
		members.clear();
		speaking.clear();
		if (data == null) {
			channelId = null;
			channelName = "";
			return;
		}
		channelId = RpcMessages.str(data, "id");
		channelName = RpcMessages.str(data, "name") == null ? "" : RpcMessages.str(data, "name");
		if (data.has("voice_states") && data.get("voice_states").isJsonArray()) {
			for (JsonElement e : data.getAsJsonArray("voice_states")) {
				if (e.isJsonObject()) {
					addMember(e.getAsJsonObject());
				}
			}
		}
		if (channelId != null) {
			send(RpcMessages.subscribe("SPEAKING_START", channelId, RpcMessages.nonce()));
			send(RpcMessages.subscribe("SPEAKING_STOP", channelId, RpcMessages.nonce()));
			send(RpcMessages.subscribe("VOICE_STATE_CREATE", channelId, RpcMessages.nonce()));
			send(RpcMessages.subscribe("VOICE_STATE_UPDATE", channelId, RpcMessages.nonce()));
			send(RpcMessages.subscribe("VOICE_STATE_DELETE", channelId, RpcMessages.nonce()));
		}
	}

	private void addMember(JsonObject vs) {
		JsonObject user = RpcMessages.obj(vs, "user");
		if (user == null) {
			return;
		}
		String id = RpcMessages.str(user, "id");
		if (id == null) {
			return;
		}
		String name = RpcMessages.str(vs, "nick");
		if (name == null || name.isEmpty()) {
			name = RpcMessages.str(user, "global_name");
		}
		if (name == null || name.isEmpty()) {
			name = RpcMessages.str(user, "username");
		}
		members.put(id, name == null ? id : name);
	}

	/** Names of people currently speaking in the Discord call. */
	public List<String> speakers() {
		List<String> out = new ArrayList<>();
		long now = System.currentTimeMillis();
		for (Map.Entry<String, Long> e : speaking.entrySet()) {
			if (now - e.getValue() > 15000) {
				speaking.remove(e.getKey());
				continue;
			}
			out.add(members.getOrDefault(e.getKey(), "Someone"));
		}
		return out;
	}

	public boolean anyoneSpeaking() {
		return !speakers().isEmpty();
	}

	public int memberCount() {
		return members.size();
	}

	public String selfId() {
		return selfId;
	}

	/** Periodic refresh, called from the game tick (cheap; work happens on the RPC thread). */
	public void poll() {
		long now = System.currentTimeMillis();
		if (ready() && now - lastVoicePoll > 5000) {
			lastVoicePoll = now;
			send(RpcMessages.command("GET_VOICE_SETTINGS", null, "vs"));
		}
	}

	// ------------------------------------------------------------------ voice control

	public boolean setMute(boolean mute) {
		if (!ready()) {
			return false;
		}
		voice.mute = mute;
		return send(RpcMessages.setMute(mute, RpcMessages.nonce()));
	}

	public boolean setDeaf(boolean deaf) {
		if (!ready()) {
			return false;
		}
		voice.deaf = deaf;
		return send(RpcMessages.setDeaf(deaf, RpcMessages.nonce()));
	}

	public boolean setInputVolume(double v) {
		return ready() && send(RpcMessages.setInputVolume(v, RpcMessages.nonce()));
	}

	public boolean setOutputVolume(double v) {
		return ready() && send(RpcMessages.setOutputVolume(v, RpcMessages.nonce()));
	}

	public boolean setInputDevice(String id) {
		return ready() && send(RpcMessages.setInputDevice(id, RpcMessages.nonce()));
	}

	public boolean setOutputDevice(String id) {
		return ready() && send(RpcMessages.setOutputDevice(id, RpcMessages.nonce()));
	}

	public void refreshVoiceSettings() {
		if (ready()) {
			send(RpcMessages.command("GET_VOICE_SETTINGS", null, "vs"));
		}
	}

	// ------------------------------------------------------------------ transport

	private boolean send(String json) {
		try {
			write(IpcFrame.FRAME, json);
			return true;
		} catch (IOException e) {
			return false;
		}
	}

	private void write(int op, String json) throws IOException {
		OutputStream o = out;
		if (o == null) {
			throw new IOException("not connected");
		}
		synchronized (writeLock) {
			o.write(IpcFrame.encode(op, json));
			o.flush();
		}
	}

	// ------------------------------------------------------------------ OAuth2

	private boolean exchange(String code) {
		DvcConfig c = cfg.get();
		return token(RpcMessages.form("client_id", c.clientId, "client_secret", c.clientSecret, "grant_type", "authorization_code", "code", code));
	}

	private boolean refresh() {
		DvcConfig c = cfg.get();
		return token(RpcMessages.form("client_id", c.clientId, "client_secret", c.clientSecret, "grant_type", "refresh_token", "refresh_token", c.refreshToken));
	}

	private boolean token(String body) {
		try {
			HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
			HttpRequest req = HttpRequest.newBuilder(URI.create("https://discord.com/api/oauth2/token"))
				.timeout(Duration.ofSeconds(15))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
			HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
			JsonObject o = RpcMessages.parse(res.body());
			String at = RpcMessages.str(o, "access_token");
			if (res.statusCode() / 100 != 2 || at == null) {
				log.accept("Discord token request failed: HTTP " + res.statusCode());
				return false;
			}
			DvcConfig c = cfg.get();
			c.accessToken = at;
			String rt = RpcMessages.str(o, "refresh_token");
			if (rt != null) {
				c.refreshToken = rt;
			}
			c.tokenExpiresAt = System.currentTimeMillis() + (long) (RpcMessages.num(o, "expires_in", 604800) * 1000);
			save.run();
			return true;
		} catch (Exception e) {
			log.accept("Discord token request failed: " + e);
			return false;
		}
	}

	private static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	static Map<String, String> unusedMap() {
		return new LinkedHashMap<>();
	}

	static JsonArray unusedArr() {
		return new JsonArray();
	}
}
