package dev.glchd.weatherforecast.selftest;

import dev.glchd.weatherforecast.core.Forecast;
import dev.glchd.weatherforecast.core.Forecast.Precip;
import dev.glchd.weatherforecast.core.Forecast.Result;
import dev.glchd.weatherforecast.core.Forecast.Span;
import dev.glchd.weatherforecast.core.Forecast.State;
import dev.glchd.weatherforecast.core.LeadAlert;
import dev.glchd.weatherforecast.core.ServerTracker;
import dev.glchd.weatherforecast.core.ServerTracker.Alert;
import dev.glchd.weatherforecast.core.WfConfig;
import java.nio.file.Files;
import java.nio.file.Path;

public final class SelfTest {
	static int pass, fail;

	static void check(String name, boolean ok) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + name);
		}
	}

	static void eq(String name, int a, int b) {
		check(name + " (got " + a + ", want " + b + ")", a == b);
	}

	/** Reference vanilla cycle with fixed random picks, used to confirm the forecast. */
	static final class Vanilla {
		int clear, rain, thunder;
		boolean raining, thundering;
		int nextRainClear = 50000, nextRainWet = 15000, nextThClear = 40000, nextThWet = 7000;

		Vanilla(int c, int r, int t, boolean rr, boolean th) {
			clear = c; rain = r; thunder = t; raining = rr; thundering = th;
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
				if (--thunder == 0) thundering = !thundering;
			} else if (thundering) thunder = nextThWet;
			else thunder = nextThClear;
			if (rain > 0) {
				if (--rain == 0) raining = !raining;
			} else if (raining) rain = nextRainWet;
			else rain = nextRainClear;
		}

		int ticksUntilRainChange() {
			boolean from = raining && clear == 0;
			for (int t = 1; t < 1000000; t++) {
				tick();
				if ((raining && clear == 0) != from) return t;
			}
			return -1;
		}
	}

	public static void main(String[] args) throws Exception {
		// ---- singleplayer exact countdowns
		Result r = Forecast.singleplayer(0, 5045, 30000, false, false, true);
		check("clear state", r.state == State.CLEAR);
		check("clear -> rain exact", r.precip.exact);
		eq("clear: rain in rainTime", r.precip.ticks, 5045);
		check("clear headline", Forecast.headline(Precip.SNOW, false, r.precip).equals("Snow in 4m 13s"));

		r = Forecast.singleplayer(0, 2450, 9000, true, false, true);
		check("rain state", r.state == State.RAIN);
		eq("raining: stops in rainTime", r.precip.ticks, 2450);
		check("rain stops headline", Forecast.headline(Precip.RAIN, true, r.precip).equals("Rain stops in 2m 03s"));

		r = Forecast.singleplayer(0, 9000, 1200, true, true, true);
		check("thunder state", r.state == State.THUNDER);
		eq("thunder: rain stops in rainTime", r.precip.ticks, 9000);
		eq("thunder: storm ends at thunderTime", r.thunder.ticks, 1200);

		r = Forecast.singleplayer(0, 1200, 9000, true, true, true);
		eq("thunder: storm ends when rain ends first", r.thunder.ticks, 1200);

		r = Forecast.singleplayer(0, 6000, 2000, false, false, true);
		check("clear: storm estimate known", r.thunder.known);
		r = Forecast.singleplayer(0, 6000, 8000, false, false, true);
		check("clear: storm start unknown exactly (rain length random)", !r.thunder.exact && r.thunder.known);

		// clearWeatherTime override (/weather clear N)
		r = Forecast.singleplayer(3000, 500, 500, true, true, true);
		check("clearWeatherTime forces clear", r.state == State.CLEAR);
		int v = new Vanilla(3000, 500, 500, true, true).ticksUntilRainChange();
		eq("clearWeatherTime override matches vanilla sim", r.precip.ticks, v);
		r = Forecast.singleplayer(3000, 500, 500, false, false, true);
		v = new Vanilla(3000, 500, 500, false, false).ticksUntilRainChange();
		eq("clearWeatherTime override (was clear) matches vanilla sim", r.precip.ticks, v);
		r = Forecast.singleplayer(1, 500, 500, true, false, true);
		v = new Vanilla(1, 500, 500, true, false).ticksUntilRainChange();
		check("clearWeatherTime=1 while raining -> estimate covering vanilla (" + v + ")", !r.precip.exact && v >= r.precip.minTicks && v <= r.precip.maxTicks);

		// random timers (0) -> estimate ranges
		r = Forecast.singleplayer(0, 0, 0, false, false, true);
		check("rainTime 0 clear -> estimate", !r.precip.exact && r.precip.minTicks == Forecast.RAIN_DELAY_MIN + 1 - 1 + 0 || r.precip.minTicks >= Forecast.RAIN_DELAY_MIN);
		check("estimate max", r.precip.maxTicks <= Forecast.RAIN_DELAY_MAX + 1);
		r = Forecast.singleplayer(0, 0, 0, true, false, true);
		check("rainTime 0 raining -> duration estimate", !r.precip.exact && r.precip.minTicks >= Forecast.RAIN_DUR_MIN && r.precip.maxTicks <= Forecast.RAIN_DUR_MAX + 1);

		// paused cycle
		r = Forecast.singleplayer(0, 500, 500, false, false, false);
		check("advance_weather off -> paused", r.cyclePaused && !r.precip.known);

		// brute-force agreement with vanilla for many states
		int mism = 0;
		int[][] cases = {{0, 1, 1}, {0, 20, 7}, {0, 12345, 999}, {0, 24000, 15600}, {100, 3, 3}, {2400, 18000, 12000}, {5, 0, 0}};
		for (int[] cs : cases) {
			for (int flags = 0; flags < 4; flags++) {
				boolean rr = (flags & 1) != 0, th = (flags & 2) != 0;
				Result f = Forecast.singleplayer(cs[0], cs[1], cs[2], rr, th, true);
				int want = new Vanilla(cs[0], cs[1], cs[2], rr, th).ticksUntilRainChange();
				if (f.precip.exact && f.precip.ticks != want) {
					mism++;
					System.out.println("  mismatch " + cs[0] + "," + cs[1] + "," + cs[2] + " r=" + rr + " t=" + th + " got " + f.precip.ticks + " want " + want);
				}
				if (!f.precip.exact && f.precip.known && (want < f.precip.minTicks || want > f.precip.maxTicks)) {
					mism++;
					System.out.println("  range miss got " + want + " range " + f.precip.minTicks + "-" + f.precip.maxTicks);
				}
			}
		}
		eq("vanilla agreement mismatches", mism, 0);

		// ---- formatting
		check("fmt 45s", Forecast.fmtTicks(45 * 20).equals("45s"));
		check("fmt 4m 12s", Forecast.fmtTicks((4 * 60 + 12) * 20).equals("4m 12s"));
		check("fmt 1h 05m", Forecast.fmtTicks((65 * 60) * 20).equals("1h 05m (3.3 MC days)"));
		check("fmt days", Forecast.fmtTicks(150 * 60 * 20).equals("2h 30m (7.5 MC days)"));
		check("dry headline", Forecast.headline(Precip.DRY, false, Span.exact((4 * 60 + 12) * 20)).equals("Dry biome (storm in 4m 12s)"));
		check("dry raining headline", Forecast.headline(Precip.DRY, true, Span.exact(600)).startsWith("Dry biome (storm ends in "));
		check("snow stops", Forecast.headline(Precip.SNOW, true, Span.exact(600)).equals("Snow stops in 30s"));

		// ---- multiplayer
		check("mp clear window", Forecast.fmtSpan(Forecast.mpWindow(State.CLEAR)).equals("Est. 10m 00s - 2h 30m (7.5 MC days)"));
		check("mp rain window", Forecast.fmtSpan(Forecast.mpWindow(State.RAIN)).equals("Est. 10m 00s - 20m 00s"));
		check("mp thunder window", Forecast.fmtSpan(Forecast.mpWindow(State.THUNDER)).equals("Est. 3m 00s - 13m 00s"));
		Span rem = Forecast.mpRemaining(State.RAIN, 5 * 60 * 20);
		check("mp remaining after 5 min rain", rem.minTicks == 5 * 60 * 20 && rem.maxTicks == 15 * 60 * 20);
		check("mp remaining clamps", Forecast.mpRemaining(State.RAIN, 60 * 60 * 20).maxTicks == 0);

		ServerTracker st = new ServerTracker();
		check("first tick no alert", st.tick(0f, 0f) == Alert.NONE);
		for (int i = 0; i < 100; i++) st.tick(0f, 0f);
		eq("elapsed clear", st.stateTicks, 100);
		Alert a = st.tick(0.01f, 0f);
		check("onset alert", a == Alert.RAIN_STARTING);
		float lvl = 0.01f;
		boolean dup = false;
		while (lvl < 1f) {
			lvl = Math.min(1f, lvl + 0.01f);
			if (st.tick(lvl, 0f) == Alert.RAIN_STARTING) dup = true;
		}
		check("onset alert only once", !dup);
		check("state rain", st.state == State.RAIN);
		for (int i = 0; i < 50; i++) st.tick(1f, 0f);
		check("elapsed rain counted", st.stateTicks > 100);
		lvl = 1f;
		a = Alert.NONE;
		Alert first = st.tick(0.99f, 0f);
		check("clearing alert", first == Alert.CLEARING);
		while (lvl > 0f) {
			lvl = Math.max(0f, lvl - 0.01f);
			st.tick(lvl, 0f);
		}
		check("state clear after fade", st.state == State.CLEAR);
		// thunder onset during rain
		ServerTracker t2 = new ServerTracker();
		t2.tick(1f, 0f);
		t2.tick(1f, 0f);
		check("thunder onset alert", t2.tick(1f, 0.01f) == Alert.THUNDER_STARTING);

		LeadAlert la = new LeadAlert();
		check("lead no fire first", !la.check(0, 5000, 1200));
		check("lead no fire above", !la.check(0, 1300, 1200));
		check("lead fires crossing", la.check(0, 1200, 1200));
		check("lead no refire", !la.check(0, 1100, 1200));
		check("lead target change no fire", !la.check(1, 600, 1200));

		// ---- config save/load
		Path tmp = Files.createTempDirectory("wf").resolve("weather_forecast.json");
		WfConfig c = new WfConfig();
		check("defaults load", WfConfig.load(tmp).corner == 1);
		c.corner = 3; c.scale = 1.5; c.snowColor = 0xABCDEF; c.warningMinutes = 2.5; c.compact = true;
		c.save(tmp);
		WfConfig d = WfConfig.load(tmp);
		check("config round trip", d.corner == 3 && d.scale == 1.5 && d.snowColor == 0xABCDEF && d.warningMinutes == 2.5 && d.compact);
		Files.writeString(tmp, "{\"corner\": 9, \"scale\": 7}");
		d = WfConfig.load(tmp);
		check("config sanitize", d.corner == 1 && d.scale == 2.0);
		Files.writeString(tmp, "not json");
		check("config corrupt -> defaults", WfConfig.load(tmp).corner == 1);

		System.out.println((fail == 0 ? "ALL PASS: " : "FAILURES: ") + pass + " passed, " + fail + " failed");
		if (fail > 0) System.exit(1);
	}
}
