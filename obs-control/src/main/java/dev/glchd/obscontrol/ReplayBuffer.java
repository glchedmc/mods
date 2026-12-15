package dev.glchd.obscontrol;

import dev.glchd.obscontrol.ObsClient.Resp;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps OBS's replay buffer running with the wanted length. All steps are async requests on the I/O thread.
 * To change the length: stop the buffer, SetProfileParameter RecRBTime, start it again.
 */
public final class ReplayBuffer {
	private static final AtomicBoolean BUSY = new AtomicBoolean();
	private static ScheduledFuture<?> debounce;

	private ReplayBuffer() {
	}

	/** Called by the slider: applies the new length a moment after the last change. */
	public static synchronized void lengthChanged() {
		if (debounce != null) {
			debounce.cancel(false);
		}
		debounce = ObsClient.I.scheduler().schedule(() -> ensure(false), 1500, TimeUnit.MILLISECONDS);
	}

	/** force = the menu's "Apply now" button: set the length and start the buffer even if the auto options are off. */
	public static void ensure(boolean force) {
		ObsConfig c = ObsConfig.get();
		boolean setLen = c.replaySetLength || force;
		boolean start = c.replayAutoStart || force;
		if (!setLen && !start) {
			return;
		}
		if (!BUSY.compareAndSet(false, true)) {
			return;
		}
		ObsClient o = ObsClient.I;
		o.replayMsg = "";
		int secs = c.replaySeconds;
		o.request("GetReplayBufferStatus", null, st -> {
			if (!st.ok()) {
				fail("Couldn't read the replay buffer. In OBS open Settings > Output > Replay Buffer and tick Enable Replay Buffer.");
				return;
			}
			boolean active = st.bool("outputActive");
			o.replayActive = active;
			if (!setLen) {
				if (!active) {
					startIt(secs);
				} else {
					done(true);
				}
				return;
			}
			o.request("GetProfileParameter", ObsClient.obj("parameterCategory", "Output", "parameterName", "Mode"), m -> {
				String mode = m.ok() ? m.str("parameterValue") : "";
				String cat = "Advanced".equalsIgnoreCase(mode) ? "AdvOut" : "SimpleOutput";
				o.request("GetProfileParameter", ObsClient.obj("parameterCategory", cat, "parameterName", "RecRBTime"), cur -> {
					String have = cur.ok() ? cur.str("parameterValue") : "";
					if (String.valueOf(secs).equals(have)) {
						if (!active && start) {
							startIt(secs);
						} else {
							done(true);
						}
						return;
					}
					if (active) {
						o.request("StopReplayBuffer", null, stop -> waitStopped(0, () -> setLength(cat, secs, true)));
					} else {
						setLength(cat, secs, start);
					}
				});
			});
		});
	}

	private static void waitStopped(int tries, Runnable then) {
		ObsClient o = ObsClient.I;
		o.request("GetReplayBufferStatus", null, st -> {
			if (!st.ok() || !st.bool("outputActive") || tries >= 20) {
				then.run();
			} else {
				o.later(300, () -> waitStopped(tries + 1, then));
			}
		});
	}

	private static void setLength(String cat, int secs, boolean thenStart) {
		ObsClient o = ObsClient.I;
		JsonObjectHolder.set(o, cat, secs, ok -> {
			if (!ok) {
				o.replayMsg = "Couldn't set the replay length. In OBS set Settings > Output > Replay Buffer > Maximum Replay Time to " + secs + " sec.";
			}
			if (thenStart) {
				startIt(secs);
			} else {
				done(ok);
			}
		});
	}

	private static void startIt(int secs) {
		ObsClient o = ObsClient.I;
		o.request("StartReplayBuffer", null, r -> {
			if (r.ok()) {
				o.replayActive = true;
				done(true);
			} else {
				fail("Couldn't start the replay buffer. In OBS open Settings > Output > Replay Buffer, tick Enable Replay Buffer and set Maximum Replay Time to " + secs + " sec.");
			}
		});
	}

	private static void fail(String msg) {
		ObsClient.I.replayMsg = msg;
		BUSY.set(false);
	}

	private static void done(boolean ok) {
		BUSY.set(false);
	}

	/** SetProfileParameter helper kept in its own class so the lambda above stays readable. */
	private static final class JsonObjectHolder {
		static void set(ObsClient o, String cat, int secs, java.util.function.Consumer<Boolean> cb) {
			com.google.gson.JsonObject d = ObsClient.obj("parameterCategory", cat, "parameterName", "RecRBTime", "parameterValue", String.valueOf(secs));
			o.request("SetProfileParameter", d, (Resp r) -> cb.accept(r.ok()));
		}
	}
}
