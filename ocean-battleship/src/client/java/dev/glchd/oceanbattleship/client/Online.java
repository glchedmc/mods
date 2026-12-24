package dev.glchd.oceanbattleship.client;

import dev.glchd.oceanbattleship.core.GameProtocol;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.ChatFormatting;
import org.jspecify.annotations.Nullable;

/**
 * Matchmaking queue, challenges and online matches over the hidden /msg transport (same pattern as Minecraft Chess).
 *
 * Queue: Join Queue broadcasts qm to online players known to have the mod (pi/po discover them). A queued player that
 * hears qm answers qy; the alphabetically smaller of two queued players offers lk, the other accepts with ac and the
 * offerer confirms with go. MULTI mods (Uno) then sit in a lobby: the host beacons lb, other queued players join with
 * jn, and the host starts with go (AI may fill empty seats).
 * Challenge: ch -> ac -> go, or dc / cx.
 */
public final class Online {
	/** What each mod plugs in: its match state and screen. */
	public interface Game {
		boolean multi();
		String title();
		String cmd();
		/** Packets that belong to the running match. */
		void onPacket(GameProtocol.Packet p);
		void startMatch(String gameId, boolean host, List<String> members, String[] goArgs);
		void tick();
		boolean inMatch();
		Screen screen(@Nullable Screen parent);
	}

	public static final class Invite {
		public final String player;
		public final String game;
		public final boolean rematch;
		public final long at = System.currentTimeMillis();
		Invite(String player, String game, boolean rematch) {
			this.player = player;
			this.game = game;
			this.rematch = rematch;
		}
	}

	private static Game game;
	public static final List<Invite> incoming = new ArrayList<>();
	public static final List<Invite> outgoing = new ArrayList<>();
	public static @Nullable Invite joining;

	public static final Set<String> modUsers = new LinkedHashSet<>();
	private static final Map<String, Long> pingedAt = new HashMap<>();
	private static final Map<String, Long> qmSentAt = new HashMap<>();

	public static boolean queued;
	public static long queueSince;
	public static String queueId = "";
	/** Pairing in progress (lock sent or accepted, waiting for ac/go). */
	public static @Nullable String pairingWith;
	private static String pairingGame = "";
	private static boolean pairingOfferer;
	private static long pairingAt;

	/** Uno-style lobby. */
	public static boolean inLobby;
	public static boolean lobbyHost;
	public static String lobbyId = "";
	public static String lobbyHostName = "";
	public static final List<String> lobbyMembers = new ArrayList<>();
	private static long lastBeacon;
	private static final Map<String, Long> jnSent = new HashMap<>();
	private static final Map<String, Long> lobbySeen = new HashMap<>();

	public static String status = "";
	private static final Random RNG = new Random();
	private static final long INVITE_TTL = 90_000;
	private static long lastBroadcast;
	private static boolean wasOnline;

	private Online() {
	}

	public static void init(Game g) {
		game = g;
	}

	public static Game game() {
		return game;
	}

	private static String key(String s) {
		return s.toLowerCase(Locale.ROOT);
	}

	public static boolean knows(String n) {
		return modUsers.contains(key(n));
	}

	public static boolean busy() {
		return game != null && game.inMatch();
	}

	// ============================================================================================ actions
	public static void joinQueue() {
		if (!GameNet.online()) {
			status = "Join a multiplayer server to play online.";
			OceanBattleshipClient.msg(status);
			return;
		}
		if (busy()) {
			status = "Finish or leave your current match first.";
			return;
		}
		if (queued) {
			return;
		}
		leaveLobby(true);
		queued = true;
		queueSince = System.currentTimeMillis();
		queueId = GameProtocol.newGameId(RNG);
		pairingWith = null;
		qmSentAt.clear();
		status = "Searching Queue...";
		broadcastQueue(true);
	}

	public static void cancelQueue() {
		if (queued) {
			queued = false;
			for (String n : knownOnline()) {
				GameNet.send(n, "cx", queueId);
			}
		}
		if (pairingWith != null) {
			GameNet.send(pairingWith, "cx", pairingGame);
			pairingWith = null;
		}
		status = "Queue cancelled.";
	}

