package dev.glchd.mobtowerdefense.core;

/** The 9 enemy mob types that march along the path. Speed is tiles per second. */
public enum EnemyKind {
	ZOMBIE("Zombie", 45, 1.0f, 6, 1, 0f, 0xFF4C8C3F),
	HUSK("Husk", 70, 0.9f, 7, 1, 0f, 0xFFB8A070),
	SPIDER("Spider", 32, 1.8f, 6, 1, 0f, 0xFF3A2A2A),
	SKELETON("Skeleton", 50, 1.15f, 7, 1, 0f, 0xFFD0D0D0),
	CREEPER("Creeper", 55, 1.55f, 9, 3, 0f, 0xFF40C040),
	PILLAGER("Pillager", 100, 1.0f, 11, 2, 0f, 0xFF707888),
	WITCH("Witch", 110, 0.85f, 14, 2, 6f, 0xFF6A3A8A),
	RAVAGER("Ravager", 520, 0.65f, 45, 5, 0f, 0xFF5A5048),
	WARDEN("Warden", 1800, 0.5f, 150, 10, 0f, 0xFF103848);

	public final String label;
	public final float hp;
	/** Tiles per second. */
	public final float speed;
	public final int reward;
	/** Lives lost when this enemy reaches the end. */
	public final int leak;
	/** Health regenerated per second (Witch). */
	public final float regen;
	public final int color;

	EnemyKind(String label, float hp, float speed, int reward, int leak, float regen, int color) {
		this.label = label;
		this.hp = hp;
		this.speed = speed;
		this.reward = reward;
		this.leak = leak;
		this.regen = regen;
		this.color = color;
	}

	public boolean boss() {
		return this == RAVAGER || this == WARDEN;
	}

	public static EnemyKind byOrdinal(int i) {
		EnemyKind[] v = values();
		return i >= 0 && i < v.length ? v[i] : ZOMBIE;
	}
}
