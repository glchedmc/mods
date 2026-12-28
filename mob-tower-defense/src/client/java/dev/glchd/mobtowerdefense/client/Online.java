package dev.glchd.mobtowerdefense.client;

import dev.glchd.mobtowerdefense.core.MtdConfig;
import dev.glchd.mobtowerdefense.core.MtdProtocol;
import dev.glchd.mobtowerdefense.core.QueueLogic;
import dev.glchd.mobtowerdefense.core.RushKind;
import dev.glchd.mobtowerdefense.core.TdGame;
import dev.glchd.mobtowerdefense.core.TdMap;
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
 * Online Versus: matchmaking queue, challenges and live match sync over hidden /msg packets.
 * Queue: joining announces qm to everyone online and repeats it every few seconds; players already queued answer with
 * their own qm. The first two queued players (by join time) pair up; the earlier one hosts and sends ch, the other
 * auto-accepts, and the host confirms with go carrying the shared map and wave seed.
 * Challenge: ch -> ac -> go. During a match: st (status), sd (rush mobs), lv (leave). pi/po discover mod users.
 */
public final class Online {
	public static final class Invite {
		public final String player;
		public final String game;
		public final int map;
		public final boolean queue;
		public final long at = System.currentTimeMillis();

		Invite(String player, String game, int map, boolean queue) {
			this.player = player;
			this.game = game;
			this.map = map;
			this.queue = queue;
		}
	}

	/** Live view of the opponent during a versus match. */
	public static final class Opponent {
		public final String name;
		public final String game;
		public final TdMap map;
		public final long seed;
		public int wave;
		public int lives = TdGame.START_LIVES;
		public int score;
		/** 0 playing, 1 lost (defeated), 2 left. */
		public int state;
		public long lastSeen = System.currentTimeMillis();
		public int rushesReceived;
		public @Nullable RushKind lastRush;

		Opponent(String name, String game, TdMap map, long seed) {
			this.name = name;
			this.game = game;
			this.map = map;
			this.seed = seed;
		}
	}

	public static final List<Invite> incoming = new ArrayList<>();
	public static final List<Invite> outgoing = new ArrayList<>();
	public static @Nullable Invite joining;
	public static @Nullable Opponent match;

