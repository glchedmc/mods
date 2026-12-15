package dev.glchd.voicechanger.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.voicechanger.AudioEngine;
import dev.glchd.voicechanger.HubControl;
import dev.glchd.voicechanger.SvcBridge;
import dev.glchd.voicechanger.VcConfig;
import dev.glchd.voicechanger.VoiceChanger;
import dev.glchd.voicechanger.VoiceChangerScreen;
import dev.glchd.voicechanger.dsp.VoiceSettings;
import dev.glchd.voicechanger.ui.ThemedScreen;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives Voice Changer through real key presses, clicks and typing, and pushes mic frames through Simple Voice Chat's own plugin dispatcher. */
public class VoiceChangerGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VoiceChangerTest");
	private static final Path OUT = Path.of("/workspace/voice-changer-test");
	private static final String TAG = System.getProperty("vc.test.tag", "single");
	private static final int SCALE = 2;
	private static final int R = 48000;
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean c, String what) {
		if (c) pass++; else fail++;
		results.add((c ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", c ? "PASS" : "FAIL", what);
	}

	private void info(String s) {
		results.add("INFO  " + s);
		LOG.info("[test] INFO {}", s);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.toastManager().clear());
		ctx.waitTicks(3);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of("voice-changer-" + TAG + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private boolean screenOpen(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof VoiceChangerScreen);
	}

	private int[] rect(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> {
			int[] v = ThemedScreen.RECTS.get(id);
			return v == null ? null : v.clone();
		});
	}

	/** Moves a widget into view with the real mouse wheel and returns its rect. */
	private int[] find(ClientGameTestContext ctx, String id) {
		for (int attempt = 0; attempt < 60; attempt++) {
			ctx.waitTicks(2);
			int[] r = rect(ctx, id);
			int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
			if (r != null && r[1] > 30 && r[1] + r[3] < guiH - 24) {
				return r;
			}
			int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
			ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
			ctx.getInput().scroll(r != null && r[1] <= 30 ? 1 : -1);
		}
		info("could not find " + id);
		return null;
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		return clickAt(ctx, id, 0.5);
	}

	/** Clicks a widget at a fraction of its width (for slider tracks). */
	private boolean clickAt(ClientGameTestContext ctx, String id, double fx) {
		int[] r = find(ctx, id);
		if (r == null) {
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] * fx) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
		return true;
	}

	private void scrollTop(ClientGameTestContext ctx) {
		int guiW = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
		int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
		ctx.getInput().setCursorPos(guiW / 2.0 * SCALE, guiH / 2.0 * SCALE);
		for (int i = 0; i < 40; i++) {
			ctx.getInput().scroll(1);
		}
		ctx.waitTicks(2);
	}

	// ------------------------------------------------------------------ SVC's real dispatcher
	private Object pluginManager;
	private Method onClientSound;

	private boolean svcReady() {
		if (onClientSound != null) {
			return true;
		}
		try {
			Class<?> c = Class.forName("de.maxhenkel.voicechat.plugins.ClientPluginManager");
			for (Method m : c.getDeclaredMethods()) {
				if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getReturnType() == c && m.getParameterCount() == 0) {
					m.setAccessible(true);
					pluginManager = m.invoke(null);
				}
			}
			onClientSound = c.getMethod("onClientSound", short[].class, boolean.class);
			return pluginManager != null;
		} catch (Throwable t) {
			info("SVC dispatcher not reachable: " + t);
			return false;
		}
	}

	/** Sends {@code seconds} of a sine, in 960-sample frames, through SVC's ClientSoundEvent dispatch; returns what SVC would encode. */
	private short[] throughSvc(double hz, double seconds) throws Exception {
		int n = (int) (R * seconds) / 960 * 960;
		short[] out = new short[n];
		for (int pos = 0; pos < n; pos += 960) {
			short[] f = new short[960];
			for (int i = 0; i < 960; i++) {
				f[i] = (short) Math.round(0.4 * 32767 * Math.sin(2 * Math.PI * hz * (pos + i) / R));
			}
			short[] o = (short[]) onClientSound.invoke(pluginManager, f, false);
			System.arraycopy(o, 0, out, pos, 960);
		}
		return out;
	}

	private static double freq(short[] x, int from, double lo, double hi) {
		int n = 16384;
		double best = 0, bf = lo;
		for (double f = lo; f <= hi; f += 0.5) {
			double re = 0, im = 0;
			for (int i = 0; i < n; i++) {
				double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n);
				re += x[from + i] * w * Math.cos(2 * Math.PI * f * i / R);
				im -= x[from + i] * w * Math.sin(2 * Math.PI * f * i / R);
			}
			double m = Math.hypot(re, im);
			if (m > best) {
				best = m;
				bf = f;
			}
		}
		return bf;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.resizeGui();
			});
			info("mods loaded: " + FabricLoader.getInstance().getAllMods().size() + ", Minecraft " + FabricLoader.getInstance().getModContainer("minecraft").get().getMetadata().getVersion().getFriendlyString());
			for (String id : new String[]{"voicechat", "voice_changer", "mod_hub", "modmenu", "sodium", "litematica", "fps_boost"}) {
				FabricLoader.getInstance().getModContainer(id).ifPresent(m -> info("present: " + id + " " + m.getMetadata().getVersion().getFriendlyString()));
			}
			try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
				sp.getConnection().waitForChunksRender();
				ok(true, "singleplayer world loaded with Voice Changer");
				run(ctx);
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Voice Changer game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	private void run(ClientGameTestContext ctx) throws Exception {
		boolean svc = SvcBridge.installed();
		ctx.runOnClient(mc -> {
			VcConfig c = VcConfig.get();
			c.enabled = true;
			c.custom.clear();
			c.monitor = false;
			c.apply("Off");
			VcConfig.save();
		});
		ctx.waitTicks(10);

		// ------------------------------------------------ keys
		ctx.runOnClient(mc -> {
			Map<String, List<String>> byKey = new HashMap<>();
			for (KeyMapping k : mc.options.keyMappings) {
				if (!k.isUnbound()) {
					byKey.computeIfAbsent(k.saveString(), x -> new ArrayList<>()).add(k.getName());
				}
			}
			for (KeyMapping mine : new KeyMapping[]{VoiceChanger.MENU, VoiceChanger.TOGGLE}) {
				List<String> same = byKey.get(mine.saveString());
				ok(same != null && same.size() == 1, "default key " + mine.saveString() + " (" + mine.getName() + ") is used by nothing else: " + same);
			}
			info("key mappings loaded: " + mc.options.keyMappings.length);
		});
		ok(FabricLoader.getInstance().getModContainer("voice_changer").get().getMetadata().getCustomValue("mod_hub:control") != null, "Mod Hub control block is in fabric.mod.json");
		ok(FabricLoader.getInstance().getModContainer("voice_changer").get().getMetadata().getAuthors().stream().map(a -> a.getName()).toList().equals(List.of("GLCHD", "Grok")), "authors are GLCHD, Grok");

		if (svc) {
			ok(SvcBridge.hooked(), "Simple Voice Chat " + SvcBridge.version() + " loaded the Voice Changer plugin (voicechat entrypoint)");
			ok(SvcBridge.micTestHooked(), "SVC's Test microphone thread is hooked (preview plays the changed voice)");
		} else {
			ok(!SvcBridge.hooked(), "without Simple Voice Chat the mod still loads and stays idle");
		}

		// ------------------------------------------------ menu via the real key
		ctx.getInput().pressKey(InputConstants.KEY_RBRACKET);
		ctx.waitFor(mc -> mc.gui.screen() instanceof VoiceChangerScreen, 60);
		ok(screenOpen(ctx), "pressing ] opens the Voice Changer menu");
		String status = ctx.computeOnClient(mc -> SvcBridge.status());
		ok(svc ? status.contains("hooked") : status.contains("required"), "menu status row says: " + status);
		if (!svc) {
			shot(ctx, "01-menu-no-svc");
		}

		ok(click(ctx, "btn:Deep Voice"), "clicked the Deep Voice preset");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.pitch == -5 && VcConfig.get().preset.equals("Deep Voice")), "Deep Voice preset loaded: pitch -5 st");

		if (svc && svcReady()) {
			short[] y = throughSvc(220, 1.5);
			double f = freq(y, R / 4, 100, 400);
			double want = 220 * Math.pow(2, -5 / 12.0);
			ok(Math.abs(f - want) < 3, String.format(Locale.ROOT, "through SVC's ClientSoundEvent: 220 Hz comes out at %.1f Hz (want %.1f)", f, want));
			int peak = 0;
			for (short s : y) peak = Math.max(peak, Math.abs(s));
			ok(peak < 32700, "no clipping through SVC (peak " + peak + ")");
		}

		ok(click(ctx, "btn:Chipmunk"), "clicked Chipmunk");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.pitch == 8), "Chipmunk loaded: pitch +8 st");
		if (svc && svcReady()) {
			short[] y = throughSvc(220, 1.5);
			double f = freq(y, R / 4, 100, 600);
			double want = 220 * Math.pow(2, 8 / 12.0);
			ok(Math.abs(f - want) < 4, String.format(Locale.ROOT, "through SVC: 220 Hz -> %.1f Hz (want %.1f)", f, want));
		}

		// sliders, dragged by the real mouse
		ok(clickAt(ctx, "slider:Pitch", 0.0), "clicked the left end of the Pitch slider");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.pitch == -12 && VcConfig.get().preset.equals("Custom")), "Pitch is now -12 st and the preset shows Custom (" + ctx.computeOnClient(mc -> VcConfig.get().voice.pitch) + ")");
		ok(clickAt(ctx, "slider:Pitch", 0.75), "clicked 3/4 along the Pitch slider");
		double p = ctx.computeOnClient(mc -> VcConfig.get().voice.pitch);
		ok(p >= 5 && p <= 7, "Pitch is now about +6 st (" + p + ")");
		ok(clickAt(ctx, "slider:Echo", 0.5), "clicked the middle of the Echo slider");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.echoMix) == 50, "Echo is 50 %");
		ok(clickAt(ctx, "slider:Reverb", 0.3), "clicked the Reverb slider");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.reverb) == 30, "Reverb is 30 %");

		// save my own preset by typing a name
		scrollTop(ctx);
		ok(click(ctx, "field:Save the sliders as my preset"), "clicked the preset name box");
		ctx.getInput().typeChars("Villager");
		ctx.waitTicks(2);
		ok(click(ctx, "btn:Save preset"), "clicked Save preset");
		ok(ctx.computeOnClient(mc -> VcConfig.get().custom.containsKey("Villager") && VcConfig.get().custom.get("Villager").echoMix == 50), "my preset 'Villager' is saved with the echo setting");
		ok(click(ctx, "btn:Off"), "clicked Off");
		ok(ctx.computeOnClient(mc -> VcConfig.get().voice.isNeutral()), "Off preset: voice neutral");
		ok(click(ctx, "btn:Villager"), "clicked my 'Villager' preset");
		ok(ctx.computeOnClient(mc -> VcConfig.get().preset.equals("Villager") && VcConfig.get().voice.echoMix == 50), "Villager preset loaded back");
		ok(Files.readString(FabricLoader.getInstance().getConfigDir().resolve("voice-changer.json")).contains("Villager"), "saved to config/voice-changer.json");

		// hear myself toggle
		ok(click(ctx, "toggle:Hear myself while talking"), "clicked Hear myself");
		ok(ctx.computeOnClient(mc -> VcConfig.get().monitor), "Hear myself is on");
		if (svc && svcReady()) {
			throughSvc(200, 0.3);
			ok(true, "frames with Hear myself on went through SVC without errors");
		}
		ok(click(ctx, "toggle:Hear myself while talking"), "clicked Hear myself again");
		ok(!ctx.computeOnClient(mc -> VcConfig.get().monitor), "Hear myself is off");

		// screenshot: Demon preset with the level meter moving
		scrollTop(ctx);
		ok(click(ctx, "btn:Demon"), "clicked Demon");
		if (svc && svcReady()) {
			throughSvc(160, 0.2);
		}
		scrollTop(ctx);
		if (svc && svcReady()) {
			throughSvc(160, 0.1);
		}
		shot(ctx, "01-menu");
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitFor(mc -> mc.gui.screen() == null, 60);
		ok(!screenOpen(ctx), "Esc closes the menu");

		// toggle key flips the master switch; off = SVC gets the mic untouched
		ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
		ctx.waitTicks(3);
		ok(!ctx.computeOnClient(mc -> VcConfig.get().enabled), "pressing Right arrow turns the voice changer off");
		if (svc && svcReady()) {
			short[] f = new short[960];
			for (int i = 0; i < 960; i++) f[i] = (short) (i * 7);
			short[] o = (short[]) onClientSound.invoke(pluginManager, f, false);
			ok(java.util.Arrays.equals(f, o), "while off, SVC sends the mic audio unchanged");
		}
		ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> VcConfig.get().enabled), "pressing Right arrow again turns it back on");

		// Mod Hub control (same reflection Mod Hub uses)
		HubControl.setEnabled(false);
		ok(!VcConfig.get().enabled && !HubControl.isEnabled(), "Mod Hub switch off turns the changer off");
		HubControl.setEnabled(true);
		ok(VcConfig.get().enabled, "Mod Hub switch on turns it back on");

		// Mod Menu factory
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			Screen s = ctx.computeOnClient(mc -> new dev.glchd.voicechanger.ModMenuCompat().getModConfigScreenFactory().create(null));
			ok(s instanceof VoiceChangerScreen, "Mod Menu opens the Voice Changer screen");
		}
		if (svc) {
			Screen s = ctx.computeOnClient(mc -> SvcBridge.settingsScreen(null));
			ok(s != null, "'Open SVC mic test' can open SVC's voice chat settings (" + (s == null ? "null" : s.getClass().getSimpleName()) + ")");
		}
		info("frames changed: " + AudioEngine.framesProcessed + ", passed through: " + AudioEngine.framesPassedThrough);
		ctx.runOnClient(mc -> {
			VcConfig.get().apply("Off");
			VcConfig.save();
		});
	}
}
