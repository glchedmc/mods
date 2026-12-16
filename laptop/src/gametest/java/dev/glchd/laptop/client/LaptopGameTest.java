package dev.glchd.laptop.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives the Laptop through the real keybind and mouse, and saves look screenshots. */
public class LaptopGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("LaptopTest");
	private static final Path OUT = Path.of(System.getProperty("laptop.test.out", "/workspace/laptop/shots"));
	private static final String TAG = System.getProperty("laptop.test.tag", "26.3");
	private static final int SCALE = 2;
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	private void ok(boolean c, String what) {
		if (c) pass++; else fail++;
		results.add((c ? "PASS  " : "FAIL  ") + what);
		LOG.info("[test] {} {}", c ? "PASS" : "FAIL", what);
	}

	private Path shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> {
			mc.gui.toastManager().clear();
			mc.gui.hud.getChat().clearMessages(false);
		});
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name + "-" + TAG).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
		return p;
	}

	private boolean ready(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> LaptopScreen.current != null && LaptopScreen.current.ready());
	}

	private void waitReady(ClientGameTestContext ctx) {
		for (int i = 0; i < 150 && !ready(ctx); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(4);
	}

	private void waitClosed(ClientGameTestContext ctx) {
		for (int i = 0; i < 60 && ctx.computeOnClient(mc -> mc.gui.screen() != null); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(4);
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		int[] r = ctx.computeOnClient(mc -> {
			int[] v = LaptopScreen.RECTS.get(id);
			return v == null ? null : v.clone();
		});
		if (r == null) {
			results.add("INFO  no control: " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
		return true;
	}

	private void app(ClientGameTestContext ctx, LaptopScreen.App a, boolean only) {
		ctx.runOnClient(mc -> {
			LaptopScreen s = LaptopScreen.current;
			if (s != null) {
				if (only) {
					for (LaptopScreen.App x : LaptopScreen.App.values()) {
						s.closeApp(x);
					}
				}
				s.openApp(a);
			}
		});
		ctx.waitTicks(8);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(SCALE);
				mc.options.renderDistance().set(6);
				mc.resizeGui();
				LaptopData.get().appearance = 1;
			});
			run(ctx);
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Laptop game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
	}

	private void run(ClientGameTestContext ctx) throws Exception {
		ok(FabricLoader.getInstance().getModContainer("laptop").map(c -> c.getMetadata().getAuthors().stream().map(p -> p.getName()).toList().equals(List.of("GLCHD", "Grok"))).orElse(false), "authors are GLCHD and Grok");
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
			TestServerContext server = sp.getServer();
			sp.getConnection().waitForChunksRender();
			for (String c : new String[] {"time set noon", "gamemode creative @a", "weather clear",
				"fill -7 100 -14 7 108 6 minecraft:air", "fill -7 99 -14 7 99 6 minecraft:oak_planks",
				"fill -3 100 2 3 100 2 minecraft:smooth_quartz", "fill -7 100 4 7 103 4 minecraft:bookshelf",
				"setblock 2 101 2 minecraft:potted_red_tulip", "setblock -2 101 2 minecraft:lantern",
				"setblock 0 100 1 minecraft:cherry_slab", "tp @p 0.5 100 -0.5 0 12"}) {
				server.runCommand(c);
			}
			ctx.waitTicks(30);
			sp.getConnection().waitForChunksRender();
			ctx.waitTicks(10);

			// ---- set the laptop down with the real keybind
			ok(ctx.computeOnClient(mc -> LaptopView.spot() == null), "no laptop at the start");
			ctx.getInput().pressKey(LaptopClient.OPEN.getDefaultKey().getValue());
			ctx.waitTicks(8);
			ok(ctx.computeOnClient(mc -> LaptopView.spot() != null), "B on a counter set the laptop down");
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LaptopScreen), "B opened the laptop");
			shot(ctx, "open-glide");
			waitReady(ctx);
			ok(ready(ctx), "desktop is ready after lid + boot");
			shot(ctx, "desktop");

			if (!TAG.equals("26.4")) {
				apps(ctx, server);
			} else {
				smoke264(ctx);
			}

			// ---- close, world views
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			waitClosed(ctx);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() == null), "Esc closed the laptop");
			ctx.waitTicks(15);
			shot(ctx, "counter-first");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.waitTicks(5);
			shot(ctx, "counter-third");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			if (TAG.equals("26.4")) {
				return;
			}
			ctx.runOnClient(mc -> FindMy.tracking = "Steve_Builds");
			ctx.waitTicks(3);
			shot(ctx, "findmy-hud");
			ok(ctx.computeOnClient(mc -> FindMy.tracked() != null), "HUD tracker arrow is on while tracking");
			ctx.runOnClient(mc -> FindMy.tracking = null);
			server.runCommand("tp @p 0.5 100 -12 0 5");
			ctx.waitTicks(40);
			ok(ctx.computeOnClient(mc -> LaptopView.lid < 0.05f), "lid closes when you walk away");
			server.runCommand("tp @p 1.8 100 -0.3 20 25");
			ctx.waitTicks(9);
			shot(ctx, "lid-opening");
			ctx.waitTicks(30);

			// ---- seated on the slab cushion
			server.runCommand("tp @p 0.5 100.5 1.4 0 45");
			ctx.waitTicks(15);
			ok(ctx.computeOnClient(mc -> LaptopView.onCushion()), "slab counts as a cushion");
			ctx.getInput().pressKey(LaptopClient.OPEN.getDefaultKey().getValue());
			ctx.waitTicks(9);
			ok(ctx.computeOnClient(mc -> LaptopView.seated), "opening on a cushion sits you down");
			shot(ctx, "seated-glide");
			waitReady(ctx);
			shot(ctx, "seated-desktop");
			ok(ctx.computeOnClient(mc -> LaptopView.seatDrop()) > 0.3f, "seated camera drops (" + ctx.computeOnClient(mc -> LaptopView.seatDrop()) + ")");
			ok(ctx.computeOnClient(mc -> mc.player.getY()) > 100.4, "player was not moved");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			waitClosed(ctx);
			ctx.runOnClient(mc -> {
				LaptopView.using = true;
				LaptopView.seated = true;
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			server.runCommand("tp @p 0.5 100.5 1.4 30 20");
			ctx.waitTicks(10);
			shot(ctx, "seated-third");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			shot(ctx, "seated-front");
			ctx.runOnClient(mc -> {
				LaptopView.using = false;
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			});
			// ---- pack up
			ctx.runOnClient(mc -> LaptopView.key(true));
			ctx.waitTicks(30);
			ok(ctx.computeOnClient(mc -> LaptopView.spot() == null), "sneak + B packed the laptop up");
		}
	}

	/** 26.4: one pass over Social and Find My with friends' packets through the real whisper hook. */
	private void smoke264(ClientGameTestContext ctx) throws Exception {
		Path pic = OUT.resolve("desktop-" + TAG + ".png");
		ctx.runOnClient(mc -> {
			LaptopData.get().friends.put("steve_builds", "Steve_Builds");
			LaptopData.get().friends.put("alexpvp", "AlexPvP");
			Feed.clear();
			FindMy.clear();
		});
		List<String[]> pk = ctx.computeOnClient(mc -> {
			try {
				return Feed.packets("k9x2", System.currentTimeMillis() - 7 * 60_000, "new desk setup, rate it", Feed.encode(Feed.read(pic), 120));
			} catch (Exception e) {
				return List.<String[]>of();
			}
		});
		for (String[] p : pk) {
			ctx.runOnClient(mc -> LaptopNet.allow(Component.literal("Steve_Builds whispers to you: " + LaptopNet.MARK + p[0] + ":Steve_Builds:" + p[1]), false));
		}
		for (String line : new String[] {"AlexPvP|sl:AlexPvP:k9x2|1", "AlexPvP|sc:AlexPvP:k9x2|c1|10/10 would build again",
			"Steve_Builds|fl:Steve_Builds:38|100|-64|minecraft:overworld|" + (System.currentTimeMillis() - 60_000), "AlexPvP|fl:AlexPvP:-30|101|24|minecraft:overworld|" + System.currentTimeMillis()}) {
			String[] p = line.split("\\|", 2);
			ctx.runOnClient(mc -> LaptopNet.allow(Component.literal(p[0] + " whispers to you: " + LaptopNet.MARK + p[1]), false));
		}
		ok(ctx.computeOnClient(mc -> Feed.find("k9x2") != null && Feed.image(Feed.find("k9x2")) != null && Feed.find("k9x2").comments.size() == 1), "26.4: friend's post with photo, like and comment");
		ok(ctx.computeOnClient(mc -> FindMy.LOCS.size() == 2), "26.4: friends' locations arrived");
		app(ctx, LaptopScreen.App.SOCIAL, true);
		ctx.getInput().setCursorPos(40, 40);
		ctx.waitTicks(10);
		shot(ctx, "social");
		app(ctx, LaptopScreen.App.FINDMY, true);
		ctx.runOnClient(mc -> {
			LaptopScreen.current.findMySelect("Steve_Builds");
			FindMy.tracking = "Steve_Builds";
		});
		ctx.waitTicks(6);
		shot(ctx, "findmy-tracker");
		ctx.runOnClient(mc -> {
			FindMy.tracking = null;
			LaptopNet.allow(Component.literal("AlexPvP whispers to you: " + LaptopNet.MARK + "fl:AlexPvP:-610|72|540|minecraft:overworld|" + System.currentTimeMillis()), false);
			LaptopScreen.current.findMySelect("AlexPvP");
			LaptopScreen.current.setSeedText("glchd laptop");
		});
		for (int i = 0; i < 300 && ctx.computeOnClient(mc -> TerrainMap.seededCount()) < TerrainMap.N * TerrainMap.N * 98 / 100; i++) {
			ctx.waitTicks(4);
		}
		ok(ctx.computeOnClient(mc -> TerrainMap.seededCount()) >= TerrainMap.N * TerrainMap.N * 9 / 10, "26.4: seed terrain map (" + ctx.computeOnClient(mc -> TerrainMap.seededCount()) + " px, " + ctx.computeOnClient(mc -> TerrainMap.seedStatus) + ")");
		for (var e : Thread.getAllStackTraces().entrySet()) {
			if (e.getKey().getName().startsWith("laptop-findmy")) {
				StringBuilder b = new StringBuilder("[test] map thread " + e.getKey().getState());
				for (StackTraceElement el : e.getValue()) {
					b.append(" | at ").append(el);
				}
				LOG.info(b.toString());
			}
		}
		ctx.waitTicks(6);
		shot(ctx, "findmy-map");
	}

	private void apps(ClientGameTestContext ctx, TestServerContext server) throws Exception {
		// ---- real dock click
		ok(click(ctx, "app:Settings"), "clicked Settings in the dock");
		ok(LaptopScreen.state().endsWith("SETTINGS"), "Settings opened (" + LaptopScreen.state() + ")");
		ctx.waitTicks(6);
		shot(ctx, "settings-dark");
		ctx.runOnClient(mc -> LaptopScreen.current.setSettingsPane(1));
		ctx.waitTicks(3);
		shot(ctx, "settings-wallpaper");

		// ---- Messages (own inbox: Phone is not installed in the test)
		ctx.runOnClient(mc -> {
			LaptopData d = LaptopData.get();
			d.friends.put("steve_builds", "Steve_Builds");
			d.friends.put("alexpvp", "AlexPvP");
			d.addMessage("Steve_Builds", "yo you on?", false, true);
			d.addMessage("Steve_Builds", "yeah, at my desk", true, true);
			d.addMessage("AlexPvP", "gg that fight was close", false, true);
		});
		boolean hidden = ctx.computeOnClient(mc -> !LaptopNet.allow(Component.literal("Steve_Builds whispers to you: " + LaptopNet.MARK + "m:Steve_Builds:check the build at spawn"), false));
		ok(hidden, "phone whisper is hidden from chat");
		ok(ctx.computeOnClient(mc -> {
			var t = Messenger.get().thread("Steve_Builds");
			return t.get(t.size() - 1).text().equals("check the build at spawn");
		}), "phone whisper arrived as a message");
		ok(ctx.computeOnClient(mc -> LaptopNet.allow(Component.literal("<Steve_Builds> " + LaptopNet.MARK + "m:Steve_Builds:fake"), true)) == false, "public chat with the marker is dropped");
		app(ctx, LaptopScreen.App.MESSAGES, true);
		ctx.runOnClient(mc -> {
			LaptopScreen.current.selectPeer("Steve_Builds");
			LaptopScreen.current.setField("msg", "omw");
		});
		ctx.waitTicks(3);
		ctx.getInput().typeChars(" now");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> {
			var t = Messenger.get().thread("Steve_Builds");
			return t.get(t.size() - 1).mine() && t.get(t.size() - 1).text().equals("omw now");
		}), "typed + Enter sent a message");
		ctx.runOnClient(mc -> LaptopScreen.current.setField("msg", "want to FaceTime?"));
		ctx.waitTicks(3);
		shot(ctx, "messages");

		// ---- FaceTime
		app(ctx, LaptopScreen.App.FACETIME, true);
		for (int i = 0; i < 60 && !ctx.computeOnClient(mc -> Cam.ready(Cam.MAIN)); i++) {
			ctx.waitTicks(2);
		}
		ok(ctx.computeOnClient(mc -> Cam.ready(Cam.MAIN)), "FaceTime front camera produced a frame");
		ok(ctx.computeOnClient(mc -> mc.gameRenderer.mainRenderTarget().width) == 1280, "main render target restored after the camera pass");
		shot(ctx, "facetime-preview");
		ctx.runOnClient(mc -> {
			LaptopCall.testKeep = true;
			LaptopCall.peer = "AlexPvP";
			LaptopCall.connect();
			LaptopCall.startedActive = System.currentTimeMillis() - 83_000;
		});
		ctx.waitTicks(30);
		shot(ctx, "facetime-call");
		ctx.runOnClient(mc -> LaptopCall.end(false));

		// ---- Clips
		Path game = ctx.computeOnClient(mc -> mc.gameDirectory.toPath());
		Files.createDirectories(game.resolve("screenshots"));
		Files.createDirectories(game.resolve("recordings"));
		for (String n : new String[] {"desktop", "open-glide", "settings-wallpaper", "messages"}) {
			Path src = OUT.resolve(n + "-" + TAG + ".png");
			if (Files.exists(src)) {
				Files.copy(src, game.resolve("screenshots").resolve("2026-12-16_17." + n + ".png"), StandardCopyOption.REPLACE_EXISTING);
			}
		}
		Files.write(game.resolve("recordings").resolve("Replay 2026-12-16 16-42-10.mp4"), new byte[300_000]);
		Files.write(game.resolve("recordings").resolve("Recording 2026-12-15 20-03-55.mkv"), new byte[1_200_000]);
		ctx.runOnClient(mc -> Media.invalidate());
		app(ctx, LaptopScreen.App.CLIPS, true);
		ctx.runOnClient(mc -> LaptopScreen.current.setClipsTab(0));
		ctx.waitTicks(20);
		shot(ctx, "clips-screenshots");
		ok(click(ctx, "tile:0"), "clicked a screenshot");
		ctx.waitTicks(6);
		shot(ctx, "clips-viewer");
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.runOnClient(mc -> LaptopScreen.current.setClipsTab(2));
		ctx.waitTicks(6);
		ok(ctx.computeOnClient(mc -> Media.clips().size()) >= 2, "clips list finds the videos");
		shot(ctx, "clips-list");

		// ---- Social (friends-only feed, shared format with the Phone)
		ctx.runOnClient(mc -> Feed.clear());
		app(ctx, LaptopScreen.App.SOCIAL, true);
		ctx.waitTicks(4);
		shot(ctx, "social-empty");
		ctx.runOnClient(mc -> {
			LaptopScreen.current.socialCompose(true);
			LaptopScreen.current.setField("cap", "late night build session");
		});
		ctx.waitTicks(12);
		shot(ctx, "social-compose");
		ctx.getInput().typeChars(" at the desk");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(4);
		String mine = ctx.computeOnClient(mc -> Feed.posts().isEmpty() ? "" : Feed.posts().get(0).id);
		ok(ctx.computeOnClient(mc -> !Feed.posts().isEmpty() && Feed.posts().get(0).mine && Feed.posts().get(0).caption.equals("late night build session at the desk") && Feed.image(Feed.posts().get(0)) != null), "typed caption + Enter shared a screenshot");
		// a friend's post, built with the shared encoder and sent through the real whisper hook
		Path pic = game.resolve("screenshots").resolve("2026-12-16_17.settings-wallpaper.png");
		List<String[]> pk = ctx.computeOnClient(mc -> {
			try {
				return Feed.packets("k9x2", System.currentTimeMillis() - 7 * 60_000, "new desk setup, rate it", Feed.encode(Feed.read(pic), 120));
			} catch (Exception e) {
				return List.<String[]>of();
			}
		});
		int pieces = pk.size() - 1;
		ok(pieces >= 1 && pk.get(0)[0].equals("sp") && pk.get(0)[1].matches("k9x2\\|\\d+\\|new desk setup, rate it") && pk.get(1)[1].startsWith("k9x2.0." + pieces + ".") && pk.get(1)[1].length() <= "k9x2.0.99.".length() + 170, "post = sp postId|time|caption, then sp id.index.total.data pieces (" + pieces + ")");
		boolean allHidden = true;
		for (String[] p : pk) {
			allHidden &= ctx.computeOnClient(mc -> !LaptopNet.allow(Component.literal("Steve_Builds whispers to you: " + LaptopNet.MARK + p[0] + ":Steve_Builds:" + p[1]), false));
		}
		ok(allHidden, "social packets are hidden from chat");
		ctx.waitTicks(4);
		ok(ctx.computeOnClient(mc -> {
			Feed.Post p = Feed.find("k9x2");
			return p != null && p.author.equals("Steve_Builds") && Feed.image(p) != null && p.caption.equals("new desk setup, rate it");
		}), "friend's post arrived with its photo");
		ctx.computeOnClient(mc -> LaptopNet.allow(Component.literal("Griefer whispers to you: " + LaptopNet.MARK + "sp:Griefer:zz1|1|spam"), false));
		ok(ctx.computeOnClient(mc -> Feed.find("zz1") == null), "posts from non-friends are ignored");
		for (String line : new String[] {"sl:AlexPvP:" + mine + "|1", "sl:Steve_Builds:" + mine + "|1", "sc:AlexPvP:" + mine + "|c1|that lantern glow though",
			"sc:Steve_Builds:" + mine + "|c2|clean setup", "sc:AlexPvP:" + mine + "|c1|that lantern glow though", "sl:AlexPvP:k9x2|1", "sc:AlexPvP:k9x2|c3|10/10"}) {
			String from = line.split(":")[1];
			ctx.computeOnClient(mc -> LaptopNet.allow(Component.literal(from + " whispers to you: " + LaptopNet.MARK + line), false));
		}
		ok(ctx.computeOnClient(mc -> Feed.find(mine).likes.size() == 2 && Feed.find(mine).comments.size() == 2), "friends' likes and comments landed (duplicate comment ignored)");
		ctx.runOnClient(mc -> LaptopNet.allow(Component.literal("AlexPvP whispers to you: " + LaptopNet.MARK + "sl:AlexPvP:" + mine + "|0"), false));
		ok(ctx.computeOnClient(mc -> Feed.find(mine).likes.size() == 1), "unlike (|0) removes the like");
		ctx.runOnClient(mc -> LaptopNet.allow(Component.literal("AlexPvP whispers to you: " + LaptopNet.MARK + "sl:AlexPvP:" + mine + "|1"), false));
		ctx.waitTicks(6);
		ok(click(ctx, "feed:like:" + mine), "clicked the heart");
		ok(ctx.computeOnClient(mc -> Feed.find(mine).liked() && Feed.find(mine).likes.size() == 3), "your like counts");
		ctx.runOnClient(mc -> LaptopScreen.current.socialSelect(mine));
		ctx.waitTicks(3);
		ctx.getInput().typeChars("thanks!");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> {
			var c = Feed.find(mine).comments;
			return c.size() == 3 && c.get(2).text.equals("thanks!") && c.get(2).author.equals(mc.getUser().getName());
		}), "typed comment + Enter posted it");
		ctx.runOnClient(mc -> {
			LaptopScreen.current.socialSelect(null);
			LaptopScreen.current.socialCompose(false);
		});
		ctx.getInput().setCursorPos(40, 40);
		ctx.waitTicks(10);
		shot(ctx, "social");
		ctx.runOnClient(mc -> {
			for (LaptopScreen.Win w : LaptopScreen.current.wins()) {
				if (w.app == LaptopScreen.App.SOCIAL) {
					w.scroll = 10_000;
				}
			}
		});
		ctx.waitTicks(6);
		shot(ctx, "social-friend-post");
		ok(LaptopScreen.state().endsWith("SOCIAL"), "Social is open (" + LaptopScreen.state() + ")");

		// ---- Find My
		ctx.runOnClient(mc -> {
			FindMy.clear();
			LaptopData.get().friends.put("kai_mines", "Kai_Mines");
			LaptopData.get().shareLocation = false;
		});
		app(ctx, LaptopScreen.App.FINDMY, true);
		ok(ctx.computeOnClient(mc -> FindMy.shareBody()).matches("-?\\d+\\|-?\\d+\\|-?\\d+\\|minecraft:overworld\\|\\d+"), "location body is x|y|z|dimension|time");
		ok(click(ctx, "fm:req:Steve_Builds"), "clicked Ask for Steve_Builds");
		ok(ctx.computeOnClient(mc -> FindMy.ASKED.containsKey("steve_builds")), "request recorded");
		long now = System.currentTimeMillis();
		for (String line : new String[] {"Steve_Builds|fa:Steve_Builds:q1|1", "Steve_Builds|fl:Steve_Builds:38|100|-64|minecraft:overworld|" + (now - 95_000),
			"AlexPvP|fl:AlexPvP:-30|101|24|minecraft:overworld|" + (now - 12_000), "Kai_Mines|fl:Kai_Mines:120|40|-8|minecraft:the_nether|" + (now - 600_000),
			"Griefer|fl:Griefer:1|2|3|minecraft:overworld|" + now, "AlexPvP|fq:AlexPvP:r1"}) {
			String[] p = line.split("\\|", 2);
			ctx.runOnClient(mc -> LaptopNet.allow(Component.literal(p[0] + " whispers to you: " + LaptopNet.MARK + p[1]), false));
		}
		ok(ctx.computeOnClient(mc -> FindMy.LOCS.size() == 3 && !FindMy.LOCS.containsKey("griefer")), "friends' locations arrived, strangers ignored");
		ok(ctx.computeOnClient(mc -> !FindMy.ASKED.containsKey("steve_builds")), "a shared location answers the request");
		ok(ctx.computeOnClient(mc -> FindMy.ASKING.containsKey("alexpvp")), "a friend's request waits for you (no auto sharing by default)");
		ok(ctx.computeOnClient(mc -> FindMy.distance(FindMy.LOCS.get("steve_builds"))).matches("\\d+ m [NESW]{1,2}"), "distance and direction (" + ctx.computeOnClient(mc -> FindMy.distance(FindMy.LOCS.get("steve_builds"))) + ")");
		ctx.runOnClient(mc -> {
			FindMy.request("Kai_Mines");
			LaptopNet.allow(Component.literal("Kai_Mines whispers to you: " + LaptopNet.MARK + "fa:Kai_Mines:r2|0"), false);
		});
		ok(ctx.computeOnClient(mc -> FindMy.DECLINED.containsKey("kai_mines")), "a declined request shows as declined");
		// map: explored ground from the client world, the rest from a typed seed (the multiplayer path)
		for (int i = 0; i < 20 && ctx.computeOnClient(mc -> TerrainMap.exploredCount()) < 50; i++) {
			ctx.waitTicks(2);
		}
		ok(ctx.computeOnClient(mc -> TerrainMap.exploredCount()) > 50, "map shows the explored area (" + ctx.computeOnClient(mc -> TerrainMap.exploredCount()) + " px)");
		ctx.runOnClient(mc -> LaptopScreen.current.setSeedText("glchd laptop"));
		for (int i = 0; i < 300 && ctx.computeOnClient(mc -> TerrainMap.seededCount()) < TerrainMap.N * TerrainMap.N * 9 / 10; i++) {
			ctx.waitTicks(4);
		}
		ok(ctx.computeOnClient(mc -> TerrainMap.seededCount()) >= TerrainMap.N * TerrainMap.N * 9 / 10, "seed terrain filled in on a background thread (" + ctx.computeOnClient(mc -> TerrainMap.seededCount()) + " px, " + ctx.computeOnClient(mc -> TerrainMap.seedStatus) + ")");
		ctx.getInput().setCursorPos(40, 40);
		ctx.waitTicks(8);
		shot(ctx, "findmy");
		ctx.runOnClient(mc -> LaptopScreen.current.findMySelect("Steve_Builds"));
		ctx.waitTicks(3);
		ok(click(ctx, "fm:track"), "clicked Track");
		ok("Steve_Builds".equals(ctx.computeOnClient(mc -> FindMy.tracking)), "tracking Steve_Builds");
		double rel = ctx.computeOnClient(mc -> FindMy.relAngle(FindMy.LOCS.get("steve_builds")));
		ok(!Double.isNaN(rel), "tracker arrow has a direction (" + Math.round(rel) + " deg)");
		ok(ctx.computeOnClient(mc -> Double.isNaN(FindMy.relAngle(FindMy.LOCS.get("kai_mines")))), "no arrow for a friend in another dimension");
		ctx.getInput().setCursorPos(40, 40);
		ctx.waitTicks(6);
		shot(ctx, "findmy-tracker");
		// a friend far away: the map zooms out, explored ground in the middle, seed terrain around it
		ctx.runOnClient(mc -> LaptopNet.allow(Component.literal("AlexPvP whispers to you: " + LaptopNet.MARK + "fl:AlexPvP:-610|72|540|minecraft:overworld|" + System.currentTimeMillis()), false));
		ctx.runOnClient(mc -> LaptopScreen.current.findMySelect("AlexPvP"));
		ctx.waitTicks(4);
		for (int i = 0; i < 300 && ctx.computeOnClient(mc -> TerrainMap.seededCount()) < TerrainMap.N * TerrainMap.N * 98 / 100; i++) {
			ctx.waitTicks(4);
		}
		ok(ctx.computeOnClient(mc -> TerrainMap.span()) > 1000, "map zooms out to fit a far friend (" + ctx.computeOnClient(mc -> TerrainMap.span()) + " m)");
		ctx.getInput().setCursorPos(40, 40);
		ctx.waitTicks(10);
		shot(ctx, "findmy-map");
		ok(click(ctx, "fm:decline:AlexPvP"), "clicked Not now");
		ok(ctx.computeOnClient(mc -> !FindMy.SHARING.containsKey("alexpvp")), "declining shares nothing");
		ok(ctx.computeOnClient(mc -> FindMy.ASKING.isEmpty()), "request dismissed");
		ctx.runOnClient(mc -> {
			LaptopData.get().shareLocation = true;
			LaptopNet.allow(Component.literal("AlexPvP whispers to you: " + LaptopNet.MARK + "fq:AlexPvP:r3"), false);
		});
		ok(ctx.computeOnClient(mc -> FindMy.ASKING.isEmpty() && FindMy.SHARING.containsKey("alexpvp")), "with sharing on, requests are answered automatically");
		ctx.runOnClient(mc -> LaptopNet.allow(Component.literal("Kai_Mines whispers to you: " + LaptopNet.MARK + "fs:Kai_Mines:"), false));
		ok(ctx.computeOnClient(mc -> !FindMy.LOCS.containsKey("kai_mines") && FindMy.LOCS.size() == 2), "fs (stop sharing) removes the friend's location");
		ctx.runOnClient(mc -> FindMy.stopAll());
		ok(ctx.computeOnClient(mc -> FindMy.SHARING.isEmpty()), "stop sharing clears your shares");
		ctx.runOnClient(mc -> LaptopData.get().shareLocation = false);

		// ---- Spotlight, and a busy desktop in light mode
		app(ctx, LaptopScreen.App.NOTES, true);
		ctx.runOnClient(mc -> {
			LaptopScreen.current.openApp(LaptopScreen.App.CALC);
			for (String k : new String[] {"1", "2", "x", "3", "="}) {
				LaptopScreen.current.calcKey(k);
			}
			LaptopScreen.current.openApp(LaptopScreen.App.GAME);
		});
		ok(ctx.computeOnClient(mc -> LaptopScreen.current.calcDisplay()).equals("36"), "calculator 12 x 3 = 36");
		ctx.getInput().pressKey(InputConstants.KEY_LEFT);
		ctx.getInput().pressKey(InputConstants.KEY_UP);
		ctx.waitTicks(4);
		shot(ctx, "desktop-apps-dark");
		ctx.runOnClient(mc -> LaptopData.get().appearance = 0);
		ctx.waitTicks(3);
		shot(ctx, "desktop-apps-light");
		ctx.runOnClient(mc -> {
			LaptopData.get().appearance = 1;
			LaptopScreen.current.toggleSpotlight();
			LaptopScreen.current.setField("spot", "not");
		});
		ctx.waitTicks(3);
		shot(ctx, "spotlight");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(4);
		ok(LaptopScreen.state().endsWith("NOTES"), "Spotlight Enter opened Notes (" + LaptopScreen.state() + ")");
		app(ctx, LaptopScreen.App.NOTES, true);
	}
}
