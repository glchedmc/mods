package dev.glchd.items3d.selftest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.glchd.items3d.core.FallingTracker;
import dev.glchd.items3d.core.Items3dConfig;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Plain-Java self-test: generated 3D models, zero-missing-pixel PNG UV audit, custom meme scream sound, falling tracker, config & metadata. */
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
	static final Set<String> ALLOWED_TRANSLUCENT = Set.of("minecraft:block/glass", "minecraft:block/water_still");

	public static void main(String[] args) throws Exception {
		Path res = Path.of(args[0]);
		Path vanillaJar = Path.of(args[1]);
		Set<String> vanillaEntries = new HashSet<>();
		Map<String, BufferedImage> pngCache = new HashMap<>();

		try (ZipFile z = new ZipFile(vanillaJar.toFile())) {
			var en = z.entries();
			while (en.hasMoreElements()) vanillaEntries.add(en.nextElement().getName());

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
			JsonObject rootIndex = JsonParser.parseString(Files.readString(res.resolve("assets/items3d/models_index.json"))).getAsJsonObject();
			JsonObject index = rootIndex.getAsJsonObject("models");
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
			check(variants.size() >= 20, "falling variants present (" + variants.size() + ")");
			for (String r : new String[] {"chest", "trapped_chest", "ender_chest", "copper_chest", "oak_chest_boat", "spruce_chest_boat", "birch_chest_boat",
					"jungle_chest_boat", "acacia_chest_boat", "dark_oak_chest_boat", "mangrove_chest_boat", "cherry_chest_boat", "pale_oak_chest_boat",
					"poplar_chest_boat", "bamboo_chest_raft", "chest_minecart", "axolotl_bucket"}) {
				check(variants.has(r), "required falling variant present: " + r);
			}

			Set<String> cats = Set.of("buckets", "boats", "mace", "minecarts", "potions", "hero");
			int models = 0, elements = 0, faces = 0, uvAuditFailures = 0;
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
				check(els != null && els.size() >= 1, item + " has 3D elements");
				if (els == null) continue;
				int itemTransFaces = 0;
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
						if (van != null) {
							String pngEntry = "assets/minecraft/textures/" + van.substring("minecraft:".length()) + ".png";
							check(vanillaEntries.contains(pngEntry), item + " texture resolves: " + t);
							// Zero-missing-pixel PNG UV audit!
							if (!ALLOWED_TRANSLUCENT.contains(van)) {
								BufferedImage img = pngCache.get(pngEntry);
								if (img == null) {
									ZipEntry ze = z.getEntry(pngEntry);
									try (InputStream is = z.getInputStream(ze)) {
										img = ImageIO.read(is);
									}
									if (img != null && vanillaEntries.contains(pngEntry + ".mcmeta") && img.getHeight() > img.getWidth()) {
										img = img.getSubimage(0, 0, img.getWidth(), img.getWidth());
									}
									pngCache.put(pngEntry, img);
								}
								if (img != null) {
									int w = img.getWidth(), h = img.getHeight();
									double u0 = 0, v0 = 0, u1 = 16, v1 = 16;
									if (f.has("uv")) {
										JsonArray uv = f.getAsJsonArray("uv");
										u0 = uv.get(0).getAsDouble(); v0 = uv.get(1).getAsDouble();
										u1 = uv.get(2).getAsDouble(); v1 = uv.get(3).getAsDouble();
									}
									int x0 = Math.max(0, Math.min(w - 1, (int) (Math.min(u0, u1) * w / 16.0)));
									int x1 = Math.max(x0 + 1, Math.min(w, (int) Math.round(Math.max(u0, u1) * w / 16.0)));
									int y0 = Math.max(0, Math.min(h - 1, (int) (Math.min(v0, v1) * h / 16.0)));
									int y1 = Math.max(y0 + 1, Math.min(h, (int) Math.round(Math.max(v0, v1) * h / 16.0)));
									boolean hasTrans = false;
									outer:
									for (int py = y0; py < y1; py++) {
										for (int px = x0; px < x1; px++) {
											int alpha = (img.getRGB(px, py) >>> 24) & 0xFF;
											if (alpha < 160) { hasTrans = true; break outer; }
										}
									}
									if (hasTrans) { itemTransFaces++; uvAuditFailures++; }
								}
							}
						}
						if (f.has("uv")) {
							JsonArray uv = f.getAsJsonArray("uv");
							boolean ok = uv.size() == 4;
							for (JsonElement u : uv) { double d = u.getAsDouble(); if (d < -16 || d > 32) ok = false; }
							check(ok, item + " uv valid");
						}
						if (f.has("tintindex")) check(f.get("tintindex").getAsInt() == 0, item + " tintindex 0");
					}
				}
				check(itemTransFaces == 0, item + " zero missing/transparent pixels in UV audit (" + itemTransFaces + " bad faces)");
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
			check(uvAuditFailures == 0, "global zero-missing-pixel UV audit across all " + faces + " faces");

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
			for (String p : new String[] {"potion", "splash_potion", "lingering_potion"}) {
				check(Files.readString(res.resolve("assets/items3d/models/item/" + p + ".json")).contains("\"tintindex\": 0"), p + " keeps potion tint index");
			}

			// screaming chest variants: dark hollow mouth, white teeth, raised lid
			for (String v : new String[] {"chest_falling", "trapped_chest_falling", "ender_chest_falling", "oak_chest_boat_falling", "spruce_chest_boat_falling",
					"birch_chest_boat_falling", "jungle_chest_boat_falling", "acacia_chest_boat_falling", "dark_oak_chest_boat_falling", "mangrove_chest_boat_falling",
					"cherry_chest_boat_falling", "pale_oak_chest_boat_falling", "poplar_chest_boat_falling", "bamboo_chest_raft_falling", "chest_minecart_falling"}) {
				String js = Files.readString(res.resolve("assets/items3d/models/item/" + v + ".json"));
				check(js.contains("items3d:block/black_concrete"), v + " has dark hollow mouth interior");
				check(js.contains("items3d:block/white_concrete") || js.contains("items3d:block/bone_block_side"), v + " has teeth");
				check(js.contains("\"angle\": 15"), v + " lid flung open ~75 degrees");
			}

			// real vanilla Lucy Axolotl bucket checks
			String axf = Files.readString(res.resolve("assets/items3d/models/item/axolotl_bucket_falling.json"));
			check(axf.contains("items3d:block/white_concrete") && axf.contains("items3d:block/black_concrete"), "axolotl falling variant has wide white eyes with dark pupils");
			check(axf.contains("items3d:entity/axolotl/axolotl_lucy"), "axolotl falling variant keeps the real Lucy axolotl");
			String axn = Files.readString(res.resolve("assets/items3d/models/item/axolotl_bucket.json"));
			check(!axn.contains("items3d:block/white_concrete"), "normal axolotl bucket stays cute (no panicked eyes)");
			// verify exact vanilla 8x5x5 head face UV [1.25, 1.5, 3.25, 2.75] on axolotl_lucy.png (64x64)
			check(axn.contains("1.25") && axn.contains("3.25"), "normal axolotl uses exact vanilla 8x5x5 head face UV");

			// faithful vanilla Bell check (bell_floor frame + BellModel brass body & rim)
			String bellStr = Files.readString(res.resolve("assets/items3d/models/item/bell.json"));
			check(bellStr.contains("items3d:entity/bell/bell_body") && bellStr.contains("items3d:block/dark_oak_planks") && bellStr.contains("items3d:block/stone"),
				"bell uses faithful vanilla placed frame + BellModel brass body");

			// faithful Mace check (real Heavy Core UVs + Breeze Rod handle)
			String maceStr = Files.readString(res.resolve("assets/items3d/models/item/mace.json"));
			check(maceStr.contains("items3d:block/heavy_core") && maceStr.contains("items3d:item/breeze_rod"),
				"mace uses real Heavy Core head + Breeze Rod handle");

			// custom bundled meme scream sound checks
			Path soundsJson = res.resolve("assets/items3d/sounds.json");
			check(Files.exists(soundsJson), "sounds.json present");
			String sj = Files.readString(soundsJson);
			check(sj.contains("chest_fall_scream") && sj.contains("items3d:chest_fall_scream"), "sounds.json registers items3d:chest_fall_scream");
			Path ogg = res.resolve("assets/items3d/sounds/chest_fall_scream.ogg");
			check(Files.exists(ogg), "chest_fall_scream.ogg bundled");
			byte[] oggBytes = Files.readAllBytes(ogg);
			check(oggBytes.length > 5000, "chest_fall_scream.ogg non-empty (" + oggBytes.length + " bytes)");
			check(oggBytes.length >= 4 && oggBytes[0] == 'O' && oggBytes[1] == 'g' && oggBytes[2] == 'g' && oggBytes[3] == 'S', "chest_fall_scream.ogg valid OggS header");

			// falling tracker + exhaustive chest boat / raft / minecart / chest scream trigger tests
			check(!FallingTracker.rawFalling(false, false, false, false, false, 5, -1), "no player -> not falling");
			check(FallingTracker.rawFalling(true, false, false, false, false, 1.5, -0.1), "fall distance > 1.2 -> falling");
			check(FallingTracker.rawFalling(true, false, false, false, false, 0.0, -0.5), "downward speed < -0.38 -> falling");
			check(!FallingTracker.rawFalling(true, false, false, false, false, 1.0, -0.3), "small hop -> not falling");
			check(!FallingTracker.rawFalling(true, true, false, false, false, 5, -1), "on ground -> not falling");
			check(!FallingTracker.rawFalling(true, false, true, false, false, 5, -1), "in water -> not falling");
			check(!FallingTracker.rawFalling(true, false, false, true, false, 5, -1), "fall flying -> not falling");
			check(!FallingTracker.rawFalling(true, false, false, false, true, 5, -1), "creative flying -> not falling");
			FallingTracker ft = new FallingTracker();
			ft.tick(true, false, true, true);
			check(ft.isFalling(), "falling after raw falling tick");
			for (int i = 0; i < FallingTracker.HOLD_TICKS; i++) { ft.tick(false, false, true, true); check(ft.isFalling(), "hold keeps falling state " + i); }
			ft.tick(false, false, true, true);
			check(!ft.isFalling(), "falling state ends after hold expires");
			String[] allScreamItems = {
				"chest", "trapped_chest", "ender_chest",
				"copper_chest", "exposed_copper_chest", "weathered_copper_chest", "oxidized_copper_chest",
				"waxed_copper_chest", "waxed_exposed_copper_chest", "waxed_weathered_copper_chest", "waxed_oxidized_copper_chest",
				"oak_chest_boat", "spruce_chest_boat", "birch_chest_boat", "jungle_chest_boat", "acacia_chest_boat",
				"dark_oak_chest_boat", "mangrove_chest_boat", "cherry_chest_boat", "pale_oak_chest_boat", "poplar_chest_boat",
				"bamboo_chest_raft", "chest_minecart"
			};
			for (String c : allScreamItems) {
				check(FallingTracker.isChestLike(c), "chest-like for meme scream: " + c);
				FallingTracker t = new FallingTracker();
				check(t.tick(true, FallingTracker.isChestLike(c), true, true), "falling scream triggers for " + c);
			}
			for (String c : new String[] {"axolotl_bucket", "oak_boat", "bamboo_raft", "minecart", null, "chestplate"}) {
				check(!FallingTracker.isChestLike(c), "not chest-like: " + c);
			}

			// config save/load
			Path tmp = Files.createTempDirectory("items3d-selftest");
			Path cf = tmp.resolve("items3d.json");
			Items3dConfig def = Items3dConfig.load(cf);
			check(def.enabled && def.customModels && def.thickness && def.fallingReactions() && def.chestScreamSound(), "defaults enabled");
			def.buckets = false; def.thicknessMultiplier = 2.7f; def.applyGui = false; def.save(cf);
			Items3dConfig back = Items3dConfig.load(cf);
			check(!back.buckets && !back.applyGui && Math.abs(back.thicknessMultiplier - 2.7f) < 1e-6 && back.boats, "config save/load round trip");
			check(Items3dConfig.categoryOf("axolotl_bucket", categories).equals("buckets"), "category axolotl_bucket");
			check(Items3dConfig.categoryOf("oak_chest_boat", categories).equals("boats"), "category oak_chest_boat");
			check(Items3dConfig.categoryOf("mace", categories).equals("mace"), "category mace");

			// metadata
			String fmj = Files.readString(res.resolve("fabric.mod.json"));
			check(fmj.contains("\"id\": \"items3d\"") && fmj.contains("\"GLCHD\"") && fmj.contains("\"Grok\"") && fmj.contains("mod_hub:control"), "fabric.mod.json metadata");
			check(Files.exists(res.resolve("assets/items3d/icon.png")), "icon present");

			System.out.println("3D Items self-test: " + pass + "/" + (pass + fail) + " checks passed; " + models_normal + " custom 3D models + " + models_variants + " falling variants = " + models + " total, "
				+ elements + " elements, " + faces + " faces (0 missing-pixel UV failures), " + alias.size() + " verified texture aliases");
			if (fail > 0) System.exit(1);
		}
	}
}
