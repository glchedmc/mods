package dev.glchd.donutpay;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Compact money amounts used by Donut SMP chat ($1.5K, $2M, $1.2B). */
public final class Money {
	private Money() {
	}

	/** Parse a compact amount such as 1,250, 1.5K, 2M, 1.2B or 3T. Returns -1 if invalid. */
	public static long parse(String raw) {
		if (raw == null) {
			return -1;
		}
		String s = raw.replace(",", "").replace(" ", "").replace("$", "").trim();
		if (s.isEmpty()) {
			return -1;
		}
		double mul = 1;
		char last = Character.toUpperCase(s.charAt(s.length() - 1));
		if (last == 'K') {
			mul = 1_000d;
		} else if (last == 'M') {
			mul = 1_000_000d;
		} else if (last == 'B') {
			mul = 1_000_000_000d;
		} else if (last == 'T') {
			mul = 1_000_000_000_000d;
		}
		if (mul > 1) {
			s = s.substring(0, s.length() - 1);
		}
		if (s.isEmpty()) {
			return -1;
		}
		try {
			double v = Double.parseDouble(s) * mul;
			if (!Double.isFinite(v) || v < 0) {
				return -1;
			}
			return Math.round(v);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	public static String format(long amount) {
		if (amount < 0) {
			amount = 0;
		}
		String sign = "";
		if (amount < 0) {
			sign = "-";
			amount = -amount;
		}
		return "$" + sign + compact(amount);
	}

	private static String compact(long amount) {
		if (amount < 1_000) {
			return Long.toString(amount);
		}
		return suffix(amount, 1_000_000_000_000L, "T")
			.or(() -> suffix(amount, 1_000_000_000L, "B"))
			.or(() -> suffix(amount, 1_000_000L, "M"))
			.orElseGet(() -> suffix(amount, 1_000L, "K").orElse(Long.toString(amount)));
	}

	private static java.util.Optional<String> suffix(long amount, long unit, String tag) {
		if (amount < unit) {
			return java.util.Optional.empty();
		}
		double v = amount / (double) unit;
		if (v >= 100 || Math.abs(v - Math.round(v)) < 0.05) {
			return java.util.Optional.of(String.format(Locale.ROOT, "%.0f%s", v, tag));
		}
		if (v >= 10) {
			return java.util.Optional.of(trimZeros(String.format(Locale.ROOT, "%.1f", v)) + tag);
		}
		return java.util.Optional.of(trimZeros(String.format(Locale.ROOT, "%.2f", v)) + tag);
	}

	private static String trimZeros(String s) {
		if (!s.contains(".")) {
			return s;
		}
		int i = s.length() - 1;
		while (i > 0 && s.charAt(i) == '0') {
			i--;
		}
		if (s.charAt(i) == '.') {
			i--;
		}
		return s.substring(0, i + 1);
	}

	/** Format a duration as m:ss, or h:mm:ss when at least an hour. */
	public static String formatTime(int totalSec) {
		totalSec = Math.max(0, totalSec);
		int h = totalSec / 3600;
		int m = (totalSec % 3600) / 60;
		int s = totalSec % 60;
		if (h > 0) {
			return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s);
		}
		return String.format(Locale.ROOT, "%d:%02d", m, s);
	}

	/**
	 * Parse a duration typed by the user: 2:30, 150, 2m, 2m30s, 30s, 1:00:00.
	 * Returns null if the text is empty or not a duration.
	 */
	public static @Nullable Integer parseDuration(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
		if (s.isEmpty()) {
			return null;
		}
		try {
			if (s.contains(":")) {
				String[] parts = s.split(":");
				if (parts.length == 2) {
					int m = Integer.parseInt(parts[0]);
					int sec = Integer.parseInt(parts[1]);
					if (m < 0 || sec < 0 || sec > 59) {
						return null;
					}
					return m * 60 + sec;
				}
				if (parts.length == 3) {
					int h = Integer.parseInt(parts[0]);
					int m = Integer.parseInt(parts[1]);
					int sec = Integer.parseInt(parts[2]);
					if (h < 0 || m < 0 || m > 59 || sec < 0 || sec > 59) {
						return null;
					}
					return h * 3600 + m * 60 + sec;
				}
				return null;
			}
			int total = 0;
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)(h|m|s)?").matcher(s);
			int consumed = 0;
			boolean any = false;
			while (m.find()) {
				if (m.start() != consumed) {
					return null;
				}
				int n = Integer.parseInt(m.group(1));
				String u = m.group(2);
				if (u == null) {
					if (any) {
						return null;
					}
					return n; // bare number = seconds
				}
				any = true;
				total += switch (u) {
					case "h" -> n * 3600;
					case "m" -> n * 60;
					default -> n;
				};
				consumed = m.end();
			}
			if (!any || consumed != s.length()) {
				return null;
			}
			return total;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static int clampDuration(int sec) {
		return Math.max(5, Math.min(3 * 60 * 60, sec));
	}

	public static int clampWindow(int sec) {
		return Math.max(5, Math.min(15 * 60, sec));
	}
}
