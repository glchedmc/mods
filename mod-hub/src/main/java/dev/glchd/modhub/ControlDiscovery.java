package dev.glchd.modhub;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds GLCHD's own mods and how to switch each one on or off.
 *
 * <p>API v1 (see /workspace/ui-kit/MOD-CONTROL.md): a mod declares
 * {@code "custom": {"mod_hub:control": {"version": 1, "name": "...", "class": "pkg.HubControl"}}}
 * in its fabric.mod.json, and {@code HubControl} has {@code public static boolean isEnabled()}
 * and {@code public static void setEnabled(boolean)}. Nothing is compiled against Mod Hub.
 *
 * <p>Older jars without that block are still recognised from a built-in table of GLCHD's mod ids,
 * and their existing master flag is read/written by reflection on their config class.
 */
public final class ControlDiscovery {
	public static final String KEY = "mod_hub:control";

	/** A row in the hub. {@code control} is null when the mod has no on/off switch. */
	public record Entry(String modId, String name, String version, @Nullable Control control,
						ConfigDiscovery.@Nullable Factory settings) {
	}

	public interface Control {
		boolean isEnabled();

		void setEnabled(boolean on);
	}

	/** Legacy fallback: modId -> display name, config class, field, static-field style or get() instance. */
	private record Legacy(String name, @Nullable String cfgClass, @Nullable String field, boolean staticField) {
	}

	private static final Map<String, Legacy> LEGACY = new HashMap<>();

	private static void legacy(String id, String name, @Nullable String cls, @Nullable String field, boolean st) {
		LEGACY.put(id, new Legacy(name, cls, field, st));
	}

	static {
		legacy("arc-mark", "Projectile Landing Marker", "mc.glched.arcmark.ArcMarkConfig", "enabled", true);
		legacy("auto_eat", "Auto Eat", "dev.glchd.autoeat.AutoEatConfig", "enabled", false);
		legacy("base_light", "Base Light Checker", "dev.glchd.baselight.BaseLightConfig", "enabled", false);
		legacy("breed_timer", "Breed Cooldown Timer", "dev.glchd.breedtimer.BreedConfig", "enabled", false);
		legacy("clear-skies", "No Weather", "mc.glched.clearskies.ClearSkiesConfig", "enabled", true);
		legacy("combat_clock", "Attack Cooldown Indicator", "dev.glchd.combatclock.ClockConfig", "enabled", false);
		legacy("coord_hider", "Coordinate Hider", "dev.glchd.coordhider.CoordHiderConfig", "enabled", false);
		legacy("crate-glow", "Chest ESP", "mc.glched.crateglow.CrateGlowConfig", "enabled", true);
		legacy("donut_pay", "Donut Pay Tracker", "dev.glchd.donutpay.DonutPayConfig", "hudEnabled", false);
		legacy("elytra_hud", "Elytra Flight HUD", "dev.glchd.elytrahud.ElytraConfig", "enabled", false);
		legacy("enemy_info", "Enemy Info Card", "dev.glchd.enemyinfo.EnemyConfig", "enabled", false);
		legacy("fall_damage", "Fall Damage Predictor", "dev.glchd.falldamage.FallDamageConfig", "enabled", false);
		legacy("grove-guess", "Sapling Growth Preview", null, null, false);
		legacy("inventory_and_chest_search", "Inventory and Chest Search", "dev.glchd.invsearch.SearchConfig", "enabled", false);
		legacy("item_despawn", "Item Despawn Timer", "dev.glchd.despawntimer.DespawnConfig", "enabled", false);
		legacy("mannequin_maker", "Mannequin Maker", null, null, false);
		legacy("mob_spawn", "Mob Spawn Timer", "dev.glchd.spawntimer.SpawnTimerConfig", "enabled", false);
		legacy("playeresp", "Player and Item ESP", "com.glchd.playeresp.PespConfig", "enabled", false);
		legacy("portal_linker", "Portal Coordinates", "dev.glchd.portallinker.PortalConfig", "enabled", false);
		legacy("quick_draw", "Hotbar Tool Switcher", "dev.glchd.quickdraw.QuickDrawConfig", "enabled", false);
		legacy("rapid_rampart", "Wall Builder", null, null, false);
		legacy("redstone_signal", "Redstone Signal Viewer", "dev.glchd.redstonesignal.SignalConfig", "enabled", false);
		legacy("refill_rush", "Hotbar Refill", "dev.glchd.refillrush.RefillRushConfig", "enabled", false);
		legacy("sight-line", "Target Block Info", "mc.glched.sightline.SightLineConfig", "hudEnabled", false);
		legacy("sort_storm", "Inventory & Chest Sorter", "dev.glchd.sortstorm.SortStormConfig", "enabled", false);
		legacy("steed_scope", "Horse Stats", "dev.glchd.steedscope.SteedScopeConfig", "enabled", false);
		legacy("support_peek", "Block Support Viewer", "dev.glchd.supportpeek.SupportConfig", "hudEnabled", false);
		legacy("swift_hand", "Fast Place", "dev.glchd.swifthand.SwiftHandConfig", "enabled", false);
		legacy("tidy-key", "Inventory Sort Key", null, null, false);
		legacy("tool_snap", "Auto Tool Switch", "dev.glchd.toolsnap.ToolSnapConfig", "enabled", false);
		legacy("villager_trades", "Villager Trade Lookup", "dev.glchd.villagertrades.TradeConfig", "enabled", false);
		legacy("xp_pulse", "XP Rate Tracker", "dev.glchd.xppulse.XpPulseConfig", "enabled", false);
		// older GLCHD client mods that may still be installed
		legacy("entity_esp", "Entity ESP", null, null, false);
		legacy("seed_map", "Seed Map", null, null, false);
	}

