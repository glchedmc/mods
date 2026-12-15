package dev.glchd.xppulse;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public final class XpPulseTracker {
	private record Gain(long tick, int amount) {
	}

	private static final Deque<Gain> window = new ArrayDeque<>();
	private static UUID playerId;
	private static boolean hasBaseline;
	private static int lastPoints;
	private static long nowTick;
	private static long lastGainTick = Long.MIN_VALUE / 4;
	private static int sessionTotal;
	private static long sessionStartTick = -1;

	private XpPulseTracker() {
	}

	public static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			hasBaseline = false;
			playerId = null;
			return;
		}
		nowTick++;
		if (playerId == null || !playerId.equals(player.getUUID())) {
			playerId = player.getUUID();
			hasBaseline = false;
		}
		int points = currentPoints(player);
		if (!hasBaseline) {
			lastPoints = points;
			hasBaseline = true;
			return;
		}
		int delta = points - lastPoints;
		lastPoints = points;
		if (delta > 0) {
			window.addLast(new Gain(nowTick, delta));
			sessionTotal += delta;
			lastGainTick = nowTick;
			if (sessionStartTick < 0) {
				sessionStartTick = nowTick;
			}
		}
		prune(XpPulseConfig.get().windowSeconds);
	}

	public static void resetSession() {
		window.clear();
		sessionTotal = 0;
		sessionStartTick = -1;
		lastGainTick = Long.MIN_VALUE / 4;
	}

	private static void prune(int windowSeconds) {
		long cutoff = nowTick - Math.max(1, windowSeconds) * 20L;
		while (!window.isEmpty() && window.peekFirst().tick() < cutoff) {
			window.removeFirst();
		}
	}

	public static int sessionTotal() {
		return sessionTotal;
	}

	public static long ticksSinceLastGain() {
		if (lastGainTick < 0) {
			return Long.MAX_VALUE / 4;
		}
		return Math.max(0, nowTick - lastGainTick);
	}

	public static boolean isGaining(int hideAfterSeconds) {
		return ticksSinceLastGain() <= hideAfterSeconds * 20L;
	}

	/** XP gained inside the configured rolling window. */
	public static int windowGained() {
		int sum = 0;
		for (Gain g : window) {
			sum += g.amount();
		}
		return sum;
	}

	/** Per-minute rate from the rolling window, scaled to a full minute. */
	public static double xpPerMinute() {
		int seconds = Math.max(1, XpPulseConfig.get().windowSeconds);
		long spanTicks;
		if (window.isEmpty()) {
			spanTicks = seconds * 20L;
		} else {
			spanTicks = Math.max(20L, nowTick - window.peekFirst().tick());
			spanTicks = Math.min(spanTicks, seconds * 20L);
			// Until the window is full, use elapsed time so early rates are honest.
			if (sessionStartTick >= 0) {
				spanTicks = Math.max(spanTicks, Math.min(seconds * 20L, nowTick - sessionStartTick));
			}
		}
		int gained = windowGained();
		if (gained <= 0 || spanTicks <= 0) {
			return 0;
		}
		return gained * 1200.0 / spanTicks;
	}

	public static double xpPerHour() {
		return xpPerMinute() * 60.0;
	}

	public static int currentPoints(LocalPlayer player) {
		int level = Math.max(0, player.experienceLevel);
		int into = Math.round(Math.max(0f, Math.min(1f, player.experienceProgress)) * player.getXpNeededForNextLevel());
		return xpToReach(level) + into;
	}

	public static int remainingToNextLevel(LocalPlayer player) {
		int needed = player.getXpNeededForNextLevel();
		int into = Math.round(Math.max(0f, Math.min(1f, player.experienceProgress)) * needed);
		return Math.max(0, needed - into);
	}

	public static int remainingToTarget(LocalPlayer player, int targetLevel) {
		int target = xpToReach(Math.max(0, targetLevel));
		return Math.max(0, target - currentPoints(player));
	}

	public static int xpNeededForLevel(int level) {
		if (level >= 30) {
			return 112 + (level - 30) * 9;
		}
		return level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
	}

	public static int xpToReach(int level) {
		int total = 0;
		int cap = Math.max(0, level);
		for (int i = 0; i < cap; i++) {
			total += xpNeededForLevel(i);
		}
		return total;
	}

	public static String formatEta(int remainingXp, double perMinute) {
		if (remainingXp <= 0) {
			return "done";
		}
		if (perMinute <= 0.01) {
			return "—";
		}
		double minutes = remainingXp / perMinute;
		return formatDuration(minutes * 60.0);
	}

	public static String formatDuration(double seconds) {
		if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) {
			return "—";
		}
		long s = Math.round(seconds);
		if (s < 60) {
			return s + "s";
		}
		long m = s / 60;
		s %= 60;
		if (m < 60) {
			return s == 0 ? m + "m" : m + "m " + s + "s";
		}
		long h = m / 60;
		m %= 60;
		return m == 0 ? h + "h" : h + "h " + m + "m";
	}

	public static String formatXp(double value) {
		if (value >= 1_000_000) {
			return String.format(java.util.Locale.ROOT, "%.1fM", value / 1_000_000.0);
		}
		if (value >= 10_000) {
			return String.format(java.util.Locale.ROOT, "%.1fk", value / 1000.0);
		}
		if (value >= 100 || Math.abs(value - Math.round(value)) < 0.05) {
			return String.format(java.util.Locale.ROOT, "%,d", Math.round(value));
		}
		return String.format(java.util.Locale.ROOT, "%.1f", value);
	}
}
