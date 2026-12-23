package dev.glchd.chess.client;

/** Minecraft block board themes. */
public enum BoardTheme {
	OAK("Oak & Dark Oak", 0xFFB8945F, 0xFF5C3F22, Style.PLANKS),
	QUARTZ("Quartz & Deepslate", 0xFFE6E0D6, 0xFF4A4A52, Style.STONE),
	BIRCH("Birch & Spruce", 0xFFD8C88E, 0xFF725233, Style.PLANKS),
	PRISMARINE("Prismarine & Blackstone", 0xFF5FA898, 0xFF2D2732, Style.STONE);

	public enum Style {
		PLANKS, STONE
	}

	public final String label;
	public final int light;
	public final int dark;
	public final Style style;

	BoardTheme(String label, int light, int dark, Style style) {
		this.label = label;
		this.light = light;
		this.dark = dark;
		this.style = style;
	}
}
