package dev.glchd.oceanbattleship.core;

/** AI difficulty levels. */
public enum Difficulty {
	EASY("Easy"),
	MEDIUM("Medium"),
	HARD("Hard");

	public final String label;

	Difficulty(String label) {
		this.label = label;
	}

	public static Difficulty fromString(String s) {
		if (s != null) {
			for (Difficulty d : values()) {
				if (d.name().equalsIgnoreCase(s.trim()) || d.label.equalsIgnoreCase(s.trim())) {
					return d;
				}
			}
		}
		return MEDIUM;
	}

	public Difficulty next() {
		return values()[(ordinal() + 1) % values().length];
	}
}
