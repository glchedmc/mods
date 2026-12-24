package dev.glchd.mobtycoon.core;

import java.util.Random;

/**
 * One tycoon run: emeralds, workers, pickaxe, block tier, golden emerald events and prestige stars.
 * The solo tycoon is saved; an online sprint is a separate instance that never touches the solo save.
 * Pure Java (no Minecraft classes) so it can be self-tested outside the game.
 */
public final class Tycoon {
	public static final double CRIT_CHANCE = 0.08;
	public static final double CRIT_MULT = 7;
	public static final double GOLDEN_BOOST = 5;
	public static final double GOLDEN_BOOST_SECONDS = 20;
	public static final double GOLDEN_VISIBLE_SECONDS = 9;
	public static final double OFFLINE_CAP_SECONDS = 8 * 3600;
	public static final double OFFLINE_RATE = 0.5;
	public static final double STAR_BONUS = 0.10;
	public static final double PRESTIGE_DIVISOR = 1_000_000;

	public double emeralds;
	public double runEarned;
	public double totalEarned;
	public final int[] workers = new int[WorkerKind.values().length];
	public int pickaxe;
	public int stars;
	public long clicks;
	public long goldenCaught;
	public int prestiges;
	public int buyMode; // 0 = 1x, 1 = 10x, 2 = Max

	// golden emerald event (positions are fractions of the mine canvas)
	public boolean goldenActive;
	public double goldenTimer;
	public double goldenX = 0.5, goldenY = 0.3;
	public double boostLeft;
	private double nextGoldenIn;
	private final Random eventRng;
	private final Random clickRng;

	public Tycoon(long seed) {
		eventRng = new Random(seed);
		clickRng = new Random(seed * 31 + 7);
		scheduleNextGolden();
	}

	// ------------------------------------------------------------------ derived values
	public BlockTier block() {
		return BlockTier.forEarned(runEarned);
	}

	public PickaxeTier pick() {
		return PickaxeTier.byOrdinal(pickaxe);
	}

	public double prestigeMult() {
		return 1 + STAR_BONUS * stars;
	}

	public double boostMult() {
		return boostLeft > 0 ? GOLDEN_BOOST : 1;
	}

	public double globalMult() {
		return prestigeMult() * boostMult();
	}

	/** Emeralds per click before critical hits. */
	public double clickPower() {
		return pick().clickMult * block().clickMult * globalMult();
	}

	/** Emeralds per second from all workers. */
	public double eps() {
		double s = 0;
		for (int i = 0; i < workers.length; i++) {
			s += WorkerKind.values()[i].production(workers[i]);
		}
		return s * globalMult();
	}

	/** Net worth: emeralds in hand plus everything invested in workers and pickaxes (used to rank sprints). */
	public double netWorth() {
		double w = runEarned;
		return w;
	}

	public int totalWorkers() {
		int n = 0;
		for (int w : workers) {
			n += w;
		}
		return n;
	}

	// ------------------------------------------------------------------ actions
	public static final class ClickResult {
		public double gained;
		public boolean crit;
	}

	public ClickResult click() {
		ClickResult r = new ClickResult();
		r.crit = clickRng.nextDouble() < CRIT_CHANCE;
		r.gained = clickPower() * (r.crit ? CRIT_MULT : 1);
		earn(r.gained);
		clicks++;
		return r;
	}

	/** Test hook: click with a forced critical outcome. */
	public double clickForced(boolean crit) {
		double g = clickPower() * (crit ? CRIT_MULT : 1);
		earn(g);
		clicks++;
		return g;
	}

	public void earn(double amount) {
		if (!(amount > 0) || Double.isInfinite(amount)) {
			return;
		}
		emeralds += amount;
		runEarned += amount;
		totalEarned += amount;
	}

	public int buyCount(WorkerKind k) {
		int owned = workers[k.ordinal()];
		return switch (buyMode) {
			case 1 -> 10;
			case 2 -> Math.max(1, k.maxAffordable(owned, emeralds));
			default -> 1;
		};
	}

	public double buyCost(WorkerKind k) {
		return k.costFor(workers[k.ordinal()], buyCount(k));
	}

	public boolean canBuy(WorkerKind k) {
		int n = buyMode == 2 ? k.maxAffordable(workers[k.ordinal()], emeralds) : buyCount(k);
		return n > 0 && buyCost(k) <= emeralds * (1 + 1e-12);
	}

	/** Buys workers according to the buy mode. @return number bought. */
	public int buy(WorkerKind k) {
		int owned = workers[k.ordinal()];
		int n = buyMode == 2 ? k.maxAffordable(owned, emeralds) : buyCount(k);
		if (n <= 0) {
			return 0;
		}
		double cost = k.costFor(owned, n);
		if (cost > emeralds * (1 + 1e-12)) {
			return 0;
		}
		emeralds = Math.max(0, emeralds - cost);
		workers[k.ordinal()] = owned + n;
		return n;
	}

	public boolean canUpgradePickaxe() {
		PickaxeTier n = pick().next();
		return n != null && emeralds >= n.cost;
	}

