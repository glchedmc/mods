package dev.glchd.mobguesswho.client;

import dev.glchd.mobguesswho.core.GuessGame;
import dev.glchd.mobguesswho.core.GwProtocol;
import dev.glchd.mobguesswho.core.Mobs;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.jspecify.annotations.Nullable;

/**
 * Online multiplayer over hidden /msg packets.
 * Challenge handshake: ch -> ac -> go. Queue: players in the queue broadcast qm (~every 6 s) and qx when leaving;
 * everyone applies the same pairing rule (the two alphabetically first queued names pair, the first one hosts and
 * sends ch with the queue flag, which the partner auto-accepts). pi/po discover who has the mod.
 * Match: both commit their secret (cm, a hash), take turns with qa/an, finish with gs/gr, rematch rm, leave lv.
 */
public final class Online {
	public static final class Invite {
		public final String player;
		public final String game;
		public final boolean queue;
		public final boolean rematch;
		public final long at = System.currentTimeMillis();

		Invite(String player, String game, boolean queue, boolean rematch) {
			this.player = player;
			this.game = game;
			this.queue = queue;
			this.rematch = rematch;
		}
	}

	public static final List<Invite> incoming = new ArrayList<>();
	public static final List<Invite> outgoing = new ArrayList<>();
	/** An invite we accepted and are waiting for the go confirmation on. */
	public static @Nullable Invite joining;
	/** First turn of the game we accepted (told in go). */
	private static boolean joiningFirst;
	public static final Set<String> pinged = new LinkedHashSet<>();
	private static final Random RNG = new Random();
	private static final long INVITE_TTL = 90_000;

	// queue
	public static boolean searching;
	public static long searchStart;
	public static String queueId = "";
	/** Other players known to be in the queue -> last qm time. */
	public static final Map<String, Long> queuedPeers = new LinkedHashMap<>();
	private static long lastQm;
	private static long lastPing;
	private static final Set<String> pingedAll = new LinkedHashSet<>();

	private Online() {
	}

	public static boolean busy() {
		GuessGame g = MobGuessWhoClient.onlineGame();
		return g != null && !g.over;
	}

	// ============================================================================================ queue
	public static boolean joinQueue() {
		if (!GwNet.online()) {
			MobGuessWhoClient.msg("Join a multiplayer server to use the matchmaking queue (vs AI works anywhere: /guesswho).");
			return false;
		}
		if (busy()) {
			MobGuessWhoClient.msg("Finish or leave your current online match first.");
			return false;
		}
		if (searching) {
			return true;
		}
		searching = true;
		searchStart = System.currentTimeMillis();
		queueId = "q" + GwProtocol.newId(RNG).substring(0, 5);
		lastQm = 0;
		lastPing = 0;
		pingedAll.clear();
		queuedPeers.clear();
		return true;
	}

	public static void leaveQueue() {
		if (!searching) {
			return;
		}
		searching = false;
		for (String n : new ArrayList<>(queuedPeers.keySet())) {
			GwNet.send(n, "qx", queueId);
		}
		for (String n : GwNet.onlineNames()) {
			if (MobGuessWhoClient.config().knows(n) && !queuedPeers.containsKey(n)) {
				GwNet.send(n, "qx", queueId);
			}
		}
		queuedPeers.clear();
	}

	public static int searchSeconds() {
		return searching ? (int) ((System.currentTimeMillis() - searchStart) / 1000) : 0;
	}

	public static List<String> queuedNames() {
		return new ArrayList<>(queuedPeers.keySet());
	}

	private static void queueTick(long now) {
		if (!searching) {
			return;
		}
		if (busy()) {
			searching = false;
			queuedPeers.clear();
			return;
		}
		queuedPeers.values().removeIf(t -> now - t > 20_000);
		// discover mod users: ping each online player once, and re-ping unknown ones every 15 s
		if (now - lastPing > 15_000) {
			lastPing = now;
			int sent = 0;
			for (String n : GwNet.onlineNames()) {
				if (sent >= 12) {
					break;
				}
				if (!MobGuessWhoClient.config().knows(n) || !pingedAll.contains(n.toLowerCase(Locale.ROOT))) {
					GwNet.send(n, "pi", "ping");
					pingedAll.add(n.toLowerCase(Locale.ROOT));
					sent++;
				}
			}
		}
		if (now - lastQm > 6_000) {
			lastQm = now;
			int sent = 0;
			Set<String> targets = new LinkedHashSet<>(queuedPeers.keySet());
			for (String n : GwNet.onlineNames()) {
				if (MobGuessWhoClient.config().knows(n)) {
					targets.add(n);
				}
			}
			for (String n : targets) {
				if (sent++ >= 12) {
					break;
				}
				GwNet.send(n, "qm", queueId);
			}
		}
		tryPair();
	}

