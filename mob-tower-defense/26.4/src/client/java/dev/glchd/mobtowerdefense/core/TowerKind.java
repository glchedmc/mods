package dev.glchd.mobtowerdefense.core;

/** The 5 defender towers. All distances are in map tiles, times in seconds. */
public enum TowerKind {
	SNOW_GOLEM("Snow Golem", "Cheap & fast snowballs that slow enemies", 40, 8, 2.4f, 0.55f, 0, 0.5f, 2.5f, 0, 0f, 0xFFE6F6FF),
	SKELETON_ARCHER("Skeleton Archer", "Long-range arrows, crisp single-target DPS", 70, 22, 4.0f, 0.9f, 0, 1f, 0f, 0, 0f, 0xFFD8D8D8),
	IRON_GOLEM("Iron Golem", "Close-range AoE slam with knockback", 100, 30, 1.5f, 1.5f, 1.1f, 1f, 0f, 0, 0.45f, 0xFFC8C0B0),
	BLAZE("Blaze", "Medium-range fireballs that set enemies on fire", 120, 16, 3.0f, 1.1f, 0, 1f, 0f, 6f, 0f, 0xFFFFB030),
	EVOKER("Evoker", "Expensive, high-damage fang burst", 200, 60, 3.2f, 2.4f, 0.9f, 1f, 0f, 0, 0f, 0xFF9A8AB0);

	public final String label;
	public final String desc;
	public final int cost;
	public final float damage;
	public final float range;
	public final float cooldown;
	/** Splash radius in tiles (0 = single target). */
	public final float aoe;
	/** Speed multiplier while slowed (1 = no slow). */
	public final float slowFactor;
	public final float slowSeconds;
	/** Burn damage per second for 3 seconds (0 = none). */
	public final float burnDps;
	/** Knockback in tiles along the path (0 = none). */
	public final float knockback;
	public final int color;

	TowerKind(String label, String desc, int cost, float damage, float range, float cooldown, float aoe, float slowFactor,
			float slowSeconds, float burnDps, float knockback, int color) {
		this.label = label;
		this.desc = desc;
		this.cost = cost;
		this.damage = damage;
		this.range = range;
		this.cooldown = cooldown;
		this.aoe = aoe;
		this.slowFactor = slowFactor;
		this.slowSeconds = slowSeconds;
		this.burnDps = burnDps;
		this.knockback = knockback;
		this.color = color;
	}

	public static float damageMult(int level) {
		return level >= 3 ? 2.5f : level == 2 ? 1.6f : 1f;
	}

	public static float rangeMult(int level) {
		return level >= 3 ? 1.3f : level == 2 ? 1.15f : 1f;
	}

	public float damageAt(int level) {
		return damage * damageMult(level);
	}

	public float rangeAt(int level) {
		return range * rangeMult(level);
	}

	/** Emeralds to go from {@code level} to {@code level + 1}; -1 at max level. */
	public int upgradeCost(int level) {
		if (level >= 3) {
			return -1;
		}
		return Math.round(cost * (level == 1 ? 0.8f : 1.3f));
	}

	public static TowerKind byOrdinal(int i) {
		TowerKind[] v = values();
		return i >= 0 && i < v.length ? v[i] : SNOW_GOLEM;
	}
}