	public boolean upgradePickaxe() {
		PickaxeTier n = pick().next();
		if (n == null || emeralds < n.cost) {
			return false;
		}
		emeralds -= n.cost;
		pickaxe = n.ordinal();
		return true;
	}

	/** Catches the golden emerald if one is showing: starts the 5x boost. */
	public boolean catchGolden() {
		if (!goldenActive) {
			return false;
		}
		goldenActive = false;
		boostLeft = GOLDEN_BOOST_SECONDS;
		goldenCaught++;
		scheduleNextGolden();
		return true;
	}

	// ------------------------------------------------------------------ prestige
	/** Stars you would have in total after prestiging now. */
	public int starsAfterPrestige() {
		return (int) Math.floor(Math.sqrt(totalEarned / PRESTIGE_DIVISOR));
	}

	public int prestigeGain() {
		return Math.max(0, starsAfterPrestige() - stars);
	}

	public boolean canPrestige() {
		return prestigeGain() >= 1;
	}

	/** Beacon Prestige: resets the run, keeps stars (and all-time totals). @return stars gained. */
	public int prestige() {
		int gain = prestigeGain();
		if (gain < 1) {
			return 0;
		}
		stars += gain;
		prestiges++;
		emeralds = 0;
		runEarned = 0;
		java.util.Arrays.fill(workers, 0);
		pickaxe = 0;
		boostLeft = 0;
		goldenActive = false;
		scheduleNextGolden();
		return gain;
	}

	// ------------------------------------------------------------------ time
	private void scheduleNextGolden() {
		nextGoldenIn = 35 + eventRng.nextDouble() * 55;
	}

	public static final int EV_GOLDEN_SPAWN = 1;
	public static final int EV_GOLDEN_MISS = 2;
	public static final int EV_BOOST_END = 4;
	public static final int EV_BLOCK_UP = 8;

	/** Advances production and events by {@code dt} seconds. @return event flags. */
	public int tick(double dt) {
		if (!(dt > 0)) {
			return 0;
		}
		dt = Math.min(dt, 5);
		int ev = 0;
		BlockTier before = block();
		earn(eps() * dt);
		if (block() != before) {
			ev |= EV_BLOCK_UP;
		}
		if (boostLeft > 0) {
			boostLeft -= dt;
			if (boostLeft <= 0) {
				boostLeft = 0;
				ev |= EV_BOOST_END;
			}
		}
		if (goldenActive) {
			goldenTimer -= dt;
			if (goldenTimer <= 0) {
				goldenActive = false;
				ev |= EV_GOLDEN_MISS;
				scheduleNextGolden();
			}
		} else {
			nextGoldenIn -= dt;
			if (nextGoldenIn <= 0) {
				goldenActive = true;
				goldenTimer = GOLDEN_VISIBLE_SECONDS;
				goldenX = 0.12 + eventRng.nextDouble() * 0.76;
				goldenY = 0.12 + eventRng.nextDouble() * 0.7;
				ev |= EV_GOLDEN_SPAWN;
			}
		}
		return ev;
	}

	public double nextGoldenIn() {
		return nextGoldenIn;
	}

	/** Offline earnings for being away {@code seconds}: 50% of production, capped at 8 hours. */
	public double offlineEarnings(double seconds) {
		if (!(seconds > 60)) {
			return 0;
		}
		double s = Math.min(seconds, OFFLINE_CAP_SECONDS);
		double rate = 0;
		for (int i = 0; i < workers.length; i++) {
			rate += WorkerKind.values()[i].production(workers[i]);
		}
		return rate * prestigeMult() * OFFLINE_RATE * s;
	}

	public Tycoon copy() {
		Tycoon t = new Tycoon(1);
		t.copyFrom(this);
		return t;
	}

	public void copyFrom(Tycoon o) {
		emeralds = o.emeralds;
		runEarned = o.runEarned;
		totalEarned = o.totalEarned;
		System.arraycopy(o.workers, 0, workers, 0, workers.length);
		pickaxe = o.pickaxe;
		stars = o.stars;
		clicks = o.clicks;
		goldenCaught = o.goldenCaught;
		prestiges = o.prestiges;
		buyMode = o.buyMode;
	}

	public void resetRun() {
		Tycoon fresh = new Tycoon(1);
		int keepStars = 0;
		copyFrom(fresh);
		stars = keepStars;
	}

	public void sanitize() {
		emeralds = ok(emeralds);
		runEarned = Math.max(ok(runEarned), 0);
		totalEarned = Math.max(ok(totalEarned), runEarned);
		for (int i = 0; i < workers.length; i++) {
			workers[i] = Math.max(0, Math.min(1_000_000, workers[i]));
		}
		pickaxe = Math.max(0, Math.min(PickaxeTier.values().length - 1, pickaxe));
		stars = Math.max(0, stars);
		buyMode = Math.max(0, Math.min(2, buyMode));
		clicks = Math.max(0, clicks);
	}

	private static double ok(double d) {
		return Double.isFinite(d) && d > 0 ? d : 0;
	}
}
