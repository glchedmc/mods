package dev.glchd.mobtycoon.core;

/** The 8 mob workers you can hire. Each owned worker produces emeralds per second; each level raises the cost. */
public enum WorkerKind {
	ALLAY("Allay", "Collects loose gems", 15, 0.1, 1.07),
	VILLAGER("Villager", "Trades for emeralds", 100, 1, 1.09),
	SNOW_GOLEM("Snow Golem", "Packs snowy ore", 1_100, 8, 1.10),
	BEE("Bee", "Pollinates crystal flowers", 12_000, 47, 1.11),
	FOX("Fox", "Digs up buried loot", 130_000, 260, 1.12),
	IRON_GOLEM("Iron Golem", "Smashes ore boulders", 1_400_000, 1_400, 1.13),
	BLAZE("Blaze", "Smelts ancient debris", 20_000_000, 7_800, 1.14),
	WARDEN("Warden", "Rips up deep dark veins", 330_000_000, 44_000, 1.15);

	public static final int[] MILESTONES = {10, 25, 50};

	public final String label;
	public final String desc;
	public final double baseCost;
	public final double baseRate;
	public final double growth;

	WorkerKind(String label, String desc, double baseCost, double baseRate, double growth) {
		this.label = label;
		this.desc = desc;
		this.baseCost = baseCost;
		this.baseRate = baseRate;
		this.growth = growth;
	}

	public static WorkerKind byOrdinal(int i) {
		WorkerKind[] v = values();
		return v[Math.max(0, Math.min(v.length - 1, i))];
	}

	/** Cost of the next worker when you already own {@code owned}. */
	public double cost(int owned) {
		return baseCost * Math.pow(growth, Math.max(0, owned));
	}

	/** Total cost of buying {@code n} workers when you already own {@code owned}. */
	public double costFor(int owned, int n) {
		if (n <= 0) {
			return 0;
		}
		return cost(owned) * (Math.pow(growth, n) - 1) / (growth - 1);
	}

	/** Largest number of workers purchasable with {@code emeralds} when you already own {@code owned}. */
	public int maxAffordable(int owned, double emeralds) {
		double first = cost(owned);
		if (!(emeralds >= first)) {
			return 0;
		}
		double n = Math.log(emeralds * (growth - 1) / first + 1) / Math.log(growth);
		int k = (int) Math.floor(n + 1e-9);
		k = Math.max(0, Math.min(k, 100_000));
		while (k > 0 && costFor(owned, k) > emeralds * (1 + 1e-12)) {
			k--;
		}
		while (costFor(owned, k + 1) <= emeralds * (1 + 1e-12) && k < 100_000) {
			k++;
		}
		return k;
	}

	/** Milestone multiplier for a worker owned {@code owned} times: x2 at 10, x2 again at 25 and at 50. */
	public static double milestoneMult(int owned) {
		double m = 1;
		for (int t : MILESTONES) {
			if (owned >= t) {
				m *= 2;
			}
		}
		return m;
	}

	/** Next milestone level above {@code owned}, or -1 if all reached. */
	public static int nextMilestone(int owned) {
		for (int t : MILESTONES) {
			if (owned < t) {
				return t;
			}
		}
		return -1;
	}

	/** Production per second of {@code owned} workers of this kind (before global multipliers). */
	public double production(int owned) {
		return baseRate * owned * milestoneMult(owned);
	}
}
