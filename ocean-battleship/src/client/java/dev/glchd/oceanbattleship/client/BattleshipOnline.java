package dev.glchd.oceanbattleship.client;

import dev.glchd.oceanbattleship.core.GameProtocol;
import dev.glchd.oceanbattleship.core.OnlineMatch;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 over the hidden /msg transport. rd = ready, sh:x:y = shot, rs:<hit|miss|sunk>:<shipId>:<x>:<y>:<cells> =
 * defender's authoritative answer, rm = rematch request, ra = rematch accept, lv = leave. The host (queue offerer or
 * challenger) shoots first.
 */
public final class BattleshipOnline implements Online.Game {
	public static final BattleshipOnline INSTANCE = new BattleshipOnline();
	public static @Nullable OnlineMatch match;
	public static int revision;

	private BattleshipOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "Ocean Battleship"; }
	public String cmd() { return "battleship"; }

	public boolean inMatch() {
		return match != null && match.phase != OnlineMatch.Phase.OVER;
	}

	public Screen screen(@Nullable Screen parent) {
		return new BattleshipOnlineScreen(parent);
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		match = new OnlineMatch(opp, gameId, host);
		match.message = "Place your fleet privately, then press Ready.";
		revision++;
		Online.status = "Online match vs " + opp;
	}

	private static boolean forMatch(GameProtocol.Packet p) {
		return match != null && match.gameId.equals(p.game()) && match.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		if (p.type().equals("go") && match != null && match.opponent.equalsIgnoreCase(p.from()) && p.arg(0).equals("rematch")
			&& match.phase == OnlineMatch.Phase.OVER && match.rematchAskedByMe) {
			OnlineMatch old = match;
			match = new OnlineMatch(old.opponent, p.game(), old.host);
			match.message = "Rematch! Place your fleet, then press Ready.";
			revision++;
			return;
		}
		if (!forMatch(p)) {
			return;
		}
		OnlineMatch m = match;
		switch (p.type()) {
			case "rd" -> m.opponentReady();
			case "sh" -> {
				int x = p.intArg(0, -1), y = p.intArg(1, -1);
				OnlineMatch.Defense d = m.defend(x, y);
				if (d != null) {
					GameNet.send(m.opponent, "rs", m.gameId, d.result(), String.valueOf(d.shipId()), String.valueOf(x), String.valueOf(y), OnlineMatch.cellsArg(d.sunkCells()));
				}
			}
			case "rs" -> {
				if (m.answer(p.arg(0), p.intArg(1, -1), p.intArg(2, -1), p.intArg(3, -1))) {
					m.markSunkCells(OnlineMatch.parseCells(p.arg(4)));
				}
			}
			case "rm" -> m.rematchAskedByThem = true;
			case "lv" -> m.opponentLeft();
			default -> { }
		}
		revision++;
	}

	public static void ready() {
		OnlineMatch m = match;
		if (m != null && m.phase == OnlineMatch.Phase.PLACEMENT && m.mine.allPlaced()) {
			m.ready();
			GameNet.send(m.opponent, "rd", m.gameId);
			revision++;
		}
	}

	public static void fire(int cell) {
		OnlineMatch m = match;
		if (m != null && m.canFire(cell)) {
			m.fired(cell);
			GameNet.send(m.opponent, "sh", m.gameId, String.valueOf(dev.glchd.oceanbattleship.core.Board.col(cell)), String.valueOf(dev.glchd.oceanbattleship.core.Board.row(cell)));
			revision++;
		}
	}

	public static void rematch() {
		OnlineMatch m = match;
		if (m == null || m.phase != OnlineMatch.Phase.OVER || m.opponentLeft) {
			return;
		}
		if (m.rematchAskedByThem) {
			// both want it: start fresh with the same roles
			String id = dev.glchd.oceanbattleship.core.GameProtocol.newGameId(new java.util.Random());
			GameNet.send(m.opponent, "go", id, "rematch");
			boolean host = m.host;
			String opp = m.opponent;
			match = new OnlineMatch(opp, id, host);
			match.message = "Rematch! Place your fleet, then press Ready.";
		} else {
			m.rematchAskedByMe = true;
			GameNet.send(m.opponent, "rm", m.gameId);
			m.message = "Rematch requested. Waiting for " + m.opponent + "...";
		}
		revision++;
	}

	public static void leave() {
		OnlineMatch m = match;
		if (m != null && !m.opponentLeft) {
			GameNet.send(m.opponent, "lv", m.gameId);
		}
		match = null;
		revision++;
	}

	public void tick() {
	}
}
