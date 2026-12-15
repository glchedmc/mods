package dev.glchd.obscontrol;

/** Moments that can save the OBS replay buffer by themselves. Each has its own toggle in the menu. */
public enum ClipEvent {
	DEATH("death", "Death", "Clip when you die. The delay lets the clip include the death screen."),
	TOTEM("totem", "Totem pop", "Clip when a Totem of Undying saves you."),
	ADVANCEMENT("advancement", "Advancement or challenge", "Clip when you earn an advancement or challenge (the toast that pops up in the corner)."),
	PLAYER_KILL("player_kill", "Player kill", "Clip when you kill another player: they die near you right after you attack, or the server's death message names you as the killer."),
	BOSS_KILL("boss_kill", "Boss kill (Wither / Ender Dragon)", "Clip when a Wither or Ender Dragon near you dies."),
	LOW_HEALTH("low_health", "Close call (low health, survived)", "Clip when you drop to low health and are still alive 3 seconds later. The health limit is set below."),
	RARE_ITEM("rare_item", "Rare item pickup", "Clip when you pick up netherite, an elytra, a totem or an enchanted golden apple. Moving items in menus does not count."),
	NEAR_MISS("near_miss", "Near-miss fall", "Clip when you survive a 10+ block fall with 3 hearts or less, or clutch a 20+ block fall without real damage.");

	public final String id;
	public final String label;
	public final String tip;

	ClipEvent(String id, String label, String tip) {
		this.id = id;
		this.label = label;
		this.tip = tip;
	}
}
