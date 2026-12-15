package dev.glchd.obscontrol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.glchd.obscontrol.ui.Ui;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * obs-websocket v5 client on java.net.http.WebSocket. Everything here runs on its own scheduler thread or the
 * HttpClient's threads, never on the render/game thread. Public fields are volatile snapshots the game thread can read.
 */
public final class ObsClient {
	public static final Logger LOG = LoggerFactory.getLogger("OBSControl");
	public static final ObsClient I = new ObsClient();

	public enum State { DISCONNECTED, CONNECTING, AUTHENTICATING, CONNECTED, AUTH_FAILED }

	public record Resp(boolean ok, int code, String comment, JsonObject data) {
		public String str(String k) {
			return ObsClient.str(data, k, "");
		}

		public boolean bool(String k) {
			return ObsClient.bool(data, k);
		}
	}

	// ---- snapshots for the game thread
	public volatile State state = State.DISCONNECTED;
	public volatile String detail = "";
	public volatile boolean recording, recPaused, streaming, replayActive, statusKnown;
	public volatile long recBaseMs, recSyncAt;
	public volatile String currentScene = "", obsVersion = "", recordDir = "", replayMsg = "";
	private volatile String micName = "";
	public volatile int micMuted = -1;
	public volatile List<String> scenes = List.of();
	public volatile int scenesVersion;