	private static void tryPair() {
		if (!searching || joining != null || !outgoing.isEmpty()) {
			return;
		}
		String me = GwNet.me();
		String partner = GwProtocol.queuePartner(me, queuedPeers.keySet());
		if (partner == null || !GwProtocol.isQueueHost(me, partner)) {
			return;
		}
		Invite inv = new Invite(partner, "q" + GwProtocol.newId(RNG).substring(0, 5), true, false);
		if (GwNet.send(partner, "ch", inv.game, "q")) {
			outgoing.add(inv);
		}
	}

	// ============================================================================================ challenges
	public static boolean challenge(String player, boolean rematch) {
		if (!GwNet.online()) {
			MobGuessWhoClient.msg("Join a multiplayer server to challenge players.");
			return false;
		}
		if (busy() && !rematch) {
			MobGuessWhoClient.msg("Finish or leave your current online match first.");
			return false;
		}
		outgoing.removeIf(i -> i.player.equalsIgnoreCase(player));
		Invite inv = new Invite(player, GwProtocol.newId(RNG), false, rematch);
		if (!GwNet.send(player, "ch", inv.game, rematch ? "r" : "n")) {
			return false;
		}
		outgoing.add(inv);
		return true;
	}

	public static void cancel(Invite inv) {
		outgoing.remove(inv);
		GwNet.send(inv.player, "cx", inv.game);
	}

	public static void accept(Invite inv) {
		incoming.remove(inv);
		if (joining != null) {
			return;
		}
		joining = inv;
		GwNet.send(inv.player, "ac", inv.game);
	}

	public static void decline(Invite inv) {
		incoming.remove(inv);
		GwNet.send(inv.player, "dc", inv.game);
	}

	public static @Nullable Invite incomingFrom(String player) {
		for (Invite i : incoming) {
			if (i.player.equalsIgnoreCase(player)) {
				return i;
			}
		}
		return null;
	}

	public static @Nullable Invite outgoingTo(String player) {
		for (Invite i : outgoing) {
			if (i.player.equalsIgnoreCase(player)) {
				return i;
			}
		}
		return null;
	}

	public static void ping(String player) {
		if (GwNet.send(player, "pi", "ping")) {
			pinged.add(player.toLowerCase(Locale.ROOT));
		}
	}

	public static void tick() {
		long now = System.currentTimeMillis();
		incoming.removeIf(i -> now - i.at > INVITE_TTL);
		outgoing.removeIf(i -> now - i.at > 30_000 && i.queue || now - i.at > INVITE_TTL);
		if (joining != null && now - joining.at > INVITE_TTL) {
			joining = null;
		}
		if (!GwNet.online()) {
			incoming.clear();
			outgoing.clear();
			joining = null;
			searching = false;
			queuedPeers.clear();
			return;
		}
		queueTick(now);
		GuessGame g = MobGuessWhoClient.onlineGame();
		if (g != null && !g.over && !GwNet.isOnline(g.opponent)) {
			g.opponentLeft();
			MobGuessWhoClient.recordIfFinished(g);
		}
	}

