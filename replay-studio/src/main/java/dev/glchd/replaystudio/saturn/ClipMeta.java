package dev.glchd.replaystudio.saturn;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.core.ClipRing;
import dev.glchd.replaystudio.core.SaturnMeta;
import java.nio.file.Path;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Builds and writes Saturn sidecars for saved clips, recordings and renders. */
public final class ClipMeta {
	private ClipMeta() {
	}

	public static void writeClip(Path out, @Nullable List<ClipRing.Frame> frames, int fps, boolean vertical, long fromNanos, long toNanos,
			String reason, String kind) {
		try {
			SaturnMeta.Meta m = new SaturnMeta.Meta();
			SaturnBridge.fillCommon(m, kind);
			int w = 0, h = 0;
			if (frames != null && !frames.isEmpty()) {
				w = frames.get(0).w();
				h = frames.get(0).h();
			}
			double[] pr = SaturnBridge.probe(out);
			if (pr[0] > 0) {
				w = (int) pr[0];
				h = (int) pr[1];
			} else if (vertical && h > 0) {
				w = (int) Math.round(h * 9.0 / 16.0);
			}
			m.width = w;
			m.height = h;
			m.aspect = vertical ? "9:16" : SaturnMeta.aspectOf(w, h);
			double dur = (toNanos - fromNanos) / 1e9;
			if (frames != null && !frames.isEmpty()) dur = frames.size() / (double) Math.max(1, fps) * (dur > 0 ? 1 : 1);
			if (pr[2] > 0) dur = pr[2];
			m.duration = Math.round(dur * 100.0) / 100.0;
			m.category = SaturnMeta.category(Config.get().saturnCategory);
			String stem = SaturnBridge.stemOf(out);
			m.title = stem.replace('_', ' ');
			if (reason != null && !reason.isBlank()) {
				m.tags.add(reason.toLowerCase());
				if (reason.equalsIgnoreCase("kill")) m.category = "pvp";
			}
			if (vertical) m.tags.add("shorts");
			SaturnBridge.attachAudio(out, fromNanos, toNanos, m);
			SaturnBridge.writeSidecar(out, m);
		} catch (Throwable t) {
			dev.glchd.replaystudio.ReplayStudio.LOG.warn("Replay Studio: clip metadata failed", t);
		}
	}

	/** Sidecar for a replay render (no live audio: replays don't record sound). */
	public static void writeRender(Path out) {
		try {
			SaturnMeta.Meta m = new SaturnMeta.Meta();
			SaturnBridge.fillCommon(m, "render");
			double[] pr = SaturnBridge.probe(out);
			m.width = (int) pr[0];
			m.height = (int) pr[1];
			m.aspect = SaturnMeta.aspectOf(m.width, m.height);
			if (pr[2] > 0) m.duration = Math.round(pr[2] * 100.0) / 100.0;
			m.category = "cinematic";
			m.title = SaturnBridge.stemOf(out).replace('_', ' ');
			SaturnBridge.writeSidecar(out, m);
		} catch (Throwable t) {
			dev.glchd.replaystudio.ReplayStudio.LOG.warn("Replay Studio: render metadata failed", t);
		}
	}
}
