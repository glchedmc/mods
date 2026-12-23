package dev.glchd.spotifyvc.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Scores audio input devices so loopback devices (BlackHole, VB-Cable, Stereo Mix, monitors...) come first. */
public final class DeviceRank {
	private DeviceRank() {
	}

	public static int score(String name) {
		if (name == null) {
			return 0;
		}
		String n = name.toLowerCase(Locale.ROOT);
		if (n.contains("blackhole")) return 100;
		if (n.contains("loopback")) return 95;
		if (n.contains("soundflower")) return 90;
		if (n.contains("vb-audio") || n.contains("vb cable") || n.contains("vb-cable")) return 88;
		if (n.contains("cable output")) return 86;
		if (n.contains("stereo mix")) return 82;
		if (n.contains("what u hear") || n.contains("what you hear")) return 80;
		if (n.contains("monitor of")) return 78;
		if (n.contains("monitor")) return 60;
		if (n.contains("virtual")) return 40;
		return 0;
	}

	public static boolean isLoopback(String name) {
		return score(name) >= 60;
	}

	/** Returns indexes sorted by score (desc), stable for ties. */
	public static List<Integer> order(List<String> names) {
		List<Integer> idx = new ArrayList<>();
		for (int i = 0; i < names.size(); i++) {
			idx.add(i);
		}
		idx.sort((a, b) -> {
			int c = Integer.compare(score(names.get(b)), score(names.get(a)));
			return c != 0 ? c : Integer.compare(a, b);
		});
		return idx;
	}

	/** Best loopback device index, or -1 if none looks like a loopback. */
	public static int bestLoopback(List<String> names) {
		int best = -1, bs = 59;
		for (int i = 0; i < names.size(); i++) {
			int s = score(names.get(i));
			if (s > bs) {
				bs = s;
				best = i;
			}
		}
		return best;
	}
}
