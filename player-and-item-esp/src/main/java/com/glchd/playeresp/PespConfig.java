package com.glchd.playeresp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.glchd.playeresp.PlayerEspClient.Target;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

/** Player and Item ESP settings, saved to config/player-and-item-esp.json (they used to reset on every restart). */
public final class PespConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PespConfig INSTANCE = new PespConfig();

	public enum HudCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	public boolean enabled = true;
	public double radius = 64.0;
	/** Range limits players and mobs too (by default it only limits dropped items, like before). */
	public boolean rangeLimitsEntities = false;

	// targets
	public boolean players = true;
	public boolean items = true;
	/**
	 * Mob types that get a box, label and (optional) tracer, as entity ids ("minecraft:zombie"). Null until first load;
	 * then filled from the old hostile / passive / neutral switches (1.2.x and older) or the defaults (every hostile mob).
	 */
	public List<String> mobs = null;
	/** Also highlight any mob that is targeting you, even if its type is not picked (the original mod did this). */
	public boolean mobsTargetingMe = false;
	/** Fast lookup built from {@link #mobs}. */
	private transient Set<EntityType<?>> mobSet = Collections.newSetFromMap(new IdentityHashMap<>());
	private transient boolean mobsResolved;
	/** Old hostile / passive / neutral switches to migrate (null = use the defaults: hostile only). */
	private transient boolean[] pendingGroups;

	// colours (RGB)
	public int playerColor = 0x00FFFF;
	public int hostileColor = 0xFF5555;
	public int passiveColor = 0x55FF55;
	public int neutralColor = 0xFFFF55;
	public int itemColor = 0xFFD24A;

	// players & mobs
	public float playerBoxWidth = 2.0f;
	public float mobBoxWidth = 1.5f;
	public boolean playerTracers = true;
	public int tracerColor = 0x55FF55;
	public float tracerWidth = 1.5f;
	public boolean mobTracers = false;

	// labels (name / health / distance above each target, drawn on the HUD so they show through walls)
	public boolean playerLabels = true;
	public boolean mobLabels = true;
	public boolean itemLabels = true;
	/** Label size multiplier (1 = normal GUI text size up close; labels shrink a little with distance). */
	public float labelScale = 1.0f;
	/** Most labels drawn at once (nearest first). */
	public int maxLabels = 60;

	// tag stacking: one tag for a pile of the same mob or item, e.g. "Zombie x12"
	/** Merge labels of the same type when they sit in the same spot (on by default). */
	public boolean tagStacking = true;
	/** Same-type entities within this many blocks share one tag. */
	public float clusterDistance = 3.0f;
	/** Also merge same-type tags when their on-screen labels would overlap. */
	public boolean clusterByOverlap = true;
	/** A cluster needs at least this many entities to merge into one tag. */
	public int minStackCount = 2;
	/** Use the full name in the count ("Zombie x12") instead of just "x12". */
	public boolean stackFullName = true;
	/** Merge dropped stacks of the same item: "Diamond x5 (3 stacks)". */
	public boolean stackItems = true;
	/** Merge player name tags (off by default, so names stay separate). */
	public boolean stackPlayers = false;
	/** Draw one box around a stacked group and one tracer to its center. */
	public boolean stackCountOnBox = false;

	// items
	public boolean itemTracers = false;
	public boolean itemRareOnly = false;
	public boolean itemColorByRarity = true;
	/** Comma-separated filter: item id or display name substrings. Empty = all items. */
	public String itemFilter = "";
	public int maxItemsDrawn = 150;

	/** Bumped when a release needs to reset settings in old config files. 3 = 1.2.2 (labels forced on once), 4 = 1.3.0 (per-mob picks). */
	public static final int CURRENT_VERSION = 4;
	public int configVersion = CURRENT_VERSION;

	// HUD
	public boolean hud = true;
	public boolean hudCounts = true;
	public boolean hudKeys = true;
	public HudCorner hudCorner = HudCorner.TOP_LEFT;
	public float hudOpacity = 0.85f;

	public static PespConfig get() {
		return INSTANCE;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("player-and-item-esp.json");
	}

	public static void load() {
		Path f = file();
		if (Files.isRegularFile(f)) {
			try {
				String json = Files.readString(f);
				PespConfig c = GSON.fromJson(json, PespConfig.class);
				if (c != null) {
					// Gson keeps the field default when a key is missing, so read the saved version from the JSON itself.
					int saved = 0;
					com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(json);
					if (root.isJsonObject() && root.getAsJsonObject().has("configVersion")) {
						saved = root.getAsJsonObject().get("configVersion").getAsInt();
					}
					if (c.mobs == null && root.isJsonObject()) {
						// 1.2.x and older picked mobs by group: turn every mob of each group that was on into a pick.
						JsonObject o = root.getAsJsonObject();
						c.pendingGroups = new boolean[]{flag(o, "hostile", true), flag(o, "passive", false), flag(o, "neutral", false)};
					}
					if (saved < 3) {
						// 1.2.2 adds player / mob labels and redraws item labels: start with all of them on, even if an
						// older file had item labels switched off.
						c.playerLabels = true;
						c.mobLabels = true;
						c.itemLabels = true;
						c.labelScale = 1.0f;
					}
					c.configVersion = CURRENT_VERSION;
					INSTANCE = c;
				}
			} catch (Exception e) {
				System.out.println("[Player and Item ESP] Could not read " + f + ", using defaults: " + e);
			}
		}
		PespConfig c = INSTANCE;
		if (c.mobs != null) {
			c.mobs.removeIf(java.util.Objects::isNull);
		}
		// The mob list itself is resolved on first use (see ensureMobs): it needs item data that isn't ready this early.
		if (c.itemFilter == null) {
			c.itemFilter = "";
		}
		if (c.hudCorner == null) {
			c.hudCorner = HudCorner.TOP_LEFT;
		}
		c.radius = Math.max(8, Math.min(256, c.radius));
		c.maxItemsDrawn = Math.max(10, Math.min(500, c.maxItemsDrawn));
		c.playerBoxWidth = Math.max(0.5f, Math.min(6f, c.playerBoxWidth));
		c.mobBoxWidth = Math.max(0.5f, Math.min(6f, c.mobBoxWidth));
		c.tracerWidth = Math.max(0.5f, Math.min(5f, c.tracerWidth));
		c.labelScale = Math.max(0.5f, Math.min(1.5f, c.labelScale));
		c.maxLabels = Math.max(5, Math.min(200, c.maxLabels));
		c.clusterDistance = Math.max(0.5f, Math.min(16f, c.clusterDistance));
		c.minStackCount = Math.max(2, Math.min(20, c.minStackCount));
		c.hudOpacity = Math.max(0f, Math.min(1f, c.hudOpacity));
		save();
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(INSTANCE));
		} catch (Exception e) {
			System.out.println("[Player and Item ESP] Could not save config: " + e);
		}
	}

	private static boolean flag(JsonObject o, String key, boolean def) {
		try {
			return o.has(key) ? o.get(key).getAsBoolean() : def;
		} catch (Exception e) {
			return def;
		}
	}

	/** Ids of every mob type in the groups that are on. */
	private static List<String> groupPicks(boolean hostile, boolean passive, boolean neutral) {
		List<String> out = new ArrayList<>();
		for (MobTypes.Entry e : MobTypes.all()) {
			boolean on = switch (e.group()) {
				case HOSTILE -> hostile;
				case PASSIVE -> passive;
				case NEUTRAL -> neutral;
				default -> false;
			};
			if (on) out.add(e.id());
		}
		return out;
	}

	/** Fills {@link #mobs} on first use (migrating the old group switches) and builds the lookup set. */
	private void ensureMobs() {
		if (mobsResolved) return;
		mobsResolved = true;
		if (mobs == null) {
			boolean[] g = pendingGroups != null ? pendingGroups : new boolean[]{true, false, false};
			mobs = groupPicks(g[0], g[1], g[2]);
			pendingGroups = null;
			rebuildMobSet();
			save();
		} else {
			rebuildMobSet();
		}
	}

	public void rebuildMobSet() {
		mobSet.clear();
		for (String id : mobs) {
			net.minecraft.resources.Identifier rl = net.minecraft.resources.Identifier.tryParse(id);
			if (rl != null) {
				BuiltInRegistries.ENTITY_TYPE.getOptional(rl).ifPresent(mobSet::add);
			}
		}
	}

	/** Is this mob type picked? */
	public boolean mobOn(EntityType<?> type) {
		ensureMobs();
		return mobSet.contains(type);
	}

	public void setMob(MobTypes.Entry e, boolean v) {
		ensureMobs();
		if (v) {
			if (mobSet.add(e.type())) mobs.add(e.id());
		} else {
			mobSet.remove(e.type());
			mobs.removeIf(e.id()::equals);
		}
	}

	/** Picks exactly the given group (or all / none): ALL = null with all=true. */
	public void pickOnly(@org.jspecify.annotations.Nullable Target group, boolean all) {
		for (MobTypes.Entry e : MobTypes.all()) {
			setMob(e, all || e.group() == group);
		}
	}

	/** How many types of a group are picked, and how many exist: {picked, total}. */
	public int[] groupCount(Target group) {
		ensureMobs();
		int[] out = new int[2];
		for (MobTypes.Entry e : MobTypes.all()) {
			if (group == null || e.group() == group) {
				out[1]++;
				if (mobSet.contains(e.type())) out[0]++;
			}
		}
		return out;
	}

	/** Players / items: their own switch. Mob groups: on when any mob of that group is picked. */
	public boolean on(Target t) {
		return switch (t) {
			case PLAYERS -> players;
			case ITEMS -> items;
			default -> groupCount(t)[0] > 0;
		};
	}

	/** Players / items: their own switch. Mob groups: pick or unpick every mob of that group. */
	public void set(Target t, boolean v) {
		switch (t) {
			case PLAYERS -> players = v;
			case ITEMS -> items = v;
			default -> {
				for (MobTypes.Entry e : MobTypes.all()) {
					if (e.group() == t) setMob(e, v);
				}
			}
		}
	}

	public int color(PlayerEspClient.Target t) {
		return switch (t) {
			case PLAYERS -> playerColor;
			case HOSTILE -> hostileColor;
			case PASSIVE -> passiveColor;
			case NEUTRAL -> neutralColor;
			case ITEMS -> itemColor;
		} & 0xFFFFFF;
	}

	public void setColor(PlayerEspClient.Target t, int rgb) {
		rgb &= 0xFFFFFF;
		switch (t) {
			case PLAYERS -> playerColor = rgb;
			case HOSTILE -> hostileColor = rgb;
			case PASSIVE -> passiveColor = rgb;
			case NEUTRAL -> neutralColor = rgb;
			case ITEMS -> itemColor = rgb;
		}
	}
}
