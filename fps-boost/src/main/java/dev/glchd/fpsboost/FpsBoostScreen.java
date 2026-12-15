package dev.glchd.fpsboost;

import dev.glchd.fpsboost.ui.ThemedScreen;
import java.util.Locale;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.level.ParticleStatus;
import org.jspecify.annotations.Nullable;

public class FpsBoostScreen extends ThemedScreen {
	public FpsBoostScreen(@Nullable Screen parent) {
		super("FPS Boost", parent);
	}

	@Override
	protected String subtitle() {
		return "presets, live FPS and smart culling";
	}

	private static Options o() {
		return Minecraft.getInstance().options;
	}

	@Override
	protected void build() {
		FpsConfig c = FpsConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch: off = no overlay, no culling, no auto distance");

		var pre = section("PRESETS");
		buttons(pre, new String[]{"Max FPS", "Balanced", "Max Distance"}, new Runnable[]{
			() -> Presets.apply(Presets.Preset.MAX_FPS),
			() -> Presets.apply(Presets.Preset.BALANCED),
			() -> Presets.apply(Presets.Preset.MAX_DISTANCE)
		}, new String[]{
			"Render 8, sim 5, unlimited FPS, no clouds, minimal particles, fast leaves, all culling on" + (DhBridge.loaded() ? ", Distant Horizons off" : ""),
			"Best for servers on an M1 Max: render 12, sim 8, capped at 120 FPS to match the screen" + (DhBridge.loaded() ? ", Distant Horizons 64 chunks" : ""),
			DhBridge.loaded() ? "Render 12 + Distant Horizons 256 chunks of cheap far terrain, 120 FPS cap" : "Render 16, sim 8, 120 FPS cap (install Distant Horizons for a much farther view)"
		});
		buttons(pre, new String[]{"Undo preset"}, new Runnable[]{Presets::undo}, new String[]{"Put back every setting you had before the first preset"});
		info(pre, "Last preset", () -> c.lastPreset.isEmpty() ? "none" : c.lastPreset);
		info(pre, "Detected", () -> (FpsBoost.sodiumLoaded() ? "Sodium " : "no Sodium ") + (DhBridge.loaded() ? "· Distant Horizons " : "") + (FpsBoost.dynamicFpsLoaded() ? "· Dynamic FPS" : ""));

		var ov = section("FPS OVERLAY");
		toggle(ov, "Show overlay", () -> c.overlay, v -> c.overlay = v, "Live FPS in the corner (" + FpsBoost.OVERLAY.getTranslatedKeyMessage().getString() + " toggles)");
		toggle(ov, "Panel background", () -> c.overlayPanel, v -> c.overlayPanel = v, "Off = plain text with a shadow");
		toggle(ov, "Frame time", () -> c.overlayFrameTime, v -> c.overlayFrameTime = v, "Average and worst milliseconds per frame");
		toggle(ov, "1% low", () -> c.overlayLows, v -> c.overlayLows = v, "FPS of the slowest 1% of frames: shows stutter");
		toggle(ov, "Render / sim distance", () -> c.overlayDistance, v -> c.overlayDistance = v, null);
		slider(ov, "Position X", 0, 1000, 2, () -> c.overlayX, v -> c.overlayX = (int) v, " px", null);
		slider(ov, "Position Y", 0, 600, 2, () -> c.overlayY, v -> c.overlayY = (int) v, " px", null);
		slider(ov, "Scale", 50, 300, 10, () -> c.overlayScale, v -> c.overlayScale = (int) v, " %", null);
		slider(ov, "Opacity", 0, 100, 5, () -> Math.round(c.overlayOpacity * 100), v -> c.overlayOpacity = (float) (v / 100.0), " %", null);
		color(ov, "Color", () -> c.overlayColor, v -> c.overlayColor = v & 0xFFFFFF, 0x7DDC9A, null);

		var fr = section("FRAME RATE");
		slider(fr, "Max frame rate", 10, 260, 10, () -> o().framerateLimit().get(), v -> o().framerateLimit().set((int) v), "", "260 = Unlimited. 120 matches the MacBook's ProMotion screen and keeps it cooler");
		buttons(fr, new String[]{"120 (ProMotion)", "Unlimited"}, new Runnable[]{
			() -> o().framerateLimit().set(120), () -> o().framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF)
		}, null);
		toggle(fr, "VSync", () -> o().enableVsync().get(), v -> o().enableVsync().set(v), "Off for the most FPS; on removes tearing but can add input lag");
		toggle(fr, "Cap FPS when unfocused", () -> c.unfocusedCap, v -> c.unfocusedCap = v,
			FpsBoost.dynamicFpsLoaded() ? "Dynamic FPS is installed and already does this, so this is skipped" : "Saves battery and heat while you are in another app");
		slider(fr, "Unfocused FPS", 1, 60, 1, () -> c.unfocusedFps, v -> c.unfocusedFps = (int) v, "", null);

