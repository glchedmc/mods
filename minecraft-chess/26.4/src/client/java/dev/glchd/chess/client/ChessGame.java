package dev.glchd.chess.client;

import dev.glchd.chess.core.ChessAi;
import dev.glchd.chess.core.ChessClock;
import dev.glchd.chess.core.ChessEngine;
import dev.glchd.chess.core.TimeControl;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** One game in progress: Local 2-player, vs AI, or Online against another player. Lives on after the screen closes. */
public final class ChessGame {
	public enum Mode {
		LOCAL("Local 2-Player"), AI("vs AI"), ONLINE("Online");

		public final String label;

		Mode(String label) {
			this.label = label;
		}
	}

	public static @Nullable ChessGame current;

	public final Mode mode;
	public final ChessEngine engine = new ChessEngine();
	public final TimeControl tc;
	public final ChessClock clock;
	/** WHITE or BLACK for AI and Online games; -1 for local 2-player. */
	public final int myColor;
	public final String opponent;
	public final int opponentRating;
	public final ChessAi.@Nullable Level aiLevel;
	public final String gameId;
	public final List<String> sans = new ArrayList<>();
	public final long startedAt = System.currentTimeMillis();

	public boolean over;
	/** WHITE, BLACK, or 2 for a draw. */
	public int winner = -1;
	public String reason = "";
	public int eloDelta;
	public boolean drawOffered;
	public long drawOfferSentAt;
	public String notice = "";
	public long noticeUntil;

	private volatile int aiResult;
	private volatile boolean aiBusy;
	private @Nullable ChessAi ai;
	private long aiReadyAt;
	private long flagSeenAt;

	private ChessGame(Mode mode, TimeControl tc, int myColor, String opponent, int opponentRating, ChessAi.@Nullable Level aiLevel, String gameId) {
		this.mode = mode;
		this.tc = tc;
		this.clock = new ChessClock(tc);
		this.myColor = myColor;
		this.opponent = opponent;
		this.opponentRating = opponentRating;
		this.aiLevel = aiLevel;
		this.gameId = gameId;
	}

	public static ChessGame startLocal(TimeControl tc) {
		return begin(new ChessGame(Mode.LOCAL, tc, -1, "Local", 0, null, "local"));
	}

	public static ChessGame startAi(ChessAi.Level level, TimeControl tc, int myColor) {
		return begin(new ChessGame(Mode.AI, tc, myColor, "AI (" + level.label + ")", level.rating, level, "ai"));
	}

	public static ChessGame startOnline(String opponent, int opponentRating, TimeControl tc, int myColor, String gameId) {
		return begin(new ChessGame(Mode.ONLINE, tc, myColor, opponent, opponentRating, null, gameId));
	}

	private static ChessGame begin(ChessGame g) {
		if (current != null && !current.over) {
			current.abandon();
		}
		current = g;
		g.sound("block.note_block.chime", 1.2f);
		g.maybeStartAi();
		return g;
	}

	public static int pickColor(String pref) {
		return switch (pref) {
			case "w" -> ChessEngine.WHITE;
			case "b" -> ChessEngine.BLACK;
			default -> ThreadLocalRandom.current().nextBoolean() ? ChessEngine.WHITE : ChessEngine.BLACK;
		};
	}

	// ============================================================================================ queries
	public boolean canMoveNow() {
		if (over) {
			return false;
		}
		return mode == Mode.LOCAL || engine.sideToMove() == myColor;
	}

	public boolean aiThinking() {
		return aiBusy;
	}

	public String sideName(int color) {
		if (mode == Mode.LOCAL) {
			return color == ChessEngine.WHITE ? "White" : "Black";
		}
		return color == myColor ? ChessNet.me() : opponent;
	}

	public String sideRating(int color) {
		if (mode == Mode.LOCAL) {
			return "";
		}
		return String.valueOf(color == myColor ? ChessConfig.stats().rating : opponentRating);
	}

	public String statusLine() {
		if (over) {
			String who = winner == 2 ? "Draw" : sideName(winner) + " wins";
			return who + " - " + reason;
		}
		int stm = engine.sideToMove();
		String check = engine.inCheck() ? " - Check!" : "";
		if (mode == Mode.LOCAL) {
			return (stm == ChessEngine.WHITE ? "White" : "Black") + " to move" + check;
		}
		if (stm == myColor) {
			return "Your move" + check;
		}
		return (mode == Mode.AI ? "AI is thinking..." : opponent + " is thinking...") + check;
	}

	public long timeLeft(int color) {
		return clock.left(color, System.currentTimeMillis());
	}

	// ============================================================================================ moves
	/** A move made on this computer (clicked on the board). */
	public boolean userMove(int move) {
		if (!canMoveNow() || !engine.isLegal(move)) {
			return false;
		}
		int ply = engine.plies();
		apply(move);
		if (mode == Mode.ONLINE) {
			long left = tc.timed() ? Math.max(0, timeLeft(myColor)) : 0;
			ChessNet.send(opponent, "mv", gameId, String.valueOf(ply), ChessEngine.uci(move), String.valueOf(left));
		}
		maybeStartAi();
		return true;
	}

