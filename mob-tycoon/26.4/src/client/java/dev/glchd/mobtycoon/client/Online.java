package dev.glchd.mobtycoon.client;

import dev.glchd.mobtycoon.core.QueueLogic;
import dev.glchd.mobtycoon.core.Sprint;
import dev.glchd.mobtycoon.core.TycoonConfig;
import dev.glchd.mobtycoon.core.TycoonProtocol;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jspecify.annotations.Nullable;

/**
 * Online 1v1 Tycoon Sprint: matchmaking queue, challenges, live status and rematches over hidden /msg packets.
 * Queue: joining announces qm to everyone online and repeats it every few seconds; players already queued answer with
 * their own qm. The first two queued players (by join time) pair up; the earlier one hosts and sends ch, the other
 * auto-accepts, and the host confirms with go carrying the shared bonus-event seed.
 * Challenge: ch -> ac -> go. During a sprint: st (net worth, emeralds/sec, time left, state). rm asks for a rematch
 * (both sides must ask), lv leaves. pi/po discover mod users.
 */
public final class Online {
	public static final class Invite {
		public final String player;
		public final String game;
		public final boolean queue;
		public final long at = System.currentTimeMillis();

		Invite(String player, String game, boolean queue) {
			this.player = player;
			this.game = game;
			this.queue = queue;
		}
	}

	/** Live view of the opponent and the sprint state. */
	public static final class Match {
		public final String name;
		public final String game;
		public final long seed;
		public final Sprint sprint;
		public double oppWorth;
		public double oppEps;
		public int oppLeft = (int) Sprint.DURATION;
		/** 0 playing, 1 finished, 2 left. */
		public int oppState;
		public long lastSeen = System.currentTimeMillis();
		public boolean iAskedRematch;
		public boolean theyAskedRematch;
		public boolean resultRecorded;

		Match(String name, String game, long seed) {
			this.name = name;
			this.game = game;
			this.seed = seed;
			this.sprint = new Sprint(seed);
		}

		public boolean over() {
			return sprint.finished || oppState == 2;
		}
	}

	public static final List<Invite> incoming = new ArrayList<>();
	public static final List<Invite> outgoing = new ArrayList<>();
	public static @Nullable Invite joining;
	public static @Nullable Match match;

	// queue state
	public static boolean queued;
	public static long queuedAt;
	private static final Map<String, QueueLogic.Entry> QUEUE_SEEN = new LinkedHashMap<>();
	private static final Map<String, Long> QUEUE_HEARD = new HashMap<>();
	private static long lastAnnounce;
	private static @Nullable String queuePartner;
	private static long queuePartnerAt;

	// presence
	public static final Map<String, Long> HAS_MOD = new HashMap<>();
	public static final Map<String, Long> PINGED = new HashMap<>();

	private static final Random RNG = new Random();
	private static final long INVITE_TTL = 90_000;
	private static final long QUEUE_ENTRY_TTL = 14_000;
	private static final long ANNOUNCE_EVERY = 5_000;

	private Online() {
	}

	public static boolean busy() {
		return match != null;
	}

	public static boolean hasMod(String name) {
		Long t = HAS_MOD.get(name.toLowerCase(Locale.ROOT));
		return MobTycoonClient.config().knows(name) || (t != null && System.currentTimeMillis() - t < 600_000);
	}

	// ============================================================================================ queue
	public static boolean joinQueue() {
		if (!TycoonNet.online()) {
			MobTycoonClient.msg("Join a multiplayer server to use the matchmaking queue.");
			return false;
		}
		if (busy()) {
			MobTycoonClient.msg("Finish your current sprint first.");
			return false;
		}
		queued = true;
		queuedAt = System.currentTimeMillis();
		QUEUE_SEEN.clear();
		QUEUE_HEARD.clear();
		queuePartner = null;
		lastAnnounce = 0;
		announceQueue();
		return true;
	}

	public static void leaveQueue() {
		if (!queued) {
			return;
		}
		queued = false;
		// Only tell players already known to have the mod (never whisper strangers).
		for (String n : TycoonNet.onlineNames()) {
			if (hasMod(n)) {
				TycoonNet.send(n, "qx", "queue");
			}
		}
		QUEUE_SEEN.clear();
		queuePartner = null;
	}