		var dist = section("DISTANCE");
		slider(dist, "Render distance", 2, 32, 1, () -> o().renderDistance().get(), v -> {
			o().renderDistance().set((int) v);
			if (c.autoDistance) {
				c.autoMax = (int) v;
			}
		}, " chunks", "Biggest FPS setting. 12-16 plus Distant Horizons looks huge and runs fast");
		slider(dist, "Simulation distance", 5, 32, 1, () -> o().simulationDistance().get(), v -> o().simulationDistance().set((int) v), " chunks",
			"Only matters in singleplayer (the server picks its own). Lower = less CPU work");
		slider(dist, "Entity distance", 50, 500, 25, () -> Math.round(o().entityDistanceScaling().get() * 100), v -> o().entityDistanceScaling().set(v / 100.0), " %", null);
		toggle(dist, "Auto render distance", () -> c.autoDistance, v -> {
			c.autoDistance = v;
			FpsBoost.autoDistanceChanged(v);
		}, "Lowers render distance when FPS stays under the target, raises it back when there is room");
		slider(dist, "Target FPS", 30, 300, 10, () -> c.autoTarget, v -> c.autoTarget = (int) v, "", null);
		slider(dist, "Lowest distance", 2, 16, 1, () -> c.autoMin, v -> c.autoMin = (int) v, " chunks", null);

		var cull = section("SMART CULLING (client only)");
		toggle(cull, "Only render what you can see", () -> c.occlusion, v -> c.occlusion = v,
			Occlusion.entityCullingModLoaded() ? "The Entity Culling mod is installed and already hides things behind walls, so this is skipped"
				: "Skip mobs, items, chests and signs that are completely behind solid blocks (Sodium already skips hidden chunks)");
		toggle(cull, "Cull far particles", () -> c.cullParticles, v -> c.cullParticles = v, "Skip particles farther away than the slider");
		slider(cull, "Particle distance", 4, 128, 4, () -> c.particleDistance, v -> c.particleDistance = (int) v, " blocks", null);
		toggle(cull, "Cull far entities", () -> c.cullEntities, v -> c.cullEntities = v, "Don't draw mobs, items and armor stands beyond the slider. Glowing (ESP) entities always show");
		slider(cull, "Entity distance ", 8, 256, 8, () -> c.entityDistance, v -> c.entityDistance = (int) v, " blocks", null);
		toggle(cull, "Always show players", () -> c.keepPlayers, v -> c.keepPlayers = v, "Never hide other players, however far");
		toggle(cull, "Cull far block entities", () -> c.cullBlockEntities, v -> c.cullBlockEntities = v, "Don't draw chests, signs, banners, heads etc. beyond the slider");
		slider(cull, "Block entity distance", 4, 128, 4, () -> c.blockEntityDistance, v -> c.blockEntityDistance = (int) v, " blocks", null);

