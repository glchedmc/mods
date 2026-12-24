package dev.glchd.mobtowerdefense.core;

/** Versus mode: mobs you can buy with Emeralds and send onto your opponent's path. */
public enum RushKind {
	SPIDER_SWARM("Spider Swarm", EnemyKind.SPIDER, 5, 30, 1f),
	CREEPER("Creeper", EnemyKind.CREEPER, 2, 35, 1f),
	RAVAGER("Ravager", EnemyKind.RAVAGER, 1, 80, 1f);

	public final String label;
	public final EnemyKind enemy;
	public final int count;
	public final int cost;
	/** Rush mobs are a bit tougher than normal ones. */
	public final float hpMult;

	RushKind(String label, EnemyKind enemy, int count, int cost, float hpMult) {
		this.label = label;
		this.enemy = enemy;
		this.count = count;
		this.cost = cost;
		this.hpMult = hpMult;
	}

	public static RushKind byOrdinal(int i) {
		RushKind[] v = values();
		return i >= 0 && i < v.length ? v[i] : SPIDER_SWARM;
	}
}
