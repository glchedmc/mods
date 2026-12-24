package dev.glchd.mobtycoon.core;

/** The mineable centrepiece block: unlocks as your run's lifetime earnings grow. */
public enum BlockTier {
	WOOD("Oak Log", 0, 1.0),
	STONE("Stone", 100, 1.25),
	IRON("Iron Ore", 2_500, 1.6),
	GOLD("Gold Ore", 50_000, 2.2),
	DIAMOND("Diamond Ore", 1_000_000, 3.2),
	EMERALD("Emerald Ore", 25_000_000, 5.0),
	NETHERITE("Ancient Debris", 750_000_000, 8.0),
	BEACON("Beacon", 25_000_000_000d, 14.0);

	public final String label;
	public final double unlockAt;
	public final double clickMult;

	BlockTier(String label, double unlockAt, double clickMult) {
		this.label = label;
		this.unlockAt = unlockAt;
		this.clickMult = clickMult;
	}

	public static BlockTier byOrdinal(int i) {
		BlockTier[] v = values();
		return v[Math.max(0, Math.min(v.length - 1, i))];
	}

	/** Highest tier unlocked by {@code runEarned} lifetime emeralds this run. */
	public static BlockTier forEarned(double runEarned) {
		BlockTier best = WOOD;
		for (BlockTier b : values()) {
			if (runEarned >= b.unlockAt) {
				best = b;
			}
		}
		return best;
	}

	public BlockTier next() {
		return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
	}
}
