package dev.glchd.reciperush.client;

import dev.glchd.reciperush.core.GameProtocol;
import dev.glchd.reciperush.core.RrRace;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 Race over the hidden /msg transport (~crr1~).
 * go:<seed> carries the shared race seed; pr:<solved> shares live progress; fn:<solved>:<elapsedMs> reports the finish;
 * lv leaves.
 */
public final class RecipeRushOnline implements Online.Game, Online.Seeded {
	public static final RecipeRushOnline INSTANCE = new RecipeRushOnline();
	private static final Random RNG = new Random();
	public static @Nullable RrRace race;
	public static int revision;

	private RecipeRushOnline() {
	}

	public boolean multi() { return false; }
	public String title() { return "Crafting Recipe Rush"; }
	public String cmd() { return "reciperush"; }

	public boolean inMatch() {
		return race != null && !race.bothDone();
	}

	public Screen screen(@Nullable Screen parent) {
		return new RecipeRushScreen(parent, true);
	}

	public String[] seedArgs() {
		return new String[] {Long.toString(RNG.nextLong() & Long.MAX_VALUE)};
	}

	public void startMatch(String gameId, boolean host, List<String> members, String[] goArgs) {
		long seed = RrRace.seedFrom(gameId, goArgs.length > 0 ? goArgs[0] : "");
		String opp = members.get(0).equalsIgnoreCase(GameNet.me()) ? members.get(1) : members.get(0);
		race = new RrRace(opp, gameId, seed, RecipeRushClient.config().distractors, System.currentTimeMillis());
		revision++;
		Online.status = "Online Race vs " + opp + " - same recipes, first to 10!";
	}

	private static boolean forRace(GameProtocol.Packet p) {
		return race != null && race.gameId.equals(p.game()) && race.opponent.equalsIgnoreCase(p.from());
	}

	public void onPacket(GameProtocol.Packet p) {
		if (!forRace(p)) {
			return;
		}
		switch (p.type()) {
			case "pr" -> race.opponentProgress(p.intArg(0, -1));
			case "fn" -> race.opponentFinished(p.intArg(0, 0), p.intArg(1, 90_000));
			case "lv" -> race.opponentLeft = true;
			default -> { }
		}
		revision++;
	}

	/** Called by the screen after each solve. */
	public static void afterSolve() {
		RrRace r = race;
		if (r == null) {
			return;
		}
		GameNet.send(r.opponent, "pr", r.gameId, String.valueOf(r.mine.solved));
		reportIfDone();
		revision++;
	}

	public static void reportIfDone() {
		RrRace r = race;
		if (r != null && r.myDone() && !r.reported) {
			r.reported = true;
			long e = r.mine.finishElapsed();
			GameNet.send(r.opponent, "fn", r.gameId, String.valueOf(r.mine.solved), String.valueOf(e < 0 ? 90_000 : e));
			revision++;
		}
	}

	public static void leave() {
		RrRace r = race;
		if (r != null && !r.bothDone()) {
			GameNet.send(r.opponent, "lv", r.gameId);
		}
		race = null;
		revision++;
	}

	/** Ends the race early when the opponent already reached 10 first. */
	public static void tickRace(long now) {
		RrRace r = race;
		if (r == null) {
			return;
		}
		r.mine.tick(now);
		if (!r.mine.over && r.opponentDone && r.opponentSolved >= 10) {
			r.mine.finish(now);
		}
		if (!r.mine.over && r.opponentLeft) {
			r.mine.finish(now);
		}
		reportIfDone();
		if (r.bothDone() && !r.recorded) {
			r.recorded = true;
			var c = RecipeRushClient.config();
			int w = r.winner();
			if (w == RrRace.ME) c.onlineWins++;
			else if (w == RrRace.OPPONENT) c.onlineLosses++;
			else if (w == RrRace.DRAW) c.onlineDraws++;
			RecipeRushClient.saveConfig();
			revision++;
		}
	}

	public void tick() {
		tickRace(System.currentTimeMillis());
	}
}