	private ControlDiscovery() {
	}

	public static List<Entry> discover() {
		Map<String, ConfigDiscovery.ModConfig> screens = new HashMap<>();
		for (ConfigDiscovery.ModConfig m : ConfigDiscovery.discover().mods()) {
			screens.putIfAbsent(m.modId(), m);
		}
		List<Entry> out = new ArrayList<>();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			ModMetadata meta = mod.getMetadata();
			String id = meta.getId();
			if (ModHubClient.MOD_ID.equals(id)) {
				continue;
			}
			String version = meta.getVersion().getFriendlyString();
			ConfigDiscovery.ModConfig screen = screens.get(id);
			ConfigDiscovery.@Nullable Factory settings = screen == null ? null : screen.factory();
			if (meta.containsCustomValue(KEY)) {
				try {
					CustomValue.CvObject obj = meta.getCustomValue(KEY).getAsObject();
					String name = str(obj, "name", meta.getName());
					String cls = str(obj, "class", null);
					Control control = cls == null ? null : apiControl(cls);
					ConfigDiscovery.@Nullable Factory override = cls == null ? null : apiSettings(cls);
					out.add(new Entry(id, name, version, control, override != null ? override : settings));
					continue;
				} catch (Throwable t) {
					ModHubClient.LOGGER.warn("Bad {} block in {}", KEY, id, t);
				}
			}
			Legacy l = LEGACY.get(id);
			if (l != null) {
				Control control = null;
				if (l.cfgClass() != null && l.field() != null) {
					try {
						control = legacyControl(l);
					} catch (Throwable t) {
						ModHubClient.LOGGER.warn("No legacy switch for {}: {}", id, t.toString());
					}
				}
				out.add(new Entry(id, l.name(), version, control, settings));
			}
		}
		out.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	private static @Nullable String str(CustomValue.CvObject obj, String key, @Nullable String def) {
		CustomValue v = obj.get(key);
		if (v == null || v.getType() != CustomValue.CvType.STRING) {
			return def;
		}
		return v.getAsString();
	}

	private static Class<?> load(String cls) throws ClassNotFoundException {
		return Class.forName(cls, true, ControlDiscovery.class.getClassLoader());
	}

	private static Control apiControl(String cls) throws Exception {
		Class<?> c = load(cls);
		Method get = c.getMethod("isEnabled");
		Method set = c.getMethod("setEnabled", boolean.class);
		if (!Modifier.isStatic(get.getModifiers()) || !Modifier.isStatic(set.getModifiers())) {
			throw new IllegalStateException(cls + ": isEnabled/setEnabled must be static");
		}
		return new Control() {
			@Override
			public boolean isEnabled() {
				try {
					return (Boolean) get.invoke(null);
				} catch (Throwable t) {
					return false;
				}
			}

			@Override
			public void setEnabled(boolean on) {
				try {
					set.invoke(null, on);
				} catch (Throwable t) {
					ModHubClient.LOGGER.warn("setEnabled failed for {}", cls, t);
				}
			}
		};
	}

	private static ConfigDiscovery.@Nullable Factory apiSettings(String cls) {
		try {
			Method m = load(cls).getMethod("openSettings", Screen.class);
			if (!Modifier.isStatic(m.getModifiers())) {
				return null;
			}
			return parent -> (Screen) m.invoke(null, parent);
		} catch (Throwable t) {
			return null;
		}
	}

	private static Control legacyControl(Legacy l) throws Exception {
		Class<?> c = load(l.cfgClass());
		Field f = c.getField(l.field());
		Method save = c.getMethod("save");
		Method get = l.staticField() ? null : c.getMethod("get");
		return new Control() {
			private @Nullable Object target() throws Exception {
				return get == null ? null : get.invoke(null);
			}

			@Override
			public boolean isEnabled() {
				try {
					return f.getBoolean(target());
				} catch (Throwable t) {
					return false;
				}
			}

			@Override
			public void setEnabled(boolean on) {
				try {
					f.setBoolean(target(), on);
					save.invoke(null);
				} catch (Throwable t) {
					ModHubClient.LOGGER.warn("Legacy setEnabled failed for {}", l.name(), t);
				}
			}
		};
	}
}
