package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives the Phone through the real input path (keybind, mouse clicks) and checks what it does. */
public class PhoneGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("PhoneTest");
	private static final Path OUT = Path.of(System.getProperty("phone.test.out", "/workspace/phone-mod/shots"));
	private static final String TAG = System.getProperty("phone.test.tag", "26.3");
	private static final int SCALE = 2;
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
		ctx.runOnClient(mc -> {
			mc.gui.toastManager().clear();
			mc.gui.hud.getChat().clearMessages(false);
		});
		ctx.waitTicks(2);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name + "-" + TAG).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private String page(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> PhoneScreen.pageName());
	}

	private void waitPage(ClientGameTestContext ctx, String p) {
		for (int i = 0; i < 120 && !page(ctx).equals(p); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(2);
	}

	private void settle(ClientGameTestContext ctx) {
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> PhoneScreen.transitioning()); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(3);
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		int[] r = ctx.computeOnClient(mc -> {
			int[] v = PhoneScreen.RECTS.get(id);
			return v == null ? null : v.clone();
		});
		if (r == null) {
			info("no control registered: " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
		return true;
	}

	/** Not blank: the picture has real variation and several colours. */
	private boolean notBlank(Path p) {
		try (InputStream in = Files.newInputStream(p)) {
			NativeImage img = NativeImage.read(in);
			int w = img.getWidth(), h = img.getHeight();
			double sum = 0, sum2 = 0;
			int n = 0;
			java.util.HashSet<Integer> colours = new java.util.HashSet<>();
			for (int y = 0; y < h; y += 5) {
				for (int x = 0; x < w; x += 5) {
					int c = img.getPixel(x, y);
					double l = (c >> 16 & 255) * 0.3 + (c >> 8 & 255) * 0.59 + (c & 255) * 0.11;
					sum += l;
					sum2 += l * l;
					n++;
					colours.add(c & 0xF8F8F8);
				}
			}
			img.close();
			double mean = sum / n, sd = Math.sqrt(Math.max(0, sum2 / n - mean * mean));
			info(p.getFileName() + " " + w + "x" + h + " mean=" + (int) mean + " sd=" + (int) sd + " colours=" + colours.size());
			return sd > 6 && colours.size() > 30;
		} catch (Exception e) {
			info("could not read " + p + ": " + e);
			return false;
		}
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
				PhoneData d = PhoneData.get();
				d.skipLock = false;
				d.fullscreen = true;
				d.cam.front = true;
				d.cam.flash = false;
				d.cam.sound = false;
				d.cam.timer = 0;
				d.toasts = true;
			});
			run(ctx);
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		results.add(0, "Phone game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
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
		ok(FabricLoader.getInstance().getModContainer("phone").map(c -> c.getMetadata().getAuthors().stream().map(p -> p.getName()).toList().equals(List.of("GLCHD", "Grok"))).orElse(false), "fabric.mod.json authors are GLCHD and Grok");
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
			TestServerContext server = sp.getServer();
			sp.getConnection().waitForChunksRender();
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			server.runCommand("weather clear");
			ctx.waitTicks(20);
			ok(!ctx.computeOnClient(mc -> SelfieCam.failed), "world camera is enabled (not in fallback mode)");

			unitChat(ctx);

			// ---- open with the real keybind
			ctx.getInput().pressKey(PhoneClient.OPEN.getDefaultKey().getValue());
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof PhoneScreen), "pressing G opened the phone");
			ctx.waitTicks(15);
			ok(page(ctx).equals("LOCK"), "phone starts on the lock screen");
			shot(ctx, "lock");
			ctx.getInput().pressKey(InputConstants.KEY_SPACE);
			ctx.waitTicks(4);
			shot(ctx, "unlock-mid");
			settle(ctx);
			ok(page(ctx).equals("HOME"), "space unlocked to the home screen");
			shot(ctx, "home");

			// ---- Camera app, selfie
			ctx.runOnClient(mc -> PhoneScreen.animScale = 12);
			ok(click(ctx, "app:Camera"), "tapped the Camera icon");
			ctx.waitTicks(6);
			ok(ctx.computeOnClient(mc -> PhoneScreen.transitioning()), "app opens with a zoom transition (still animating)");
			shot(ctx, "zoom-mid");
			ctx.runOnClient(mc -> PhoneScreen.animScale = 1);
			waitPage(ctx, "CAMERA");
			settle(ctx);
			ok(page(ctx).equals("CAMERA"), "Camera app opened");
			for (int i = 0; i < 80 && !ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)); i++) {
				ctx.waitTicks(2);
			}
			ok(ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)), "selfie world camera produced a frame");
			long f0 = ctx.computeOnClient(mc -> SelfieCam.frames(SelfieCam.MAIN));
			ctx.waitTicks(30);
			long f1 = ctx.computeOnClient(mc -> SelfieCam.frames(SelfieCam.MAIN));
			ok(f1 > f0 + 2, "selfie camera keeps updating live (" + f0 + " -> " + f1 + " frames)");
			ok(!ctx.computeOnClient(mc -> SelfieCam.failed), "world render did not fail at runtime");
			ok(ctx.computeOnClient(mc -> mc.gameRenderer.mainRenderTarget().width) == 1280, "main render target restored after the selfie pass");
			shot(ctx, "selfie");

			// ---- take a photo
			ctx.runOnClient(mc -> Photos.lastSaved = null);
			ok(click(ctx, "shutter"), "tapped the shutter");
			Path saved = null;
			for (int i = 0; i < 100 && saved == null; i++) {
				ctx.waitTicks(2);
				saved = ctx.computeOnClient(mc -> Photos.lastSaved);
			}
			ok(saved != null && Files.exists(saved), "photo PNG was saved: " + saved);
			if (saved != null) {
				ok(notBlank(saved), "photo is not blank");
				Files.copy(saved, OUT.resolve("photo-" + TAG + ".png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			ctx.waitTicks(10);

			// ---- home, Photos
			ctx.runOnClient(mc -> PhoneScreen.animScale = 12);
			click(ctx, "home");
			ctx.waitTicks(6);
			shot(ctx, "zoom-close-mid");
			ctx.runOnClient(mc -> PhoneScreen.animScale = 1);
			waitPage(ctx, "HOME");
			settle(ctx);
			ok(page(ctx).equals("HOME"), "home bar returned to Home");
			click(ctx, "app:Photos");
			waitPage(ctx, "PHOTOS");
			settle(ctx);
			ctx.waitTicks(20);
			ok(page(ctx).equals("PHOTOS"), "Photos app opened");
			shot(ctx, "photos");

			// ---- Messages: incoming text, banner, unread badge
			click(ctx, "home");
			waitPage(ctx, "HOME");
			settle(ctx);
			ctx.runOnClient(mc -> {
				PhoneData d = PhoneData.get();
				d.friends.put(PhoneData.key("Bob"), "Bob");
				d.touch();
			});
			int b0 = ctx.computeOnClient(mc -> Banner.shown);
			ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~m:Bob:hello there"), false));
			ctx.waitTicks(14);
			ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").unread) == 1, "incoming text counted as 1 unread");
			ok(ctx.computeOnClient(mc -> Banner.shown) == b0 + 1, "a notification banner was shown for the text");
			shot(ctx, "home-badge-banner");
			click(ctx, "app:Messages");
			waitPage(ctx, "MESSAGES");
			settle(ctx);
			shot(ctx, "messages");
			ok(click(ctx, "thread:Bob"), "opened the Bob thread");
			waitPage(ctx, "THREAD");
			settle(ctx);
			ok(page(ctx).equals("THREAD"), "thread page open");
			ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").unread) == 0, "opening the thread cleared the unread badge");
			ctx.runOnClient(mc -> PhoneScreen.testType("hey bob"));
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> PhoneScreen.testInput()).equals("hey bob"), "typing goes straight into the message box");
			shot(ctx, "thread");
			click(ctx, "send");
			ctx.waitTicks(4);
			ok(ctx.computeOnClient(mc -> PhoneScreen.testInput()).isEmpty(), "send cleared the message box");
			ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.getLast().t).equals("hey bob"), "sent text is in the conversation");

			// ---- Contacts and Settings
			click(ctx, "home");
			waitPage(ctx, "HOME");
			settle(ctx);
			click(ctx, "app:Contacts");
			waitPage(ctx, "CONTACTS");
			settle(ctx);
			ok(page(ctx).equals("CONTACTS"), "Contacts app opened");
			shot(ctx, "contacts");
			click(ctx, "home");
			waitPage(ctx, "HOME");
			settle(ctx);
			click(ctx, "app:Settings");
			waitPage(ctx, "SETTINGS");
			settle(ctx);
			ok(page(ctx).equals("SETTINGS"), "Settings app opened");
			shot(ctx, "settings");

			// ---- incoming FaceTime call
			click(ctx, "home");
			waitPage(ctx, "HOME");
			settle(ctx);
			ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~ca:Bob:"), false));
			waitPage(ctx, "CALL");
			ctx.waitTicks(10);
			ok(page(ctx).equals("CALL") && Call.state == Call.State.RINGING, "incoming call opens the ringing screen");
			shot(ctx, "call-ringing");
			ctx.runOnClient(mc -> Call.end(false));

			// ---- friend camera: the same world camera pointed at another player-like entity
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			ctx.waitTicks(5);
			server.runCommand("execute as @p at @p run summon minecraft:zombie ~3 ~ ~ {NoAI:1b,PersistenceRequired:1b,Silent:1b}");
			ctx.waitTicks(15);
			int zid = ctx.computeOnClient(mc -> {
				for (var e : mc.level.entitiesForRendering()) {
					if (e instanceof net.minecraft.world.entity.monster.zombie.Zombie) {
						return e.getId();
					}
				}
				return -1;
			});
			ok(zid >= 0, "spawned a stand-in for a loaded friend");
			long ff0 = ctx.computeOnClient(mc -> SelfieCam.frames(SelfieCam.MAIN));
			for (int i = 0; i < 40; i++) {
				ctx.runOnClient(mc -> SelfieCam.want(SelfieCam.MAIN, zid, 270, 360, 2.5f, 0f, 70f, 15));
				ctx.waitTicks(1);
			}
			ok(ctx.computeOnClient(mc -> SelfieCam.frames(SelfieCam.MAIN)) > ff0 + 2, "friend camera renders another entity from the front");
			ctx.runOnClient(mc -> {
				var t = SelfieCam.target(SelfieCam.MAIN);
				if (t != null) {
					Photos.lastSaved = null;
					Photos.captureTarget(mc, t, PhoneData.get().cam);
				}
			});
			Path fp = null;
			for (int i = 0; i < 100 && fp == null; i++) {
				ctx.waitTicks(2);
				fp = ctx.computeOnClient(mc -> Photos.lastSaved);
			}
			ok(fp != null && notBlank(fp), "friend camera picture is not blank");
			if (fp != null) {
				Files.copy(fp, OUT.resolve("friend-view-" + TAG + ".png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
			ok(!ctx.computeOnClient(mc -> SelfieCam.failed), "no world render failures during the whole run");
			server.runCommand("kill @e[type=minecraft:zombie]");
			held(ctx, server);
			look(ctx, server);
			ok(!ctx.computeOnClient(mc -> SelfieCam.failed), "no world render failures in held mode either");
		}
	}

	private boolean clickHeld(ClientGameTestContext ctx, String id) {
		int[] r = ctx.computeOnClient(mc -> Held.screenRect(id));
		if (r == null) {
			info("no held control: " + id);
			return false;
		}
		ctx.getInput().setCursorPos((r[0] + r[2] / 2.0) * SCALE, (r[1] + r[3] / 2.0) * SCALE);
		ctx.waitTicks(2);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(3);
		return true;
	}

	private double[] pos(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> new double[]{mc.player.getX(), mc.player.getZ(), mc.player.getYRot()});
	}

	private String heldPage(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> Held.screen().pageId());
	}

	private void heldSettle(ClientGameTestContext ctx) {
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> PhoneScreen.transitioning()); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(3);
	}

	/** Held mode: the phone is in your offhand corner, you keep moving, Alt frees the cursor, Enter is typing focus. */
	private void held(ClientGameTestContext ctx, TestServerContext server) throws Exception {
		ctx.runOnClient(mc -> {
			mc.gui.setScreen(null);
			PhoneData d = PhoneData.get();
			d.fullscreen = false;
			d.friends.put(PhoneData.key("Bob"), "Bob");
			d.skipLock = false;
			Held.screen().go(PhoneScreen.Page.LOCK);
		});
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> Held.slow = 14f);
		ctx.getInput().pressKey(PhoneClient.OPEN.getDefaultKey().getValue());
		ctx.waitTicks(45);
		shot(ctx, "held-raising");
		ctx.runOnClient(mc -> Held.slow = 1f);
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> Held.raise) < 0.99f; i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(6);
		ok(ctx.computeOnClient(mc -> Held.isUp() && mc.gui.screen() == null), "G raised the phone without opening a menu");
		shot(ctx, "held-lock");

		// walking and looking while it is raised
		double[] p0 = pos(ctx);
		ctx.getInput().holdKeyFor(o -> o.keyUp, 24);
		ctx.waitTicks(4);
		double[] p1 = pos(ctx);
		ok(Math.hypot(p1[0] - p0[0], p1[1] - p0[1]) > 1.0, "WASD still walks while the phone is held (" + (int) (Math.hypot(p1[0] - p0[0], p1[1] - p0[1]) * 10) / 10.0 + " blocks)");
		ctx.getInput().lookAt((float) p1[2] + 60f, 5f);
		ctx.waitTicks(3);
		ok(Math.abs(pos(ctx)[2] - p1[2]) > 20, "looking around still works while the phone is held");

		// unlock + walk while the phone shows Home
		ctx.runOnClient(mc -> Held.screen().navigate(0, -1));
		heldSettle(ctx);
		ok(heldPage(ctx).equals("HOME"), "arrow up unlocked the phone without the cursor");
		ctx.getInput().holdKey(InputConstants.KEY_W);
		ctx.waitTicks(10);
		float[] posHome = ctx.computeOnClient(mc -> new float[]{Held.tx, Held.ty, Held.tk});
		shot(ctx, "held-home-walking");
		ctx.getInput().releaseKey(InputConstants.KEY_W);

		// Alt = cursor, keep moving with W, tap an app
		ctx.getInput().holdAlt();
		ctx.waitTicks(10);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof HeldScreen), "holding Alt freed the cursor (phone still not a pausing menu)");
		double[] q0 = pos(ctx);
		ctx.getInput().holdKeyFor(o -> o.keyUp, 20);
		ctx.waitTicks(3);
		double[] q1 = pos(ctx);
		ok(Math.hypot(q1[0] - q0[0], q1[1] - q0[1]) > 1.0, "WASD keeps working while the cursor is free");
		ok(clickHeld(ctx, "app:Camera"), "tapped Camera on the held phone");
		heldSettle(ctx);
		ok(heldPage(ctx).equals("CAMERA"), "held phone opened Camera");
		ctx.getInput().releaseAlt();
		ctx.waitTicks(6);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() == null && Held.isUp()), "releasing Alt returned to walking, phone still raised");
		for (int i = 0; i < 60 && !ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)); i++) {
			ctx.waitTicks(2);
		}
		ok(ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)), "live selfie runs on the held phone");
		shot(ctx, "held-selfie");

		// arrow keys + Enter open an app without the cursor
		ctx.getInput().holdAlt();
		ctx.waitTicks(8);
		clickHeld(ctx, "home");
		ctx.getInput().releaseAlt();
		ctx.waitTicks(4);
		heldSettle(ctx);
		ok(heldPage(ctx).equals("HOME"), "held home bar went home");
		ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
		ctx.waitTicks(2);
		ok(ctx.computeOnClient(mc -> Held.screen().hasSel()), "arrow keys highlight an app");
		shot(ctx, "held-home-selected");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		heldSettle(ctx);
		ok(heldPage(ctx).equals("PHOTOS"), "Enter opened the highlighted app (Photos)");

		// incoming text shows a banner on the held phone, then typing focus
		int b0 = ctx.computeOnClient(mc -> Banner.shown);
		ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~m:Bob:you there?"), false));
		ctx.waitTicks(14);
		ok(ctx.computeOnClient(mc -> Banner.shown) == b0 + 1, "incoming text banner appears on the held phone");
		shot(ctx, "held-banner");
		ctx.runOnClient(mc -> Held.screen().go(PhoneScreen.Page.HOME));
		heldSettle(ctx);
		ctx.getInput().holdAlt();
		ctx.waitTicks(8);
		clickHeld(ctx, "app:Messages");
		heldSettle(ctx);
		clickHeld(ctx, "thread:Bob");
		heldSettle(ctx);
		ok(heldPage(ctx).equals("THREAD"), "opened the Bob thread on the held phone");
		ctx.getInput().releaseAlt();
		ctx.waitTicks(4);
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(15);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof HeldScreen && Held.screen().isTyping()), "Enter opened typing focus on the message box");
		ctx.getInput().typeChars("on my way");
		ctx.waitTicks(3);
		ok(ctx.computeOnClient(mc -> PhoneScreen.testInput()).equals("on my way"), "typed text lands in the message box");
		float[] posType = ctx.computeOnClient(mc -> new float[]{Held.tx, Held.ty, Held.tk});
		ok(java.util.Arrays.equals(posHome, posType), "held phone is in the exact same spot for home and typing: " + java.util.Arrays.toString(posHome) + " vs " + java.util.Arrays.toString(posType));
		shot(ctx, "held-typing");
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(4);
		ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.getLast().t).equals("on my way"), "Enter sent the text");
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitTicks(8);
		ok(ctx.computeOnClient(mc -> mc.gui.screen() == null && Held.isUp()), "Esc returned to walking with the phone still raised");

		// call keeps going while lowered
		ctx.runOnClient(mc -> Call.start("Bob"));
		ctx.getInput().pressKey(PhoneClient.OPEN.getDefaultKey().getValue());
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> Held.raise) > 0.001f; i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(10);
		ok(ctx.computeOnClient(mc -> !Held.isUp() && Call.state != Call.State.IDLE), "G lowered the phone and the call is still running");
		shot(ctx, "held-call-bubble");
		ctx.runOnClient(mc -> Call.end(false));
		ctx.waitTicks(5);

		// Social + Find My on the held phone (held mode, left hand)
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.fullscreen = false;
			d.friends.put(PhoneData.key("Bob"), "Bob");
			Held.toggle();
		});
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> Held.raise) < 0.99f; i++) {
			ctx.waitTicks(2);
		}
		ctx.runOnClient(mc -> {
			java.util.List<Path> ph = Photos.list(false);
			if (!ph.isEmpty()) {
				Feed.post(ph.get(0), "Sunset at spawn");
			}
			long now = System.currentTimeMillis();
			PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~sp:Bob:bobpost1|" + (now - 60000) + "|Exploring with the crew"), false);
			if (!ph.isEmpty()) {
				try {
					java.awt.image.BufferedImage bi = javax.imageio.ImageIO.read(ph.get(0).toFile());
					java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
					javax.imageio.ImageIO.write(bi, "jpg", bos);
					String b64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bos.toByteArray());
					int n = (b64.length() + 169) / 170;
					for (int i = 0; i < n; i++) {
						PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~sp:Bob:bobpost1." + i + "." + n + "." + b64.substring(i * 170, Math.min(b64.length(), (i + 1) * 170))), false);
					}
				} catch (Exception e) {
					info("photo pieces failed: " + e);
				}
			}
			PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~sc:Bob:bobpost1|cmt1|nice shot"), false);
			Held.screen().go(PhoneScreen.Page.HOME);
		});
		heldSettle(ctx);
		shot(ctx, "held-home-apps");
		ctx.runOnClient(mc -> Held.screen().go(PhoneScreen.Page.FEED));
		heldSettle(ctx);
		ok(heldPage(ctx).equals("FEED"), "Social app opens on the held phone");
		shot(ctx, "held-social");
		ctx.runOnClient(mc -> {
			PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~fq:Bob:req1"), false);
			FindMy.Loc l = new FindMy.Loc();
			l.name = "Bob";
			l.x = mc.player.getX() + 40;
			l.y = mc.player.getY();
			l.z = mc.player.getZ() - 25;
			l.dim = mc.level.dimension().identifier().toString();
			l.time = System.currentTimeMillis();
			l.received = l.time - 4000;
			FindMy.LOCS.put("bob", l);
			FindMy.selected = "bob";
			Held.screen().go(PhoneScreen.Page.FINDMY);
		});
		heldSettle(ctx);
		ok(heldPage(ctx).equals("FINDMY"), "Find My opens on the held phone");
		ok(ctx.computeOnClient(mc -> FindMy.INCOMING.size()) == 1, "location request from a friend shows a prompt");
		shot(ctx, "held-findmy");
		ctx.runOnClient(mc -> {
			for (FindMy.Req r : new java.util.ArrayList<>(FindMy.INCOMING)) {
				FindMy.answer(r, true);
			}
			PhoneData.get().findArrowHud = true;
			Held.lower();
		});
		ctx.waitTicks(30);
		shot(ctx, "findmy-hud-arrow");
		ctx.runOnClient(mc -> PhoneData.get().findArrowHud = false);

		// 1.3.1 settings on the held phone
		ctx.runOnClient(mc -> {
			Held.toggle();
		});
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> Held.raise) < 0.99f; i++) {
			ctx.waitTicks(2);
		}
		ctx.runOnClient(mc -> {
			PhoneData.get().fullscreen = false;
			Held.screen().go(PhoneScreen.Page.SETTINGS);
		});
		heldSettle(ctx);
		shot(ctx, "held-settings-131");
		ctx.runOnClient(mc -> Held.screen().scrollByTest(150));
		ctx.waitTicks(3);
		shot(ctx, "held-settings-appearance-131");
		ctx.runOnClient(mc -> Held.screen().scrollByTest(260));
		ctx.waitTicks(3);
		shot(ctx, "held-settings-sliders-131");
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.lightMode = true;
			java.util.List<Path> ph = Photos.list(false);
			if (!ph.isEmpty()) {
				d.wallPhoto = ph.get(0).getFileName().toString();
			}
			Held.screen().go(PhoneScreen.Page.HOME);
		});
		heldSettle(ctx);
		shot(ctx, "held-light-wallpaper-home-131");
		ctx.runOnClient(mc -> Held.screen().go(PhoneScreen.Page.SETTINGS));
		heldSettle(ctx);
		shot(ctx, "held-light-settings-131");
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.lightMode = false;
			d.wallPhoto = "";
			Held.screen().go(PhoneScreen.Page.HOME);
		});
		heldSettle(ctx);
		shot(ctx, "held-arm-131");
		ctx.runOnClient(mc -> Held.lower());
		ctx.waitTicks(20);
	}

	/** Chat encode/decode path: what we send is what the other phone parses; strangers and forged lines are dropped. */
	private void unitChat(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.friends.clear();
			d.convs.clear();
			d.blocked.clear();
		});
		String me = ctx.computeOnClient(mc -> PhoneNet.me());
		ctx.runOnClient(mc -> PhoneData.get().friends.put(PhoneData.key("Bob"), "Bob"));
		boolean queued = ctx.computeOnClient(mc -> PhoneNet.send("Bob", "m", "hi: there \u00a7c colon"));
		String out = ctx.computeOnClient(mc -> PhoneNet.pendingOut());
		ok(queued && out != null && out.equals("msg Bob ~ph1~m:" + me + ":hi: there c colon"), "encode: " + out);
		ok(!ctx.computeOnClient(mc -> PhoneNet.send("bad name!", "m", "x")), "encode: invalid recipient names are refused");
		// decode what a friend would have sent us (same wire format, other name)
		String wire = out.substring(out.indexOf("~ph1~")).replace(":" + me + ":", ":Bob:");
		ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("Bob whispers to you: " + wire), false));
		ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.size()) == 1
			&& ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.getFirst().t).equals("hi: there c colon"), "decode: friend text arrives intact (colons kept, section signs stripped)");
		ok(!ctx.computeOnClient(mc -> PhoneNet.allow(Component.literal("Bob whispers to you: ~ph1~m:Bob:again"), false)), "phone lines are hidden from chat");
		ok(ctx.computeOnClient(mc -> PhoneNet.allow(Component.literal("<Bob> normal chat"), false)), "normal chat is untouched");
		ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("Mallory whispers to you: ~ph1~m:Mallory:spam"), false));
		ok(ctx.computeOnClient(mc -> PhoneData.get().convs.containsKey(PhoneData.key("Mallory"))) == false, "decode: text from a non-friend is dropped");
		int before = ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.size());
		ctx.runOnClient(mc -> PhoneNet.allow(Component.literal("<Bob> ~ph1~m:Bob:forged"), true));
		ok(ctx.computeOnClient(mc -> PhoneData.get().conv("Bob").msgs.size()) == before, "decode: signed player chat cannot inject phone messages");
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.friends.clear();
			d.convs.clear();
		});
	}

	/** Look check for 1.3.0: stages the screens shown in the Short and saves screenshots. */
	private void look(ClientGameTestContext ctx, TestServerContext server) throws Exception {
		ctx.runOnClient(mc -> {
			mc.gui.setScreen(null);
			Held.lower();
		});
		ctx.waitTicks(10);
		server.runCommand("kill @e[type=minecraft:villager]");
		server.runCommand("kill @e[type=minecraft:zombie]");
		ctx.waitTicks(10);
		// take a fresh selfie of the player (with the selfie pose) to use as the chat photo
		ctx.runOnClient(mc -> {
			PhoneData.get().fullscreen = true;
			PhoneData.get().cam.grid = false;
			mc.gui.setScreen(new PhoneScreen());
		});
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> PhoneScreen.testOpen("CAMERA", null));
		ctx.runOnClient(mc -> PhoneScreen.testCamMode(2));
		for (int i = 0; i < 60 && !ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(15);
		ctx.runOnClient(mc -> {
			var t = SelfieCam.target(SelfieCam.MAIN);
			if (t != null) {
				Photos.lastSaved = null;
				Photos.captureTarget(mc, t, PhoneData.get().cam);
			}
		});
		for (int i = 0; i < 100 && ctx.computeOnClient(mc -> Photos.lastSaved) == null; i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(5);
		// a photo to show in the chat: the selfie view saved earlier, else any phone photo
		ctx.runOnClient(mc -> {
			PhoneData d = PhoneData.get();
			d.fullscreen = true;
			d.toasts = false;
			d.cam.grid = false;
			mc.gui.hud.getChat().clearMessages(false);
			d.friends.put(PhoneData.key("JudeLow"), "JudeLow");
			PhoneData.Conv c = d.conv("JudeLow");
			c.msgs.clear();
			java.util.List<Path> ph = Photos.list(false);
			String img = ph.isEmpty() ? "" : ph.get(0).getFileName().toString();
			long now = System.currentTimeMillis();
			String[][] rows = {
				{"0", "getting held hostage by sheet", ""},
				{"0", "BRO", ""},
				{"0", "I WAS WATCHING THE FIGHT", ""},
				{"0", "WHAT HAPPENED???", ""},
				{"1", "", img},
				{"1", "we n yungy rdy to fight", ""},
				{"1", "", img},
			};
			for (String[] r : rows) {
				PhoneData.Msg m = new PhoneData.Msg();
				m.mine = r[0].equals("1");
				m.t = r[1];
				m.img = r[2];
				m.ts = now - 60000;
				m.id = PhoneData.newId();
				if (m.mine) {
					m.state = 1;
				}
				c.msgs.add(m);
			}
			PhoneData.Msg last = c.msgs.get(c.msgs.size() - 1);
			last.state = 2;
			last.stateTs = now;
			info2(img);
		});
		ctx.runOnClient(mc -> {
			PhoneScreen sc = new PhoneScreen();
			mc.gui.setScreen(sc);
		});
		ctx.waitTicks(5);
		ctx.runOnClient(mc -> PhoneScreen.testOpen("THREAD", "JudeLow"));
		settle(ctx);
		ctx.waitTicks(10);
		shot(ctx, "look-thread-photo");
		ctx.runOnClient(mc -> PhoneScreen.onTyping("JudeLow", true));
		ctx.runOnClient(mc -> PhotoShare.sentToastAt = System.currentTimeMillis() + 60000);
		ctx.waitTicks(3);
		shot(ctx, "look-thread-typing-toast");
		ctx.runOnClient(mc -> {
			PhoneScreen.onTyping("JudeLow", false);
			PhotoShare.sentToastAt = 0;
		});
		ctx.runOnClient(mc -> PhoneScreen.testOpenChatPhoto(1));
		settle(ctx);
		shot(ctx, "look-photo-viewer");
		ctx.runOnClient(mc -> PhoneScreen.testOpen("CAMERA", null));
		settle(ctx);
		ctx.runOnClient(mc -> PhoneScreen.testCamMode(2));
		for (int i = 0; i < 60 && !ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(10);
		shot(ctx, "look-camera-selfie");
		ctx.runOnClient(mc -> PhoneScreen.testCamMode(1));
		settle(ctx);
		ctx.waitTicks(5);
		shot(ctx, "look-camera-photo");
		// FaceTime active call with the zombie as stand-in friend, facing us
		int zid = ctx.computeOnClient(mc -> {
			for (var e : mc.level.entitiesForRendering()) {
				if (e instanceof net.minecraft.world.entity.monster.zombie.Zombie) {
					return e.getId();
				}
			}
			return -1;
		});
		ctx.runOnClient(mc -> {
			Call.testKeep = true;
			PhoneScreen.testLive = mc.player.getId();
			Call.peer = "JudeLow";
			Call.state = Call.State.ACTIVE;
			Call.startedActive = System.currentTimeMillis() - 65000;
			PhoneScreen.testOpen("CALL", null);
		});
		settle(ctx);
		for (int i = 0; i < 60 && !ctx.computeOnClient(mc -> SelfieCam.ready(SelfieCam.MAIN)); i++) {
			ctx.waitTicks(2);
		}
		ctx.waitTicks(15);
		shot(ctx, "look-facetime");
		ctx.runOnClient(mc -> {
			PhoneScreen.testLive = -1;
			Call.testKeep = false;
			Call.end(false);
			PhoneScreen.testOpen("GAMES", null);
		});
		settle(ctx);
		shot(ctx, "look-games");
		ctx.runOnClient(mc -> {
			Games.start("JudeLow");
			PhoneScreen.testOpen("C4", "JudeLow");
		});
		settle(ctx);
		shot(ctx, "look-c4");
		// held phone thread
		ctx.runOnClient(mc -> {
			mc.gui.setScreen(null);
			PhoneData.get().fullscreen = false;
		});
		ctx.waitTicks(5);
		ctx.getInput().pressKey(PhoneClient.OPEN.getDefaultKey().getValue());
		ctx.waitTicks(40);
		ctx.runOnClient(mc -> Held.screen().go(PhoneScreen.Page.HOME));
		ctx.waitTicks(10);
		ctx.getInput().holdAlt();
		ctx.waitTicks(5);
		clickHeld(ctx, "app:Messages");
		heldSettle(ctx);
		clickHeld(ctx, "thread:JudeLow");
		heldSettle(ctx);
		ctx.getInput().releaseAlt();
		ctx.waitTicks(10);
		shot(ctx, "look-held-thread");
		server.runCommand("kill @e[type=minecraft:zombie]");
	}

	private static void info2(String s) {
		LoggerFactory.getLogger("PhoneTest").info("[test] look photo: {}", s);
	}
}
