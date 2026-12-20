package dev.glchd.seedmap.gui;

import dev.glchd.seedmap.SeedMapMod;
import dev.glchd.seedmap.render.StructureMarkers;
import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.config.SeedMapConfig.CaveMode;
import dev.glchd.seedmap.config.SeedMapConfig.ColorMode;
import dev.glchd.seedmap.config.SeedMapConfig.Corner;
import dev.glchd.seedmap.config.SeedMapConfig.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Settings screen (also reachable through Mod Menu if installed: the mod exposes it via this class). */
public class ConfigScreen extends Screen {
	private final @Nullable Screen parent;
	private int tab;
	private int page;
	private static final String[] TABS = {"Minimap", "World map", "Waypoints", "Seed engine", "Layers"};
	private final List<java.util.function.Function<int[], net.minecraft.client.gui.components.AbstractWidget>> rows = new ArrayList<>();

	public ConfigScreen(@Nullable Screen parent) {
		super(Component.literal("Seed Map and Minimap settings"));
		this.parent = parent;
	}

	private void bool(String label, BooleanSupplier get, Consumer<Boolean> set) {
		rows.add(p -> CycleButton.booleanBuilder(Component.literal("On"), Component.literal("Off"), get.getAsBoolean())
			.create(p[0], p[1], 150, 20, Component.literal(label), (b, v) -> {
				set.accept(v);
				SeedMapConfig.save();
			}));
	}

	private <E> void choice(String label, Supplier<E> get, Consumer<E> set, E... values) {
		rows.add(p -> CycleButton.<E>builder(v -> Component.literal(pretty(v)), get.get()).withValues(values)
			.create(p[0], p[1], 150, 20, Component.literal(label), (b, v) -> {
				set.accept(v);
				SeedMapConfig.save();
			}));
	}

