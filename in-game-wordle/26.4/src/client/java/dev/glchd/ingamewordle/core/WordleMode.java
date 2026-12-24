package dev.glchd.ingamewordle.core;

public enum WordleMode {
	DAILY("Daily", "daily"),
	UNLIMITED("Unlimited", "unlimited"),
	MINECRAFT("Minecraft", "minecraft");

	public final String label;
	public final String id;

	WordleMode(String label, String id) {
		this.label = label;
		this.id = id;
	}

	public static WordleMode fromString(String s) {
		if (s == null) return DAILY;
		for (WordleMode m : values()) {
			if (m.name().equalsIgnoreCase(s) || m.id.equalsIgnoreCase(s) || m.label.equalsIgnoreCase(s)) {
				return m;
			}
		}
		return DAILY;
	}
}