	private static List<String> knownOnline() {
		List<String> l = new ArrayList<>();
		for (String n : GameNet.onlineNames()) {
			if (knows(n)) {
				l.add(n);
			}
		}
		return l;
	}

	/** Pings unknown players (pi) and announces the queue (qm) to known mod users, at most one qm per player per 6 s. */
	private static void broadcastQueue(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && now - lastBroadcast < 5000) {
			return;
		}
		lastBroadcast = now;
		int sent = 0;
		for (String n : GameNet.onlineNames()) {
			if (sent >= 8) {
				break;
			}
			if (!knows(n)) {
				Long t = pingedAt.get(key(n));
				if (t == null || now - t > 60_000) {
					pingedAt.put(key(n), now);
					GameNet.send(n, "pi", "ping");
					sent++;
				}
				continue;
			}
			Long t = qmSentAt.get(key(n));
			if (queued && (force || t == null || now - t > 12_000)) {
				qmSentAt.put(key(n), now);
				GameNet.send(n, "qm", queueId);
				sent++;
			}
		}
	}

	public static void pingAll() {
		long now = System.currentTimeMillis();
		for (String n : GameNet.onlineNames()) {
			Long t = pingedAt.get(key(n));
			if (!knows(n) && (t == null || now - t > 30_000)) {
				pingedAt.put(key(n), now);
				GameNet.send(n, "pi", "ping");
			}
		}
	}

	public static boolean challenge(String player, boolean rematch) {
		if (!GameNet.online()) {
			status = "Join a multiplayer server to challenge players.";
			OceanBattleshipClient.msg(status);
			return false;
		}
		if (player == null || !GameNet.isOnline(player) || player.equalsIgnoreCase(GameNet.me())) {
			status = player + " is not online here.";
			OceanBattleshipClient.msg(status);
			return false;
		}
		if (busy() && !rematch) {
			status = "Finish or leave your current match first.";
			return false;
		}
		cancelQueue();
		outgoing.removeIf(i -> i.player.equalsIgnoreCase(player));
		Invite inv = new Invite(player, GameProtocol.newGameId(RNG), rematch);
		if (!GameNet.send(player, "ch", inv.game, rematch ? "r" : "n")) {
			return false;
		}
		outgoing.add(inv);
		status = "Challenge sent to " + player + ". Waiting for them to accept...";
		OceanBattleshipClient.msg("Challenge sent to " + player + " (they need " + game.title() + " too).");
		return true;
	}

	public static void cancelChallenge(Invite inv) {
		outgoing.remove(inv);
		GameNet.send(inv.player, "cx", inv.game);
		status = "Challenge cancelled.";
	}

	public static void accept(Invite inv) {
		incoming.remove(inv);
		if (joining != null) {
			return;
		}
		cancelQueue();
		leaveLobby(true);
		joining = inv;
		GameNet.send(inv.player, "ac", inv.game);
		status = "Accepted " + inv.player + "'s challenge, starting...";
	}

	public static void decline(Invite inv) {
		incoming.remove(inv);
		GameNet.send(inv.player, "dc", inv.game);
	}

	public static @Nullable Invite incomingFrom(String player) {
		for (Invite i : incoming) {
			if (i.player.equalsIgnoreCase(player)) {
				return i;
			}
		}
		return null;
	}

	public static void leaveLobby(boolean notify) {
		if (!inLobby) {
			return;
		}
		if (notify) {
			for (String m : lobbyMembers) {
				if (!m.equalsIgnoreCase(GameNet.me())) {
					GameNet.send(m, "lv", lobbyId);
				}
			}
		}
		inLobby = false;
		lobbyMembers.clear();
	}

	public static long queueSeconds() {
		return queued ? (System.currentTimeMillis() - queueSince) / 1000 : 0;
	}

	// ============================================================================================ tick
	public static void tick() {
		long now = System.currentTimeMillis();
		incoming.removeIf(i -> now - i.at > INVITE_TTL);
		outgoing.removeIf(i -> now - i.at > INVITE_TTL);
		if (joining != null && now - joining.at > INVITE_TTL) {
			joining = null;
		}
		boolean on = GameNet.online();
		if (!on) {
			if (wasOnline) {
				incoming.clear();
				outgoing.clear();
				joining = null;
				queued = false;
				pairingWith = null;
				inLobby = false;
				modUsers.clear();
			}
			wasmOnline(on);
			if (game != null) {
				game.tick();
			}
			return;
		}
		wasmOnline(on);
		if (pairingWith != null && now - pairingAt > 20_000) {
			pairingWith = null;
		}
		if (queued) {
			broadcastQueue(false);
		}
		if (inLobby && lobbyHost && now - lastBeacon > 6000) {
			lastBeacon = now;
			beacon();
		}
		if (inLobby && !lobbyHost && now - lobbySeen.getOrDefault("host", now) > 30_000) {
			inLobby = false;
			status = "The lobby host left.";
		}
		if (game != null) {
			game.tick();
		}
	}

	private static void wasmOnline(boolean on) {
		wasOnline = on;
	}

	private static void beacon() {
		String roster = String.join(".", lobbyMembers);
		for (String n : knownOnline()) {
			if (lobbyMembers.size() >= 4 && !contains(lobbyMembers, n)) {
				continue;
			}
			GameNet.send(n, "lb", lobbyId, roster);
		}
	}

	private static boolean contains(List<String> l, String n) {
		for (String s : l) {
			if (s.equalsIgnoreCase(n)) {
				return true;
			}
		}
		return false;
	}

	private static void sendRoster() {
		String roster = String.join(".", lobbyMembers);
		for (String m : lobbyMembers) {
			if (!m.equalsIgnoreCase(GameNet.me())) {
				GameNet.send(m, "lb", lobbyId, roster);
			}
		}
	}

	/** Host starts the Uno lobby (AI fills empty seats when fillAi). */
	public static void startLobby(boolean fillAi) {
		if (!inLobby || !lobbyHost) {
			return;
		}
		List<String> members = new ArrayList<>(lobbyMembers);
		String roster = String.join(".", members);
		for (String m : members) {
			if (!m.equalsIgnoreCase(GameNet.me())) {
				GameNet.send(m, "go", lobbyId, roster, fillAi ? "1" : "0");
			}
		}
		inLobby = false;
		queued = false;
		game.startMatch(lobbyId, true, members, new String[] {roster, fillAi ? "1" : "0"});
		openScreen();
	}

	// ============================================================================================ incoming
	static void receive(GameProtocol.Packet p) {
		String from = p.from();
		modUsers.add(key(from));
		String me = GameNet.me();
		switch (p.type()) {
			case "pi" -> GameNet.send(from, "po", p.game());
			case "po" -> {
				if (queued) {
					qmSentAt.put(key(from), System.currentTimeMillis());
					GameNet.send(from, "qm", queueId);
				}
			}
			case "qm" -> {
				if (busy()) {
					return;
				}
				if (inLobby) {
					if (lobbyHost && lobbyMembers.size() < 4) {
						GameNet.send(from, "lb", lobbyId, String.join(".", lobbyMembers));
					}
					return;
				}
				if (queued) {
					GameNet.send(from, "qy", queueId);
					heardQueued(from, p.game());
				}
			}
			case "qy" -> {
				if (queued && !busy()) {
					heardQueued(from, p.game());
				}
			}
			case "lk" -> {
				if (GameProtocol.acceptLock(queued && !busy() && !inLobby, pairingWith != null)) {
					pairingWith = from;
					pairingGame = p.game();
					pairingOfferer = false;
					pairingAt = System.currentTimeMillis();
					GameNet.send(from, "ac", p.game(), "q");
				} else {
					GameNet.send(from, "dc", p.game());
				}
			}
			case "ch" -> {
				boolean rematch = p.arg(0).equals("r");
				if (busy() && !rematch) {
					GameNet.send(from, "dc", p.game());
					return;
				}
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
				Invite inv = new Invite(from, p.game(), rematch);
				incoming.add(inv);
				announce(inv);
			}
			case "ac" -> {
				if (p.arg(0).equals("q")) {
					if (pairingWith != null && pairingOfferer && pairingWith.equalsIgnoreCase(from) && pairingGame.equals(p.game())) {
						pairingWith = null;
						paired(from, p.game(), true);
					}
					return;
				}
				Invite mine = null;
				for (Invite i : outgoing) {
					if (i.game.equals(p.game()) && i.player.equalsIgnoreCase(from)) {
						mine = i;
					}
				}
				if (mine == null) {
					GameNet.send(from, "cx", p.game());
					return;
				}
				outgoing.remove(mine);
				paired(from, p.game(), true);
			}
			case "go" -> {
				if (pairingWith != null && !pairingOfferer && pairingWith.equalsIgnoreCase(from) && pairingGame.equals(p.game())) {
					pairingWith = null;
					queued = false;
					if (game.multi()) {
						enterLobby(false, p.game(), from, List.of(from, me));
					} else {
						startTwo(from, p.game(), false, p);
					}
					return;
				}
				Invite j = joining;
				if (j != null && j.game.equals(p.game()) && j.player.equalsIgnoreCase(from)) {
					joining = null;
					if (game.multi()) {
						enterLobby(false, p.game(), from, List.of(from, me));
					} else {
						startTwo(from, p.game(), false, p);
					}
					return;
				}
				game.onPacket(p);
				if (game.multi() && inLobby && !lobbyHost && lobbyId.equals(p.game()) && lobbyHostName.equalsIgnoreCase(from)) {
					List<String> members = roster(p.arg(0));
					inLobby = false;
					queued = false;
					game.startMatch(p.game(), false, members, p.args().toArray(new String[0]));
					openScreen();
				}
			}
			case "lb" -> {
				List<String> roster = roster(p.arg(0));
				if (inLobby && !lobbyHost && lobbyId.equals(p.game()) && lobbyHostName.equalsIgnoreCase(from)) {
					lobbyMembers.clear();
					lobbyMembers.addAll(roster);
					lobbySeen.put("host", System.currentTimeMillis());
					return;
				}
				if (inLobby && !lobbyHost && lobbyId.equals(p.game()) && contains(roster, me)) {
					lobbyHostName = from;
					lobbyMembers.clear();
					lobbyMembers.addAll(roster);
					lobbySeen.put("host", System.currentTimeMillis());
					return;
				}
				if (!inLobby && queued && !busy() && game.multi() && roster.size() < 4) {
					if (contains(roster, me)) {
						enterLobby(false, p.game(), from, roster);
					} else {
						Long t = jnSent.get(key(from) + p.game());
						if (t == null || System.currentTimeMillis() - t > 8000) {
							jnSent.put(key(from) + p.game(), System.currentTimeMillis());
							GameNet.send(from, "jn", p.game());
						}
					}
				}
			}
			case "jn" -> {
				if (inLobby && lobbyHost && lobbyId.equals(p.game())) {
					if (lobbyMembers.size() < 4 && !contains(lobbyMembers, from)) {
						lobbyMembers.add(from);
						status = from + " joined the lobby.";
					}
					if (contains(lobbyMembers, from)) {
						sendRoster();
					}
				} else {
					GameNet.send(from, "cx", p.game());
				}
			}
			case "dc" -> {
				if (pairingWith != null && pairingWith.equalsIgnoreCase(from) && pairingGame.equals(p.game())) {
					pairingWith = null;
				}
				outgoing.removeIf(i -> {
					if (i.game.equals(p.game()) && i.player.equalsIgnoreCase(from)) {
						status = from + " declined your challenge.";
						OceanBattleshipClient.msg(status);
						return true;
					}
					return false;
				});
			}
			case "cx" -> {
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from) && i.game.equals(p.game()));
				if (joining != null && joining.player.equalsIgnoreCase(from) && joining.game.equals(p.game())) {
					joining = null;
					status = from + "'s challenge was cancelled.";
				}
				if (pairingWith != null && pairingWith.equalsIgnoreCase(from)) {
					pairingWith = null;
				}
				if (inLobby && !lobbyHost && lobbyHostName.equalsIgnoreCase(from) && lobbyId.equals(p.game())) {
					inLobby = false;
					status = "The lobby was closed.";
				}
			}
			case "lv" -> {
				if (inLobby && lobbyId.equals(p.game())) {
					if (lobbyHost) {
						lobbyMembers.removeIf(m -> m.equalsIgnoreCase(from));
						sendRoster();
					} else if (lobbyHostName.equalsIgnoreCase(from)) {
						inLobby = false;
						status = "The lobby host left.";
					} else {
						lobbyMembers.removeIf(m -> m.equalsIgnoreCase(from));
					}
					return;
				}
				game.onPacket(p);
			}
			default -> game.onPacket(p);
		}
	}

	private static List<String> roster(String s) {
		List<String> l = new ArrayList<>();
		for (String n : s.split("\\.")) {
			if (GameProtocol.NAME.matcher(n).matches() && l.size() < 4) {
				l.add(n);
			}
		}
		return l;
	}

	private static void heardQueued(String from, String theirQueue) {
		String me = GameNet.me();
		String act = GameProtocol.onQueueHeard(queued, pairingWith != null, me, from);
		if (act.equals("lk")) {
			pairingWith = from;
			pairingGame = queueId;
			pairingOfferer = true;
			pairingAt = System.currentTimeMillis();
			GameNet.send(from, "lk", queueId);
			status = "Found " + from + " in the queue, pairing...";
		}
	}

	/** The offerer/challenger side of a completed handshake. */
	private static void paired(String other, String id, boolean host) {
		queued = false;
		incoming.removeIf(i -> i.player.equalsIgnoreCase(other));
		if (game.multi()) {
			GameNet.send(other, "go", id);
			enterLobby(true, id, GameNet.me(), List.of(GameNet.me(), other));
		} else {
			String[] extra = game instanceof Seeded s ? s.seedArgs() : new String[0];
			GameNet.send(other, "go", id, extra);
			game.startMatch(id, true, List.of(GameNet.me(), other), extra);
			openScreen();
		}
	}

	/** Mods whose host picks shared start data (Wordle's secret word index, Battleship's first turn). */
	public interface Seeded {
		String[] seedArgs();
	}

	private static void startTwo(String other, String id, boolean host, GameProtocol.Packet p) {
		queued = false;
		game.startMatch(id, host, List.of(other, GameNet.me()), p.args().toArray(new String[0]));
		openScreen();
	}

	private static void enterLobby(boolean host, String id, String hostName, List<String> members) {
		inLobby = true;
		lobbyHost = host;
		lobbyId = id;
		lobbyHostName = hostName;
		lobbyMembers.clear();
		lobbyMembers.addAll(members);
		lobbySeen.put("host", System.currentTimeMillis());
		lastBeacon = 0;
		queued = false;
		status = host ? "Lobby open - waiting for players (up to 4), then press Start." : "In " + hostName + "'s lobby - waiting for the host to start.";
		openScreen();
	}

	public static void openScreen() {
		Minecraft mc = Minecraft.getInstance();
		Screen open = mc.gui.screen();
		if (open instanceof BattleshipOnlineScreen os) {
			os.refresh();
		} else if (open == null || open instanceof net.minecraft.client.gui.screens.ChatScreen || isOwnScreen(open)) {
			mc.gui.setScreen(game.screen(null));
		} else {
			OceanBattleshipClient.msg("Your online " + game.title() + " match is ready - type /" + game.cmd() + " online.");
		}
	}

	private static boolean isOwnScreen(Screen s) {
		return s != null && s.getClass().getName().startsWith("dev.glchd.oceanbattleship.client.");
	}

	private static void announce(Invite inv) {
		Minecraft mc = Minecraft.getInstance();
		String what = inv.rematch ? "wants a rematch" : "challenges you to " + game.title();
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(inv.player + " " + what), Component.literal("Open /" + game.cmd() + " online to answer"));
		} catch (RuntimeException ignored) {
		}
		if (mc.player != null) {
			Component accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/" + game.cmd() + " accept " + inv.player)));
			Component decline = Component.literal("[Decline]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true).withClickEvent(new ClickEvent.RunCommand("/" + game.cmd() + " decline " + inv.player)));
			mc.player.sendSystemMessage(Component.literal("[" + game.title() + "] " + inv.player + " " + what + " ").append(accept).append(" ").append(decline));
		}
	}
}
