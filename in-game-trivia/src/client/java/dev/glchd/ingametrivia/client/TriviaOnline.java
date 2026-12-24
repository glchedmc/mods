package dev.glchd.ingametrivia.client;

import dev.glchd.ingametrivia.core.GameProtocol;
import dev.glchd.ingametrivia.core.TriviaMatch;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 Trivia Battle over the hidden /msg transport (~itr1~).
 * go:<seed>:<timer> carries the shared question seed and timer; an:<q>:<correct>:<score> reports each answer;
 * fn:<score> reports the final score; lv leaves.
 */
public final class TriviaOnline implements Online.Game, Online.Seeded {
	public static final TriviaOnline INSTANCE = new TriviaOnline();
	private static final Random RNG = new Random();
	public static @Nullable TriviaMatch match;
	public static int revision;
	/** Shared timer chosen by the host. */
	public static int matchTimer = 15;

	private TriviaOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "In-Game Trivia"; }
	public String cmd() { return "trivia"; }

	public boolean inMatch() {
		TriviaMatch m = match;
		return m != null && !m.bothDone() && !m.oppLeft;
	}

	public Screen screen(@Nullable Screen parent) {
		return new TriviaOnlineScreen(parent);
	}

	public String[] seedArgs() {
		return new String[] {Long.toString(RNG.nextLong() & Long.MAX_VALUE), Integer.toString(InGameTriviaClient.config().timerSeconds)};
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		long seed = goArgs.length > 0 ? TriviaMatch.parseSeed(goArgs[0]) : gameId.hashCode();
		int timer = InGameTriviaClient.config().timerSeconds;
		if (goArgs.length > 1) {
			try { timer = Integer.parseInt(goArgs[1]); } catch (NumberFormatException ignored) { }
		}
		if (timer < 5 || timer > 60) timer = 15;
		matchTimer = timer;
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		match = new TriviaMatch(opp, gameId, seed, timer);
		revision++;
		Online.status = "Online Battle vs " + opp + " - same 10 questions, go!";
	}

	private static boolean forMatch(GameProtocol.Packet p) {
		TriviaMatch m = match;
		return m != null && m.gameId.equals(p.game()) && m.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		TriviaMatch m = match;
		if (m == null || !forMatch(p)) return;
		switch (p.type()) {
			case "pr" -> m.opponentAnswered(p.intArg(0, -1), p.arg(1).equals("1"), p.intArg(2, 0));
			case "fn" -> m.opponentFinished(p.intArg(0, 0));
			case "lv" -> m.oppLeft = true;
			default -> { }
		}
		revision++;
	}

	/** Called by the screen after each answered question. */
	public static void afterAnswer() {
		TriviaMatch m = match;
		if (m == null) return;
		int q = m.mine.index();
		GameNet.send(m.opponent, "pr", m.gameId, String.valueOf(q), m.mine.lastCorrect() ? "1" : "0", String.valueOf(m.mine.score()));
		revision++;
	}

	public static void afterFinish() {
		TriviaMatch m = match;
		if (m == null) return;
		GameNet.send(m.opponent, "fn", m.gameId, String.valueOf(m.mine.score()));
		revision++;
	}

	public static void leave() {
		TriviaMatch m = match;
		if (m != null && !m.meDone()) GameNet.send(m.opponent, "lv", m.gameId);
		match = null;
		revision++;
	}

	public void tick() {
	}
}
