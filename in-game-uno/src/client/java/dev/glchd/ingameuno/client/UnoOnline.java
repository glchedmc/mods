package dev.glchd.ingameuno.client;

import dev.glchd.ingameuno.core.Card;
import dev.glchd.ingameuno.core.Card.Color;
import dev.glchd.ingameuno.core.GameProtocol;
import dev.glchd.ingameuno.core.UnoAi;
import dev.glchd.ingameuno.core.UnoCodec;
import dev.glchd.ingameuno.core.UnoGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 2-4 player Uno. The host (lobby host) runs the authoritative UnoGame and broadcasts:
 * st:<top>:<color>:<turn>:<dir>:<phase>:<pending>:<counts>:<winner>:<drawn>:<msg> and, privately, hd:<hand codes>
 * to each human seat. Clients send actions pl:<cardCode>:<color|->, dr (draw), ps (pass/keep), un (UNO!), and lv.
 * Empty seats are filled with AI when the host chose "Fill with AI"; players who leave are replaced by AI.
 */
public final class UnoOnline implements Online.Game {
	public static final UnoOnline INSTANCE = new UnoOnline();
	private static final Random RNG = new Random();

	public static boolean active;
	public static boolean host;
	public static String gameId = "";
	public static UnoGame game;
	public static final String[] seatName = new String[4];
	/** Remote human names per seat (null = AI or me or empty). */
	private static final String[] seatPlayer = new String[4];
	private static final boolean[] seatAi = new boolean[4];
	public static int mySeat;
	public static int revision;
	public static String status = "";
	private static long aiAt;
	private static int lastSentRevision = -1;
	private static final String[] lastHand = new String[4];
	private static String lastState = "";

	private UnoOnline() {
	}

	public boolean multi() { return true; }
	public String title() { return "In-Game Uno"; }
	public String cmd() { return "uno"; }

	public boolean inMatch() {
		return active && game != null && !game.isOver();
	}

	public Screen screen(@Nullable Screen parent) {
		return new UnoOnlineScreen(parent);
	}

	public void startMatch(String id, boolean isHost, List<String> members, String[] goArgs) {
		boolean fill = goArgs.length < 2 || !goArgs[1].equals("0");
		gameId = id;
		hostGone = false;
		host = isHost;
		active = true;
		String me = GameNet.me();
		List<String> order = new ArrayList<>(members);
		if (order.isEmpty()) order.add(me);
		int humans = Math.min(4, order.size());
		// seat layout: humans spread; with fill, AI takes the rest of 4 seats; without fill, 2 humans sit opposite-ish
		for (int i = 0; i < 4; i++) {
			seatName[i] = null;
			seatPlayer[i] = null;
			seatAi[i] = false;
			lastHand[i] = null;
		}
		int[] slots;
		if (fill || humans >= 4) {
			slots = new int[] {0, 1, 2, 3};
		} else if (humans == 3) {
			slots = new int[] {0, 1, 3};
		} else {
			slots = new int[] {0, 2};
		}
		boolean[] used = new boolean[4];
		mySeat = 0;
		for (int i = 0; i < humans; i++) {
			int s = slots[i];
			used[s] = true;
			seatName[s] = order.get(i);
			if (order.get(i).equalsIgnoreCase(me)) {
				mySeat = s;
			} else {
				seatPlayer[s] = order.get(i);
			}
		}
		String[] aiNames = {"Alex", "Steve", "Villager", "Witch"};
		int ai = 0;
		for (int s = 0; s < 4; s++) {
			if (!used[s]) {
				if (fill) {
					seatAi[s] = true;
					seatName[s] = aiNames[ai++];
				} else {
					seatName[s] = null;
				}
			}
		}
		if (isHost) {
			game = new UnoGame(new Random(), InGameUnoClient.config().rules());
			for (int s = 0; s < 4; s++) {
				game.setSeated(s, seatName[s] != null);
			}
			if (!game.seated(game.current())) {
				game.setCurrent(game.next(game.current()));
			}
			lastSentRevision = -1;
			lastState = "";
			aiAt = System.currentTimeMillis() + 1500;
		} else {
			game = new UnoGame(new Random(), InGameUnoClient.config().rules());
			for (int s = 0; s < 4; s++) {
				game.mutableHand(s).clear();
				game.setSeated(s, seatName[s] != null);
			}
		}
		status = "Online Uno: " + humans + " player" + (humans == 1 ? "" : "s") + (fill ? " + AI" : "");
		revision++;
	}