	private static String pretty(Object v) {
		String s = String.valueOf(v);
		if (s.isEmpty()) {
			return s;
		}
		s = s.replace('_', ' ').toLowerCase();
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private void slider(String label, double min, double max, double step, Supplier<Double> get, Consumer<Double> set, String unit) {
		rows.add(p -> new AbstractSliderButton(p[0], p[1], 150, 20, Component.literal(label + ": " + fmt(get.get()) + unit), (get.get() - min) / (max - min)) {
			@Override
			protected void updateMessage() {
				setMessage(Component.literal(label + ": " + fmt(snap()) + unit));
			}

			private double snap() {
				double v = min + value * (max - min);
				return Math.round(v / step) * step;
			}

			@Override
			protected void applyValue() {
				set.accept(snap());
				SeedMapConfig.save();
			}
		});
	}

	private static String fmt(double d) {
		return d == Math.rint(d) ? Long.toString((long) d) : String.format("%.2f", d);
	}

	private void build() {
		rows.clear();
		SeedMapConfig c = SeedMapConfig.get();
		switch (tab) {
			case 0 -> {
				bool("Minimap", () -> c.minimapEnabled, v -> c.minimapEnabled = v);
				choice("Shape", () -> c.minimapShape, v -> c.minimapShape = v, Shape.values());
				bool("Rotate with player", () -> c.minimapRotate, v -> c.minimapRotate = v);
				slider("Size", 64, 256, 8, () -> (double) c.minimapSize, v -> c.minimapSize = (int) (double) v, "");
				choice("Corner", () -> c.minimapCorner, v -> c.minimapCorner = v, Corner.values());
				choice("Zoom (blocks/px)", () -> c.minimapZoom, v -> c.minimapZoom = v, 0.25f, 0.5f, 1f, 2f, 4f, 8f, 16f);
				bool("Coordinates", () -> c.showCoords, v -> c.showCoords = v);
				bool("Biome name", () -> c.showBiome, v -> c.showBiome = v);
				bool("Compass letters", () -> c.showDirections, v -> c.showDirections = v);
				bool("Frame", () -> c.showMinimapFrame, v -> c.showMinimapFrame = v);
				bool("Entity radar", () -> c.showEntities, v -> c.showEntities = v);
				bool("  Players", () -> c.showPlayers, v -> c.showPlayers = v);
				bool("  Hostile mobs", () -> c.showHostiles, v -> c.showHostiles = v);
				bool("  Neutral mobs", () -> c.showNeutrals, v -> c.showNeutrals = v);
				bool("  Passive mobs", () -> c.showPassives, v -> c.showPassives = v);
				bool("  Bosses", () -> c.showBosses, v -> c.showBosses = v);
				bool("  Items", () -> c.showItems, v -> c.showItems = v);
				bool("Structures on minimap", () -> c.minimapShowStructures, v -> c.minimapShowStructures = v);
				slider("Structure icon size", 8, 20, 1, () -> (double) c.minimapStructureIconSize, v -> c.minimapStructureIconSize = (int) (double) v, "");
				choice("Cave mode", () -> c.caveMode, v -> c.caveMode = v, CaveMode.values());
				bool("Height shading", () -> c.heightShading, v -> c.heightShading = v);
				choice("Block colours", () -> c.colorMode, v -> {
					c.colorMode = v;
					SeedMapMod.colorsChanged();
				}, ColorMode.values());
				slider("Opacity", 0.2, 1.0, 0.05, () -> (double) c.minimapOpacity, v -> c.minimapOpacity = (float) (double) v, "");
				bool("Waypoints on minimap", () -> c.minimapShowWaypoints, v -> c.minimapShowWaypoints = v);
				bool("Seed layer on minimap", () -> c.minimapUseSeedLayer, v -> c.minimapUseSeedLayer = v);
			}
			case 1 -> {
				choice("View", () -> c.worldMapView, v -> c.worldMapView = v, SeedMapConfig.MapView.values());
				bool("Seed layer", () -> c.worldMapSeedLayer, v -> c.worldMapSeedLayer = v);
				bool("Waypoints", () -> c.worldMapShowWaypoints, v -> c.worldMapShowWaypoints = v);
				bool("Players", () -> c.worldMapShowPlayers, v -> c.worldMapShowPlayers = v);
				bool("Grid", () -> c.worldMapGrid, v -> c.worldMapGrid = v);
				bool("Height shading", () -> c.heightShading, v -> c.heightShading = v);
				bool("Blend explored / seed edges", () -> c.blendEdges, v -> c.blendEdges = v);
				bool("Smooth seed terrain", () -> c.smoothSeed, v -> c.smoothSeed = v);
				bool("Legend panel", () -> c.worldMapLegend, v -> c.worldMapLegend = v);
				bool("Structures", () -> c.showStructures, v -> c.showStructures = v);
				slider("Structure icon size", 8, 24, 1, () -> (double) c.structureIconSize, v -> c.structureIconSize = (int) (double) v, "");
				bool("Mobs", () -> c.worldMapShowMobs, v -> c.worldMapShowMobs = v);
			}
			case 2 -> {
				bool("In-world beacons", () -> c.waypointBeacons, v -> c.waypointBeacons = v);
				bool("Beacon labels", () -> c.waypointLabels, v -> c.waypointLabels = v);
				slider("Max beacon distance", 0, 5000, 100, () -> (double) c.waypointMaxDistance, v -> c.waypointMaxDistance = (int) (double) v, "");
				bool("Death waypoints", () -> c.deathWaypoints, v -> c.deathWaypoints = v);
				slider("Death waypoints kept", 1, 10, 1, () -> (double) c.maxDeathWaypoints, v -> c.maxDeathWaypoints = (int) (double) v, "");
			}
			case 4 -> {
				bool("Mob icons (else dots)", () -> c.mobIcons, v -> c.mobIcons = v);
				slider("Mob icon size", 6, 16, 1, () -> (double) c.mobIconSize, v -> c.mobIconSize = (int) (double) v, "");
				bool("Facing direction tick", () -> c.mobFacing, v -> c.mobFacing = v);
				bool("Above / below markers", () -> c.mobHeightMarkers, v -> c.mobHeightMarkers = v);
				for (dev.glchd.seedmap.seed.StructureKind k : dev.glchd.seedmap.seed.StructureKind.values()) {
					bool("Show " + k.label, () -> StructureMarkers.visible(k), v -> {
						if (v != StructureMarkers.visible(k)) {
							StructureMarkers.toggle(k);
						}
					});
				}
			}
			default -> {
				choice("Default world type (servers)", () -> c.defaultWorldPreset, v -> c.defaultWorldPreset = v, "normal", "large_biomes", "amplified");
				bool("Cache seed tiles on disk", () -> c.seedDiskCache, v -> c.seedDiskCache = v);
				slider("Nether layer Y", 20, 120, 2, () -> (double) c.netherSeedLayerY, v -> c.netherSeedLayerY = (int) (double) v, "");
				slider("Tile cache (tiles)", 500, 6000, 250, () -> (double) c.seedTileCacheSize, v -> c.seedTileCacheSize = (int) (double) v, "");
			}
		}
	}

	@Override
	protected void init() {
		build();
		int cx = width / 2;
		int tw = Math.min(90, (width - 20) / TABS.length - 2);
		int tx = cx - (tw + 2) * TABS.length / 2;
		for (int i = 0; i < TABS.length; i++) {
			final int idx = i;
			Button b = addRenderableWidget(Button.builder(Component.literal(TABS[i]), x -> {
				tab = idx;
				page = 0;
				rebuildWidgets();
			}).bounds(tx + i * (tw + 2), 8, tw, 20).build());
			b.active = i != tab;
		}
		int rowsPerPage = Math.max(2, (height - 92) / 24);
		int perPage = rowsPerPage * 2;
		int pages = Math.max(1, (rows.size() + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));
		for (int i = 0; i < perPage; i++) {
			int idx = page * perPage + i;
			if (idx >= rows.size()) {
				break;
			}
			int col = i % 2;
			int row = i / 2;
			int x = cx - 154 + col * 158;
			int y = 38 + row * 24;
			addRenderableWidget(rows.get(idx).apply(new int[]{x, y}));
		}
		int by = height - 26;
		addRenderableWidget(Button.builder(Component.literal("<"), b -> {
			page--;
			rebuildWidgets();
		}).bounds(cx - 154, by, 20, 20).build()).active = page > 0;
		addRenderableWidget(Button.builder(Component.literal(">"), b -> {
			page++;
			rebuildWidgets();
		}).bounds(cx - 130, by, 20, 20).build()).active = page < pages - 1;
		addRenderableWidget(Button.builder(Component.literal("Seed..."), b -> Minecraft.getInstance().gui.setScreen(new SeedScreen(this)))
			.bounds(cx - 104, by, 70, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(cx + 4, by, 150, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		g.centeredText(font, "Keybinds: Options > Controls > Key Binds > Seed Map and Minimap", width / 2, height - 38, 0xFF888888);
	}

	@Override
	public void onClose() {
		SeedMapConfig.save();
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
