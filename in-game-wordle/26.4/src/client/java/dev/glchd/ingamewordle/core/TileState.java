package dev.glchd.ingamewordle.core;

public enum TileState {
	EMPTY(0),
	TYPING(1),
	ABSENT(2),
	PRESENT(3),
	CORRECT(4);

	public final int priority;

	TileState(int priority) {
		this.priority = priority;
	}

	public static TileState stronger(TileState a, TileState b) {
		if (a == null) return b;
		if (b == null) return a;
		return b.priority > a.priority ? b : a;
	}
}
