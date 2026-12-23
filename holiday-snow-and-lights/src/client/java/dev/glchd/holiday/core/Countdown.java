package dev.glchd.holiday.core;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Christmas / New Year countdown text. Pure Java. */
public final class Countdown {
	private Countdown() {
	}

	public enum Kind { TO_CHRISTMAS, CHRISTMAS, TO_NEW_YEAR, NEW_YEAR }

	public record Result(Kind kind, String text) {
	}

	public static Result of(LocalDateTime now) {
		LocalDate d = now.toLocalDate();
		int m = d.getMonthValue();
		int day = d.getDayOfMonth();
		if (m == 12 && day == 25) {
			return new Result(Kind.CHRISTMAS, "Merry Christmas!");
		}
		if (m == 1 && day == 1) {
			return new Result(Kind.NEW_YEAR, "Happy New Year!");
		}
		if (m == 12 && day >= 26) {
			LocalDateTime ny = LocalDate.of(d.getYear() + 1, 1, 1).atStartOfDay();
			return new Result(Kind.TO_NEW_YEAR, format(Duration.between(now, ny)) + " until New Year's");
		}
		LocalDateTime xmas = LocalDate.of(d.getYear(), 12, 25).atStartOfDay();
		return new Result(Kind.TO_CHRISTMAS, format(Duration.between(now, xmas)) + " until Christmas");
	}

	/** "2d 13h", "5h 09m", "12m 03s" or "8s". Rounds seconds up so it never shows 0s while time remains. */
	public static String format(Duration d) {
		long secs = d.getSeconds() + (d.getNano() > 0 ? 1 : 0);
		if (secs < 0) {
			secs = 0;
		}
		long days = secs / 86400;
		long hours = (secs % 86400) / 3600;
		long mins = (secs % 3600) / 60;
		long s = secs % 60;
		if (days > 0) {
			return days + "d " + hours + "h";
		}
		if (hours > 0) {
			return hours + "h " + pad(mins) + "m";
		}
		if (mins > 0) {
			return mins + "m " + pad(s) + "s";
		}
		return s + "s";
	}

	private static String pad(long v) {
		return v < 10 ? "0" + v : Long.toString(v);
	}
}
