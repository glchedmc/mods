package dev.glchd.mobtowerdefense.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Decentralised matchmaking: every queued player announces itself with qm. Among the queued players a client knows
 * about, the first two in join order (ties broken by name) are paired, and the earlier one hosts (sends the challenge /
 * start). Every client computes the same pairing from the same announcements.
 */
public final class QueueLogic {
	public record Entry(String name, long joinedAt) {
	}

	private QueueLogic() {
	}

	public static List<Entry> ordered(Collection<Entry> entries) {
		List<Entry> l = new ArrayList<>(entries);
		l.sort((a, b) -> {
			int c = Long.compare(a.joinedAt(), b.joinedAt());
			return c != 0 ? c : a.name().compareToIgnoreCase(b.name());
		});
		return l;
	}

	/** The partner {@code me} should pair with, or null if me is not among the first two queued players. */
	public static String partnerFor(String me, Collection<Entry> entries) {
		List<Entry> l = ordered(entries);
		if (l.size() < 2) {
			return null;
		}
		String a = l.get(0).name(), b = l.get(1).name();
		if (a.equalsIgnoreCase(me)) {
			return b;
		}
		if (b.equalsIgnoreCase(me)) {
			return a;
		}
		return null;
	}

	/** True when {@code me} is the host (first in order) of its pair. */
	public static boolean isHost(String me, Collection<Entry> entries) {
		List<Entry> l = ordered(entries);
		return l.size() >= 2 && l.get(0).name().toLowerCase(Locale.ROOT).equals(me.toLowerCase(Locale.ROOT));
	}
}
