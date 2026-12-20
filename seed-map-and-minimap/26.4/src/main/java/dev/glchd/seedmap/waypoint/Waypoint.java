package dev.glchd.seedmap.waypoint;

/** A named point in a dimension. Colour is 0xRRGGBB. */
public final class Waypoint {
	public String name;
	public int x;
	public int y;
	public int z;
	public int color;
	public String dimension;
	public boolean visible = true;
	public boolean death;
	public long created;

	public Waypoint() {
	}

	public Waypoint(String name, int x, int y, int z, int color, String dimension) {
		this.name = name;
		this.x = x;
		this.y = y;
		this.z = z;
		this.color = color;
		this.dimension = dimension;
		this.created = System.currentTimeMillis();
	}

	public String initial() {
		if (death) {
			return "\u2620";
		}
		return name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
	}

	/** Palette used for new waypoints and the colour picker. */
	public static final int[] PALETTE = {
		0xF44336, 0xFF9800, 0xFFEB3B, 0x8BC34A, 0x4CAF50, 0x00BCD4, 0x2196F3, 0x3F51B5, 0x9C27B0, 0xE91E63, 0xFFFFFF, 0x9E9E9E
	};
}
