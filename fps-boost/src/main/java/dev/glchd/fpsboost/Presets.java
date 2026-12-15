package dev.glchd.fpsboost;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.server.level.ParticleStatus;

/**
 * One-click presets. Each preset sets vanilla video options (Sodium reads these too), the FPS Boost
 * culling sliders and, when Distant Horizons is installed, its LOD radius. The first preset remembers what
 * you had so "Undo" can put it back.
 */
public final class Presets {
	private Presets() {
	}

	public enum Preset {
		MAX_FPS("Max FPS"), BALANCED("Balanced"), MAX_DISTANCE("Max Distance");

		public final String label;

		Preset(String label) {
			this.label = label;
		}
	}

	private record Opt(String key, Supplier<String> get, Consumer<String> set) {
	}

	private static <T> Opt opt(String key, OptionInstance<T> o, java.util.function.Function<String, T> parse, java.util.function.Function<T, String> fmt) {
		return new Opt(key, () -> fmt.apply(o.get()), s -> {
			try {
				o.set(parse.apply(s));
			} catch (RuntimeException e) {
				FpsBoost.LOGGER.warn("Could not restore {}={}: {}", key, s, e.toString());
			}
		});
	}

	private static Opt i(String k, OptionInstance<Integer> o) {
		return opt(k, o, Integer::parseInt, String::valueOf);
	}

	private static Opt d(String k, OptionInstance<Double> o) {
		return opt(k, o, Double::parseDouble, String::valueOf);
	}

	private static Opt b(String k, OptionInstance<Boolean> o) {
		return opt(k, o, Boolean::parseBoolean, String::valueOf);
	}

	private static List<Opt> opts() {
		Options o = Minecraft.getInstance().options;
		FpsConfig c = FpsConfig.get();
		List<Opt> l = new ArrayList<>();
		l.add(i("renderDistance", o.renderDistance()));
		l.add(i("simulationDistance", o.simulationDistance()));
		l.add(i("framerateLimit", o.framerateLimit()));
		l.add(b("vsync", o.enableVsync()));
		l.add(opt("clouds", o.cloudStatus(), CloudStatus::valueOf, Enum::name));
		l.add(i("cloudRange", o.cloudRange()));
		l.add(opt("particles", o.particles(), ParticleStatus::valueOf, Enum::name));
		l.add(b("entityShadows", o.entityShadows()));
		l.add(d("entityDistance", o.entityDistanceScaling()));
		l.add(i("biomeBlend", o.biomeBlendRadius()));
		l.add(b("ao", o.ambientOcclusion()));
		l.add(b("cutoutLeaves", o.cutoutLeaves()));
		l.add(b("improvedTransparency", o.improvedTransparency()));
		l.add(i("weatherRadius", o.weatherRadius()));
		l.add(b("vignette", o.vignette()));
		l.add(d("chunkFade", o.chunkSectionFadeInTime()));
		l.add(i("menuBlur", o.menuBackgroundBlurriness()));
		l.add(opt("chunkUpdates", o.prioritizeChunkUpdates(), PrioritizeChunkUpdates::valueOf, Enum::name));
		l.add(new Opt("fb.cullParticles", () -> "" + c.cullParticles, s -> c.cullParticles = Boolean.parseBoolean(s)));
		l.add(new Opt("fb.particleDistance", () -> "" + c.particleDistance, s -> c.particleDistance = Integer.parseInt(s)));
		l.add(new Opt("fb.cullEntities", () -> "" + c.cullEntities, s -> c.cullEntities = Boolean.parseBoolean(s)));
		l.add(new Opt("fb.entityDistance", () -> "" + c.entityDistance, s -> c.entityDistance = Integer.parseInt(s)));
		l.add(new Opt("fb.cullBlockEntities", () -> "" + c.cullBlockEntities, s -> c.cullBlockEntities = Boolean.parseBoolean(s)));
		l.add(new Opt("fb.blockEntityDistance", () -> "" + c.blockEntityDistance, s -> c.blockEntityDistance = Integer.parseInt(s)));
		l.add(new Opt("fb.occlusion", () -> "" + c.occlusion, s -> c.occlusion = Boolean.parseBoolean(s)));
		l.add(new Opt("fb.hideWeather", () -> "" + c.hideWeather, s -> c.hideWeather = Boolean.parseBoolean(s)));
		if (DhBridge.loaded()) {
			l.add(new Opt("dh.radius", () -> "" + DhBridge.lodRadius(), s -> {
				int v = Integer.parseInt(s);
				if (v > 0) {
					DhBridge.setLodRadius(v);
				}
			}));
			l.add(new Opt("dh.enabled", () -> String.valueOf(DhBridge.renderingEnabled()), s -> {
				if (!"null".equals(s)) {
					DhBridge.setRenderingEnabled(Boolean.parseBoolean(s));
				}
			}));
		}
		return l;
	}

	public static boolean canUndo() {
		return !FpsConfig.get().undo.isEmpty();
	}

