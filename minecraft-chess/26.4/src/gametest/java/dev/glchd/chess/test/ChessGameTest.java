package dev.glchd.chess.test;

import dev.glchd.chess.client.ChessConfig;
import dev.glchd.chess.client.ChessGame;
import dev.glchd.chess.client.ChessScreen;
import dev.glchd.chess.client.PieceArt;
import dev.glchd.chess.core.TimeControl;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.TitleScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Opens the 3D chess board and captures real in-game screenshots of the 3D mobs, Albino & Ender Dragon Queens, and Technoblade Kings. */
public class ChessGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("ChessTest");
	private static final Path OUT = Path.of("/workspace/minecraft-chess/shots");
	private final List<String> results = new ArrayList<>();

	private void shot(ClientGameTestContext ctx, String name, int scale) {
		ctx.runOnClient(mc -> {
			mc.gui.toastManager().clear();
			mc.gui.hud.getChat().clearMessages(false);
			mc.options.guiScale().set(scale);
			mc.resizeGui();
		});
		ctx.waitTicks(5);
		Path p = ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withDestinationDir(OUT).withSize(1280, 720));
		results.add("shot: " + p);
		LOG.info("[test] shot {}", p);
	}

	private void play(ClientGameTestContext ctx, String uci) {
		String r = ctx.computeOnClient(mc -> {
			ChessGame g = ChessGame.current;
			int m = g.engine.parseUci(uci);
			if (m == 0 || !g.engine.isLegal(m)) {
				return uci + ":illegal";
			}
			return uci + ":" + g.userMove(m);
		});
		results.add("move " + r);
	}

	private void freshBoard(ClientGameTestContext ctx, int theme, boolean view3d) {
		ctx.runOnClient(mc -> {
			ChessConfig c = ChessConfig.get();
			c.boardTheme = theme;
			c.minecraftPieces = true;
			c.view3d = view3d;
			c.autoFlip = false;
			ChessGame.startLocal(TimeControl.RAPID_10_0);
			ChessScreen s = new ChessScreen(null);
			s.showPlay();
			mc.gui.setScreen(s);
		});
		ctx.waitTicks(10);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try {
			Files.createDirectories(OUT);
			results.add("piece art validate: " + PieceArt.validate());
			ctx.getInput().resizeWindow(1280, 720);
			ctx.runOnClient(mc -> {
				mc.options.guiScale().set(2);
				mc.resizeGui();
			});
			ctx.waitForScreen(TitleScreen.class);
			ctx.waitTicks(20);
			try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
				sp.getConnection().waitForChunksRender();
				ctx.runOnClient(mc -> {
					try {
						Field f = mc.gui.hud.getClass().getDeclaredField("isHidden");
						f.setAccessible(true);
						f.setBoolean(mc.gui.hud, true);
					} catch (Exception e) {
						LOG.warn("[test] hide hud failed", e);
					}
				});
				ctx.waitTicks(40);

				// 1: Starting position in 3D mode (Oak theme)
				freshBoard(ctx, 0, true);
				shot(ctx, "3d-board", 2);

				// 2: Bring Albino Dragon Queen (d1->f3->d5), Ender Dragon Queen (d8->f6->e5), and both Technoblade Kings into the center (Quartz theme)
				freshBoard(ctx, 1, true);
				for (String m : new String[] {"e2e4", "e7e5", "d1f3", "d8f6", "e1e2", "e8e7", "f3d3", "f6d6", "e2e3", "e7e6"}) {
					play(ctx, m);
					ctx.waitTicks(3);
				}
				shot(ctx, "3d-dragons-kings", 2);

				// 3: Settings screen scrolled to Mob pieces selector
				dev.glchd.chess.client.ChessSettingsScreen[] ssRef = new dev.glchd.chess.client.ChessSettingsScreen[1];
				ctx.runOnClient(mc -> {
					ssRef[0] = new dev.glchd.chess.client.ChessSettingsScreen(null);
					mc.gui.setScreen(ssRef[0]);
				});
				ctx.waitTicks(8);
				ctx.runOnClient(mc -> {
					if (ssRef[0] != null) {
						ssRef[0].mouseScrolled(320, 180, 0, -14);
					}
				});
				ctx.waitTicks(5);
				shot(ctx, "3d-mob-selector", 2);

				ctx.runOnClient(mc -> mc.gui.setScreen(null));
				ctx.waitTicks(5);
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			results.add("CRASH " + t);
		}
		try {
			Files.write(OUT.resolve("TEST-RESULTS-1.0.4.txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE");
	}
}