	// ============================================================================================ incoming
	static void receive(GwProtocol.Packet p) {
		String from = p.from();
		var cfg = MobGuessWhoClient.config();
		if (!cfg.enabled) {
			return;
		}
		cfg.markKnown(from);
		GuessGame g = MobGuessWhoClient.onlineGame();
		boolean inThisGame = g != null && g.opponent.equalsIgnoreCase(from) && g.gameId.equals(p.game());
		switch (p.type()) {
			case "pi" -> GwNet.send(from, "po", p.game());
			case "po" -> {
				if (pinged.remove(from.toLowerCase(Locale.ROOT))) {
					MobGuessWhoClient.msg(from + " has Mob Guess Who - challenge them in the Online tab!");
				}
			}
			case "qm" -> {
				if (searching && !busy()) {
					queuedPeers.put(from, System.currentTimeMillis());
					tryPair();
				}
			}
			case "qx" -> queuedPeers.keySet().removeIf(n -> n.equalsIgnoreCase(from));
			case "ch" -> {
				boolean queue = p.arg(0).equals("q");
				boolean rematch = p.arg(0).equals("r");
				if (queue) {
					if (searching && !busy() && joining == null) {
						queuedPeers.put(from, System.currentTimeMillis());
						Invite inv = new Invite(from, p.game(), true, false);
						incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
						accept(inv);
					} else {
						GwNet.send(from, "dc", p.game());
					}
					return;
				}
				if (rematch && g != null && g.over && g.opponent.equalsIgnoreCase(from)) {
					g.rematchAskedByThem = true;
					if (g.rematchAskedByMe) {
						// both want a rematch: accept straight away
						Invite inv = new Invite(from, p.game(), false, true);
						accept(inv);
					} else {
						incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
						Invite inv = new Invite(from, p.game(), false, true);
						incoming.add(inv);
						announce(inv);
					}
					return;
				}
				if (busy() || !cfg.allowChallenges) {
					GwNet.send(from, "dc", p.game());
					return;
				}
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
				Invite inv = new Invite(from, p.game(), false, false);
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
				if (mine == null || busy() && !mine.rematch) {
					GwNet.send(from, "cx", p.game());
					return;
				}
				outgoing.remove(mine);
				boolean hostFirst = RNG.nextBoolean();
				GwNet.send(from, "go", p.game(), hostFirst ? "b" : "a");
				startOnline(from, p.game(), hostFirst);
			}
			case "go" -> {
				Invite j = joining;
				if (j != null && j.game.equals(p.game()) && j.player.equalsIgnoreCase(from)) {
					joining = null;
					startOnline(from, p.game(), p.arg(0).equals("b"));
				}
			}
			case "dc" -> {
				Iterator<Invite> it = outgoing.iterator();
				while (it.hasNext()) {
					Invite i = it.next();
					if (i.game.equals(p.game())) {
						it.remove();
						if (!i.queue) {
							MobGuessWhoClient.msg(from + " declined your Mob Guess Who challenge.");
						}
					}
				}
			}
			case "cx" -> {
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from) && i.game.equals(p.game()));
				if (joining != null && joining.player.equalsIgnoreCase(from) && joining.game.equals(p.game())) {
					joining = null;
				}
			}
			case "cm" -> {
				if (inThisGame) {
					g.theirCommit = p.arg(0);
					g.remoteConfirmed();
				}
			}
			case "qa" -> {
				Mobs.Trait t = Mobs.Trait.byId(p.arg(0));
				if (inThisGame && t != null && g.phase == GuessGame.Phase.PLAY && !g.myTurn) {
					boolean yes = g.remoteAsk(t);
					GwNet.send(from, "an", g.gameId, String.valueOf(t.ordinal()), yes ? "y" : "n");
				}
			}
			case "an" -> {
				Mobs.Trait t = Mobs.Trait.byId(p.arg(0));
				if (inThisGame && t != null) {
					g.remoteAnswer(t, p.arg(1).equals("y"));
				}
			}
			case "gs" -> {
				Mobs.Mob m = Mobs.Mob.byId(p.arg(0));
				if (inThisGame && m != null && !g.over) {
					boolean correct = g.remoteGuess(m, Mobs.Mob.byId(p.arg(1)), p.arg(2));
					GwNet.send(from, "gr", g.gameId, correct ? "y" : "n", g.mySecret.id(), MobGuessWhoClient.nonce(g));
					MobGuessWhoClient.recordIfFinished(g);
				}
			}
			case "gr" -> {
				if (inThisGame) {
					g.remoteGuessResult(p.arg(0).equals("y"), Mobs.Mob.byId(p.arg(1)), p.arg(2));
					MobGuessWhoClient.recordIfFinished(g);
				}
			}
			case "lv" -> {
				if (inThisGame && !g.over) {
					g.opponentLeft();
					MobGuessWhoClient.recordIfFinished(g);
				}
			}
			default -> {
			}
		}
	}

	private static void startOnline(String opponent, String game, boolean firstMine) {
		incoming.removeIf(i -> i.player.equalsIgnoreCase(opponent));
		outgoing.clear();
		searching = false;
		queuedPeers.clear();
		MobGuessWhoClient.startOnline(opponent, game, firstMine);
		Minecraft mc = Minecraft.getInstance();
		Screen open = mc.gui.screen();
		if (open instanceof GuessWhoScreen) {
			return;
		}
		if (open == null || open instanceof SettingsScreen || open instanceof net.minecraft.client.gui.screens.ChatScreen) {
			mc.gui.setScreen(new GuessWhoScreen(null));
		} else {
			MobGuessWhoClient.msg("Your Mob Guess Who match vs " + opponent + " has started - type /guesswho to play.");
		}
	}

	private static void announce(Invite inv) {
		Minecraft mc = Minecraft.getInstance();
		String what = inv.rematch ? "wants a Mob Guess Who rematch" : "challenges you to Mob Guess Who";
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("? " + inv.player + " " + what), Component.literal("Open /guesswho to accept or decline"));
		} catch (RuntimeException ignored) {
		}
		if (mc.player != null) {
			Component accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/guesswho accept " + inv.player)));
			Component decline = Component.literal("[Decline]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true).withClickEvent(new ClickEvent.RunCommand("/guesswho decline " + inv.player)));
			mc.player.sendSystemMessage(Component.literal("[Mob Guess Who] " + inv.player + " " + what + " ").append(accept).append(" ").append(decline));
		}
		if (MobGuessWhoClient.config().sounds) {
			try {
				Ver.ui(Ver.sfx("block.note_block.pling"), 1.5f, 0.7f);
			} catch (RuntimeException ignored) {
			}
		}
	}
}
