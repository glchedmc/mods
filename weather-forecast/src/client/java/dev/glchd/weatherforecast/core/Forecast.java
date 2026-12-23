package dev.glchd.weatherforecast.core;

import java.util.Locale;

/**
 * Pure-Java weather forecast maths (no Minecraft classes), shared by the mod and ./selftest.sh.
 *
 * Vanilla weather cycle (ServerLevel.advanceWeatherCycle, 26.3/26.4):
 *  - clearWeatherTime > 0 (/weather clear N): counts down; each tick thunderTime = thundering ? 0 : 1,
 *    rainTime = raining ? 0 : 1, thundering = raining = false.
 *  - otherwise rainTime counts down; at 0 raining flips, and the next tick picks a new random
 *    rainTime: raining -> RAIN_DURATION 12000..24000, clear -> RAIN_DELAY 12000..180000.
 *    thunderTime works the same with THUNDER_DURATION 3600..15600 and THUNDER_DELAY 12000..180000.
 *  - a timer of 0 means "not chosen yet" (e.g. right after sleeping through rain), so the next value is random.
 */
public final class Forecast {
	public static final int RAIN_DELAY_MIN = 12000, RAIN_DELAY_MAX = 180000;
	public static final int RAIN_DUR_MIN = 12000, RAIN_DUR_MAX = 24000;
	public static final int THUNDER_DUR_MIN = 3600, THUNDER_DUR_MAX = 15600;
	public static final int THUNDER_DELAY_MIN = 12000, THUNDER_DELAY_MAX = 180000;
	private static final int LIMIT = 20 * 60 * 60 * 24;

	private Forecast() {
	}

	public enum Precip { RAIN, SNOW, DRY }

	/** What the weather is doing now (from the rain/thunder flags in singleplayer, from rain/thunder levels on servers). */
	public enum State { CLEAR, RAIN, THUNDER }

	/** Ticks until something happens. exact=false means the value is a vanilla random range [minTicks, maxTicks]. */
	public static final class Span {
		public final boolean known;
		public final boolean exact;
		public final int ticks;
		public final int minTicks;
		public final int maxTicks;

		private Span(boolean known, boolean exact, int ticks, int min, int max) {
			this.known = known;
			this.exact = exact;
			this.ticks = ticks;
			this.minTicks = min;
			this.maxTicks = max;
		}

		public static Span exact(int t) {
			return new Span(true, true, Math.max(0, t), Math.max(0, t), Math.max(0, t));
		}

		public static Span range(int min, int max) {
			return new Span(true, false, min, min, max);
		}

		public static Span unknown() {
			return new Span(false, false, -1, -1, -1);
		}
	}

	public static final class Result {
		public State state = State.CLEAR;
		/** Ticks until rain/snow starts (when clear) or stops (when raining). */
		public Span precip = Span.unknown();
		/** Ticks until a thunderstorm starts (when not thundering) or ends (when thundering). */
		public Span thunder = Span.unknown();
		public boolean exact;
		public boolean cyclePaused;
	}

	static final class Sim {
		int clear, rain, thunder;
		boolean raining, thundering;
		boolean rainRandom, thunderRandom;

		Sim(int clear, int rain, int thunder, boolean raining, boolean thundering) {
			this.clear = clear;
			this.rain = rain;
			this.thunder = thunder;
			this.raining = raining;
			this.thundering = thundering;
		}

		Sim copy() {
			Sim s = new Sim(clear, rain, thunder, raining, thundering);
			s.rainRandom = rainRandom;
			s.thunderRandom = thunderRandom;
			return s;
		}

		void tick() {
			if (clear > 0) {
				clear--;
				thunder = thundering ? 0 : 1;
				rain = raining ? 0 : 1;
				thundering = false;
				raining = false;
				return;
			}
			if (thunder > 0) {
				if (--thunder == 0) {
					thundering = !thundering;
				}
			} else {
				thunderRandom = true;
			}
			if (rain > 0) {
				if (--rain == 0) {
					raining = !raining;
				}
			} else {
				rainRandom = true;
			}
		}
	}

	/**
	 * Exact singleplayer forecast by simulating the vanilla cycle.
	 * cycleRuns = advance_weather gamerule (when false the timers are frozen).
	 */
	public static Result singleplayer(int clearWeatherTime, int rainTime, int thunderTime, boolean raining, boolean thundering, boolean cycleRuns) {
		Result r = new Result();
		boolean forcedClear = clearWeatherTime > 0;
		boolean nowRain = raining && !forcedClear;
		boolean nowThunder = nowRain && thundering;
		r.state = nowThunder ? State.THUNDER : nowRain ? State.RAIN : State.CLEAR;
		r.exact = true;
		if (!cycleRuns) {
			r.cyclePaused = true;
			r.exact = false;
			r.precip = Span.unknown();
			r.thunder = Span.unknown();
			return r;
		}
		Sim start = new Sim(Math.max(0, clearWeatherTime), rainTime, thunderTime, raining, thundering);
		r.precip = until(start, nowRain, true);
		r.thunder = until(start, nowThunder, false);
		return r;
	}

	/** Simulate until raining (precip) or raining && thundering (storm) changes away from {@code from}. */
	private static Span until(Sim start, boolean from, boolean precipOnly) {
		Sim s = start.copy();
		for (int t = 1; t <= LIMIT; t++) {
			s.tick();
			boolean now = precipOnly ? (s.raining && s.clear == 0) : (s.raining && s.thundering && s.clear == 0);
			if (now != from) {
				return Span.exact(t);
			}
			if (precipOnly ? s.rainRandom : (s.rainRandom || s.thunderRandom)) {
				// The rest depends on a random pick made this tick.
				return randomTail(s, from, precipOnly, t);
			}
		}
		return Span.unknown();
	}

