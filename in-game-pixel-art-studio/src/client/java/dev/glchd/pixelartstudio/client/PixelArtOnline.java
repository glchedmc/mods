package dev.glchd.pixelartstudio.client;

import dev.glchd.pixelartstudio.core.GameProtocol;
import dev.glchd.pixelartstudio.core.PictionaryMatch;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online Pictionary over the hidden /msg transport (~pas1~).
 * go:<seed> starts a match with shared prompts. The drawer streams dr:<round>:<seq>:<ops> stroke packets and the
 * guesser answers with gs:<round>:<guess>. A correct guess is confirmed by ok:<round>:<points>. nx:<round>:<elapsed>
 * moves both sides on after the reveal. lv leaves.
 *
 * Because /msg traffic is throttled (~1 per second), drawer ops are batched and only sent when the queue allows.
 */
public final class PixelArtOnline implements Online.Game, Online.Seeded {
	public static final PixelArtOnline INSTANCE = new PixelArtOnline();
	private static final Random RNG = new Random();
	public static @Nullable PictionaryMatch match;
	public static int revision;
	/** Drawer ops not yet sent. */
	private static final List<String> pending = new ArrayList<>();
	private static int seq;
	private static final ArrayDeque<String> inbox = new ArrayDeque<>();
	/** Set when a correct guess happens, for sounds. */
	public static int correctEvents;
	public static int wrongEvents;

	private PixelArtOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "In-Game Pixel Art Studio Pictionary"; }
	public String cmd() { return "pixelart"; }

	public boolean inMatch() {
		PictionaryMatch m = match;
		return m != null && !m.finished() && !m.oppLeft;
	}

	public Screen screen(@Nullable Screen parent) {
		return new PixelArtOnlineScreen(parent);
	}

	public String[] seedArgs() {
		return new String[] {Long.toString(RNG.nextLong() & Long.MAX_VALUE)};
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		long seed = goArgs.length > 0 ? PictionaryMatch.parseSeed(goArgs[0]) : gameId.hashCode();
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		match = new PictionaryMatch(opp, gameId, seed, host, System.currentTimeMillis());
		pending.clear();
		seq = 0;
		revision++;
		Online.status = "Pictionary vs " + opp + "!";
	}

	private static boolean forMatch(GameProtocol.Packet p) {
		PictionaryMatch m = match;
		return m != null && m.gameId.equals(p.game()) && m.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		PictionaryMatch m = match;
		if (m == null || !forMatch(p)) return;
		switch (p.type()) {
			case "dr" -> {
				if (!m.iDraw() && p.intArg(0, -1) == m.round) {
					int s = p.intArg(1, -1);
					if (s > m.appliedSeq()) {
						StringBuilder ops = new StringBuilder(p.arg(2));
						for (int i = 3; i < p.args().size(); i++) ops.append(':').append(p.arg(i));
						m.applyOps(ops.toString());
						m.setAppliedSeq(s);
					}
				}
			}
			case "gs" -> {
				if (m.iDraw() && p.intArg(0, -1) == m.round) {
					String guess = PictionaryMatch.decodeGuess(p.arg(1));
					m.opponentGuessLog(guess);
					wrongEvents++;
				}
			}
			case "ok" -> {
				if (p.intArg(0, -1) == m.round) {
					m.opponentGuessed(p.intArg(1, 0));
					correctEvents++;
				}
			}
			case "nx" -> {
				int r = p.intArg(0, -1);
				if (r == m.round && !m.finished()) {
					flushNow();
					m.nextRound(System.currentTimeMillis());
					pending.clear();
				}
			}
			case "lv" -> m.oppLeft = true;
			default -> { }
		}
		revision++;
	}

	/** Drawer: queue an op for streaming. */
	public static void queueOp(String op) {
		PictionaryMatch m = match;
		if (m == null || !m.iDraw() || m.roundOver) return;
		pending.add(op);
	}

	public static void queueOps(List<String> ops) {
		for (String o : ops) queueOp(o);
	}

	/** Sends as many pending ops as fit in one packet (~190 chars). */
	static void flushNow() {
		PictionaryMatch m = match;
		if (m == null || pending.isEmpty()) return;
		StringBuilder sb = new StringBuilder();
		int used = 0;
		while (used < pending.size()) {
			String op = pending.get(used);
			if (sb.length() + op.length() + 1 > 190) break;
			if (sb.length() > 0) sb.append(',');
			sb.append(op);
			used++;
		}
		if (used == 0) { pending.remove(0); return; }
		if (GameNet.send(m.opponent, "dr", m.gameId, String.valueOf(m.round), String.valueOf(++seq), sb.toString())) {
			pending.subList(0, used).clear();
		}
	}

	public static int pendingCount() { return pending.size(); }

	/** Guesser sends a guess; correct guesses report points. */
	public static PictionaryMatch.Guess guess(String text) {
		PictionaryMatch m = match;
		if (m == null) return PictionaryMatch.Guess.WRONG;
		PictionaryMatch.Guess v = m.submitGuess(text, System.currentTimeMillis());
		String enc = PictionaryMatch.encodeGuess(text);
		if (v == PictionaryMatch.Guess.CORRECT) {
			int pts = PictionaryMatch.guessPoints(System.currentTimeMillis() - m.roundStart);
			if (!enc.isEmpty()) GameNet.send(m.opponent, "gs", m.gameId, String.valueOf(m.round), enc);
			GameNet.send(m.opponent, "ok", m.gameId, String.valueOf(m.round), String.valueOf(pts));
			correctEvents++;
		} else if (!enc.isEmpty()) {
			GameNet.send(m.opponent, "gs", m.gameId, String.valueOf(m.round), enc);
		}
		revision++;
		return v;
	}

	/** Either side advances after the reveal. */
	public static void next() {
		PictionaryMatch m = match;
		if (m == null || m.finished() || !m.roundOver) return;
		flushNow();
		GameNet.send(m.opponent, "nx", m.gameId, String.valueOf(m.round));
		m.nextRound(System.currentTimeMillis());
		pending.clear();
		revision++;
	}

	public static void leave() {
		PictionaryMatch m = match;
		if (m != null && !m.finished()) GameNet.send(m.opponent, "lv", m.gameId);
		match = null;
		pending.clear();
		revision++;
	}

	public void tick() {
		PictionaryMatch m = match;
		if (m == null) return;
		m.tick(System.currentTimeMillis());
		if (!pending.isEmpty() && GameNet.queued() == 0) flushNow();
	}
}
