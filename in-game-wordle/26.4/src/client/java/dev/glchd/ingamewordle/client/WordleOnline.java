package dev.glchd.ingamewordle.client;

import dev.glchd.ingamewordle.core.GameProtocol;
import dev.glchd.ingamewordle.core.WordleRace;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online Race over the hidden /msg transport.
 * go carries the shared word index; pr:<row>:<colors> shares spoiler-free tile colours after each guess;
 * fn:<result> reports 1-6 (solved) or 7 (failed); lv leaves.
 */
public final class WordleOnline implements Online.Game, Online.Seeded {
	public static final WordleOnline INSTANCE = new WordleOnline();
	private static final Random RNG = new Random();
	public static @Nullable WordleRace race;
	public static int revision;

	private WordleOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "In-Game Wordle"; }
	public String cmd() { return "wordle"; }

	public boolean inMatch() {
		return race != null && !race.bothDone();
	}

	public Screen screen(@Nullable Screen parent) {
		return new WordleOnlineScreen(parent);
	}

	public String[] seedArgs() {
		int n = InGameWordleClient.wordLists().solutions().size();
		return new String[] {String.valueOf(RNG.nextInt(Math.max(1, n)))};
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		List<String> sols = InGameWordleClient.wordLists().solutions();
		int idx = goArgs.length > 0 ? parse(goArgs[0], -1) : -1;
		if (idx < 0 || idx >= sols.size()) {
			idx = WordleRace.wordIndexFor(gameId, sols.size());
		}
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		race = new WordleRace(opp, gameId, idx, sols.get(idx));
		revision++;
		Online.status = "Online Race vs " + opp + " - same secret word, go!";
	}

	private static int parse(String s, int def) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static boolean forRace(GameProtocol.Packet p) {
		return race != null && race.gameId.equals(p.game()) && race.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		if (!forRace(p)) {
			return;
		}
		switch (p.type()) {
			case "pr" -> race.opponentRow(p.intArg(0, -1), p.arg(1));
			case "fn" -> {
				int r = p.intArg(0, 0);
				if (r >= 1 && r <= 7) {
					race.opponentResult = r;
				}
			}
			case "lv" -> race.opponentLeft = true;
			default -> { }
		}
		revision++;
	}

	/** Called by the screen after each accepted guess. */
	public static void afterGuess() {
		WordleRace r = race;
		if (r == null) {
			return;
		}
		int row = r.mine.guesses().size() - 1;
		if (row >= 0) {
			GameNet.send(r.opponent, "pr", r.gameId, String.valueOf(row), WordleRace.encodeRow(r.mine.states().get(row)));
		}
		int res = r.computeMyResult();
		if (res > 0 && r.myResult == 0) {
			r.myResult = res;
			GameNet.send(r.opponent, "fn", r.gameId, String.valueOf(res));
		}
		revision++;
	}

	public static void leave() {
		WordleRace r = race;
		if (r != null && !r.bothDone()) {
			GameNet.send(r.opponent, "lv", r.gameId);
		}
		race = null;
		revision++;
	}

	public void tick() {
	}
}
