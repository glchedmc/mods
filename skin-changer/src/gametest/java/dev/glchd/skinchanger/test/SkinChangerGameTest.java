package dev.glchd.skinchanger.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.skinchanger.Actions;
import dev.glchd.skinchanger.Cfg;
import dev.glchd.skinchanger.EditorScreen;
import dev.glchd.skinchanger.Library;
import dev.glchd.skinchanger.LibraryScreen;
import dev.glchd.skinchanger.Model;
import dev.glchd.skinchanger.MojangApi;
import dev.glchd.skinchanger.SkinChanger;
import dev.glchd.skinchanger.SkinImage;
import dev.glchd.skinchanger.SkinOverride;
import dev.glchd.skinchanger.ui.ThemedScreen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.entity.player.PlayerModelType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drives Skin Changer through the real input path: menu key, real mouse clicks on buttons, clicks on the screen
 * positions of known model faces (then checks the exact skin pixels), drags to rotate, scroll to zoom, Ctrl+Z,
 * typing a name, saving the PNG, and Apply with a mocked Mojang HTTP layer (request format checked).
 */
public class SkinChangerGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SkinChangerTest");
	private static final Path OUT = Path.of("/workspace/skin-changer-test");
	private static final String TAG = System.getProperty("sc.test.tag", "26.3");
	private static final int SCALE = 2;
	private static final int PURPLE = 0x7E57C2, RED = 0xFF5252, GREEN = 0x4CAF50, BLUE = 0x2196F3;
	private final List<String> results = new ArrayList<>();
	private int pass, fail;

	record Req(String method, String url, Map<String, String> headers, byte[] body) {
	}

	static final class Mock implements MojangApi.Transport {
		volatile int status = 200;
		volatile boolean fail;
		final List<Req> reqs = Collections.synchronizedList(new ArrayList<>());

		@Override
		public MojangApi.Response send(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
			reqs.add(new Req(method, url, new HashMap<>(headers), body));
			if (fail) {
				throw new IOException("mock offline");
			}
			if (url.equals(MojangApi.PROFILE_URL) && method.equals("GET")) {
				return new MojangApi.Response(200, "{\"id\":\"x\",\"name\":\"GLCHD\",\"capes\":[{\"id\":\"1234abcd-0000-0000-0000-000000000001\",\"state\":\"ACTIVE\",\"alias\":\"Builder\"}]}".getBytes(StandardCharsets.UTF_8));
			}
			return new MojangApi.Response(status, "{}".getBytes(StandardCharsets.UTF_8));
		}
	}

	private final Mock mock = new Mock();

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
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of("skin-changer-" + TAG + "-" + name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("  shot: " + p);
	}

	private int[] rect(ClientGameTestContext ctx, String id) {
		return ctx.computeOnClient(mc -> {
			int[] v = ThemedScreen.RECTS.get(id);
			return v == null ? null : v.clone();
		});
	}

	private int[] find(ClientGameTestContext ctx, String id) {
		for (int attempt = 0; attempt < 80; attempt++) {
			ctx.waitTicks(2);
			int[] r = rect(ctx, id);
			int guiH = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledHeight());
			if (r != null && r[1] > 30 && r[1] + r[3] < guiH - 24) {
				return r;
			}
			ctx.getInput().setCursorPos(60.0 * SCALE, guiH / 2.0 * SCALE);
			ctx.getInput().scroll(r != null && r[1] <= 30 ? 1 : -1);
		}
		return null;
	}

	private boolean clickAt(ClientGameTestContext ctx, double gx, double gy) {
		ctx.getInput().setCursorPos(gx * SCALE, gy * SCALE);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(4);
		return true;
	}

	private boolean click(ClientGameTestContext ctx, String id) {
		int[] r = find(ctx, id);
		if (r == null) {
			info("could not find " + id);
			return false;
		}
		return clickAt(ctx, r[0] + r[2] / 2.0, r[1] + r[3] / 2.0);
	}

	private EditorScreen editor(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof EditorScreen e ? e : null);
	}

	private int px(ClientGameTestContext ctx, int u, int v) {
		return ctx.computeOnClient(mc -> mc.gui.screen() instanceof EditorScreen e ? e.ed.px[v * 64 + u] : 0);
	}

	private int[] pxAll(ClientGameTestContext ctx) {
		return ctx.computeOnClient(mc -> ((EditorScreen) mc.gui.screen()).ed.px.clone());
	}

	/** Clicks the screen position of a model texel (real mouse). Returns false if it is not visible. */
	private boolean paint(ClientGameTestContext ctx, int layer, int u, int v) {
		ctx.waitTicks(3);
		double[] p = ctx.computeOnClient(mc -> ((EditorScreen) mc.gui.screen()).texelPos(layer, u, v));
		if (p == null) {
			info("texel " + u + "," + v + " (layer " + layer + ") not visible");
			return false;
		}
		clickAt(ctx, p[0], p[1]);
		return true;
	}

	private static int diff(int[] a, int[] b) {
		int n = 0;
		for (int i = 0; i < a.length; i++) {
			if (a[i] != b[i]) n++;
		}
		return n;
	}

	private static boolean near(int a, int b, int tol) {
		return Math.abs(a - b) <= tol;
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
			info("mods loaded: " + FabricLoader.getInstance().getAllMods().size());
			prepareFiles();
			MojangApi.transport = mock;
			run(ctx);
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			ok(false, "test crashed: " + t);
		}
		MojangApi.transport = MojangApi.REAL;
		results.add(0, "Skin Changer game test (" + TAG + "): " + pass + " passed, " + fail + " failed");
		try {
			Files.write(OUT.resolve("RESULTS-" + TAG + ".txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE {} passed {} failed", pass, fail);
		if (fail > 0) {
			throw new AssertionError(fail + " checks failed, see " + OUT);
		}
	}

	private void prepareFiles() throws Exception {
		Path dir = Cfg.skinsDir();
		Files.createDirectories(dir);
		try (Stream<Path> s = Files.list(dir)) {
			for (Path p : s.toList()) {
				Files.deleteIfExists(p);
			}
		}
		int[] purple = SkinImage.blank(PURPLE);
		SkinImage.write(purple, dir.resolve("purple.png"));
		try (NativeImage img = new NativeImage(64, 32, true)) {
			for (int y = 0; y < 32; y++) {
				for (int x = 0; x < 64; x++) {
					img.setPixel(x, y, 0xFF000000 | (x * 4 << 16) | (y * 8 << 8));
				}
			}
			img.writeToFile(dir.resolve("legacy.png"));
		}
		Cfg.get().recent.clear();
		Cfg.get().opacity = 100;
		Cfg.get().localPreview = false;
	}

	private void run(ClientGameTestContext ctx) throws Exception {
		try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
			sp.getConnection().waitForChunksRender();
			sp.getServer().runCommand("time set noon");
			ok(true, "singleplayer world loaded with Skin Changer");
			ok(FabricLoader.getInstance().getModContainer("skin_changer").map(c -> c.getMetadata().getAuthors().stream().map(p -> p.getName()).toList().equals(List.of("GLCHD", "Grok"))).orElse(false), "authors are GLCHD and Grok");
			ok(SkinChanger.OPEN.getDefaultKey().getValue() == InputConstants.KEY_UP, "menu key defaults to Up arrow");
			ok(Class.forName("dev.glchd.skinchanger.HubControl").getMethod("isEnabled").invoke(null) instanceof Boolean, "Mod Hub control class answers isEnabled()");
			List<String> clashes = ctx.computeOnClient(mc -> {
				List<String> l = new ArrayList<>();
				for (KeyMapping k : mc.options.keyMappings) {
					if (k != SkinChanger.OPEN && k.getDefaultKey().equals(SkinChanger.OPEN.getDefaultKey())) {
						l.add(k.getName());
					}
				}
				return l;
			});
			ok(clashes.isEmpty(), "no other loaded key mapping defaults to Up arrow " + clashes);

			// ---- library
			ctx.getInput().pressKey(SkinChanger.OPEN.getDefaultKey().getValue());
			ctx.waitTicks(5);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LibraryScreen), "Up arrow opened the Skin Changer library");
			ok(ctx.computeOnClient(mc -> Library.entries.size()) == 2, "library lists the 2 PNGs in config/skin-changer/skins");
			boolean legacyOk = ctx.computeOnClient(mc -> {
				Library.Entry e = Library.byFile("legacy.png");
				return e != null && e.pixels != null && e.pixels.length == 64 * 64 && e.pixels[52 * 64 + 20] != 0;
			});
			ok(legacyOk, "old 64x32 skin was converted to 64x64 (left leg filled in)");
			ctx.waitTicks(10);
			shot(ctx, "01-library");
			ok(click(ctx, "skin:purple.png"), "clicked the purple skin");
			ok("purple.png".equals(LibraryScreen.selected), "purple skin selected");
			ok(click(ctx, "preview"), "clicked Local preview");
			ctx.waitTicks(3);
			ok(SkinOverride.kind() == SkinOverride.Kind.LOCAL, "local preview is on");
			ok(ctx.computeOnClient(mc -> mc.player.getSkin().body().texturePath().equals(SkinOverride.textureId())), "your player now uses the preview texture on your screen");
			ok(mock.reqs.isEmpty(), "local preview sent nothing to Mojang");
			shot(ctx, "02-library-selected");
			ok(click(ctx, "stop_preview"), "clicked Stop local preview");
			ok(SkinOverride.kind() == SkinOverride.Kind.NONE, "local preview off");
			ok(ctx.computeOnClient(mc -> !mc.player.getSkin().body().texturePath().equals(SkinOverride.textureId())), "your normal skin is back");

			ok(click(ctx, "edit"), "clicked Edit in 3D");
			ctx.waitTicks(5);
			ok(editor(ctx) != null, "editor opened");
			ctx.waitTicks(10);
			shot(ctx, "03-editor");

			// ---- pencil on the base layer
			ok(click(ctx, "pal:4"), "clicked the red palette swatch");
			ok((Cfg.get().color & 0xFFFFFF) == RED, "brush color is red");
			int[] before = pxAll(ctx);
			ok(paint(ctx, Model.BASE, 12, 12), "clicked the head's front face on the 3D model");
			ok(px(ctx, 12, 12) == (0xFF000000 | RED), "skin pixel (12,12) (head front) turned red");
			ok(diff(before, pxAll(ctx)) == 1, "exactly one pixel changed");
			ctx.getInput().holdControl();
			ctx.getInput().pressKey(InputConstants.KEY_Z);
			ctx.getInput().releaseControl();
			ctx.waitTicks(3);
			ok(px(ctx, 12, 12) == (0xFF000000 | PURPLE), "Ctrl+Z undid it");
			ok(click(ctx, "redo"), "clicked Redo");
			ok(px(ctx, 12, 12) == (0xFF000000 | RED), "Redo put it back");
			ok(click(ctx, "undo"), "clicked Undo");
			ok(px(ctx, 12, 12) == (0xFF000000 | PURPLE), "Undo button works");
			ok(click(ctx, "redo"), "clicked Redo again");

			// ---- rotate with a right-drag, then paint a side face
			float yaw0 = ctx.computeOnClient(mc -> editor0(mc).view.raster.yaw);
			int[] vr = ctx.computeOnClient(mc -> new int[]{editor0(mc).view.x, editor0(mc).view.y, editor0(mc).view.w, editor0(mc).view.h});
			double cx = vr[0] + vr[2] / 2.0, cy = vr[1] + vr[3] - 20;
			ctx.getInput().setCursorPos(cx * SCALE, cy * SCALE);
			ctx.waitTicks(1);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			for (int i = 0; i < 10; i++) {
				ctx.getInput().moveCursor(10 * SCALE, 0);
				ctx.waitTicks(1);
			}
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			ctx.waitTicks(4);
			float yaw1 = ctx.computeOnClient(mc -> editor0(mc).view.raster.yaw);
			ok(Math.abs(yaw1 - yaw0) > 0.5f, "right-drag rotated the model (yaw " + yaw0 + " -> " + yaw1 + ")");
			boolean sidePainted = false;
			for (int[] t : new int[][]{{4, 12}, {20, 12}, {28, 12}}) {
				int[] b = pxAll(ctx);
				if (paint(ctx, Model.BASE, t[0], t[1])) {
					int[] a = pxAll(ctx);
					sidePainted = a[t[1] * 64 + t[0]] == (0xFF000000 | RED) && diff(b, a) == 1;
					info("after rotating, painted head texel " + t[0] + "," + t[1]);
					break;
				}
			}
			ok(sidePainted, "after rotating, clicking a side/back face of the head painted exactly that pixel");
			ctx.getInput().setCursorPos(cx * SCALE, cy * SCALE);
			ctx.getInput().scroll(3);
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> editor0(mc).view.zoom) > 1.2f, "scroll wheel / two-finger scroll zoomed in");
			float yaw2 = ctx.computeOnClient(mc -> editor0(mc).view.raster.yaw);
			ctx.getInput().scroll(2, 0);
			ctx.waitTicks(3);
			ok(Math.abs(ctx.computeOnClient(mc -> editor0(mc).view.raster.yaw) - yaw2) > 0.1f, "sideways two-finger swipe turns the model");
			ok(click(ctx, "reset_view"), "clicked Reset view");

			// ---- mirror
			ok(click(ctx, "toggle:Mirror left/right"), "turned Mirror on");
			ok(paint(ctx, Model.BASE, 44, 24), "clicked the right arm's front");
			ok(px(ctx, 44, 24) == (0xFF000000 | RED), "right arm pixel (44,24) red");
			ok(px(ctx, 39, 56) == (0xFF000000 | RED), "mirror painted the matching left arm pixel (39,56)");
			ok(click(ctx, "toggle:Mirror left/right"), "turned Mirror off");

			// ---- opacity 50% on the outer layer
			ok(click(ctx, "seg:Layer:1"), "switched to the Outer layer");
			int[] sr = find(ctx, "slider:Brush opacity");
			ok(sr != null && clickAt(ctx, sr[0] + sr[2] * 0.5, sr[1] + 2), "clicked the middle of the opacity slider");
			ok(near(Cfg.get().opacity, 50, 1), "brush opacity is ~50% (" + Cfg.get().opacity + ")");
			ok(paint(ctx, Model.OUTER, 40, 12), "clicked the hat's front (outer layer) on the model");
			int hat = px(ctx, 40, 12);
			ok(near(hat >>> 24, 128, 2) && (hat & 0xFFFFFF) == RED, String.format("outer pixel (40,12) is red at ~50%% alpha (alpha %d, #%06X)", hat >>> 24, hat & 0xFFFFFF));
			ok(click(ctx, "seg:Layer:0"), "switched back to the Base layer");
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> editor0(mc).baseNoteShown), "the 'base layer is always solid' note shows at 50% on the base layer");
			shot(ctx, "04-editor-base-opacity-note");
			ok(paint(ctx, Model.BASE, 20, 24), "painted the body front at 50% on the base layer");
			int mixed = px(ctx, 20, 24);
			ok((mixed >>> 24) == 255 && (mixed & 0xFFFFFF) != RED && (mixed & 0xFFFFFF) != PURPLE, String.format("base pixel stays solid and the colors mixed (#%06X)", mixed & 0xFFFFFF));
			sr = find(ctx, "slider:Brush opacity");
			ok(sr != null && clickAt(ctx, sr[0] + sr[2] + 1, sr[1] + 2), "slid opacity back to the end");
			ok(Cfg.get().opacity == 100, "opacity back to 100%");

			// ---- eyedropper
			ok(click(ctx, "pal:9"), "picked blue");
			ok(click(ctx, "tool:picker"), "chose the Eyedropper");
			ok(paint(ctx, Model.BASE, 12, 12), "eyedropper-clicked the red head pixel");
			ok((Cfg.get().color & 0xFFFFFF) == RED, "eyedropper picked up red");

			// ---- fill
			ok(click(ctx, "pal:7"), "picked green");
			ok(click(ctx, "tool:fill"), "chose Fill");
			ok(paint(ctx, Model.BASE, 23, 26), "fill-clicked the body front");
			int[] all = pxAll(ctx);
			boolean filled = true;
			for (int v = 20; v < 32; v++) {
				for (int u = 20; u < 28; u++) {
					int c = all[v * 64 + u];
					if (u == 20 && v == 24) {
						if (c != mixed) filled = false;
					} else if (c != (0xFF000000 | GREEN)) {
						filled = false;
					}
				}
			}
			ok(filled, "fill turned the whole purple body front green and stopped at the different-colored pixel");
			ok(all[28 * 64 + 32] == (0xFF000000 | PURPLE), "fill stayed on that face (body back untouched)");

			// ---- eraser on the outer layer
			ok(click(ctx, "tool:eraser"), "chose the Eraser");
			ok(click(ctx, "seg:Layer:1"), "Outer layer again");
			ok(paint(ctx, Model.OUTER, 40, 12), "erased the hat pixel");
			ok((px(ctx, 40, 12) >>> 24) == 0, "outer pixel is see-through again");
			ok(click(ctx, "seg:Layer:0"), "Base layer");
			ok(click(ctx, "tool:pencil"), "Pencil");

			// ---- body part toggles
			ok(click(ctx, "part:HEAD"), "hid the head");
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> editor0(mc).texelPos(Model.BASE, 12, 12)) == null, "hidden head can't be painted");
			ok(click(ctx, "part:HEAD"), "showed the head again");
			ctx.waitTicks(3);
			ok(ctx.computeOnClient(mc -> editor0(mc).texelPos(Model.BASE, 12, 12)) != null, "head is back");

			// ---- slim arms
			ok(click(ctx, "seg:Arms:1"), "chose Slim arms");
			ok(ctx.computeOnClient(mc -> editor0(mc).ed.slim && editor0(mc).ed.model.faceOf(Model.BASE, 47, 24).dir == Model.EAST), "slim model: pixel column 47 is now the arm's side");

			// ---- save
			ok(click(ctx, "field:Skin name"), "clicked the name box");
			ctx.getInput().holdControl();
			ctx.getInput().pressKey(InputConstants.KEY_A);
			ctx.getInput().releaseControl();
			ctx.getInput().typeChars("glchd_test");
			ctx.waitTicks(3);
			ok("glchd_test".equals(ctx.computeOnClient(mc -> editor0(mc).name)), "typed the name glchd_test");
			ok(click(ctx, "save"), "clicked Save to library");
			Path saved = Cfg.skinsDir().resolve("glchd_test.png");
			ok(Files.exists(saved), "glchd_test.png written");
			int[] edPx = pxAll(ctx);
			ok(java.util.Arrays.equals(SkinImage.read(saved), edPx), "saved PNG matches the edited pixels exactly (incl. alpha)");
			ok(Files.readString(Cfg.skinsDir().resolve("variants.json")).contains("\"glchd_test.png\":\"slim\""), "variants.json remembers slim arms");

			// ---- apply (mocked Mojang)
			mock.reqs.clear();
			int up0 = Actions.uploads;
			ok(click(ctx, "apply"), "clicked Apply to my account");
			ctx.waitFor(mc -> Actions.uploads > up0, 200);
			ctx.waitTicks(3);
			ok(mock.reqs.size() == 1, "one request sent");
			if (!mock.reqs.isEmpty()) {
				Req r = mock.reqs.get(0);
				String token = ctx.computeOnClient(mc -> mc.getUser().getAccessToken());
				ok(r.method().equals("POST") && r.url().equals("https://api.minecraftservices.com/minecraft/profile/skins"), "POST to api.minecraftservices.com/minecraft/profile/skins");
				ok(("Bearer " + token).equals(r.headers().get("Authorization")), "Authorization: Bearer <the game's session token>");
				String ct = r.headers().getOrDefault("Content-Type", "");
				ok(ct.startsWith("multipart/form-data; boundary="), "Content-Type multipart/form-data with boundary");
				String boundary = ct.substring(ct.indexOf('=') + 1);
				String body = new String(r.body(), StandardCharsets.ISO_8859_1);
				ok(body.startsWith("--" + boundary + "\r\n") && body.endsWith("--" + boundary + "--\r\n"), "multipart body framed by the boundary");
				ok(body.contains("Content-Disposition: form-data; name=\"variant\"\r\n\r\nslim\r\n"), "variant field = slim");
				int fi = body.indexOf("Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n");
				ok(fi >= 0, "file field with filename and image/png");
				if (fi >= 0) {
					int start = body.indexOf("\r\n\r\n", fi) + 4;
					int end = body.lastIndexOf("\r\n--" + boundary + "--");
					byte[] png = java.util.Arrays.copyOfRange(r.body(), start, end);
					ok(png.length > 8 && (png[0] & 255) == 0x89 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G', "file part is a PNG");
					ok(java.util.Arrays.equals(SkinImage.read(png), edPx), "uploaded PNG is exactly the edited skin");
				}
				if (token.length() >= 8) {
					Path log = Path.of("logs/latest.log");
					ok(!Files.exists(log) || !Files.readString(log).contains(token), "session token never appears in the log");
				} else {
					info("dev session token too short to check the log for it");
				}
			}
			ok(SkinOverride.kind() == SkinOverride.Kind.APPLIED, "after Apply, your own skin refreshes at once (no relog)");
			ok(ctx.computeOnClient(mc -> mc.player.getSkin().body().texturePath().equals(SkinOverride.textureId()) && mc.player.getSkin().model() == PlayerModelType.SLIM), "player renders the new skin with slim arms");
			ok(Actions.status.startsWith("Done"), "status says Done: " + Actions.status);

			mock.status = 429;
			int up1 = Actions.uploads;
			ok(click(ctx, "apply"), "Apply again while Mojang rate-limits (mock 429)");
			ctx.waitFor(mc -> Actions.uploads > up1, 200);
			ok(Actions.status.contains("limits how often"), "429 shows a friendly rate-limit message: " + Actions.status);
			mock.status = 401;
			int up2 = Actions.uploads;
			ok(click(ctx, "apply"), "Apply with an expired login (mock 401)");
			ctx.waitFor(mc -> Actions.uploads > up2, 200);
			ok(Actions.status.contains("login"), "401 explains the login problem");
			mock.status = 200;
			mock.fail = true;
			int up3 = Actions.uploads;
			ok(click(ctx, "apply"), "Apply with no internet (mock IOException)");
			ctx.waitFor(mc -> Actions.uploads > up3, 200);
			ok(Actions.status.contains("Couldn't reach"), "offline shows a friendly message");
			mock.fail = false;
			shot(ctx, "05-editor-after-apply");

			// ---- back to the library: the saved skin is there; capes (mocked)
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(5);
			ok(ctx.computeOnClient(mc -> mc.gui.screen() instanceof LibraryScreen), "Esc went back to the library");
			ok(rect(ctx, "skin:glchd_test.png") != null || find(ctx, "skin:glchd_test.png") != null, "saved skin is listed in the library");
			mock.reqs.clear();
			ok(click(ctx, "load_capes"), "clicked Load my capes");
			ctx.waitFor(mc -> LibraryScreen.capes != null, 200);
			ctx.waitTicks(5);
			ok(LibraryScreen.capes != null && LibraryScreen.capes.size() == 1 && LibraryScreen.capes.get(0).active(), "owned capes listed (mock: Builder, active)");
			ok(click(ctx, "cape:none"), "clicked No cape");
			ctx.waitTicks(20);
			ok(mock.reqs.stream().anyMatch(q -> q.method().equals("DELETE") && q.url().equals(MojangApi.CAPE_URL)), "No cape = DELETE /minecraft/profile/capes/active");
			ok(click(ctx, "skin:glchd_test.png"), "selected the saved skin");
			ctx.waitTicks(10);
			shot(ctx, "06-library-final");

			// ---- real network fetch by name (no account needed); informational when offline
			MojangApi.transport = MojangApi.REAL;
			int[] fr = find(ctx, "field:Player name");
			if (fr != null) {
				clickAt(ctx, fr[0] + 10, fr[1] + fr[3] / 2.0);
				ctx.getInput().typeChars("Notch");
				ctx.waitTicks(3);
				click(ctx, "fetch");
				for (int i = 0; i < 300 && !Actions.status.startsWith("Got") && !Actions.status.startsWith("Couldn") && !Actions.status.startsWith("Mojang") && !Actions.status.startsWith("No "); i++) {
					ctx.waitTicks(2);
				}
				ctx.waitTicks(10);
				info("fetch Notch -> " + Actions.status);
				if (Actions.status.startsWith("Got")) {
					ok(Files.exists(Cfg.skinsDir().resolve("Notch.png")), "fetched Notch's skin into the library over the real Mojang API");
					shot(ctx, "07-library-fetched");
				}
			}
			MojangApi.transport = mock;
			ctx.runOnClient(mc -> mc.gui.setScreen(null));
			SkinOverride.clear();
		}
	}

	private static EditorScreen editor0(net.minecraft.client.Minecraft mc) {
		return (EditorScreen) mc.gui.screen();
	}
}