		var look = section("WORLD LOOK");
		segmented(look, "Clouds", CloudStatus.values(), () -> o().cloudStatus().get(), v -> o().cloudStatus().set(v), null);
		segmented(look, "Particles", ParticleStatus.values(), () -> o().particles().get(), v -> o().particles().set(v), null);
		toggle(look, "Hide rain and snow", () -> c.hideWeather, v -> c.hideWeather = v, "Stops drawing weather (the server still has it)");
		toggle(look, "Vignette", () -> o().vignette().get(), v -> o().vignette().set(v), "Dark screen corners");
		toggle(look, "Entity shadows", () -> o().entityShadows().get(), v -> o().entityShadows().set(v), null);
		toggle(look, "Smooth lighting", () -> o().ambientOcclusion().get(), v -> o().ambientOcclusion().set(v), null);
		toggle(look, "Fancy leaves", () -> o().cutoutLeaves().get(), v -> o().cutoutLeaves().set(v), "Off = solid leaves, faster");
		slider(look, "Chunk fade-in", 0, 2, 0.05, () -> o().chunkSectionFadeInTime().get(), v -> o().chunkSectionFadeInTime().set(v), " s", null);
		note(look, "Fog: Sodium Extra > Render > Fog. Shaders (Iris) cost a lot of FPS: keep them off for max FPS.");

		var mp = section("MAX POWER");
		toggle(mp, "Max Power", () -> c.maxPower, v -> {
			c.maxPower = v;
			FpsConfig.save();
			MaxPower.sync();
		}, "Let Minecraft use more of the Mac. Everything here turns off cleanly when you switch it off");
		toggle(mp, "More chunk builder threads", () -> c.mpChunkThreads, v -> {
			c.mpChunkThreads = v;
			FpsConfig.save();
			MaxPower.sync();
		}, "Sodium builds chunks on " + MaxPower.wantedChunkThreads() + " threads (" + MaxPower.cores() + " cores). Chunks reload once");
		toggle(mp, "High thread priority", () -> c.mpThreadPriority, v -> {
			c.mpThreadPriority = v;
			FpsConfig.save();
			MaxPower.sync();
		}, "Java max priority on the render and chunk threads. The OS may treat this as a hint only");
		toggle(mp, "Keep Mac awake (caffeinate)", () -> c.mpCaffeinate, v -> {
			c.mpCaffeinate = v;
			FpsConfig.save();
			MaxPower.sync();
		}, MaxPower.isMac() ? "Runs caffeinate -i while the game is open, stops when you quit or switch off" : "Only on macOS");
		info(mp, "Chunk threads", () -> {
			int t = MaxPower.sodiumChunkThreads();
			return t < 0 ? "needs Sodium" : (t == 0 ? "Sodium auto" : t + " threads");
		});
		info(mp, "Boosted threads", () -> MaxPower.boostedThreads() == 0 ? "off" : MaxPower.boostedThreads() + " at max priority");
		info(mp, "caffeinate", () -> !MaxPower.isMac() ? "not a Mac" : MaxPower.caffeinateRunning() ? "running" : "off");
		info(mp, "Process priority", () -> "not possible: macOS needs admin (sudo)");
		note(mp, "Launcher JVM args: " + MaxPower.jvmArgs() + ". Plug in power and use High Power mode (Battery settings) if your Mac has it.");

		var stat = section("STATUS");
		info(stat, "Now", () -> Minecraft.getInstance().getFps() + " FPS  ·  " + String.format(Locale.ROOT, "%.1f ms", FpsOverlay.avgMs()));
		info(stat, "Culled (session)", () -> FpsBoost.culledParticles + " particles · " + FpsBoost.culledEntities + " entities · " + FpsBoost.culledBlockEntities + " block ents · " + (FpsBoost.occludedEntities + FpsBoost.occludedBlockEntities) + " behind walls");

		var keys = section("KEYS");
		keyInfo(keys, "Open this menu", FpsBoost.MENU);
		keyInfo(keys, "Show / hide overlay", FpsBoost.OVERLAY);
		note(keys, "Also in Mod Hub (F8, Fn+F8 on a Mac) and Mod Menu.");
	}

	@Override
	protected void save() {
		FpsConfig.save();
		o().save();
	}

	@Override
	protected String footerLeft() {
		return "F8 Mod Hub   ·   " + FpsBoost.OVERLAY.getTranslatedKeyMessage().getString() + " overlay   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return Minecraft.getInstance().getFps() + " FPS";
	}
}