	private static Span randomTail(Sim s, boolean from, boolean precipOnly, int elapsed) {
		if (precipOnly) {
			if (!from) {
				// clear, timer not chosen: next rain in RAIN_DELAY
				return Span.range(elapsed + RAIN_DELAY_MIN, elapsed + RAIN_DELAY_MAX);
			}
			return Span.range(elapsed + RAIN_DUR_MIN, elapsed + RAIN_DUR_MAX);
		}
		// thunderstorm
		if (from) {
			// storm ends when rain ends or thunder ends, whichever first; both timers may be random
			int rainLeft = s.rainRandom ? -1 : rainTicksLeft(s);
			int thLeft = s.thunderRandom ? -1 : thunderTicksLeft(s);
			int minA = rainLeft >= 0 ? rainLeft : RAIN_DUR_MIN, maxA = rainLeft >= 0 ? rainLeft : RAIN_DUR_MAX;
			int minB = thLeft >= 0 ? thLeft : THUNDER_DUR_MIN, maxB = thLeft >= 0 ? thLeft : THUNDER_DUR_MAX;
			return Span.range(elapsed + Math.min(minA, minB), elapsed + Math.min(maxA, maxB));
		}
		// not a storm: need rain and thunder. Continue deterministically with the min/max random picks.
		int lo = stormStart(s, true);
		int hi = stormStart(s, false);
		if (lo < 0 || hi < 0) {
			return Span.unknown();
		}
		return Span.range(elapsed + lo, elapsed + hi);
	}

	private static int rainTicksLeft(Sim s) {
		return s.raining ? Math.max(0, s.rain) : -1;
	}

	private static int thunderTicksLeft(Sim s) {
		return s.thundering ? Math.max(0, s.thunder) : -1;
	}

	/** Ticks from s until a storm starts, assuming random picks take their minimum (early) or maximum (late). */
	private static int stormStart(Sim s0, boolean early) {
		Sim s = s0.copy();
		for (int t = 1; t <= LIMIT; t++) {
			if (s.clear == 0) {
				if (s.thunder <= 0) {
					s.thunder = s.thundering ? (early ? THUNDER_DUR_MIN : THUNDER_DUR_MAX) : (early ? THUNDER_DELAY_MIN : THUNDER_DELAY_MAX);
				}
				if (s.rain <= 0) {
					s.rain = s.raining ? (early ? RAIN_DUR_MIN : RAIN_DUR_MAX) : (early ? RAIN_DELAY_MIN : RAIN_DELAY_MAX);
				}
			}
			s.tick();
			if (s.raining && s.thundering && s.clear == 0) {
				return t;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- formatting

	/** "45s", "4m 12s", "1h 05m", "2h 30m (7.5 MC days)". */
	public static String fmtTicks(int ticks) {
		int secs = Math.max(0, (ticks + 19) / 20);
		String base;
		if (secs < 60) {
			base = secs + "s";
		} else if (secs < 3600) {
			base = (secs / 60) + "m " + String.format(Locale.ROOT, "%02d", secs % 60) + "s";
		} else {
			base = (secs / 3600) + "h " + String.format(Locale.ROOT, "%02d", (secs % 3600) / 60) + "m";
		}
		if (ticks > 24000) {
			base += " (" + String.format(Locale.ROOT, "%.1f", ticks / 24000.0) + " MC days)";
		}
		return base;
	}

	public static String fmtSpan(Span s) {
		if (!s.known) {
			return "?";
		}
		if (s.exact) {
			return fmtTicks(s.ticks);
		}
		return "Est. " + fmtTicks(s.minTicks) + " - " + fmtTicks(s.maxTicks);
	}

	public static String fmtElapsed(int ticks) {
		return fmtTicks(ticks);
	}

	/** Multiplayer estimate window for how long the current state lasts in vanilla. */
	public static Span mpWindow(State s) {
		return switch (s) {
			case CLEAR -> Span.range(RAIN_DELAY_MIN, RAIN_DELAY_MAX);
			case RAIN -> Span.range(RAIN_DUR_MIN, RAIN_DUR_MAX);
			case THUNDER -> Span.range(THUNDER_DUR_MIN, THUNDER_DUR_MAX);
		};
	}

	/** Multiplayer: estimated time left in the current state after {@code elapsed} ticks, never below 0. */
	public static Span mpRemaining(State s, int elapsed) {
		Span w = mpWindow(s);
		return Span.range(Math.max(0, w.minTicks - elapsed), Math.max(0, w.maxTicks - elapsed));
	}

	public static String precipWord(Precip p) {
		return switch (p) {
			case RAIN -> "Rain";
			case SNOW -> "Snow";
			case DRY -> "Storm";
		};
	}

	/** Main HUD line, e.g. "Snow in 4m 12s", "Rain stops in 2m 03s", "Dry biome (storm in 4m 12s)". */
	public static String headline(Precip p, boolean raining, Span when) {
		String t = fmtSpan(when);
		if (p == Precip.DRY) {
			return raining ? "Dry biome (storm ends in " + t + ")" : "Dry biome (storm in " + t + ")";
		}
		return raining ? precipWord(p) + " stops in " + t : precipWord(p) + " in " + t;
	}
}
