package dev.glchd.christmascountdown.core;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Pure-Java countdown logic for Christmas Countdown HUD (no Minecraft classes), using the player's local clock.
 * Targets are midnight at the start of Dec 25 (Christmas) or Jan 1 (New Year).
 */
public final class CountdownMath {
	public enum Target { AUTO, CHRISTMAS, NEW_YEAR }

	public static final String MERRY_CHRISTMAS = "Merry Christmas!";
	public static final String HAPPY_NEW_YEAR = "Happy New Year!";

	private CountdownMath() {
	}

	/** What the HUD should show right now. */
	public record State(Target countingTo, boolean celebration, String celebrationText, Duration remaining, LocalDateTime target) {
		/** Seconds left, rounded up so the HUD shows "1s" until the very last moment. */
		public long secondsLeft() {
			long ms = Math.max(0, remaining.toMillis());
			return (ms + 999) / 1000;
		}
	}

	public static State compute(LocalDateTime now, Target mode) {
		LocalDate today = now.toLocalDate();
		boolean xmas = today.getMonthValue() == 12 && today.getDayOfMonth() == 25;
		boolean newYear = today.getMonthValue() == 1 && today.getDayOfMonth() == 1;
		switch (mode) {
			case CHRISTMAS:
				if (xmas) {
					return celebrate(Target.CHRISTMAS, MERRY_CHRISTMAS, now);
				}
				return count(Target.CHRISTMAS, now, nextChristmas(today, xmas));
			case NEW_YEAR:
				if (newYear) {
					return celebrate(Target.NEW_YEAR, HAPPY_NEW_YEAR, now);
				}
				return count(Target.NEW_YEAR, now, nextNewYear(today));
			case AUTO:
			default:
				if (xmas) {
					return celebrate(Target.CHRISTMAS, MERRY_CHRISTMAS, now);
				}
				if (newYear) {
					return celebrate(Target.NEW_YEAR, HAPPY_NEW_YEAR, now);
				}
				if (today.getMonthValue() == 12 && today.getDayOfMonth() >= 26) {
					return count(Target.NEW_YEAR, now, nextNewYear(today));
				}
				return count(Target.CHRISTMAS, now, nextChristmas(today, false));
		}
	}

	private static State celebrate(Target t, String text, LocalDateTime now) {
		LocalDateTime end = now.toLocalDate().plusDays(1).atStartOfDay();
		return new State(t, true, text, Duration.between(now, end), end);
	}

	private static State count(Target t, LocalDateTime now, LocalDate day) {
		LocalDateTime target = day.atStartOfDay();
		Duration d = Duration.between(now, target);
		if (d.isNegative()) {
			d = Duration.ZERO;
		}
		return new State(t, false, "", d, target);
	}

	/** Next Dec 25 strictly after today (today itself only when today is not Dec 25). */
	static LocalDate nextChristmas(LocalDate today, boolean todayIsXmas) {
		LocalDate c = LocalDate.of(today.getYear(), 12, 25);
		if (!today.isBefore(c)) {
			c = c.plusYears(1);
		}
		return c;
	}

	/** Next Jan 1 strictly after today. */
	static LocalDate nextNewYear(LocalDate today) {
		return LocalDate.of(today.getYear() + 1, 1, 1);
	}

	/** "2d 3h 4m 5s", or compact "2d 3h 4m". Without seconds the minutes are rounded up while any seconds remain. */
	public static String format(long seconds, boolean showSeconds, boolean compact) {
		seconds = Math.max(0, seconds);
		if (!showSeconds && seconds % 60 != 0) {
			seconds += 60 - seconds % 60;
		}
		long d = seconds / 86400;
		long h = seconds / 3600 % 24;
		long m = seconds / 60 % 60;
		long s = seconds % 60;
		StringBuilder sb = new StringBuilder();
		sb.append(d).append("d ").append(h).append("h ").append(m).append('m');
		if (showSeconds && !compact || showSeconds && compact) {
			sb.append(' ').append(s).append('s');
		}
		return sb.toString();
	}

	/** Title line for the card, e.g. "Christmas" / "New Year". */
	public static String title(State s) {
		return s.countingTo() == Target.NEW_YEAR ? "New Year Countdown" : "Christmas Countdown";
	}

	/** Short label used in compact mode, e.g. "Xmas" / "NY". */
	public static String shortLabel(State s) {
		return s.countingTo() == Target.NEW_YEAR ? "New Year" : "Xmas";
	}

	/** Daily greeting text for the burst, based on the date and the current mode. */
	public static String greeting(LocalDateTime now, Target mode) {
		State s = compute(now, mode);
		if (s.celebration()) {
			return s.celebrationText() + " Have a wonderful day!";
		}
		String when = format(s.secondsLeft(), false, true);
		if (s.countingTo() == Target.NEW_YEAR) {
			return "Happy holidays! Only " + when + " until the New Year.";
		}
		return "Happy holidays! Only " + when + " until Christmas.";
	}

	public static LocalDateTime at(int y, int mo, int d, int h, int mi, int se) {
		return LocalDateTime.of(LocalDate.of(y, mo, d), LocalTime.of(h, mi, se));
	}
}
