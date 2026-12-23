package dev.glchd.chess.test;

import dev.glchd.chess.client.ChessConfig;
import dev.glchd.chess.client.ChessGame;
import dev.glchd.chess.client.ChessScreen;
import dev.glchd.chess.client.PieceArt;
import dev.glchd.chess.core.ChessEngine;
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

/** Opens the chess board and saves screenshots of the HD mob pieces and the Technoblade kings. Test-only source set. */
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

	private void freshBoard(ClientGameTestContext ctx, int theme) {
		ctx.runOnClient(mc -> {
			ChessConfig c = ChessConfig.get();
			c.boardTheme = theme;
			c.minecraftPieces = true;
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

				// 0: title screen with the Chess button
				ctx.runOnClient(mc -> mc.gui.setScreen(new TitleScreen()));
				ctx.waitTicks(20);
				shot(ctx, "hd-title-button", 2);

				// 1: starting position, HD mob pieces, oak
				freshBoard(ctx, 0);
				shot(ctx, "hd-mob-board", 2);
				shot(ctx, "hd-mob-board-large", 3);

				// 2: kings side by side in the centre (white king e4, black king d5), quartz
				freshBoard(ctx, 1);
				for (String m : new String[] {"e2e4", "d7d5", "e1e2", "e8d7", "e2e3", "d7d6", "e3e4", "d6d5"}) {
					play(ctx, m);
					ctx.waitTicks(3);
				}
				shot(ctx, "hd-technoblade-king", 2);
				shot(ctx, "hd-technoblade-king-large", 3);

				// 3: mid-game with captures, prismarine
				freshBoard(ctx, 3);
				for (String m : new String[] {"e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5c6", "d7c6", "e1g1", "f8d6", "d2d4", "e5d4"}) {
					play(ctx, m);
					ctx.waitTicks(3);
				}
				shot(ctx, "hd-mob-midgame-prismarine", 2);

				// 4: classic pieces still available
				ctx.runOnClient(mc -> ChessConfig.get().minecraftPieces = false);
				ctx.waitTicks(5);
				shot(ctx, "hd-classic-check", 2);
				ctx.runOnClient(mc -> {
					ChessConfig.get().minecraftPieces = true;
					mc.gui.setScreen(null);
				});
				ctx.waitTicks(5);
			}
		} catch (Throwable t) {
			LOG.error("[test] crashed", t);
			results.add("CRASH " + t);
		}
		try {
			Files.write(OUT.resolve("TEST-RESULTS-1.0.3.txt"), results);
		} catch (Exception ignored) {
		}
		LOG.info("[test] DONE");
	}
}