	private final ScheduledExecutorService sched = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "obs-control");
		t.setDaemon(true);
		return t;
	});
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
	private final Map<String, Consumer<Resp>> pending = new ConcurrentHashMap<>();
	private final AtomicLong ids = new AtomicLong();
	private final Object sendLock = new Object();
	private CompletableFuture<?> sendChain = CompletableFuture.completedFuture(null);
	private volatile WebSocket ws;
	private volatile int gen;
	private volatile long nextAttempt;
	private volatile long lastRx;
	private volatile long connectStart;
	private volatile boolean manualOff;
	private volatile String failSig = "";
	private int attempts;
	private int n;
	private boolean started;

	private ObsClient() {
	}

	public ScheduledExecutorService scheduler() {
		return sched;
	}

	public synchronized void start() {
		if (started) {
			return;
		}
		started = true;
		sched.scheduleWithFixedDelay(() -> {
			try {
				tick();
			} catch (Throwable t) {
				LOG.debug("tick failed", t);
			}
		}, 500, 500, TimeUnit.MILLISECONDS);
	}

	public void later(long ms, Runnable r) {
		sched.schedule(() -> {
			try {
				r.run();
			} catch (Throwable t) {
				LOG.debug("task failed", t);
			}
		}, ms, TimeUnit.MILLISECONDS);
	}

	public boolean isConnected() {
		return state == State.CONNECTED;
	}

	public long recordingMillis() {
		if (!recording) {
			return 0;
		}
		return recPaused ? recBaseMs : recBaseMs + (System.currentTimeMillis() - recSyncAt);
	}

	public String statusText() {
		return switch (state) {
			case CONNECTED -> "Connected to OBS" + (obsVersion.isEmpty() ? "" : " " + obsVersion);
			case CONNECTING, AUTHENTICATING -> "Connecting to OBS...";
			case AUTH_FAILED -> detail.isEmpty() ? "Wrong password" : detail;
			case DISCONNECTED -> "OBS not connected";
		};
	}

	public String micName() {
		String c = ObsConfig.get().micInput;
		return c != null && !c.isBlank() ? c.trim() : micName;
	}

	private String sig() {
		ObsConfig c = ObsConfig.get();
		return c.host + "|" + c.port + "|" + c.password.hashCode();
	}

	// ============================================================================================ lifecycle
	private void tick() {
		n++;
		ObsConfig cfg = ObsConfig.get();
		long now = System.currentTimeMillis();
		if (n % 4 == 0) {
			ObsConfig.reloadIfChanged();
		}
		LauncherLink.pollCommand();
		if (n % 2 == 0) {
			LauncherLink.writeStatus(false);
		}
		if (!cfg.enabled) {
			if (state != State.DISCONNECTED) {
				disconnect();
			}
			return;
		}
		switch (state) {
			case DISCONNECTED -> {
				if (cfg.autoConnect && !manualOff && now >= nextAttempt) {
					connect();
				}
			}
			case AUTH_FAILED -> {
				if (!sig().equals(failSig)) {
					state = State.DISCONNECTED;
					nextAttempt = 0;
				}
			}
			case CONNECTING, AUTHENTICATING -> {
				if (now - connectStart > 10000) {
					closed(gen, -1, "timed out");
				}
			}
			case CONNECTED -> {
				if (now - lastRx > 20000) {
					closed(gen, -1, "no answer from OBS");
				} else if (n % 10 == 0) {
					poll();
				}
			}
		}
	}

	/** Menu button: connect now and keep trying. */
	public void connectNow() {
		manualOff = false;
		sched.execute(() -> {
			if (state == State.AUTH_FAILED) {
				state = State.DISCONNECTED;
			}
			nextAttempt = 0;
			connect();
		});
	}

	/** Menu button: disconnect and stay disconnected until Connect is pressed. */
	public void disconnectNow() {
		manualOff = true;
		sched.execute(this::disconnect);
	}

	private synchronized void disconnect() {
		gen++;
		WebSocket w = ws;
		ws = null;
		if (w != null) {
			try {
				w.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
			} catch (Exception ignored) {
			}
		}
		resetRuntime();
		state = State.DISCONNECTED;
		detail = "";
		nextAttempt = System.currentTimeMillis() + 2000;
	}

	private synchronized void connect() {
		if (state == State.CONNECTING || state == State.AUTHENTICATING || state == State.CONNECTED) {
			return;
		}
		ObsConfig c = ObsConfig.get();
		String host = c.host == null ? "" : c.host.trim();
		if (host.startsWith("ws://")) {
			host = host.substring(5);
		} else if (host.startsWith("wss://")) {
			host = host.substring(6);
		}
		int slash = host.indexOf('/');
		if (slash >= 0) {
			host = host.substring(0, slash);
		}
		if (host.isEmpty()) {
			host = "localhost";
		}
		int port = c.port > 0 && c.port < 65536 ? c.port : 4455;
		URI uri;
		try {
			uri = new URI("ws://" + host + ":" + port);
		} catch (Exception e) {
			nextAttempt = System.currentTimeMillis() + 15000;
			return;
		}
		int g = ++gen;
		state = State.CONNECTING;
		detail = "";
		connectStart = System.currentTimeMillis();
		try {
			http.newWebSocketBuilder()
				.subprotocols("obswebsocket.json")
				.connectTimeout(Duration.ofSeconds(4))
				.buildAsync(uri, new Listener(g))
				.whenComplete((w, ex) -> {
					if (ex != null) {
						closed(g, -1, ex.getMessage());
					}
				});
		} catch (Exception e) {
			closed(g, -1, e.getMessage());
		}
	}

	private synchronized void closed(int g, int code, String reason) {
		if (g != gen) {
			return;
		}
		gen++;
		WebSocket w = ws;
		ws = null;
		if (w != null) {
			try {
				w.abort();
			} catch (Exception ignored) {
			}
		}
		State prev = state;
		resetRuntime();
		attempts++;
		nextAttempt = System.currentTimeMillis() + Math.min(2000L + attempts * 1500L, 20000L);
		if (code == 4009) {
			state = State.AUTH_FAILED;
			detail = "Wrong password";
			failSig = sig();
		} else {
			state = State.DISCONNECTED;
			detail = "";
		}
		if (prev == State.CONNECTED) {
			LOG.info("Disconnected from OBS ({} {}). Reconnecting quietly.", code, reason);
		} else if (attempts == 1) {
			LOG.info("OBS is not reachable ({}). Retrying quietly in the background.", reason);
		}
	}

	private synchronized void failAuth(String why) {
		gen++;
		WebSocket w = ws;
		ws = null;
		if (w != null) {
			try {
				w.abort();
			} catch (Exception ignored) {
			}
		}
		resetRuntime();
		state = State.AUTH_FAILED;
		detail = why;
		failSig = sig();
	}

	private void resetRuntime() {
		recording = false;
		recPaused = false;
		streaming = false;
		replayActive = false;
		statusKnown = false;
		currentScene = "";
		micMuted = -1;
		for (String id : new ArrayList<>(pending.keySet())) {
			Consumer<Resp> cb = pending.remove(id);
			if (cb != null) {
				try {
					cb.accept(new Resp(false, -2, "OBS not connected", new JsonObject()));
				} catch (Throwable ignored) {
				}
			}
		}
	}

	// ============================================================================================ socket
	private final class Listener implements WebSocket.Listener {
		private final int g;
		private final StringBuilder sb = new StringBuilder();

		Listener(int g) {
			this.g = g;
		}

		@Override
		public void onOpen(WebSocket webSocket) {
			if (g != gen) {
				webSocket.abort();
				return;
			}
			ws = webSocket;
			state = State.AUTHENTICATING;
			webSocket.request(1);
		}

		@Override
		public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
			sb.append(data);
			if (last) {
				String text = sb.toString();
				sb.setLength(0);
				try {
					onMessage(g, text);
				} catch (Throwable t) {
					LOG.debug("bad message from OBS", t);
				}
			}
			webSocket.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
			closed(g, statusCode, reason);
			return null;
		}

		@Override
		public void onError(WebSocket webSocket, Throwable error) {
			closed(g, -1, String.valueOf(error.getMessage()));
		}
	}

	private void send(String json) {
		synchronized (sendLock) {
			WebSocket w = ws;
			if (w == null) {
				return;
			}
			sendChain = sendChain.handle((a, b) -> null).thenCompose(v -> w.sendText(json, true));
		}
	}

	private void onMessage(int g, String text) {
		if (g != gen) {
			return;
		}
		lastRx = System.currentTimeMillis();
		JsonObject o = JsonParser.parseString(text).getAsJsonObject();
		int op = o.get("op").getAsInt();
		JsonObject d = o.has("d") && o.get("d").isJsonObject() ? o.getAsJsonObject("d") : new JsonObject();
		switch (op) {
			case 0 -> hello(d);
			case 2 -> identified();
			case 5 -> event(d);
			case 7 -> response(d);
			default -> {
			}
		}
	}

	private void hello(JsonObject d) {
		JsonObject id = new JsonObject();
		id.addProperty("rpcVersion", 1);
		// General(1) | Config(2) | Scenes(4) | Inputs(8) | Outputs(64)
		id.addProperty("eventSubscriptions", 79);
		if (d.has("authentication") && d.get("authentication").isJsonObject()) {
			String pw = ObsConfig.get().password;
			if (pw == null || pw.isEmpty()) {
				failAuth("OBS needs a password: enter it in the menu");
				return;
			}
			JsonObject a = d.getAsJsonObject("authentication");
			id.addProperty("authentication", ObsAuth.authString(pw, a.get("salt").getAsString(), a.get("challenge").getAsString()));
		}
		JsonObject msg = new JsonObject();
		msg.addProperty("op", 1);
		msg.add("d", id);
		send(msg.toString());
	}

	private void identified() {
		state = State.CONNECTED;
		attempts = 0;
		detail = "";
		lastRx = System.currentTimeMillis();
		LOG.info("Connected to OBS.");
		Automation.onConnected();
		request("GetVersion", null, r -> obsVersion = r.ok() ? r.str("obsVersion") : "");
		fetchScenes();
		fetchMic();
		poll();
		request("GetRecordDirectory", null, r -> {
			if (r.ok()) {
				recordDir = r.str("recordDirectory");
			}
		});
		ReplayBuffer.ensure(false);
	}

	private void poll() {
		request("GetRecordStatus", null, r -> {
			if (r.ok()) {
				long dur = r.data().has("outputDuration") ? r.data().get("outputDuration").getAsLong() : 0;
				recBaseMs = dur;
				recSyncAt = System.currentTimeMillis();
				recPaused = r.bool("outputPaused");
				recording = r.bool("outputActive");
				statusKnown = true;
			}
		});
		request("GetStreamStatus", null, r -> {
			if (r.ok()) {
				streaming = r.bool("outputActive");
			}
		});
		request("GetReplayBufferStatus", null, r -> {
			if (r.ok()) {
				replayActive = r.bool("outputActive");
			}
		});
	}

	private void fetchScenes() {
		request("GetSceneList", null, r -> {
			if (!r.ok()) {
				return;
			}
			currentScene = r.str("currentProgramSceneName");
			List<String> list = new ArrayList<>();
			if (r.data().has("scenes") && r.data().get("scenes").isJsonArray()) {
				JsonArray arr = r.data().getAsJsonArray("scenes");
				for (JsonElement e : arr) {
					list.add(str(e.getAsJsonObject(), "sceneName", ""));
				}
			}
			scenes = List.copyOf(list);
			scenesVersion++;
		});
	}

	private void fetchMic() {
		request("GetSpecialInputs", null, r -> {
			String name = r.ok() ? r.str("mic1") : "";
			micName = name == null ? "" : name;
			String eff = micName();
			if (!eff.isEmpty()) {
				request("GetInputMute", obj("inputName", eff), m -> micMuted = m.ok() ? (m.bool("inputMuted") ? 1 : 0) : -1);
			}
		});
	}

	private void event(JsonObject d) {
		String t = str(d, "eventType", "");
		JsonObject e = d.has("eventData") && d.get("eventData").isJsonObject() ? d.getAsJsonObject("eventData") : new JsonObject();
		long now = System.currentTimeMillis();
		switch (t) {
			case "CurrentProgramSceneChanged" -> currentScene = str(e, "sceneName", "");
			case "SceneListChanged" -> fetchScenes();
			case "RecordStateChanged" -> {
				switch (str(e, "outputState", "")) {
					case "OBS_WEBSOCKET_OUTPUT_STARTED" -> {
						recBaseMs = 0;
						recSyncAt = now;
						recPaused = false;
						recording = true;
					}
					case "OBS_WEBSOCKET_OUTPUT_STOPPED" -> {
						recording = false;
						recPaused = false;
					}
					case "OBS_WEBSOCKET_OUTPUT_PAUSED" -> {
						long m = recordingMillis();
						recBaseMs = m;
						recSyncAt = now;
						recPaused = true;
					}
					case "OBS_WEBSOCKET_OUTPUT_RESUMED" -> {
						recSyncAt = now;
						recPaused = false;
					}
					default -> {
					}
				}
			}
			case "StreamStateChanged" -> streaming = bool(e, "outputActive");
			case "ReplayBufferStateChanged" -> replayActive = bool(e, "outputActive");
			case "ReplayBufferSaved" -> Clips.onSaved(str(e, "savedReplayPath", ""));
			case "InputMuteStateChanged" -> {
				if (str(e, "inputName", "").equals(micName())) {
					micMuted = bool(e, "inputMuted") ? 1 : 0;
				}
			}
			default -> {
			}
		}
	}

	private void response(JsonObject d) {
		String id = str(d, "requestId", "");
		Consumer<Resp> cb = pending.remove(id);
		if (cb == null) {
			return;
		}
		JsonObject st = d.has("requestStatus") && d.get("requestStatus").isJsonObject() ? d.getAsJsonObject("requestStatus") : new JsonObject();
		JsonObject data = d.has("responseData") && d.get("responseData").isJsonObject() ? d.getAsJsonObject("responseData") : new JsonObject();
		boolean ok = bool(st, "result");
		int code = st.has("code") ? st.get("code").getAsInt() : 0;
		try {
			cb.accept(new Resp(ok, code, str(st, "comment", ""), data));
		} catch (Throwable t) {
			LOG.debug("callback failed", t);
		}
	}

	// ============================================================================================ requests
	/** Sends a request on the I/O thread. cb (may be null) runs on an I/O thread, never on the game thread. */
	public void request(String type, JsonObject data, Consumer<Resp> cb) {
		sched.execute(() -> {
			if (state != State.CONNECTED) {
				if (cb != null) {
					cb.accept(new Resp(false, -2, "OBS not connected", new JsonObject()));
				}
				return;
			}
			String id = Long.toString(ids.incrementAndGet());
			if (cb != null) {
				pending.put(id, cb);
				sched.schedule(() -> {
					Consumer<Resp> c = pending.remove(id);
					if (c != null) {
						c.accept(new Resp(false, -1, "OBS did not answer", new JsonObject()));
					}
				}, 8, TimeUnit.SECONDS);
			}
			JsonObject d = new JsonObject();
			d.addProperty("requestType", type);
			d.addProperty("requestId", id);
			if (data != null) {
				d.add("requestData", data);
			}
			JsonObject msg = new JsonObject();
			msg.addProperty("op", 6);
			msg.add("d", d);
			send(msg.toString());
		});
	}

	private void command(String type, JsonObject data, Consumer<Resp> ok) {
		if (!isConnected()) {
			ObsHud.notConnected();
			return;
		}
		request(type, data, r -> {
			if (!r.ok()) {
				ObsHud.toast("OBS: " + (r.comment().isEmpty() ? "request failed" : r.comment()), Ui.C_BAD);
			} else if (ok != null) {
				ok.accept(r);
			}
		});
	}

	public void toggleRecord() {
		command("ToggleRecord", null, null);
	}

	public void startRecord() {
		request("StartRecord", null, null);
	}

	public void stopRecord() {
		request("StopRecord", null, null);
	}

	public void pauseRecord() {
		if (isConnected() && !recording) {
			ObsHud.toast("Not recording", Ui.C_WARN);
			return;
		}
		command("ToggleRecordPause", null, null);
	}

	public void toggleStream() {
		command("ToggleStream", null, null);
	}

	public void toggleMic() {
		String name = micName();
		if (isConnected() && name.isEmpty()) {
			ObsHud.toast("No microphone found in OBS. Set its name in the menu.", Ui.C_WARN);
			return;
		}
		command("ToggleInputMute", obj("inputName", name), r -> {
			boolean muted = r.bool("inputMuted");
			micMuted = muted ? 1 : 0;
			ObsHud.toast(muted ? "Mic muted" : "Mic live", muted ? Ui.C_BAD : Ui.C_GOOD);
		});
	}

	public void sceneStep(int delta) {
		List<String> list = scenes;
		if (isConnected() && list.isEmpty()) {
			ObsHud.toast("No scenes found in OBS", Ui.C_WARN);
			return;
		}
		if (!isConnected()) {
			ObsHud.notConnected();
			return;
		}
		int idx = Math.max(0, list.indexOf(currentScene));
		String next = list.get(((idx + delta) % list.size() + list.size()) % list.size());
		setScene(next);
	}

	public void setScene(String name) {
		request("SetCurrentProgramScene", obj("sceneName", name), r -> {
			if (!r.ok()) {
				ObsHud.toast("OBS: " + (r.comment().isEmpty() ? "couldn't switch scene" : r.comment()), Ui.C_BAD);
			}
		});
	}

	// ============================================================================================ json helpers
	public static JsonObject obj(String... kv) {
		JsonObject o = new JsonObject();
		for (int i = 0; i + 1 < kv.length; i += 2) {
			o.addProperty(kv[i], kv[i + 1]);
		}
		return o;
	}

	public static String str(JsonObject o, String k, String def) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? def : e.getAsString();
	}

	public static boolean bool(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}
}
