package dev.glchd.modhub.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.modhub.ControlDiscovery;
import dev.glchd.modhub.HubScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HubClientGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("ModHubTest");
	private static final Path OUT = Path.of("/workspace/port-26.4/test-out/mod-hub-test");
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean cond, String what) {
		if (cond) {
			pass++;
		} else {
			fail++;
		}
		results.add((cond ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", cond ? "PASS" : "FAIL", what);
	}

	private void shot(ClientGameTestContext ctx, String name) {
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private static HubScreen hub(net.minecraft.client.Minecraft mc) {
		return mc.gui.screen() instanceof HubScreen h ? h : null;
	}

	private boolean state(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> {
			for (ControlDiscovery.Entry e : ControlDiscovery.discover()) {
				if (e.modId().equals(id)) {
					return e.control() != null && e.control().isEnabled();
				}
			}
			return false;
		});
	}

	/** Dispatches a real left click to the open screen at GUI coords (same path GLFW input ends in). */
	private void click(ClientGameTestContext ctx, int[] gui) {
		ctx.runOnClient(mc -> {
			var ev = new net.minecraft.client.input.MouseButtonEvent(gui[0], gui[1], new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
			String dbg = "";
			try {
				var f = dev.glchd.modhub.ui.ThemedScreen.class.getDeclaredField("hits");
				f.setAccessible(true);
				java.util.List<?> hs = (java.util.List<?>) f.get(mc.gui.screen());
				int inside = 0;
				for (Object o : hs) {
					if (((dev.glchd.modhub.ui.ThemedScreen.Hit) o).contains(gui[0], gui[1])) {
						inside++;
						var hh = (dev.glchd.modhub.ui.ThemedScreen.Hit) o;
						dbg += " left=" + (hh.left != null) + " tip=" + hh.tip + " rect=" + hh.x + "," + hh.y + "," + hh.w + "," + hh.h;
					}
				}
				dbg += " hits=" + hs.size() + " containing=" + inside;
			} catch (Exception e) {
				dbg = e.toString();
			}
			String st0 = onCount(mc);
			boolean r = mc.gui.screen().mouseClicked(ev, false);
			dbg += " on before=" + st0 + " after=" + onCount(mc);
			mc.gui.screen().mouseReleased(ev);
			results.add("    click @" + gui[0] + "," + gui[1] + " handled=" + r + " " + dbg + " screen=" + mc.gui.screen().getClass().getSimpleName());
		});
		ctx.waitTicks(3);
	}

	private static String onCount(net.minecraft.client.Minecraft mc) {
		HubScreen h = hub(mc);
		return h == null ? "?" : String.valueOf(h.entries().stream().filter(e -> e.control() != null && e.control().isEnabled()).count());
	}

	private static String readCfg(String file) {
		try {
			return Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve(file)).replaceAll("\\s+", "");
		} catch (Exception e) {
			return "";
		}
	}

	private static Object swiftCfg() throws Exception {
		return Class.forName("dev.glchd.swifthand.SwiftHandConfig").getMethod("get").invoke(null);
	}

	private boolean swiftFlag(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> {
			try {
				Object c = swiftCfg();
				return c.getClass().getField("enabled").getBoolean(c);
			} catch (Exception e) {
				return true;
			}
		});
	}

	private void setSwiftFlag(ClientGameTestContext ctx, boolean v) {
		ctx.runOnClient(mc -> {
			try {
				Object c = swiftCfg();
				c.getClass().getField("enabled").setBoolean(c, v);
			} catch (Exception ignored) {
			}
		});
	}

	private void setSearch(ClientGameTestContext ctx, String q) {
		ctx.runOnClient(mc -> {
			for (var w : hub(mc).children()) {
				if (w instanceof EditBox b) {
					b.setValue(q);
				}
			}
		});
		ctx.waitTicks(3);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		// 26.4 port: force every pending mixin target to load and apply now, so a broken mixin in any mod fails here
		ctx.runOnClient(mc -> {
			org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment().audit();
		});
		results.add("Mixin audit: every mixin target loaded and applied");
		try (TestSingleplayerContext sp = ctx.worldBuilder()
			.setUseConsistentSettings(true)
			.adjustSettings(s -> {
				s.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
				s.setAllowCommands(true);
			})
			.create()) {
			sp.getConnection().waitForChunksRender();
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			ctx.waitTicks(20);

			// 1) F8 opens the hub
			ctx.getInput().pressKey(InputConstants.KEY_F8);
			ctx.waitTicks(5);
			ok(ctx.computeOnClient(mc -> hub(mc) != null), "F8 opens Mod Hub");
			List<String> rows = ctx.computeOnClient(mc -> {
				List<String> out = new ArrayList<>();
				for (ControlDiscovery.Entry e : hub(mc).entries()) {
					out.add(e.name() + " [" + e.modId() + " " + e.version() + "] switch=" + (e.control() != null) + " settings=" + (e.settings() != null));
				}
				return out;
			});
			results.add("Listed mods (" + rows.size() + "):");
			for (String r : rows) {
				results.add("    " + r);
			}
			boolean onlyMine = ctx.computeOnClient(mc -> hub(mc).entries().stream().noneMatch(e ->
				e.modId().equals("fabric-api") || e.modId().equals("minecraft") || e.modId().equals("fabricloader") || e.modId().equals("mod-hub-test")));
			ok(onlyMine, "only GLCHD's mods are listed (no Fabric API / Minecraft / loader)");
			long withSwitch = ctx.computeOnClient(mc -> hub(mc).entries().stream().filter(e -> e.control() != null).count());
			ok(withSwitch == rows.size(), "every listed mod has an on/off switch (" + withSwitch + "/" + rows.size() + ")");
			shot(ctx, "01-mod-hub-list");

			// 2) click real switches: Fast Place, Chest ESP, Horse Stats
			for (String id : new String[] {"crate-glow", "combat_clock", "breed_timer"}) {
				boolean before = state(ctx, id);
				int[] c = ctx.computeOnClient(mc -> hub(mc).switchCentres.get(id));
				if (c == null) {
					ok(false, id + ": switch not visible");
					continue;
				}
				click(ctx, c);
				boolean after = state(ctx, id);
				ok(before && !after, id + ": clicking the switch turns it OFF (" + before + " -> " + after + ")");
			}
			ok(readCfg("crate-glow.json").contains("\"enabled\":false"), "Chest ESP OFF saved to config/crate-glow.json");
			shot(ctx, "02-three-mods-switched-off");
			// Fast Place is below the fold: filter to it, then click its switch
			setSearch(ctx, "fast");
			int[] fp = ctx.computeOnClient(mc -> hub(mc).switchCentres.get("swift_hand"));
			click(ctx, fp);
			ok(!state(ctx, "swift_hand") && !swiftFlag(ctx), "Fast Place switch OFF flips its real config flag (same flag as F12)");
			ok(readCfg("swift-hand.json").contains("\"enabled\":false"), "Fast Place OFF saved to config/swift-hand.json");
			shot(ctx, "02b-fast-place-off");
			click(ctx, fp);
			ok(state(ctx, "swift_hand") && readCfg("swift-hand.json").contains("\"enabled\":true"), "clicking again turns Fast Place back ON and saves");
			click(ctx, fp);
			setSearch(ctx, "");
			// toggle-key sync: flip via the mod's own flag, hub reads it back
			setSwiftFlag(ctx, true);
			ok(state(ctx, "swift_hand"), "flipping Fast Place's own flag (its key) shows ON in the hub");

			// 3) search filter
			ctx.runOnClient(mc -> {
				for (var w : hub(mc).children()) {
					if (w instanceof EditBox b) {
						b.setValue("horse");
					}
				}
			});
			ctx.waitTicks(3);
			boolean filtered = ctx.computeOnClient(mc -> hub(mc).switchCentres.size() == 1 && hub(mc).switchCentres.containsKey("steed_scope"));
			ok(filtered, "typing 'horse' filters the list to Horse Stats");
			shot(ctx, "03-search-horse");
			int[] hs = ctx.computeOnClient(mc -> hub(mc).switchCentres.get("steed_scope"));
			click(ctx, hs);
			boolean hsOff = !state(ctx, "steed_scope");
			click(ctx, hs);
			ok(hsOff && state(ctx, "steed_scope"), "Horse Stats switched OFF then back ON from the filtered list");
			ctx.runOnClient(mc -> {
				for (var w : hub(mc).children()) {
					if (w instanceof EditBox b) {
						b.setValue("");
					}
				}
			});
			ctx.waitTicks(2);

			// 4) Disable all / Enable all
			ctx.runOnClient(mc -> hub(mc).setAll(false));
			ctx.waitTicks(2);
			long onAfterDisable = ctx.computeOnClient(mc -> hub(mc).entries().stream().filter(e -> e.control() != null && e.control().isEnabled()).count());
			ok(onAfterDisable == 0, "Disable all turns every mod off (" + onAfterDisable + " still on)");
			shot(ctx, "05-disable-all");
			ctx.runOnClient(mc -> hub(mc).setAll(true));
			ctx.waitTicks(2);
			long onAfterEnable = ctx.computeOnClient(mc -> hub(mc).entries().stream().filter(e -> e.control() != null && e.control().isEnabled()).count());
			long total = ctx.computeOnClient(mc -> hub(mc).entries().size());
			ok(onAfterEnable == total, "Enable all turns everything back on (" + onAfterEnable + "/" + total + ")");

			// 5) Settings button opens the mod's own screen, Esc returns to the hub
			int[] sc = ctx.computeOnClient(mc -> hub(mc).settingsCentres.get("crate-glow"));
			if (sc != null) {
				click(ctx, sc);
			}
			ctx.waitTicks(3);
			String screenName = ctx.computeOnClient(mc -> mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName());
			ok(screenName.contains("CrateGlow"), "Settings button opens Chest ESP settings (" + screenName + ")");
			shot(ctx, "04-chest-esp-settings-from-hub");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(4);
			ok(ctx.computeOnClient(mc -> hub(mc) != null), "Esc from the settings screen returns to Mod Hub");
			// open every settings screen once to make sure none crash
			List<String> bad = ctx.computeOnClient(mc -> {
				List<String> out = new ArrayList<>();
				HubScreen h = hub(mc);
				for (ControlDiscovery.Entry e : h.entries()) {
					if (e.settings() == null) {
						continue;
					}
					try {
						var s = e.settings().create(h);
						if (s == null) {
							out.add(e.name() + ": null");
						} else {
							mc.gui.setScreen(s);
							mc.gui.setScreen(h);
						}
					} catch (Throwable t) {
						out.add(e.name() + ": " + t);
					}
				}
				return out;
			});
			ok(bad.isEmpty(), "every Settings screen opens without error " + bad);
			ctx.getInput().pressKey(InputConstants.KEY_F8);
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() == null), "F8 again closes the hub");
		} finally {
			results.add(0, "Mod Hub client test: " + pass + " passed, " + fail + " failed");
			try {
				Files.write(OUT.resolve("RESULTS.txt"), results);
			} catch (Exception ignored) {
			}
		}
	}
}
