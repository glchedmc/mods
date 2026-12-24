package dev.glchd.iceboatracing.client;

import dev.glchd.iceboatracing.core.GameProtocol;
import dev.glchd.iceboatracing.core.RaceNet;
import dev.glchd.iceboatracing.core.Track;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 races over the hidden /msg transport.
 * go:<track> starts both players on the same track with the same 3-2-1-GO countdown; rdy = loaded and counting down;
 * pos:x:y:ang:lap:vx:vy:flags = throttled telemetry; fin:<ms> = official finish time; rm = rematch; lv = leave.
 * The host (queue offerer or challenger) picks the track.
 */
public final class RaceOnline implements Online.Game, Online.Seeded {
	public static final RaceOnline INSTANCE = new RaceOnline();

	public static final class Match {
		public final String opponent;
		public final String gameId;
		public final boolean host;
		public int track;
		public final long startedAt = System.currentTimeMillis();
		public boolean opponentReady;
		public boolean iFinished;
		public boolean opponentFinished;
		public double myTime = -1;
		public double opponentTime = -1;
		public boolean opponentLeft;
		public boolean rematchAskedByMe;
		public boolean rematchAskedByThem;
		public final RaceNet.RemoteBoat remote = new RaceNet.RemoteBoat();
		public long lastPosSent;
		public int revision;
		public boolean resultRecorded;

		Match(String opponent, String gameId, boolean host, int track) {
			this.opponent = opponent;
			this.gameId = gameId;
			this.host = host;
			this.track = track;
		}

		public boolean over() {
			return opponentLeft || (iFinished && opponentFinished);
		}
	}

	public static @Nullable Match match;
	public static int lobbyTrack = 0;
	private static final Random RNG = new Random();

	private RaceOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "Ice Boat Racing"; }
	public String cmd() { return "boatrace"; }

	public String[] seedArgs() {
		return new String[]{Integer.toString(Math.floorMod(lobbyTrack, Track.COUNT))};
	}

	public boolean inMatch() {
		return match != null && !match.over();
	}

	public Screen screen(@Nullable Screen parent) {
		return new RaceScreen(parent, true);
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		int track = lobbyTrack;
		if (goArgs != null && goArgs.length > 0) {
			try {
				track = Math.floorMod(Integer.parseInt(goArgs[0]), Track.COUNT);
			} catch (NumberFormatException ignored) {
			}
		}
		match = new Match(opp, gameId, host, track);
		Online.status = "Online race vs " + opp + " on " + Track.NAMES[track];
	}

	private static boolean forMatch(GameProtocol.Packet p) {
		return match != null && match.gameId.equals(p.game()) && match.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		if (p.type().equals("go") && match != null && match.opponent.equalsIgnoreCase(p.from()) && p.arg(0).equals("rematch")
			&& (match.over() || match.iFinished) && match.rematchAskedByMe) {
			int t = match.track;
			try {
				t = Math.floorMod(Integer.parseInt(p.arg(1)), Track.COUNT);
			} catch (NumberFormatException ignored) {
			}
			match = new Match(match.opponent, p.game(), match.host, t);
			RaceScreen.onOnlineMatchChanged();
			return;
		}
		if (!forMatch(p)) {
			return;
		}
		Match m = match;
		switch (p.type()) {
			case "rdy" -> m.opponentReady = true;
			case "pos" -> {
				double[] v = RaceNet.decodePos(p.args());
				if (v != null) {
					m.remote.update(v, System.currentTimeMillis());
				}
			}
			case "fin" -> {
				double t = RaceNet.decodeTime(p.arg(0));
				if (t >= 0) {
					m.opponentFinished = true;
					m.opponentTime = t;
				}
			}
			case "rm" -> m.rematchAskedByThem = true;
			case "lv" -> m.opponentLeft = true;
			default -> { }
		}
		m.revision++;
	}

	public static void sendReady() {
		Match m = match;
		if (m != null) {
			GameNet.send(m.opponent, "rdy", m.gameId);
		}
	}

	public static void sendPos(double x, double y, double heading, int lap, double vx, double vy, int flags) {
		Match m = match;
		if (m == null || m.opponentLeft) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - m.lastPosSent < 1100 || GameNet.queued() > 3) {
			return;
		}
		m.lastPosSent = now;
		GameNet.send(m.opponent, "pos", m.gameId, RaceNet.encodePos(x, y, heading, lap, vx, vy, flags));
	}

	public static void sendFinish(double seconds) {
		Match m = match;
		if (m == null || m.iFinished) {
			return;
		}
		m.iFinished = true;
		m.myTime = seconds;
		GameNet.send(m.opponent, "fin", m.gameId, RaceNet.encodeTime(seconds));
		recordResult();
	}

	public static void recordResult() {
		Match m = match;
		if (m == null || m.resultRecorded || !(m.iFinished && m.opponentFinished)) {
			return;
		}
		m.resultRecorded = true;
		if (m.myTime <= m.opponentTime) {
			IceBoatRacingClient.config().onlineWins++;
		} else {
			IceBoatRacingClient.config().onlineLosses++;
		}
		IceBoatRacingClient.saveConfig();
	}

	public static void rematch() {
		Match m = match;
		if (m == null || m.opponentLeft || !m.iFinished) {
			return;
		}
		if (m.rematchAskedByThem) {
			String id = GameProtocol.newGameId(RNG);
			int t = Math.floorMod(m.track + 1, Track.COUNT);
			GameNet.send(m.opponent, "go", id, "rematch", Integer.toString(t));
			match = new Match(m.opponent, id, m.host, t);
			RaceScreen.onOnlineMatchChanged();
		} else {
			m.rematchAskedByMe = true;
			GameNet.send(m.opponent, "rm", m.gameId);
		}
	}

	public static void leave() {
		Match m = match;
		if (m != null) {
			GameNet.send(m.opponent, "lv", m.gameId);
		}
		match = null;
	}

	public void tick() {
		recordResult();
	}
}
