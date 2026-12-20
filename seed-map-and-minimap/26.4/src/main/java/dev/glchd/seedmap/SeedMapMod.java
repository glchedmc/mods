package dev.glchd.seedmap;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.seedmap.color.ColorMapper;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.gui.ConfigScreen;
import dev.glchd.seedmap.gui.WaypointEditScreen;
import dev.glchd.seedmap.gui.WaypointListScreen;
import dev.glchd.seedmap.gui.WorldMapScreen;
import dev.glchd.seedmap.map.ChunkScanner;
import dev.glchd.seedmap.map.MapWorld;
import dev.glchd.seedmap.render.BeaconRenderer;
import dev.glchd.seedmap.render.MinimapRenderer;
import dev.glchd.seedmap.waypoint.Waypoint;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Client entry point: keybinds, HUD, per-tick scanning and housekeeping. */
public class SeedMapMod implements ClientModInitializer {
	public static final String MOD_ID = "seed_map";
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_MAP;
	public static KeyMapping NEW_WAYPOINT;
	public static KeyMapping WAYPOINT_LIST;
	public static KeyMapping OPEN_SETTINGS;
	public static KeyMapping ZOOM_IN;
	public static KeyMapping ZOOM_OUT;
	public static KeyMapping TOGGLE_SEED_LAYER;
	public static KeyMapping TOGGLE_MINIMAP;

	public static final MinimapRenderer MINIMAP = new MinimapRenderer();
	public static final BeaconRenderer BEACONS = new BeaconRenderer();
	public static final ChunkScanner SCANNER = new ChunkScanner();
	private static boolean wasDead;
	private static int tick;
	private static String lastDim = "";

	private static KeyMapping key(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key." + MOD_ID + "." + name, code, CATEGORY));
	}

	@Override
	public void onInitializeClient() {
		SeedMapConfig.load();
		OPEN_MAP = key("open_map", InputConstants.KEY_M);
		NEW_WAYPOINT = key("new_waypoint", InputConstants.KEY_B);
		WAYPOINT_LIST = key("waypoint_list", InputConstants.KEY_U);
		OPEN_SETTINGS = key("open_settings", InputConstants.KEY_Y);
		ZOOM_IN = key("zoom_in", InputConstants.KEY_Z);
		ZOOM_OUT = key("zoom_out", InputConstants.KEY_X);
		TOGGLE_SEED_LAYER = key("toggle_seed_layer", InputConstants.KEY_N);
		TOGGLE_MINIMAP = key("toggle_minimap", InputConstants.KEY_MINUS);

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "minimap"), (g) -> { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
			MINIMAP.render(g);
			BEACONS.render(g);
		});
		ClientTickEvents.END_CLIENT_TICK.register(SeedMapMod::onTick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			MapWorld w = MapWorld.current();
			if (w != null) {
				w.close();
			}
		});
	}

	private static void onTick(Minecraft mc) {
		MapWorld world = MapWorld.sync(mc);
		if (world == null) {
			wasDead = false;
			return;
		}
		tick++;
		String dim = mc.level.dimension().identifier().toString();
		if (!dim.equals(lastDim)) {
			lastDim = dim;
			world.seed.prepare(dim);
		}
		SCANNER.tick(mc, world);
		if (tick % 600 == 0) {
			world.saveAll(false);
		}
		SeedMapConfig cfg = SeedMapConfig.get();

		// death waypoint
		boolean dead = mc.player.isDeadOrDying();
		if (dead && !wasDead && cfg.deathWaypoints) {
			Waypoint w = new Waypoint("Death " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), mc.player.getBlockX(), mc.player.getBlockY(),
				mc.player.getBlockZ(), 0xE53935, dim);
			world.waypoints.addDeath(w, cfg.maxDeathWaypoints);
		}
		wasDead = dead;

		if (mc.gui.screen() != null) {
			return;
		}
		while (OPEN_MAP.consumeClick()) {
			mc.gui.setScreen(new WorldMapScreen(null));
		}
		while (NEW_WAYPOINT.consumeClick()) {
			mc.gui.setScreen(new WaypointEditScreen(null, null, mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()));
		}
		while (WAYPOINT_LIST.consumeClick()) {
			mc.gui.setScreen(new WaypointListScreen(null));
		}
		while (OPEN_SETTINGS.consumeClick()) {
			mc.gui.setScreen(new ConfigScreen(null));
		}
		while (ZOOM_IN.consumeClick()) {
			cfg.minimapZoom = Math.max(0.25f, cfg.minimapZoom / 2f);
			SeedMapConfig.save();
			mc.player.sendOverlayMessage(Component.literal("Minimap zoom: " + fmt(cfg.minimapZoom) + " blocks/pixel"));
		}
		while (ZOOM_OUT.consumeClick()) {
			cfg.minimapZoom = Math.min(16f, cfg.minimapZoom * 2f);
			SeedMapConfig.save();
			mc.player.sendOverlayMessage(Component.literal("Minimap zoom: " + fmt(cfg.minimapZoom) + " blocks/pixel"));
		}
		while (TOGGLE_SEED_LAYER.consumeClick()) {
			cfg.worldMapSeedLayer = !cfg.worldMapSeedLayer;
			cfg.minimapUseSeedLayer = cfg.worldMapSeedLayer;
			SeedMapConfig.save();
			mc.player.sendOverlayMessage(Component.literal("Seed layer: " + (cfg.worldMapSeedLayer ? "on" : "off")));
		}
		while (TOGGLE_MINIMAP.consumeClick()) {
			cfg.minimapEnabled = !cfg.minimapEnabled;
			SeedMapConfig.save();
		}
	}

	private static String fmt(float f) {
		return f == (int) f ? Integer.toString((int) f) : Float.toString(f);
	}

	/** Called when the colour mode or resource packs change. */
	public static void colorsChanged() {
		ColorMapper.invalidate();
		MapWorld w = MapWorld.current();
		if (w != null) {
			w.seed.invalidateColors();
		}
	}
}
