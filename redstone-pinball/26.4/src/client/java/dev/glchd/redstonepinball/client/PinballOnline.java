package dev.glchd.redstonepinball.client;

import dev.glchd.redstonepinball.core.GameProtocol;
import dev.glchd.redstonepinball.core.PinballMatch;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 Score Battle over the hidden /msg transport (~rpb1~).
 * go:<seed> carries the shared seed; pr:<score>:<ball>:<multiball> syncs the live score and ball;
 * fn:<score> reports the finished game; lv leaves. Rematches use a rematch challenge (ch:r).
 */
public final class PinballOnline implements Online.Game, Online.Seeded {
	public static final PinballOnline INSTANCE = new PinballOnline();
	private static final Random RNG = new Random();
	public static @Nullable PinballMatch match;
	public static int revision;

	private PinballOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "Redstone Pinball"; }
	public String cmd() { return "pinball"; }

	public boolean inMatch() {
		PinballMatch m = match;
		return m != null && !m.bothDone() && !m.oppLeft;
	}

	public Screen screen(@Nullable Screen parent) {
		return match != null ? new PinballScreen(parent, true) : new PinballOnlineScreen(parent);
	}

	public String[] seedArgs() {
		return new String[] {Long.toString(RNG.nextLong() & Long.MAX_VALUE)};
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		long seed = goArgs.length > 0 ? PinballMatch.parseSeed(goArgs[0]) : PinballMatch.parseSeed(String.valueOf(gameId.hashCode() & 0x7fffffff));
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		match = new PinballMatch(opp, gameId, seed);
		revision++;
		Online.status = "Online Score Battle vs " + opp + " - 3 balls each, highest score wins!";
	}

	private static boolean forMatch(GameProtocol.Packet p) {
		PinballMatch m = match;
		return m != null && m.gameId.equals(p.game()) && m.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		PinballMatch m = match;
		if (m == null || !forMatch(p)) return;
		switch (p.type()) {
			case "pr" -> m.opponentProgress(parseLong(p.arg(0)), p.intArg(1, 1), p.arg(2).equals("1"));
			case "fn" -> m.opponentFinished(parseLong(p.arg(0)));
			case "lv" -> m.oppLeft = true;
			default -> { }
		}
		revision++;
	}

	private static long parseLong(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Live score / ball sync (called by the screen, throttled). */
	public static void sendProgress() {
		PinballMatch m = match;
		if (m == null || m.meReported) return;
		GameNet.send(m.opponent, "pr", m.gameId, String.valueOf(m.mine.score), String.valueOf(Math.max(1, m.mine.ballNumber)), m.mine.isMultiball() ? "1" : "0");
		revision++;
	}

	/** Reports the finished game once. */
	public static void reportFinish() {
		PinballMatch m = match;
		if (m == null || m.meReported || !m.meDone()) return;
		m.meReported = true;
		GameNet.send(m.opponent, "fn", m.gameId, String.valueOf(m.mine.score));
		revision++;
	}

	public static void leave() {
		PinballMatch m = match;
		if (m != null && !m.meDone()) {
			GameNet.send(m.opponent, "lv", m.gameId);
		}
		match = null;
		revision++;
	}

	public void tick() {
	}
}
