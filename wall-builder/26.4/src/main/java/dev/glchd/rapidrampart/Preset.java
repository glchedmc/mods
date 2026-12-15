package dev.glchd.rapidrampart;

public final class Preset {
	public static final int WALL = 0, LINE = 1, BRIDGE = 2, FLOOR = 3, PILLAR = 4, BOX = 5, STAIRS = 6, PANIC = 7;
	public static final String[] SHAPE_NAMES = {"Wall", "Line", "Bridge", "Floor", "Pillar", "Box", "Stairs", "Box Around Me"};

	public String name = "Custom";
	public int shape = WALL;
	/** Wall/Box/Pillar: blocks tall (0 = up to point B). Floor: layers. */
	public int height = 3;
	/** Wall/Line/Bridge/Stairs: width across. Pillar: column width. */
	public int thickness = 1;
	/** Floor and Box: outline only. */
	public boolean hollow = false;
	/** Box: also build the floor. */
	public boolean floor = false;
	/** Box: also build the roof. */
	public boolean roof = true;
	public boolean builtin = false;

	public Preset() {
	}

	public Preset(String name, int shape, int height, int thickness, boolean hollow, boolean floor, boolean roof) {
		this.name = name;
		this.shape = shape;
		this.height = height;
		this.thickness = thickness;
		this.hollow = hollow;
		this.floor = floor;
		this.roof = roof;
		this.builtin = true;
	}

	public Preset copy() {
		Preset p = new Preset();
		p.name = name;
		p.shape = shape;
		p.height = height;
		p.thickness = thickness;
		p.hollow = hollow;
		p.floor = floor;
		p.roof = roof;
		p.builtin = false;
		return p;
	}

	/** Builds on the first click, no point B needed. */
	public boolean oneClick() {
		return shape == PANIC || (shape == PILLAR && height > 0);
	}

	public String shapeName() {
		return SHAPE_NAMES[Math.max(0, Math.min(SHAPE_NAMES.length - 1, shape))];
	}

	public void sanitize() {
		if (name == null || name.isBlank()) {
			name = "Custom";
		}
		shape = Math.max(0, Math.min(SHAPE_NAMES.length - 1, shape));
		height = Math.max(0, Math.min(64, height));
		thickness = Math.max(1, Math.min(7, thickness));
	}
}
