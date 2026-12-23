package dev.glchd.christmascountdown.selftest;

import dev.glchd.christmascountdown.core.CountdownConfig;
import dev.glchd.christmascountdown.core.CountdownMath;
import dev.glchd.christmascountdown.core.CountdownMath.State;
import dev.glchd.christmascountdown.core.CountdownMath.Target;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class SelfTest {
	static int checks, fails;

	static void check(String name, boolean ok) {
		checks++;
		System.out.println((ok ? "PASS " : "FAIL ") + name);
		if (!ok) {
			fails++;
		}
	}

	static LocalDateTime at(int y, int mo, int d, int h, int mi, int s) {
		return CountdownMath.at(y, mo, d, h, mi, s);
	}

	static String fmt(State s, boolean secs) {
		return CountdownMath.format(s.secondsLeft(), secs, false);
	}

	static boolean merry(State s) {
		return s.celebration() && s.celebrationText().equals("Merry Christmas!");
	}

	public static void main(String[] args) throws Exception {
		// --- Dec 23 (today) ---
		State s = CountdownMath.compute(at(2026, 12, 23, 17, 13, 0), Target.AUTO);
		check("Dec 23 Auto counts to Christmas", !s.celebration() && s.countingTo() == Target.CHRISTMAS);
		check("Dec 23 17:13 -> 1d 6h 47m 0s", fmt(s, true).equals("1d 6h 47m 0s"));
		check("Dec 23 compact without seconds -> 1d 6h 47m", CountdownMath.format(s.secondsLeft(), false, true).equals("1d 6h 47m"));
		s = CountdownMath.compute(at(2026, 12, 23, 0, 0, 0), Target.AUTO);
		check("Dec 23 00:00 -> 2d 0h 0m 0s", fmt(s, true).equals("2d 0h 0m 0s"));
		s = CountdownMath.compute(at(2026, 12, 24, 23, 59, 59).plusNanos(500_000_000), Target.AUTO);
		check("half a second before Christmas rounds up to 1s", s.secondsLeft() == 1 && fmt(s, true).equals("0d 0h 0m 1s"));

		// --- Dec 25 ---
		check("Dec 25 Auto says Merry Christmas!", merry(CountdownMath.compute(at(2026, 12, 25, 12, 0, 0), Target.AUTO)));
		check("Dec 25 manual Christmas says Merry Christmas!", merry(CountdownMath.compute(at(2026, 12, 25, 12, 0, 0), Target.CHRISTMAS)));
		s = CountdownMath.compute(at(2026, 12, 25, 0, 0, 0), Target.NEW_YEAR);
		check("Dec 25 manual New Year counts to Jan 1 instead (7d)", !s.celebration() && s.countingTo() == Target.NEW_YEAR && fmt(s, true).equals("7d 0h 0m 0s"));
		s = CountdownMath.compute(at(2026, 12, 25, 0, 0, 0), Target.AUTO);
		check("Dec 25 00:00:00 exactly starts the celebration", s.celebration());
		s = CountdownMath.compute(at(2026, 12, 25, 23, 59, 59), Target.AUTO);
		check("Dec 25 23:59:59 still celebrating", s.celebration());

		// --- Dec 26 ---
		s = CountdownMath.compute(at(2026, 12, 26, 0, 0, 0), Target.AUTO);
		check("Dec 26 Auto switches to New Year", !s.celebration() && s.countingTo() == Target.NEW_YEAR);
		check("Dec 26 00:00 -> 6d 0h 0m 0s to New Year", fmt(s, true).equals("6d 0h 0m 0s"));
		s = CountdownMath.compute(at(2026, 12, 26, 10, 30, 15), Target.CHRISTMAS);
		check("Dec 26 manual Christmas counts to next Christmas", s.countingTo() == Target.CHRISTMAS && s.target().equals(at(2027, 12, 25, 0, 0, 0)));
		check("Dec 26 2026 -> 363d 13h 29m 45s to Christmas 2027", fmt(s, true).equals("363d 13h 29m 45s"));
		s = CountdownMath.compute(at(2026, 12, 31, 23, 0, 0), Target.AUTO);
		check("Dec 31 Auto -> 1h to New Year", fmt(s, true).equals("0d 1h 0m 0s"));

		// --- Jan 1 ---
		s = CountdownMath.compute(at(2027, 1, 1, 9, 0, 0), Target.AUTO);
		check("Jan 1 Auto says Happy New Year!", s.celebration() && s.celebrationText().equals("Happy New Year!"));
		s = CountdownMath.compute(at(2027, 1, 1, 9, 0, 0), Target.NEW_YEAR);
		check("Jan 1 manual New Year says Happy New Year!", s.celebration() && s.celebrationText().equals("Happy New Year!"));
		s = CountdownMath.compute(at(2027, 1, 1, 9, 0, 0), Target.CHRISTMAS);
		check("Jan 1 manual Christmas counts to Christmas 2027 (357d 15h)", !s.celebration() && s.countingTo() == Target.CHRISTMAS && fmt(s, false).equals("357d 15h 0m"));
		s = CountdownMath.compute(at(2027, 1, 2, 0, 0, 0), Target.AUTO);
		check("Jan 2 Auto back to Christmas countdown", !s.celebration() && s.countingTo() == Target.CHRISTMAS && s.target().equals(at(2027, 12, 25, 0, 0, 0)));
		s = CountdownMath.compute(at(2027, 1, 2, 0, 0, 0), Target.NEW_YEAR);
		check("Jan 2 manual New Year counts to Jan 1 2028", s.countingTo() == Target.NEW_YEAR && s.target().equals(at(2028, 1, 1, 0, 0, 0)));

		// --- manual New Year in December ---
		s = CountdownMath.compute(at(2026, 12, 23, 0, 0, 0), Target.NEW_YEAR);
		check("Dec 23 manual New Year -> 9d", s.countingTo() == Target.NEW_YEAR && fmt(s, true).equals("9d 0h 0m 0s"));

		// --- leap years ---
		s = CountdownMath.compute(at(2028, 1, 2, 0, 0, 0), Target.AUTO);
		check("leap year 2028: Jan 2 -> Dec 25 is 358 days", fmt(s, true).equals("358d 0h 0m 0s"));
		s = CountdownMath.compute(at(2027, 1, 2, 0, 0, 0), Target.AUTO);
		check("non-leap 2027: Jan 2 -> Dec 25 is 357 days", fmt(s, true).equals("357d 0h 0m 0s"));
		s = CountdownMath.compute(at(2028, 2, 29, 0, 0, 0), Target.AUTO);
		check("Feb 29 2028 -> 300d to Christmas", fmt(s, true).equals("300d 0h 0m 0s"));
		s = CountdownMath.compute(at(2027, 12, 31, 12, 0, 0), Target.AUTO);
		check("Dec 31 2027 noon -> 12h to 2028", fmt(s, true).equals("0d 12h 0m 0s"));
		s = CountdownMath.compute(at(2028, 12, 31, 12, 0, 0), Target.AUTO);
		check("Dec 31 2028 noon -> 12h to 2029", fmt(s, true).equals("0d 12h 0m 0s"));
		s = CountdownMath.compute(at(2100, 1, 2, 0, 0, 0), Target.AUTO);
		check("2100 is not a leap year (357 days)", fmt(s, true).equals("357d 0h 0m 0s"));
		s = CountdownMath.compute(at(2000, 1, 2, 0, 0, 0), Target.AUTO);
		check("2000 is a leap year (358 days)", fmt(s, true).equals("358d 0h 0m 0s"));

		// --- formatting ---
		check("format no seconds rounds minutes up", CountdownMath.format(3600 + 61, false, false).equals("0d 1h 2m"));
		check("format with seconds keeps seconds", CountdownMath.format(90061, true, false).equals("1d 1h 1m 1s"));
		check("format negative clamps to 0", CountdownMath.format(-5, true, false).equals("0d 0h 0m 0s"));

		// --- greetings ---
		check("greeting on Dec 23 mentions Christmas", CountdownMath.greeting(at(2026, 12, 23, 12, 0, 0), Target.AUTO).contains("until Christmas"));
		check("greeting on Dec 25 is Merry Christmas", CountdownMath.greeting(at(2026, 12, 25, 12, 0, 0), Target.AUTO).startsWith("Merry Christmas!"));
		check("greeting on Dec 27 mentions New Year", CountdownMath.greeting(at(2026, 12, 27, 12, 0, 0), Target.AUTO).contains("until the New Year"));
		check("greeting on Jan 1 is Happy New Year", CountdownMath.greeting(at(2027, 1, 1, 12, 0, 0), Target.AUTO).startsWith("Happy New Year!"));

		// --- daily burst tracking + persistence ---
		Path dir = Files.createTempDirectory("christmascountdown-test");
		Path file = dir.resolve("christmascountdown.json");
		CountdownConfig c = CountdownConfig.load(file);
		check("defaults: enabled, HUD on, Auto, Top-Right, seconds, burst, chime", c.enabled && c.hudEnabled && c.target == 0 && c.corner == 1
			&& c.showSeconds && !c.compact && c.dailyBurst && c.chime && c.lastBurstDate.isEmpty());
		check("default colors", c.accentColor == CountdownConfig.DEF_ACCENT && c.textColor == CountdownConfig.DEF_TEXT && c.bgColor == CountdownConfig.DEF_BG);
		LocalDate d23 = LocalDate.of(2026, 12, 23);
		check("burst due on first join", c.burstDue(d23));
		c.markBurst(d23);
		check("burst not due again the same day (relog)", !c.burstDue(d23));
		check("burst due again the next day", c.burstDue(d23.plusDays(1)));
		check("burst due across year boundary", c.burstDue(LocalDate.of(2027, 1, 1)));
		c.scale = 1.5;
		c.compact = true;
		c.corner = 3;
		c.offsetX = 20;
		c.offsetY = 30;
		c.bgOpacity = 0.5;
		c.target = 2;
		c.accentColor = 0x12AB34;
		c.save(file);
		CountdownConfig l = CountdownConfig.load(file);
		check("config round-trip keeps settings", l.scale == 1.5 && l.compact && l.corner == 3 && l.offsetX == 20 && l.offsetY == 30
			&& l.bgOpacity == 0.5 && l.targetMode() == Target.NEW_YEAR && l.accentColor == 0x12AB34);
		check("config round-trip keeps last burst date", l.lastBurstDate.equals("2026-12-23") && !l.burstDue(d23) && l.burstDue(d23.plusDays(1)));
		l.dailyBurst = false;
		check("daily burst toggle off means never due", !l.burstDue(d23.plusDays(5)));
		Files.writeString(file, "{ this is not json", StandardCharsets.UTF_8);
		CountdownConfig bad = CountdownConfig.load(file);
		check("corrupt config falls back to defaults", bad.enabled && bad.lastBurstDate.isEmpty());
		Files.writeString(file, "{\"scale\": 99, \"corner\": -1, \"bgOpacity\": 7, \"lastBurstDate\": \"yesterday\", \"offsetX\": -5, \"accentColor\": -1}", StandardCharsets.UTF_8);
		CountdownConfig san = CountdownConfig.load(file);
		check("out-of-range values sanitized", san.scale == 3.0 && san.corner == 3 && san.bgOpacity == 1.0 && san.lastBurstDate.isEmpty()
			&& san.offsetX == 0 && san.accentColor == 0xFFFFFF);
		Files.deleteIfExists(file);
		Files.deleteIfExists(dir);

		System.out.println(checks + " checks, " + fails + " failed");
		if (fails > 0) {
			System.exit(1);
		}
	}
}
