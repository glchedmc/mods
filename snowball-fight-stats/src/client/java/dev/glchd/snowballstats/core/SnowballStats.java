package dev.glchd.snowballstats.core;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java snowball fight score keeping (no Minecraft classes), so it can be unit tested by ./selftest.sh.
 *
 * A throw is registered when one of the local player's snowballs is first seen. Each throw ends as a HIT
 * (the snowball hit a living entity) or a MISS (it hit a block / disappeared without hitting anything).
 * Accuracy = hits / resolved throws. A hit raises the current streak, a miss resets it to 0.
 */
public final class SnowballStats {
	public enum Result { HIT, MISS, ALREADY_RESOLVED, UNKNOWN }

	/** Ticks to wait after a snowball disappeared before calling it a miss (lets a late hit report arrive first). */
	public static final int MISS_GRACE_TICKS = 3;

	private static final class Flight {
		boolean gone;
		int goneTicks;
	}

	private final Map<Integer, Flight> flying = new HashMap<>();
	/** Recently resolved snowball ids -> ticks left to remember them (so a second report isn't counted twice). */
	private final Map<Integer, Integer> resolvedIds = new HashMap<>();
	private static final int REMEMBER_TICKS = 100;
	public long thrown;
	public long hits;
	public long misses;
	public int streak;
	public int bestStreak;

	/** A snowball thrown by the local player appeared. Returns true if it is new. */
	public boolean onThrow(int id) {
		if (flying.containsKey(id) || resolvedIds.containsKey(id)) {
			return false;
		}
		flying.put(id, new Flight());
		thrown++;
		return true;
	}

	/** @return false if this snowball was already resolved. */
	private boolean ensureThrown(int id) {
		if (resolvedIds.containsKey(id)) {
			return false;
		}
		if (!flying.containsKey(id)) {
			onThrow(id);
		}
		return true;
	}

	private void markResolved(int id) {
		resolvedIds.put(id, REMEMBER_TICKS);
	}

	/** The snowball hit a living entity. */
	public Result onHit(int id) {
		if (!ensureThrown(id)) {
			return Result.ALREADY_RESOLVED;
		}
		flying.remove(id);
		markResolved(id);
		hits++;
		streak++;
		bestStreak = Math.max(bestStreak, streak);
		return Result.HIT;
	}

	/** The snowball hit a block or a non-living thing, or ended without hitting anything. */
	public Result onMiss(int id) {
		if (!ensureThrown(id)) {
			return Result.ALREADY_RESOLVED;
		}
		flying.remove(id);
		markResolved(id);
		misses++;
		streak = 0;
		return Result.MISS;
	}

	/** The snowball disappeared from the client world (server removed it, or it unloaded). */
	public void onGone(int id, boolean unloaded) {
		Flight f = flying.get(id);
		if (f == null) {
			return; // already resolved (hit or miss reported by the hit hook)
		}
		if (unloaded) {
			flying.remove(id); // left the loaded area: outcome unknown, don't count it
			return;
		}
		f.gone = true;
	}

	/** Call once per client tick. Turns disappeared, unresolved snowballs into misses after a short grace period. */
	public void tick() {
		resolvedIds.replaceAll((k, v) -> v - 1);
		resolvedIds.values().removeIf(v -> v <= 0);
		Iterator<Map.Entry<Integer, Flight>> it = flying.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Flight> e = it.next();
			Flight f = e.getValue();
			if (f.gone && ++f.goneTicks > MISS_GRACE_TICKS) {
				it.remove();
				markResolved(e.getKey());
				misses++;
				streak = 0;
			}
		}
	}

	/** Forget in-flight snowballs (world change / disconnect) without counting them. */
	public void clearFlights() {
		flying.clear();
		resolvedIds.clear();
	}

	public int inFlight() {
		return flying.size();
	}

	public long resolved() {
		return hits + misses;
	}

	/** Accuracy in percent, 0 when nothing has resolved yet. */
	public double accuracy() {
		long r = resolved();
		return r == 0 ? 0.0 : hits * 100.0 / r;
	}

	public String accuracyText() {
		return resolved() == 0 ? "--" : String.format(Locale.ROOT, "%.1f%%", accuracy());
	}

	public void reset() {
		thrown = 0;
		hits = 0;
		misses = 0;
		streak = 0;
		bestStreak = 0;
		flying.clear();
		resolvedIds.clear();
	}

	public void sanitize() {
		thrown = Math.max(0, thrown);
		hits = Math.max(0, hits);
		misses = Math.max(0, misses);
		streak = Math.max(0, streak);
		bestStreak = Math.max(bestStreak, streak);
	}
}