	public static void apply(Preset p) {
		Minecraft mc = Minecraft.getInstance();
		Options o = mc.options;
		FpsConfig c = FpsConfig.get();
		if (c.undo.isEmpty()) {
			Map<String, String> snap = new LinkedHashMap<>();
			for (Opt x : opts()) {
				snap.put(x.key(), x.get().get());
			}
			c.undo = snap;
		}
		switch (p) {
			case MAX_FPS -> {
				o.renderDistance().set(8);
				o.simulationDistance().set(5);
				o.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
				o.enableVsync().set(false);
				o.cloudStatus().set(CloudStatus.OFF);
				o.particles().set(ParticleStatus.MINIMAL);
				o.entityShadows().set(false);
				o.entityDistanceScaling().set(0.5);
				o.biomeBlendRadius().set(0);
				o.ambientOcclusion().set(false);
				o.cutoutLeaves().set(false);
				o.improvedTransparency().set(false);
				o.weatherRadius().set(3);
				o.vignette().set(false);
				o.chunkSectionFadeInTime().set(0.0);
				o.menuBackgroundBlurriness().set(0);
				o.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NONE);
				c.cullParticles = true;
				c.particleDistance = 24;
				c.cullEntities = true;
				c.entityDistance = 48;
				c.cullBlockEntities = true;
				c.blockEntityDistance = 24;
				c.hideWeather = true;
				c.occlusion = true;
				if (DhBridge.loaded()) {
					DhBridge.setRenderingEnabled(false);
				}
			}
			case BALANCED -> {
				o.renderDistance().set(12);
				o.simulationDistance().set(8);
				o.framerateLimit().set(120);
				o.enableVsync().set(false);
				o.cloudStatus().set(CloudStatus.FAST);
				o.cloudRange().set(32);
				o.particles().set(ParticleStatus.DECREASED);
				o.entityShadows().set(true);
				o.entityDistanceScaling().set(0.75);
				o.biomeBlendRadius().set(2);
				o.ambientOcclusion().set(true);
				o.cutoutLeaves().set(true);
				o.improvedTransparency().set(false);
				o.weatherRadius().set(5);
				o.vignette().set(false);
				o.chunkSectionFadeInTime().set(0.25);
				o.menuBackgroundBlurriness().set(2);
				o.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.PLAYER_AFFECTED);
				c.cullParticles = true;
				c.particleDistance = 48;
				c.cullEntities = true;
				c.entityDistance = 96;
				c.cullBlockEntities = true;
				c.blockEntityDistance = 48;
				c.hideWeather = false;
				c.occlusion = true;
				if (DhBridge.loaded()) {
					DhBridge.setRenderingEnabled(true);
					DhBridge.setLodRadius(64);
				}
			}
			case MAX_DISTANCE -> {
				o.renderDistance().set(DhBridge.loaded() ? 12 : 16);
				o.simulationDistance().set(8);
				o.framerateLimit().set(120);
				o.enableVsync().set(false);
				o.cloudStatus().set(CloudStatus.FAST);
				o.cloudRange().set(128);
				o.particles().set(ParticleStatus.DECREASED);
				o.entityShadows().set(true);
				o.entityDistanceScaling().set(1.0);
				o.biomeBlendRadius().set(2);
				o.ambientOcclusion().set(true);
				o.cutoutLeaves().set(true);
				o.improvedTransparency().set(false);
				o.weatherRadius().set(5);
				o.vignette().set(false);
				o.chunkSectionFadeInTime().set(0.25);
				o.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.PLAYER_AFFECTED);
				c.cullParticles = true;
				c.particleDistance = 48;
				c.cullEntities = true;
				c.entityDistance = 128;
				c.cullBlockEntities = true;
				c.blockEntityDistance = 64;
				c.hideWeather = false;
				c.occlusion = true;
				if (DhBridge.loaded()) {
					DhBridge.setRenderingEnabled(true);
					DhBridge.setLodRadius(256);
				}
			}
		}
		c.lastPreset = p.label;
		if (c.autoDistance) {
			c.autoMax = Math.max(c.autoMin, o.renderDistance().get());
		}
		c.enabled = true;
		FpsConfig.save();
		o.save();
		FpsBoost.LOGGER.info("Applied preset {}", p.label);
	}

	/** Puts back everything the first preset changed. */
	public static void undo() {
		FpsConfig c = FpsConfig.get();
		if (c.undo.isEmpty()) {
			return;
		}
		Map<String, String> snap = c.undo;
		for (Opt x : opts()) {
			String v = snap.get(x.key());
			if (v != null) {
				x.set().accept(v);
			}
		}
		c.undo = new LinkedHashMap<>();
		c.lastPreset = "";
		if (c.autoDistance) {
			c.autoMax = Math.max(c.autoMin, Minecraft.getInstance().options.renderDistance().get());
		}
		FpsConfig.save();
		Minecraft.getInstance().options.save();
		FpsBoost.LOGGER.info("Preset undone");
	}
}
