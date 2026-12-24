package dev.glchd.items3d.selftest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.glchd.items3d.core.FallingTracker;
import dev.glchd.items3d.core.Items3dConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Plain-Java self-test: generated 3D models, texture references, config, categories and thickness maths. */
public final class SelfTest {
	static int pass = 0, fail = 0;
	static int models_normal = 0, models_variants = 0;

	static void check(boolean ok, String what) {
		if (ok) pass++;
		else { fail++; System.out.println("FAIL: " + what); }
	}

	static final Set<String> DISPLAY_KEYS = Set.of("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand",
		"firstperson_lefthand", "ground", "fixed", "gui", "head");
	static final Set<String> DIRS = Set.of("north", "south", "east", "west", "up", "down");

	public static void main(String[] args) throws Exception {
		Path res = Path.of(args[0]);
		Path vanillaJar = Path.of(args[1]);
		Set<String> vanillaEntries = new HashSet<>();
		try (ZipFile z = new ZipFile(vanillaJar.toFile())) {
			var en = z.entries();
			while (en.hasMoreElements()) vanillaEntries.add(en.nextElement().getName());
		}

		// atlas aliases
		JsonObject atlas = JsonParser.parseString(Files.readString(res.resolve("assets/minecraft/atlases/items.json"))).getAsJsonObject();
		Map<String, String> alias = new HashMap<>();
		for (JsonElement e : atlas.getAsJsonArray("sources")) {
			JsonObject s = e.getAsJsonObject();
			check("minecraft:single".equals(s.get("type").getAsString()), "atlas source is single");
			String sprite = s.get("sprite").getAsString();
			String resource = s.get("resource").getAsString();
			check(sprite.startsWith("items3d:"), "alias " + sprite + " lives in the items3d namespace");
			check(!alias.containsKey(sprite), "alias " + sprite + " unique");
			alias.put(sprite, resource);
			String rp = resource.substring("minecraft:".length());
			check(vanillaEntries.contains("assets/minecraft/textures/" + rp + ".png"), "vanilla texture exists: " + resource);
		}
		check(alias.size() > 20, "atlas has aliases (" + alias.size() + ")");
		JsonObject aliasFile = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/texture_aliases.json"))).getAsJsonObject();
		check(aliasFile.size() == alias.size(), "alias manifest matches atlas");

		// index
		JsonObject index = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/models_index.json"))).getAsJsonObject().getAsJsonObject("models");
		JsonObject rootIndex = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/models_index.json"))).getAsJsonObject();
		JsonObject variants = rootIndex.has("variants") ? rootIndex.getAsJsonObject("variants") : new JsonObject();
		Map<String, String> variantFiles = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : variants.entrySet()) {
			String item = e.getKey();
			JsonObject o = e.getValue().getAsJsonObject();
			check(vanillaEntries.contains("assets/minecraft/items/" + item + ".json"), "falling variant item exists: " + item);
			String model = o.get("model").getAsString();
			check(model.equals("items3d:item/" + item + "_falling"), item + " falling variant model id");
			check(Files.exists(res.resolve("assets/items3d/models/item/" + item + "_falling.json")), "falling variant model file exists: " + item);
			variantFiles.put(item + "_falling", item);
			JsonObject pseudo = new JsonObject();
			pseudo.addProperty("model", model);
			pseudo.addProperty("category", o.get("category").getAsString());
			index.add(item + "_falling", pseudo);
		}
		check(variants.size() >= 15, "falling variants present (" + variants.size() + ")");
		for (String r : new String[] {"chest", "trapped_chest", "ender_chest", "copper_chest", "oak_chest_boat", "poplar_chest_boat", "bamboo_chest_raft", "cherry_chest_boat",
				"chest_minecart", "axolotl_bucket"}) {
			check(variants.has(r), "required falling variant present: " + r);
		}
		Set<String> cats = Set.of("buckets", "boats", "mace", "minecarts", "potions", "hero");
		int models = 0, elements = 0, faces = 0;
		Map<String, String> categories = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : index.entrySet()) {
			String item = e.getKey();
			JsonObject o = e.getValue().getAsJsonObject();
			String cat = o.get("category").getAsString();
			categories.put(item, cat);
			check(cats.contains(cat), item + " category valid: " + cat);
			boolean variant = variantFiles.containsKey(item);
			if (!variant) check(vanillaEntries.contains("assets/minecraft/items/" + item + ".json"), "vanilla item exists: " + item);
			String model = o.get("model").getAsString();
			check(model.equals("items3d:item/" + item), item + " model id");
			if (variant) models_variants++; else models_normal++;
			Path mf = res.resolve("assets/items3d/models/item/" + item + ".json");
			check(Files.exists(mf), "model file exists: " + item);
			if (!Files.exists(mf)) continue;
			models++;
			JsonObject m;
			try {
				m = JsonParser.parseString(Files.readString(mf)).getAsJsonObject();
			} catch (Exception ex) {
				check(false, "valid JSON: " + item);
				continue;
			}
			check(true, "valid JSON: " + item);
			JsonArray els = m.getAsJsonArray("elements");
			check(els != null && els.size() >= 2, item + " has multiple 3D elements");
			if (els == null) continue;
			for (JsonElement ee : els) {
				elements++;
				JsonObject el = ee.getAsJsonObject();
				JsonArray from = el.getAsJsonArray("from"), to = el.getAsJsonArray("to");
				boolean bounds = true, nonzero = true;
				for (int i = 0; i < 3; i++) {
					double a = from.get(i).getAsDouble(), b = to.get(i).getAsDouble();
					if (a < -16 || a > 32 || b < -16 || b > 32) bounds = false;
					if (a > b) nonzero = false;
				}
				check(bounds, item + " element within [-16, 32]");
				check(nonzero, item + " element from <= to");
				if (el.has("rotation")) {
					JsonObject r = el.getAsJsonObject("rotation");
					double ang = r.get("angle").getAsDouble();
					check(ang >= -45 && ang <= 45, item + " rotation angle in range");
					check(Set.of("x", "y", "z").contains(r.get("axis").getAsString()), item + " rotation axis");
					check(r.getAsJsonArray("origin").size() == 3, item + " rotation origin");
				}
				if (el.has("light_emission")) {
					int le = el.get("light_emission").getAsInt();
					check(le >= 0 && le <= 15, item + " light emission range");
				}
				JsonObject fs = el.getAsJsonObject("faces");
				check(fs.size() > 0, item + " element has faces");
				for (Map.Entry<String, JsonElement> fe : fs.entrySet()) {
					faces++;
					check(DIRS.contains(fe.getKey()), item + " face direction " + fe.getKey());
					JsonObject f = fe.getValue().getAsJsonObject();
					String t = f.get("texture").getAsString();
					check(alias.containsKey(t), item + " texture " + t + " is an items-atlas alias");
					String van = alias.get(t);
					if (van != null) check(vanillaEntries.contains("assets/minecraft/textures/" + van.substring("minecraft:".length()) + ".png"), item + " texture resolves: " + t);
					if (f.has("uv")) {
						JsonArray uv = f.getAsJsonArray("uv");
						boolean ok = uv.size() == 4;
						for (JsonElement u : uv) { double d = u.getAsDouble(); if (d < -16 || d > 32) ok = false; }
						check(ok, item + " uv valid");
					}
					if (f.has("tintindex")) check(f.get("tintindex").getAsInt() == 0, item + " tintindex 0");
				}
			}
			check(m.has("display"), item + " has display transforms");
			if (m.has("display")) {
				JsonObject d = m.getAsJsonObject("display");
				for (String k : DISPLAY_KEYS) check(d.has(k), item + " display " + k);
				for (Map.Entry<String, JsonElement> de : d.entrySet()) {
					JsonObject t = de.getValue().getAsJsonObject();
					boolean ok = true;
					if (t.has("translation")) for (JsonElement v : t.getAsJsonArray("translation")) if (Math.abs(v.getAsDouble()) > 80) ok = false;
					if (t.has("scale")) for (JsonElement v : t.getAsJsonArray("scale")) if (Math.abs(v.getAsDouble()) > 4) ok = false;
					if (t.has("rotation")) check(t.getAsJsonArray("rotation").size() == 3, item + " display rotation " + de.getKey());
					check(ok, item + " display values valid for " + de.getKey());
				}
			}
			check("side".equals(m.get("gui_light").getAsString()), item + " gui_light side (3D lighting)");
		}
		// every model file is indexed
		try (var s = Files.list(res.resolve("assets/items3d/models/item"))) {
			long n = s.filter(p -> p.toString().endsWith(".json")).count();
			check(n == models, "all model files indexed (" + n + " files, " + models + " indexed)");
		}
		// required hero coverage
		String[] required = {"bucket", "water_bucket", "lava_bucket", "milk_bucket", "powder_snow_bucket", "axolotl_bucket", "tadpole_bucket",
			"cod_bucket", "salmon_bucket", "pufferfish_bucket", "tropical_fish_bucket", "sulfur_cube_bucket",
			"oak_boat", "spruce_boat", "birch_boat", "jungle_boat", "acacia_boat", "dark_oak_boat", "mangrove_boat", "cherry_boat", "pale_oak_boat", "poplar_boat", "bamboo_raft",
			"oak_chest_boat", "spruce_chest_boat", "birch_chest_boat", "jungle_chest_boat", "acacia_chest_boat", "dark_oak_chest_boat", "mangrove_chest_boat", "cherry_chest_boat", "pale_oak_chest_boat", "poplar_chest_boat", "bamboo_chest_raft",
			"mace", "minecart", "chest_minecart", "furnace_minecart", "hopper_minecart", "tnt_minecart",
			"potion", "splash_potion", "lingering_potion", "glass_bottle", "experience_bottle", "honey_bottle", "dragon_breath",
			"totem_of_undying", "lantern", "soul_lantern", "campfire", "soul_campfire", "ender_pearl", "ender_eye", "apple", "golden_apple", "enchanted_golden_apple",
			"bread", "cooked_beef", "diamond", "emerald", "gold_ingot", "iron_ingot", "netherite_ingot", "book", "enchanted_book", "writable_book",
			"compass", "clock", "torch", "soul_torch", "redstone_torch", "bell", "brewing_stand", "cauldron", "hopper",
			"trident", "bow", "crossbow", "wind_charge", "fire_charge", "snowball", "egg", "nether_star", "firework_rocket",
			"brush", "bundle", "black_bundle", "white_bundle", "goat_horn", "saddle", "elytra", "lead", "fishing_rod", "flint_and_steel", "shears",
			"iron_chain", "copper_chain", "waxed_copper_chain", "flower_pot", "armor_stand", "item_frame", "glow_item_frame", "painting",
			"repeater", "comparator", "lever", "tripwire_hook", "heart_of_the_sea", "music_disc_cat", "music_disc_pigstep", "music_disc_otherside",
			"oak_sign", "oak_hanging_sign", "oak_door", "poplar_sign", "bamboo_door", "straw_bed", "spyglass", "recovery_compass"};
		for (String r : required) check(index.has(r), "required custom 3D model present: " + r);
		// potion liquid keeps vanilla tint index
		for (String p : new String[] {"potion", "splash_potion", "lingering_potion"}) {
			check(Files.readString(res.resolve("assets/items3d/models/item/" + p + ".json")).contains("\"tintindex\": 0"), p + " keeps potion tint index");
		}

		// screaming chest variants: dark hollow mouth, white teeth, raised lid
		for (String v : new String[] {"chest_falling", "trapped_chest_falling", "ender_chest_falling", "oak_chest_boat_falling", "bamboo_chest_raft_falling", "chest_minecart_falling"}) {
			String js = Files.readString(res.resolve("assets/items3d/models/item/" + v + ".json"));
			check(js.contains("items3d:block/black_concrete"), v + " has dark hollow mouth interior");
			check(js.contains("items3d:block/bone_block_side") || js.contains("items3d:block/white_wool"), v + " has teeth");
			check(js.contains("\"angle\": 15"), v + " lid flung open ~75 degrees (leaning 15 from vertical)");
		}
		String axf = Files.readString(res.resolve("assets/items3d/models/item/axolotl_bucket_falling.json"));
		check(axf.contains("items3d:block/white_concrete") && axf.contains("items3d:block/black_concrete"), "axolotl falling variant has wide white eyes with dark pupils");
		check(axf.contains("items3d:entity/axolotl/axolotl_lucy"), "axolotl falling variant keeps the pink axolotl");
		String axn = Files.readString(res.resolve("assets/items3d/models/item/axolotl_bucket.json"));
		check(!axn.contains("items3d:block/white_concrete"), "normal axolotl bucket stays cute (no panicked eyes)");
		for (String fb : new String[] {"cod_bucket", "salmon_bucket", "pufferfish_bucket", "tropical_fish_bucket", "tadpole_bucket"}) {
			JsonObject m = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/models/item/" + fb + ".json"))).getAsJsonObject();
			double maxY = 0;
			for (JsonElement ee : m.getAsJsonArray("elements")) maxY = Math.max(maxY, ee.getAsJsonObject().getAsJsonArray("to").get(1).getAsDouble());
			check(maxY > 11.0, fb + " mob clearly above the rim (max y " + maxY + ")");
		}
		JsonObject bell = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/models/item/bell.json"))).getAsJsonObject();
		check(bell.getAsJsonArray("elements").size() >= 7, "bell has refined flared silhouette");

		check(!FallingTracker.rawFalling(false, false, false, false, false, 5, -1), "no player -> not falling");
		check(FallingTracker.rawFalling(true, false, false, false, false, 1.5, -0.1), "fall distance > 1.2 -> falling");
		check(FallingTracker.rawFalling(true, false, false, false, false, 0.0, -0.5), "downward speed < -0.38 -> falling");
		check(!FallingTracker.rawFalling(true, false, false, false, false, 1.0, -0.3), "small hop -> not falling");
		check(!FallingTracker.rawFalling(true, true, false, false, false, 5, -1), "on ground -> not falling");
		check(!FallingTracker.rawFalling(true, false, true, false, false, 5, -1), "in water -> not falling");
		check(!FallingTracker.rawFalling(true, false, false, true, false, 5, -1), "fall flying -> not falling");
		check(!FallingTracker.rawFalling(true, false, false, false, true, 5, -1), "creative flying -> not falling");
		FallingTracker ft = new FallingTracker();
		check(!ft.isFalling(), "tracker starts not falling");
		ft.tick(true, false, true, true);
		check(ft.isFalling(), "falling after raw falling tick");
		for (int i = 0; i < FallingTracker.HOLD_TICKS; i++) { ft.tick(false, false, true, true); check(ft.isFalling(), "hold keeps falling state " + i); }
		ft.tick(false, false, true, true);
		check(!ft.isFalling(), "falling state ends after hold expires");
		ft.tick(true, false, true, true); ft.tick(false, false, true, true); ft.tick(true, false, true, true);
		check(ft.isFalling(), "brief gap does not flicker");
		ft.tick(true, false, false, true);
		check(!ft.isFalling(), "reactions disabled -> never falling");
		FallingTracker st = new FallingTracker();
		check(!st.tick(false, true, true, true), "no scream on ground");
		check(st.tick(true, true, true, true), "scream when fall starts holding chest");
		check(!st.tick(true, true, true, true), "no repeat scream during same fall");
		check(!st.tick(false, true, true, true), "no scream while landing");
		for (int i = 0; i < 6; i++) st.tick(false, true, true, true);
		check(st.tick(true, true, true, true), "scream again on next fall after landing (cooldown reset)");
		FallingTracker cd = new FallingTracker();
		check(cd.tick(true, true, true, true), "cooldown test: first scream");
		cd.tick(true, true, true, true);
		check(!cd.tick(false, true, true, true), "cooldown test: gap");
		check(!cd.tick(true, true, true, true), "cooldown blocks re-scream within 2.5s during flicker");
		FallingTracker nh = new FallingTracker();
		check(!nh.tick(true, false, true, true), "no scream when not holding a chest");
		FallingTracker ns = new FallingTracker();
		check(!ns.tick(true, true, true, false), "no scream when scream sound disabled");
		FallingTracker nr = new FallingTracker();
		check(!nr.tick(true, true, false, true), "no scream when falling reactions disabled");
		check(FallingTracker.SOUND_COOLDOWN_TICKS == 50, "sound cooldown is 2.5 seconds");
		for (String c : new String[] {"chest", "trapped_chest", "ender_chest", "copper_chest", "waxed_oxidized_copper_chest", "oak_chest_boat", "poplar_chest_boat", "bamboo_chest_raft", "chest_minecart"})
			check(FallingTracker.isChestLike(c), "chest-like for scream: " + c);
		for (String c : new String[] {"axolotl_bucket", "oak_boat", "minecart", "chest_minecart_x", null, "chestplate"})
			check(!FallingTracker.isChestLike(c), "not chest-like: " + c);

		// config save/load
		Path tmp = Files.createTempDirectory("items3d-selftest");
		Path cf = tmp.resolve("items3d.json");
		Items3dConfig def = Items3dConfig.load(cf);
		check(def.enabled && def.customModels && def.thickness, "defaults enabled");
		check(def.fallingReactions() && def.chestScreamSound(), "falling reactions and scream sound default ON");
		def.fallingReactions = Boolean.FALSE; def.save(cf);
		check(!Items3dConfig.load(cf).fallingReactions() && Items3dConfig.load(cf).chestScreamSound(), "falling reactions toggle persists");
		Files.writeString(cf, "{\"enabled\": true, \"buckets\": false}");
		check(Items3dConfig.load(cf).fallingReactions() && Items3dConfig.load(cf).chestScreamSound(), "old 1.0.0 config without new keys keeps falling reactions ON");
		check(def.thicknessMultiplier == 1.8f, "default thickness 1.8");
		def.buckets = false; def.thicknessMultiplier = 2.7f; def.applyGui = false; def.save(cf);
		Items3dConfig back = Items3dConfig.load(cf);
		check(!back.buckets && !back.applyGui && Math.abs(back.thicknessMultiplier - 2.7f) < 1e-6 && back.boats, "config save/load round trip");
		Files.writeString(cf, "{\"thicknessMultiplier\": 99, \"enabled\": false}");
		Items3dConfig hi = Items3dConfig.load(cf);
		check(hi.thicknessMultiplier == 3.5f && !hi.enabled, "load clamps high thickness");
		Files.writeString(cf, "{\"thicknessMultiplier\": -4}");
		check(Items3dConfig.load(cf).thicknessMultiplier == 1.0f, "load clamps low thickness");
		Files.writeString(cf, "not json");
		check(Items3dConfig.load(cf).thicknessMultiplier == 1.8f, "corrupt config falls back to defaults");
		check(Items3dConfig.clampThickness(Float.NaN) == 1.8f, "NaN thickness -> default");
		check(Items3dConfig.clampThickness(2.2f) == 2.2f, "in-range thickness unchanged");
		check(Items3dConfig.halfThickness(1.0f) == 0.5f, "1.0x keeps vanilla half thickness");
		check(Math.abs(Items3dConfig.halfThickness(1.8f) - 0.9f) < 1e-6, "1.8x half thickness 0.9");
		check(Math.abs(Items3dConfig.halfThickness(3.5f) - 1.75f) < 1e-6, "3.5x half thickness 1.75");
		check(Math.abs(Items3dConfig.halfThickness(9f) - 1.75f) < 1e-6, "thickness math clamps");

		// category lookup
		check(Items3dConfig.categoryOf("axolotl_bucket", categories).equals("buckets"), "category axolotl_bucket");
		check(Items3dConfig.categoryOf("oak_chest_boat", categories).equals("boats"), "category oak_chest_boat");
		check(Items3dConfig.categoryOf("bamboo_chest_raft", categories).equals("boats"), "category bamboo_chest_raft");
		check(Items3dConfig.categoryOf("mace", categories).equals("mace"), "category mace");
		check(Items3dConfig.categoryOf("diamond_sword", categories).equals("mace"), "category diamond_sword -> mace & tools");
		check(Items3dConfig.categoryOf("netherite_pickaxe", categories).equals("mace"), "category pickaxe -> mace & tools");
		check(Items3dConfig.categoryOf("hopper_minecart", categories).equals("minecarts"), "category hopper_minecart");
		check(Items3dConfig.categoryOf("splash_potion", categories).equals("potions"), "category splash_potion");
		check(Items3dConfig.categoryOf("honey_bottle", categories).equals("potions"), "category honey_bottle");
		check(Items3dConfig.categoryOf("totem_of_undying", categories).equals("hero"), "category totem");
		check(Items3dConfig.categoryOf("stick", categories).equals("other"), "category stick -> other");
		Items3dConfig c = new Items3dConfig();
		for (String k : cats) check(c.categoryEnabled(k), "category " + k + " enabled by default");
		check(!c.categoryEnabled("other") && !c.categoryEnabled(null), "unknown category not custom");
		c.boats = false;
		check(!c.categoryEnabled("boats") && c.categoryEnabled("buckets"), "category toggle respected");
		check(c.contextEnabled("gui") && c.contextEnabled("ground"), "contexts enabled by default");
		c.applyGui = false; c.applyWorld = false;
		check(!c.contextEnabled("gui") && !c.contextEnabled("firstperson_righthand") && !c.contextEnabled("fixed"), "context toggles respected");
		c.resetDefaults();
		check(c.applyGui && c.applyWorld && c.boats && c.thicknessMultiplier == 1.8f, "reset defaults");
		c.fallingReactions = Boolean.FALSE; c.chestScreamSound = Boolean.FALSE; c.resetDefaults();
		check(c.fallingReactions() && c.chestScreamSound(), "reset restores falling reactions");

		// metadata
		String fmj = Files.readString(res.resolve("fabric.mod.json"));
		check(fmj.contains("\"id\": \"items3d\"") && fmj.contains("\"GLCHD\"") && fmj.contains("\"Grok\"") && fmj.contains("mod_hub:control"), "fabric.mod.json metadata");
		check(Files.exists(res.resolve("assets/items3d/icon.png")), "icon present");

		System.out.println("3D Items self-test: " + pass + "/" + (pass + fail) + " checks passed; " + models_normal + " custom 3D models + " + models_variants + " falling variants = " + models + " total, "
			+ elements + " elements, " + faces + " faces, " + alias.size() + " verified texture aliases");
		if (fail > 0) System.exit(1);
	}
}