	/** A move that arrived from the online opponent. */
	public void remoteMove(int ply, String uci, long clockMs) {
		if (over || mode != Mode.ONLINE || engine.sideToMove() == myColor) {
			return;
		}
		if (ply != engine.plies()) {
			if (ply < engine.plies()) {
				return;
			}
			note("Out of sync with " + opponent + " (move " + ply + ")");
			return;
		}
		int m = engine.parseUci(uci);
		if (m == 0) {
			note(opponent + " sent an illegal move (" + uci + ")");
			return;
		}
		int mover = engine.sideToMove();
		apply(m);
		if (tc.timed() && !over && clockMs > 0) {
			clock.set(mover, clockMs, System.currentTimeMillis());
		}
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.gui.screen() instanceof ChessScreen) && !over && mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal("\u265F " + opponent + " played " + sans.get(sans.size() - 1) + " - your move (/chess)"));
		}
	}

	private void apply(int move) {
		boolean capture = engine.piece(ChessEngine.to(move)) != 0 || ChessEngine.flag(move) == ChessEngine.FLAG_EP;
		boolean castle = ChessEngine.flag(move) == ChessEngine.FLAG_CASTLE;
		boolean promo = ChessEngine.promo(move) != 0;
		int mover = engine.sideToMove();
		sans.add(engine.san(move));
		engine.make(move);
		long now = System.currentTimeMillis();
		if (tc.timed()) {
			if (engine.plies() == 1) {
				clock.start(mover ^ 1, now);
			} else {
				clock.press(mover, now);
			}
		}
		if (drawOffered && mover == myColor) {
			drawOffered = false;
		}
		ChessEngine.Status st = engine.status();
		if (st != ChessEngine.Status.ONGOING) {
			finish(st == ChessEngine.Status.CHECKMATE ? mover : 2, st.label);
			return;
		}
		if (engine.inCheck()) {
			sound("block.note_block.bell", 1.4f);
		} else if (promo) {
			sound("entity.player.levelup", 1.6f);
		} else if (capture) {
			sound("entity.player.attack.strong", 1.0f);
		} else if (castle) {
			sound("block.wood.place", 0.8f);
		} else {
			sound(ChessConfig.get().theme().style == BoardTheme.Style.PLANKS ? "block.wood.place" : "block.stone.place", 1.0f);
		}
	}

	// ============================================================================================ AI
	private void maybeStartAi() {
		if (mode != Mode.AI || over || aiBusy || engine.sideToMove() == myColor || aiLevel == null) {
			return;
		}
		aiBusy = true;
		aiResult = 0;
		ChessEngine snapshot = engine.copy();
		ChessAi brain = new ChessAi(aiLevel, System.nanoTime());
		ai = brain;
		// a short pause so the AI never moves instantly (feels more natural)
		aiReadyAt = System.currentTimeMillis() + (aiLevel == ChessAi.Level.EASY ? 450 : 250);
		Thread t = new Thread(() -> {
			int m = 0;
			try {
				m = brain.choose(snapshot);
			} catch (RuntimeException e) {
				ChessClient.LOGGER.warn("Chess AI failed", e);
			}
			aiResult = m;
			aiBusy = false;
		}, "Minecraft Chess AI");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	public void tick() {
		long now = System.currentTimeMillis();
		if (mode == Mode.AI && !aiBusy && aiResult != 0 && now >= aiReadyAt) {
			int m = aiResult;
			aiResult = 0;
			if (!over && engine.sideToMove() != myColor && engine.isLegal(m)) {
				apply(m);
			}
		}
		if (!over && tc.timed()) {
			int flagged = clock.flagged(now);
			if (flagged >= 0) {
				if (mode != Mode.ONLINE || flagged == myColor) {
					if (mode == Mode.ONLINE) {
						ChessNet.send(opponent, "to", gameId);
					}
					timeout(flagged);
				} else {
					// the opponent's own mod reports its flag; claim the win if it stays silent
					if (flagSeenAt == 0) {
						flagSeenAt = now;
					} else if (now - flagSeenAt > 6000) {
						timeout(flagged);
					}
				}
			}
		}
	}

	private void timeout(int flagged) {
		int other = flagged ^ 1;
		// a lone king (or king and a minor piece) can never mate, so that is a draw
		int material = 0;
		for (int s = 0; s < 64; s++) {
			int p = engine.piece(s);
			if (p != 0 && ChessEngine.colorOf(p) == other && Math.abs(p) != ChessEngine.KING) {
				material += Math.abs(p) == ChessEngine.PAWN || Math.abs(p) >= ChessEngine.ROOK ? 10 : 1;
			}
		}
		finish(material <= 1 ? 2 : other, material <= 1 ? "Timeout vs insufficient material" : "Timeout");
	}

	// ============================================================================================ draws, resign, end
	public void resign() {
		if (over) {
			return;
		}
		if (mode == Mode.ONLINE) {
			ChessNet.send(opponent, "rs", gameId);
		}
		int loser = mode == Mode.LOCAL ? engine.sideToMove() : myColor;
		finish(loser ^ 1, "Resignation");
	}

	/** Leaving an unfinished game counts as resigning it. */
	public void abandon() {
		if (over) {
			return;
		}
		if (mode == Mode.ONLINE) {
			ChessNet.send(opponent, "lv", gameId);
		}
		if (ai != null) {
			ai.cancel();
		}
		int loser = mode == Mode.LOCAL ? engine.sideToMove() : myColor;
		finish(loser ^ 1, "Abandoned");
	}

	public void offerDraw() {
		if (over) {
			return;
		}
		switch (mode) {
			case LOCAL -> finish(2, "Agreement");
			case AI -> {
				// the AI takes a draw only when it is clearly worse
				ChessEngine e = engine.copy();
				int eval = ChessAi.evaluate(e);
				int aiView = e.sideToMove() == myColor ? -eval : eval;
				if (aiView < -150 || engine.plies() > 120 && Math.abs(aiView) < 60) {
					finish(2, "Agreement");
				} else {
					note("The AI declines the draw");
				}
			}
			case ONLINE -> {
				if (System.currentTimeMillis() - drawOfferSentAt < 20_000) {
					note("Draw offer already sent");
					return;
				}
				drawOfferSentAt = System.currentTimeMillis();
				ChessNet.send(opponent, "do", gameId);
				note("Draw offered to " + opponent);
			}
		}
	}

	public void acceptDraw() {
		if (over || !drawOffered) {
			return;
		}
		drawOffered = false;
		if (mode == Mode.ONLINE) {
			ChessNet.send(opponent, "da", gameId);
		}
		finish(2, "Agreement");
	}

	public void declineDraw() {
		if (!drawOffered) {
			return;
		}
		drawOffered = false;
		if (mode == Mode.ONLINE) {
			ChessNet.send(opponent, "dd", gameId);
		}
	}

	/** Remote end-of-game packets. */
	public void remoteEnd(String type) {
		if (over || mode != Mode.ONLINE) {
			if (type.equals("dd")) {
				note(opponent + " declined the draw");
			}
			return;
		}
		switch (type) {
			case "rs" -> finish(myColor, "Resignation");
			case "lv" -> finish(myColor, opponent + " left the game");
			case "to" -> timeout(myColor ^ 1);
			case "do" -> {
				drawOffered = true;
				note(opponent + " offers a draw");
				sound("block.note_block.pling", 1.2f);
			}
			case "da" -> {
				if (System.currentTimeMillis() - drawOfferSentAt < 120_000) {
					finish(2, "Agreement");
				}
			}
			case "dd" -> note(opponent + " declined the draw");
			default -> {
			}
		}
	}

	public void finish(int winner, String reason) {
		if (over) {
			return;
		}
		over = true;
		this.winner = winner;
		this.reason = reason;
		drawOffered = false;
		clock.stop(System.currentTimeMillis());
		if (ai != null) {
			ai.cancel();
		}
		int moves = (engine.plies() + 1) / 2;
		String colorName = myColor == ChessEngine.WHITE ? "w" : myColor == ChessEngine.BLACK ? "b" : "-";
		if (mode == Mode.LOCAL) {
			ChessConfig.stats().record("Local game", mode.label, winner == 2 ? 0.5 : winner == ChessEngine.WHITE ? 1 : 0, reason, moves, tc.label, 0, false, System.currentTimeMillis(), colorName);
			sound("ui.toast.challenge_complete", 1.0f);
		} else {
			double score = winner == 2 ? 0.5 : winner == myColor ? 1 : 0;
			eloDelta = ChessConfig.stats().record(opponent, mode == Mode.AI ? "AI " + (aiLevel == null ? "" : aiLevel.label) : "Online", score, reason, moves, tc.label, opponentRating, true, System.currentTimeMillis(), colorName);
			if (score >= 1) {
				sound("ui.toast.challenge_complete", 1.0f);
			} else if (score <= 0) {
				sound("entity.villager.no", 1.0f);
			} else {
				sound("block.note_block.chime", 0.8f);
			}
		}
		ChessConfig.save();
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.gui.screen() instanceof ChessScreen)) {
			ChessClient.msg(statusLine() + (mode == Mode.LOCAL ? "" : " (" + (eloDelta >= 0 ? "+" : "") + eloDelta + " Elo)"));
		}
	}

	public void note(String text) {
		notice = text;
		noticeUntil = System.currentTimeMillis() + 5000;
	}

	void sound(String id, float pitch) {
		if (ChessConfig.get().moveSounds) {
			try {
				Ver.ui(Ver.sfx(id), pitch, 0.6f);
			} catch (RuntimeException ignored) {
			}
		}
	}
}
