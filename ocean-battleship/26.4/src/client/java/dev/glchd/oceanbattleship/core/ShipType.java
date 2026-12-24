package dev.glchd.oceanbattleship.core;

/** The Minecraft-themed wooden fleet: five ships. */
public enum ShipType {
	GALLEON("Galleon", 5),
	CARAVEL("Caravel", 4),
	BRIGANTINE("Brigantine", 3),
	SLOOP("Sloop", 3),
	OAK_RAFT("Oak Raft", 2);

	public final String label;
	public final int length;

	ShipType(String label, int length) {
		this.label = label;
		this.length = length;
	}

	public static final int TOTAL_SEGMENTS = 5 + 4 + 3 + 3 + 2;
}