	private static void announceQueue() {
		lastAnnounce = System.currentTimeMillis();
		// Only announce to players already known to have the mod (never whisper strangers).
		for (String n : TycoonNet.onlineNames()) {
			if (hasMod(n)) {
				TycoonNet.send(n, "qm", "queue", "0", String.valueOf(queuedAt));
			}
		}
	}

	public static int queueSeconds() {
		return queued ? (int) ((System.currentTimeMillis() - queuedAt) / 1000) : 0;
	}

	public static int queuedPlayersSeen() {
		return QUEUE_SEEN.size();
	}

	private static void tryPair() {
		if (!queued || queuePartner != null) {
			return;
		}
		List<QueueLogic.Entry> all = new ArrayList<>(QUEUE_SEEN.values());
		all.add(new QueueLogic.Entry(TycoonNet.me(), queuedAt));
		String partner = QueueLogic.partnerFor(TycoonNet.me(), all);
		if (partner == null) {
			return;
		}
		if (QueueLogic.isHost(TycoonNet.me(), all)) {
			String game = TycoonProtocol.newGameId(RNG);
			queuePartner = partner;
			queuePartnerAt = System.currentTimeMillis();
			outgoing.add(new Invite(partner, game, true));
			TycoonNet.send(partner, "ch", game, "0", "q");
		}
	}

	// ============================================================================================ challenges
	public static boolean challenge(String player) {
		if (!TycoonNet.online()) {
			MobTycoonClient.msg("Join a multiplayer server to challenge players.");
			return false;
		}
		if (busy() || !TycoonProtocol.NAME.matcher(player).matches() || player.equalsIgnoreCase(TycoonNet.me())) {
			return false;
		}
		outgoing.removeIf(i -> i.player.equalsIgnoreCase(player));
		Invite inv = new Invite(player, TycoonProtocol.newGameId(RNG), false);
		if (!TycoonNet.send(player, "ch", inv.game, "0", "c")) {
			return false;
		}
		outgoing.add(inv);
		return true;
	}

	public static void cancel(Invite inv) {
		outgoing.remove(inv);
		TycoonNet.send(inv.player, "cx", inv.game);
		if (inv.queue) {
			queuePartner = null;
		}
	}

	public static void accept(Invite inv) {
		incoming.remove(inv);
		if (joining != null || busy()) {
			return;
		}
		leaveQueue();
		joining = inv;
		TycoonNet.send(inv.player, "ac", inv.game);
	}

	public static void decline(Invite inv) {
		incoming.remove(inv);
		TycoonNet.send(inv.player, "dc", inv.game);
	}

	public static @Nullable Invite incomingFrom(String player) {
		for (Invite i : incoming) {
			if (i.player.equalsIgnoreCase(player)) {
				return i;
			}
		}
		return null;
	}

	public static void ping(String player) {
		if (TycoonNet.send(player, "pi", "ping")) {
			PINGED.put(player.toLowerCase(Locale.ROOT), System.currentTimeMillis());
		}
	}

	// ============================================================================================ match
	public static void sendStatus(int state) {
		Match m = match;
		if (m == null) {
			return;
		}
		Sprint s = m.sprint;
		TycoonNet.send(m.name, "st", m.game, TycoonProtocol.numArg(s.netWorth()), TycoonProtocol.numArg(s.run.eps()),
			String.valueOf((int) Math.ceil(s.remaining())), String.valueOf(state));
	}

	/** Asks the opponent for a rematch; when both asked, the alphabetically first name hosts a new sprint. */
	public static void requestRematch() {
		Match m = match;
		if (m == null || m.iAskedRematch) {
			return;
		}
		m.iAskedRematch = true;
		TycoonNet.send(m.name, "rm", m.game);
		checkRematch();
	}

	private static void checkRematch() {
		Match m = match;
		if (m == null || !m.iAskedRematch || !m.theyAskedRematch) {
			return;
		}
		if (TycoonNet.me().compareToIgnoreCase(m.name) <= 0) {
			long seed = RNG.nextLong();
			String game = TycoonProtocol.newGameId(RNG);
			TycoonNet.send(m.name, "go", game, "0", TycoonProtocol.seedArg(seed));
			startMatch(m.name, game, seed);
		}
	}