	public static String displayName(int seat) {
		String n = seatName[seat];
		if (n == null) return "";
		return seat == mySeat ? "You" : n;
	}

	public static boolean isAi(int seat) {
		return seatAi[seat];
	}

	// ------------------------------------------------------------------ host
	private static List<String> humans() {
		List<String> l = new ArrayList<>();
		for (int s = 0; s < 4; s++) {
			if (seatPlayer[s] != null) l.add(seatPlayer[s]);
		}
		return l;
	}

	private static int seatOf(String player) {
		for (int s = 0; s < 4; s++) {
			if (seatPlayer[s] != null && seatPlayer[s].equalsIgnoreCase(player)) return s;
		}
		return -1;
	}

	private static String sanitize(String s) {
		StringBuilder sb = new StringBuilder();
		for (char c : s.toCharArray()) {
			if (sb.length() >= 120) break;
			sb.append(Character.isLetterOrDigit(c) || c == ' ' ? (c == ' ' ? '_' : c) : c == '-' || c == '.' ? c : '_');
		}
		return sb.length() == 0 ? "-" : sb.toString();
	}

	private static void hostSync() {
		if (!host || game == null) return;
		if (game.revision == lastSentRevision) return;
		if (GameNet.queued() > 30) return; // try again next tick
		lastSentRevision = game.revision;
		String counts = "";
		for (int s = 0; s < 4; s++) {
			counts += game.seated(s) ? Math.min(9, game.handSize(s)) == game.handSize(s) ? String.valueOf(game.handSize(s)) : "9+" : "x";
		}
		counts = counts.replace("+", "");
		StringBuilder cb = new StringBuilder();
		for (int s = 0; s < 4; s++) {
			if (!game.seated(s)) cb.append('x');
			else cb.append((char) ('a' + Math.min(25, game.handSize(s))));
		}
		Card drawn = game.drawnCard();
		String st = String.join(":", UnoCodec.code(game.top()), UnoCodec.colorCode(game.activeColor()), String.valueOf(game.current()),
			game.direction() > 0 ? "1" : "0", String.valueOf(UnoCodec.phaseCode(game.phase())), String.valueOf(game.pendingDraw()),
			cb.toString(), String.valueOf(game.winner()), drawn == null ? "-" : UnoCodec.code(drawn), sanitize(game.message()), UnoCodec.kindCode(game.pendingKind()));
		for (int s = 0; s < 4; s++) {
			if (seatPlayer[s] != null) {
				String h = UnoCodec.hand(game.hand(s));
				if (!h.equals(lastHand[s])) {
					lastHand[s] = h;
					GameNet.send(seatPlayer[s], "hd", gameId, h);
				}
			}
		}
		if (!st.equals(lastState)) {
			lastState = st;
			String[] a = st.split(":");
			for (String n : humans()) {
				GameNet.send(n, "st", gameId, a);
			}
		}
		revision++;
	}

	private static void hostAction(int seat, String type, GameProtocol.Packet p) {
		if (game == null || game.isOver()) return;
		if (type.equals("un")) {
			game.callUno(seat);
			return;
		}
		if (game.current() != seat) return;
		switch (type) {
			case "pl" -> {
				Card want = UnoCodec.parse(p.arg(0));
				if (want == null) return;
				Color chosen = UnoCodec.parseColor(p.arg(1));
				List<Card> h = game.hand(seat);
				for (int i = 0; i < h.size(); i++) {
					if (UnoCodec.code(h.get(i)).equals(UnoCodec.code(want)) && game.canPlay(h.get(i))) {
						game.play(i, want.isWild() ? chosen : null);
						if (game.phase() == UnoGame.Phase.CHOOSE_COLOR && chosen != null) {
							game.chooseColor(chosen);
						}
						break;
					}
				}
			}
			case "dr" -> {
				if (game.phase() == UnoGame.Phase.PLAY) game.draw();
			}
			case "ps" -> game.pass();
			default -> { }
		}
	}

	// ------------------------------------------------------------------ local actions (screen)
	public static void play(int index, Color chosen) {
		if (game == null || game.isOver()) return;
		if (host) {
			if (game.current() != mySeat) return;
			List<Card> h = game.hand(mySeat);
			if (index < 0 || index >= h.size()) return;
			Card c = h.get(index);
			game.play(index, c.isWild() ? chosen : null);
			if (game.phase() == UnoGame.Phase.CHOOSE_COLOR && chosen != null) game.chooseColor(chosen);
		} else {
			List<Card> h = game.hand(mySeat);
			if (index < 0 || index >= h.size()) return;
			GameNet.send(hostName(), "pl", gameId, UnoCodec.code(h.get(index)), chosen == null ? "-" : UnoCodec.colorCode(chosen));
		}
		revision++;
	}

