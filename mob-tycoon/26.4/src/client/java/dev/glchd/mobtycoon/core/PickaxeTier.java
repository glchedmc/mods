package dev.glchd.mobtycoon.core;

/** Pickaxe upgrades: each tier multiplies emeralds per click. */
public enum PickaxeTier {
	HAND("Bare Hands", 0, 1),
	WOOD("Wooden Pickaxe", 25, 2),
	STONE("Stone Pickaxe", 250, 4),
	IRON("Iron Pickaxe", 3_000, 8),
	GOLD("Golden Pickaxe", 40_000, 18),
	DIAMOND("Diamond Pickaxe", 600_000, 45),
	NETHERITE("Netherite Pickaxe", 12_000_000, 120);

	public final String label;
	public final double cost;
	public final double clickMult;

	PickaxeTier(String label, double cost, double clickMult) {
		this.label = label;
		this.cost = cost;
		this.clickMult = clickMult;
	}

	public static PickaxeTier byOrdinal(int i) {
		PickaxeTier[] v = values();
		return v[Math.max(0, Math.min(v.length - 1, i))];
	}

	public PickaxeTier next() {
		return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
	}
}