	public static void leaveMatch() {
		Match m = match;
		if (m != null) {
			TycoonNet.send(m.name, "lv", m.game);
			match = null;
		}
	}

	public static void endMatch() {
		match = null;
	}

	// ============================================================================================ tick
	public static void tick() {
		long now = System.currentTimeMillis();
		incoming.removeIf(i -> now - i.at > INVITE_TTL);
		outgoing.removeIf(i -> now - i.at > INVITE_TTL);
		if (joining != null && now - joining.at > INVITE_TTL) {
			joining = null;
		}
		if (!TycoonNet.online()) {
			incoming.clear();
			outgoing.clear();
			joining = null;
			queued = false;
			QUEUE_SEEN.clear();
			return;
		}
		if (queued) {
			if (busy()) {
				queued = false;
			} else {
				if (now - lastAnnounce > ANNOUNCE_EVERY) {
					announceQueue();
				}
				Iterator<Map.Entry<String, Long>> it = QUEUE_HEARD.entrySet().iterator();
				while (it.hasNext()) {
					Map.Entry<String, Long> e = it.next();
					if (now - e.getValue() > QUEUE_ENTRY_TTL) {
						QUEUE_SEEN.remove(e.getKey());
						it.remove();
					}
				}
				if (queuePartner != null && now - queuePartnerAt > 20_000) {
					queuePartner = null;
				}
				tryPair();
			}
		}
		// No automatic discovery pings: the mod never whispers anyone unless the player
		// explicitly challenges someone, answers a challenge, or plays an active match.
	}

