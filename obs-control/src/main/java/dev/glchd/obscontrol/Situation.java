package dev.glchd.obscontrol;

/** Game situations that scene rules can react to. The id is the key in config/obs-control.json "sceneRules". */
public enum Situation {
	WORLD("world", "In a world"),
	MENU("menu", "Main menu"),
	PAUSED("paused", "Paused"),
	INVENTORY("inventory", "Inventory open"),
	DEAD("dead", "Dead"),
	NETHER("nether", "Nether"),
	END("end", "End");

	public final String id;
	public final String label;

	Situation(String id, String label) {
		this.id = id;
		this.label = label;
	}
}
