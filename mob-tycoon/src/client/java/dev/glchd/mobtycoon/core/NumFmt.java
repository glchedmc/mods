package dev.glchd.mobtycoon.core;

import java.util.Locale;

/** Number formatting for tycoon amounts: short (1.23K, 4.5M, 6.78B, ...) or full with separators. */
public final class NumFmt {
	private static final String[] SUF = {"", "K", "M", "B", "T", "Qa", "Qi", "Sx", "Sp", "Oc", "No", "Dc"};

	private NumFmt() {
	}

	public static String fmt(double v, boolean shortForm) {
		if (!Double.isFinite(v)) {
			return "0";
		}
		double a = Math.abs(v);
		if (!shortForm || a < 100_000) {
			if (a < 1000 && a != Math.floor(a)) {
				return String.format(Locale.ROOT, "%,.1f", v);
			}
			return String.format(Locale.ROOT, "%,d", (long) Math.floor(v));
		}
		int tier = 0;
		double s = a;
		while (s >= 1000 && tier < SUF.length - 1) {
			s /= 1000;
			tier++;
		}
		if (s >= 999.995 && tier < SUF.length - 1) {
			s /= 1000;
			tier++;
		}
		String num = s >= 100 ? String.format(Locale.ROOT, "%.0f", s) : s >= 10 ? String.format(Locale.ROOT, "%.1f", s) : String.format(Locale.ROOT, "%.2f", s);
		return (v < 0 ? "-" : "") + num + SUF[tier];
	}

	/** Time like 2:59 or 1h 05m. */
	public static String clock(double seconds) {
		long s = Math.max(0, (long) Math.ceil(seconds));
		if (s >= 3600) {
			return (s / 3600) + "h " + String.format(Locale.ROOT, "%02d", (s % 3600) / 60) + "m";
		}
		return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
	}
}