	// ============================================================================================ incoming
	static void receive(TycoonProtocol.Packet p) {
		String from = p.from();
		TycoonConfig cfg = MobTycoonClient.config();
		if (!cfg.enabled) {
			return;
		}
		cfg.markKnown(from);
		HAS_MOD.put(from.toLowerCase(Locale.ROOT), System.currentTimeMillis());
		Match m = match;
		boolean fromOpponent = m != null && m.name.equalsIgnoreCase(from);
		boolean inThisGame = fromOpponent && m.game.equals(p.game());
		switch (p.type()) {
			case "pi" -> {
				// Discovery pings are no longer answered (no automatic outgoing whispers).
			}
			case "po" -> PINGED.remove(from.toLowerCase(Locale.ROOT));
			case "qm" -> {
				if (!queued || busy()) {
					return;
				}
				String key = from.toLowerCase(Locale.ROOT);
				long theirJoin = p.longArg(1, System.currentTimeMillis());
				boolean isNew = !QUEUE_SEEN.containsKey(key);
				QUEUE_SEEN.put(key, new QueueLogic.Entry(from, theirJoin));
				QUEUE_HEARD.put(key, System.currentTimeMillis());
				if (isNew) {
					TycoonNet.send(from, "qm", "queue", "0", String.valueOf(queuedAt));
				}
				tryPair();
			}
			case "qx" -> {
				String key = from.toLowerCase(Locale.ROOT);
				QUEUE_SEEN.remove(key);
				QUEUE_HEARD.remove(key);
			}
			case "ch" -> {
				boolean queue = p.arg(1).equals("q");
				if (busy()) {
					TycoonNet.send(from, "dc", p.game());
					return;
				}
				if (queue && queued) {
					incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
					Invite inv = new Invite(from, p.game(), true);
					incoming.add(inv);
					accept(inv);
					return;
				}
				if (!cfg.allowChallenges || (queue && !queued)) {
					TycoonNet.send(from, "dc", p.game());
					return;
				}
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
				Invite inv = new Invite(from, p.game(), queue);
				incoming.add(inv);
				announce(inv);
			}
			case "ac" -> {
				Invite mine = null;
				for (Invite i : outgoing) {
					if (i.game.equals(p.game()) && i.player.equalsIgnoreCase(from)) {
						mine = i;
					}
				}
				if (mine == null || busy()) {
					TycoonNet.send(from, "cx", p.game());
					return;
				}
				outgoing.remove(mine);
				long seed = RNG.nextLong();
				TycoonNet.send(from, "go", p.game(), "0", TycoonProtocol.seedArg(seed));
				startMatch(from, p.game(), seed);
			}
			case "go" -> {
				Invite j = joining;
				if (j != null && j.game.equals(p.game()) && j.player.equalsIgnoreCase(from)) {
					joining = null;
					startMatch(from, p.game(), TycoonProtocol.parseSeed(p.arg(1), 1L));
				} else if (fromOpponent && m.iAskedRematch && m.theyAskedRematch && !m.game.equals(p.game())
					&& TycoonNet.me().compareToIgnoreCase(m.name) > 0) {
					// rematch start from the hosting opponent
					startMatch(from, p.game(), TycoonProtocol.parseSeed(p.arg(1), 1L));
				}
			}
			case "dc" -> {
				boolean notify = false;
				for (Invite i : outgoing) {
					if (i.game.equals(p.game()) && i.player.equalsIgnoreCase(from) && !i.queue) {
						notify = true;
					}
				}
				outgoing.removeIf(i -> i.game.equals(p.game()));
				if (queuePartner != null && queuePartner.equalsIgnoreCase(from)) {
					queuePartner = null;
				}
				if (notify) {
					MobTycoonClient.msg(from + " declined your challenge.");
				}
			}
			case "cx" -> {
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from) && i.game.equals(p.game()));
				if (joining != null && joining.player.equalsIgnoreCase(from) && joining.game.equals(p.game())) {
					joining = null;
				}
			}
			case "st" -> {
				if (inThisGame) {
					m.oppWorth = TycoonProtocol.parseNum(p.arg(0), m.oppWorth);
					m.oppEps = TycoonProtocol.parseNum(p.arg(1), m.oppEps);
					m.oppLeft = Math.max(0, Math.min((int) Sprint.DURATION, p.intArg(2, m.oppLeft)));
					int st = Math.max(0, Math.min(2, p.intArg(3, 0)));
					if (m.oppState != 2) {
						m.oppState = st;
					}
					m.lastSeen = System.currentTimeMillis();
				}
			}
			case "rm" -> {
				if (inThisGame) {
					if (!m.theyAskedRematch) {
						MobTycoonClient.msg(from + " wants a rematch!");
					}
					m.theyAskedRematch = true;
					m.lastSeen = System.currentTimeMillis();
					checkRematch();
				}
			}
			case "lv" -> {
				if (inThisGame) {
					m.oppState = 2;
					m.lastSeen = System.currentTimeMillis();
				}
			}
			default -> {
			}
		}
	}

	private static void startMatch(String opponent, String game, long seed) {
		incoming.removeIf(i -> i.player.equalsIgnoreCase(opponent));
		outgoing.clear();
		queued = false;
		queuePartner = null;
		QUEUE_SEEN.clear();
		match = new Match(opponent, game, seed);
		Minecraft mc = Minecraft.getInstance();
		Screen open = mc.gui.screen();
		if (!(open instanceof MobTycoonScreen)) {
			if (open == null || open instanceof SettingsScreen || open instanceof net.minecraft.client.gui.screens.ChatScreen) {
				mc.gui.setScreen(new MobTycoonScreen(null, 2));
			} else {
				MobTycoonClient.msg("Your Tycoon Sprint vs " + opponent + " started - type /tycoon to play.");
			}
		}
	}

	private static void announce(Invite inv) {
		Minecraft mc = Minecraft.getInstance();
		String detail = "3-minute Tycoon Sprint";
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(inv.player + " challenges you to Mob Tycoon"), Component.literal(detail));
		} catch (RuntimeException ignored) {
		}
		if (mc.player != null) {
			Component accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/tycoon accept " + inv.player)));
			Component decline = Component.literal("[Decline]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true).withClickEvent(new ClickEvent.RunCommand("/tycoon decline " + inv.player)));
			mc.player.sendSystemMessage(Component.literal("[Mob Tycoon] " + inv.player + " challenges you (" + detail + ") ").append(accept).append(" ").append(decline));
		}
	}
}