	// queue state
	public static boolean queued;
	public static long queuedAt;
	public static int queueMap;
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
		return MobTowerDefenseClient.config().knows(name) || (t != null && System.currentTimeMillis() - t < 600_000);
	}

	// ============================================================================================ queue
	public static boolean joinQueue(int map) {
		if (!MtdNet.online()) {
			MobTowerDefenseClient.msg("Join a multiplayer server to use the matchmaking queue.");
			return false;
		}
		if (busy()) {
			MobTowerDefenseClient.msg("Finish your current versus match first.");
			return false;
		}
		queued = true;
		queuedAt = System.currentTimeMillis();
		queueMap = Math.max(0, Math.min(TdMap.values().length - 1, map));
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
		for (String n : MtdNet.onlineNames()) {
			if (hasMod(n)) {
				MtdNet.send(n, "qx", "queue");
			}
		}
		QUEUE_SEEN.clear();
		queuePartner = null;
	}

	private static void announceQueue() {
		lastAnnounce = System.currentTimeMillis();
		// Only announce to players already known to have the mod (never whisper strangers).
		for (String n : MtdNet.onlineNames()) {
			if (hasMod(n)) {
				MtdNet.send(n, "qm", "queue", String.valueOf(queueMap), String.valueOf(queuedAt));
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
		all.add(new QueueLogic.Entry(MtdNet.me(), queuedAt));
		String partner = QueueLogic.partnerFor(MtdNet.me(), all);
		if (partner == null) {
			return;
		}
		if (QueueLogic.isHost(MtdNet.me(), all)) {
			String game = MtdProtocol.newGameId(RNG);
			queuePartner = partner;
			queuePartnerAt = System.currentTimeMillis();
			Invite inv = new Invite(partner, game, queueMap, true);
			outgoing.add(inv);
			MtdNet.send(partner, "ch", game, String.valueOf(queueMap), "q");
		}
	}

	// ============================================================================================ challenges
	public static boolean challenge(String player, int map) {
		if (!MtdNet.online()) {
			MobTowerDefenseClient.msg("Join a multiplayer server to challenge players.");
			return false;
		}
		if (busy()) {
			return false;
		}
		outgoing.removeIf(i -> i.player.equalsIgnoreCase(player));
		Invite inv = new Invite(player, MtdProtocol.newGameId(RNG), map, false);
		if (!MtdNet.send(player, "ch", inv.game, String.valueOf(map), "c")) {
			return false;
		}
		outgoing.add(inv);
		return true;
	}

	public static void cancel(Invite inv) {
		outgoing.remove(inv);
		MtdNet.send(inv.player, "cx", inv.game);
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
		MtdNet.send(inv.player, "ac", inv.game);
	}

	public static void decline(Invite inv) {
		incoming.remove(inv);
		MtdNet.send(inv.player, "dc", inv.game);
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
		if (MtdNet.send(player, "pi", "ping")) {
			PINGED.put(player.toLowerCase(Locale.ROOT), System.currentTimeMillis());
		}
	}

	// ============================================================================================ match
	public static void sendStatus(TdGame g, int state) {
		Opponent m = match;
		if (m == null) {
			return;
		}
		MtdNet.send(m.name, "st", m.game, String.valueOf(g.wave), String.valueOf(g.lives), String.valueOf(g.score), String.valueOf(state));
	}

	public static boolean sendRush(RushKind r, TdGame g) {
		Opponent m = match;
		if (m == null || m.state != 0) {
			return false;
		}
		if (!g.payRush(r)) {
			return false;
		}
		if (!MtdNet.send(m.name, "sd", m.game, String.valueOf(r.ordinal()))) {
			g.emeralds += r.cost;
			return false;
		}
		return true;
	}

	public static void leaveMatch() {
		Opponent m = match;
		if (m != null) {
			MtdNet.send(m.name, "lv", m.game);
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
		if (!MtdNet.online()) {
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
	static void receive(MtdProtocol.Packet p) {
		String from = p.from();
		MtdConfig cfg = MobTowerDefenseClient.config();
		if (!cfg.enabled) {
			return;
		}
		cfg.markKnown(from);
		HAS_MOD.put(from.toLowerCase(Locale.ROOT), System.currentTimeMillis());
		Opponent m = match;
		boolean inThisGame = m != null && m.name.equalsIgnoreCase(from) && m.game.equals(p.game());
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
					// tell the newcomer we are queued too
					MtdNet.send(from, "qm", "queue", String.valueOf(queueMap), String.valueOf(queuedAt));
				}
				tryPair();
			}
			case "qx" -> {
				String key = from.toLowerCase(Locale.ROOT);
				QUEUE_SEEN.remove(key);
				QUEUE_HEARD.remove(key);
			}
			case "ch" -> {
				int map = Math.max(0, Math.min(TdMap.values().length - 1, p.intArg(0, 0)));
				boolean queue = p.arg(1).equals("q");
				if (busy()) {
					MtdNet.send(from, "dc", p.game());
					return;
				}
				if (queue && queued) {
					// accept queue pairings automatically
					incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
					Invite inv = new Invite(from, p.game(), map, true);
					incoming.add(inv);
					accept(inv);
					return;
				}
				if (!cfg.allowChallenges || (queue && !queued)) {
					MtdNet.send(from, "dc", p.game());
					return;
				}
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
				Invite inv = new Invite(from, p.game(), map, queue);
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
					MtdNet.send(from, "cx", p.game());
					return;
				}
				outgoing.remove(mine);
				long seed = RNG.nextLong();
				MtdNet.send(from, "go", p.game(), String.valueOf(mine.map), MtdProtocol.seedArg(seed));
				startMatch(from, p.game(), TdMap.byOrdinal(mine.map), seed);
			}
			case "go" -> {
				Invite j = joining;
				if (j != null && j.game.equals(p.game()) && j.player.equalsIgnoreCase(from)) {
					joining = null;
					TdMap map = TdMap.byOrdinal(p.intArg(0, j.map));
					long seed = MtdProtocol.parseSeed(p.arg(1), 1L);
					startMatch(from, p.game(), map, seed);
				}
			}
			case "dc" -> {
				outgoing.removeIf(i -> i.game.equals(p.game()) && i.player.equalsIgnoreCase(from) && !i.queue);
				if (queuePartner != null && queuePartner.equalsIgnoreCase(from)) {
					queuePartner = null;
				}
				for (Invite i : outgoing) {
					if (i.game.equals(p.game()) && !i.queue) {
						MobTowerDefenseClient.msg(from + " declined your challenge.");
					}
				}
				outgoing.removeIf(i -> i.game.equals(p.game()));
			}
			case "cx" -> {
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from) && i.game.equals(p.game()));
				if (joining != null && joining.player.equalsIgnoreCase(from) && joining.game.equals(p.game())) {
					joining = null;
				}
			}
			case "st" -> {
				if (inThisGame) {
					m.wave = Math.max(0, p.intArg(0, m.wave));
					m.lives = Math.max(0, p.intArg(1, m.lives));
					m.score = Math.max(0, p.intArg(2, m.score));
					m.state = Math.max(0, Math.min(2, p.intArg(3, 0)));
					m.lastSeen = System.currentTimeMillis();
				}
			}
			case "sd" -> {
				if (inThisGame) {
					RushKind r = RushKind.byOrdinal(p.intArg(0, 0));
					m.rushesReceived++;
					m.lastRush = r;
					TdGame g = MobTowerDefenseClient.versusGame();
					if (g != null && !g.over()) {
						g.receiveRush(r);
					}
					MobTowerDefenseClient.msg(from + " sent a " + r.label + " onto your path!");
					m.lastSeen = System.currentTimeMillis();
				}
			}
			case "lv" -> {
				if (inThisGame) {
					m.state = 2;
					m.lastSeen = System.currentTimeMillis();
				}
			}
			default -> {
			}
		}
	}

	private static void startMatch(String opponent, String game, TdMap map, long seed) {
		incoming.removeIf(i -> i.player.equalsIgnoreCase(opponent));
		queued = false;
		queuePartner = null;
		QUEUE_SEEN.clear();
		match = new Opponent(opponent, game, map, seed);
		MobTowerDefenseClient.startVersus(match);
		Minecraft mc = Minecraft.getInstance();
		Screen open = mc.gui.screen();
		if (!(open instanceof MobTdScreen)) {
			if (open == null || open instanceof SettingsScreen || open instanceof net.minecraft.client.gui.screens.ChatScreen) {
				mc.gui.setScreen(new MobTdScreen(null, false));
			} else {
				MobTowerDefenseClient.msg("Your versus match vs " + opponent + " started - type /mobtd to play.");
			}
		}
	}

	private static void announce(Invite inv) {
		Minecraft mc = Minecraft.getInstance();
		String detail = "Versus on " + TdMap.byOrdinal(inv.map).label;
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(inv.player + " challenges you to Mob Tower Defense"), Component.literal(detail));
		} catch (RuntimeException ignored) {
		}
		if (mc.player != null) {
			Component accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/mobtd accept " + inv.player)));
			Component decline = Component.literal("[Decline]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true).withClickEvent(new ClickEvent.RunCommand("/mobtd decline " + inv.player)));
			mc.player.sendSystemMessage(Component.literal("[Mob Tower Defense] " + inv.player + " challenges you (" + detail + ") ").append(accept).append(" ").append(decline));
		}
	}
}