	private static String hostName() {
		return seatName[0] == null ? "" : seatName[0];
	}

	public static void draw() {
		if (game == null) return;
		if (host) {
			if (game.current() == mySeat && game.phase() == UnoGame.Phase.PLAY) game.draw();
		} else {
			GameNet.send(hostName(), "dr", gameId);
		}
	}

	public static void pass() {
		if (game == null) return;
		if (host) {
			if (game.current() == mySeat) game.pass();
		} else {
			GameNet.send(hostName(), "ps", gameId);
		}
	}

	public static void uno() {
		if (game == null) return;
		if (host) {
			game.callUno(mySeat);
		} else {
			GameNet.send(hostName(), "un", gameId);
		}
	}

	public static void leave() {
		if (active && game != null) {
			if (host) {
				for (String n : humans()) GameNet.send(n, "lv", gameId, "host");
			} else {
				GameNet.send(hostName(), "lv", gameId);
			}
		}
		active = false;
		game = null;
		revision++;
	}

	// ------------------------------------------------------------------ packets
	public void onPacket(GameProtocol.Packet p) {
		if (!active || game == null || !gameId.equals(p.game())) return;
		String from = p.from();
		switch (p.type()) {
			case "pl", "dr", "ps", "un" -> {
				if (!host) return;
				int s = seatOf(from);
				if (s >= 0) hostAction(s, p.type(), p);
			}
			case "hd" -> {
				if (host || !from.equalsIgnoreCase(hostName())) return;
				List<Card> h = UnoCodec.parseHand(p.arg(0));
				if (h != null) {
					game.mutableHand(mySeat).clear();
					game.mutableHand(mySeat).addAll(h);
					revision++;
				}
			}
			case "st" -> {
				if (host || !from.equalsIgnoreCase(hostName())) return;
				Card top = UnoCodec.parse(p.arg(0));
				Color col = UnoCodec.parseColor(p.arg(1));
				if (top == null || col == null) return;
				int cur = Math.max(0, Math.min(3, p.intArg(2, 0)));
				int dir = p.arg(3).equals("0") ? -1 : 1;
				UnoGame.Phase ph = UnoCodec.parsePhase(p.arg(4));
				int pending = Math.max(0, p.intArg(5, 0));
				String counts = p.arg(6);
				for (int s = 0; s < 4 && s < counts.length(); s++) {
					char c = counts.charAt(s);
					if (s == mySeat) continue;
					List<Card> h = game.mutableHand(s);
					h.clear();
					if (c == 'x') {
						game.setSeated(s, false);
						seatName[s] = seatName[s];
					} else {
						int n = Math.max(0, c - 'a');
						for (int i = 0; i < n; i++) h.add(Card.num(Color.RED, 0));
					}
				}
				int winner = p.intArg(7, -1);
				Card drawn = UnoCodec.parse(p.arg(8));
				game.applySnapshot(top, col, cur, dir, ph, pending, winner, drawn);
				game.setPendingKind(UnoCodec.parseKind(p.arg(10)));
				status = p.arg(9).replace('_', ' ');
				revision++;
			}
			case "lv" -> {
				if (host) {
					int s = seatOf(from);
					if (s >= 0) {
						seatPlayer[s] = null;
						seatAi[s] = true;
						seatName[s] = from + " (AI)";
						status = from + " left - AI takes over.";
						lastSentRevision = -1;
					}
				} else if (from.equalsIgnoreCase(hostName())) {
					status = "The host left the match.";
					hostGone = true;
				}
				revision++;
			}
			default -> { }
		}
	}

	public static boolean hostGone;

	public static boolean seated(int seat) {
		return seatName[seat] != null;
	}

	public void tick() {
		if (!active || game == null || !host || game.isOver()) {
			if (active && host) hostSync();
			return;
		}
		int cur = game.current();
		if (cur >= 0 && cur < 4 && seatAi[cur]) {
			long now = System.currentTimeMillis();
			if (now >= aiAt) {
				UnoAi.takeTurn(game, InGameUnoClient.config().difficulty(), RNG, true);
				aiAt = now + Math.max(600, InGameUnoClient.config().speed().delayMs);
			}
		} else {
			aiAt = System.currentTimeMillis() + Math.max(600, InGameUnoClient.config().speed().delayMs);
		}
		hostSync();
	}
}
