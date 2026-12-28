package dev.glchd.chess.client;

import dev.glchd.chess.core.ChessEngine;
import dev.glchd.chess.core.ChessProtocol;
import dev.glchd.chess.core.TimeControl;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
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
 * Challenges and matchmaking. Handshake: challenger sends ch (or qm to several players for Quick Match) -> the other
 * player accepts with ac -> challenger starts the game and confirms with go (quick-match losers get cx) -> acceptor
 * starts. Then moves (mv), draw offers (do/da/dd), resign (rs), flag (to) and leave (lv). pi/po check who has the mod.
 */
public final class Online {
	public static final class Invite {
		public final String player;
		public final String game;
		public final TimeControl tc;
		/** The challenger's colour choice: w, b or r. */
		public final String color;
		public final int rating;
		public final boolean quick;
		public final boolean rematch;
		public final long at = System.currentTimeMillis();
		/** For outgoing quick matches: everyone invited. */
		public final Set<String> targets = new LinkedHashSet<>();

		Invite(String player, String game, TimeControl tc, String color, int rating, boolean quick, boolean rematch) {
			this.player = player;
			this.game = game;
			this.tc = tc;
			this.color = color;
			this.rating = rating;
			this.quick = quick;
			this.rematch = rematch;
		}

		/** The colour the person receiving this invite would play. */
		public String receiverColorLabel() {
			return switch (color) {
				case "w" -> "Black";
				case "b" -> "White";
				default -> "Random";
			};
		}
	}

	public static final List<Invite> incoming = new ArrayList<>();
	public static final List<Invite> outgoing = new ArrayList<>();
	/** An invite we accepted and are waiting for the go confirmation on. */
	public static @Nullable Invite joining;
	public static int joiningColor;
	public static final Set<String> pinged = new LinkedHashSet<>();
	private static final Random RNG = new Random();
	private static final long INVITE_TTL = 90_000;

	private Online() {
	}

	private static int myRating() {
		return ChessConfig.stats().rating;
	}

	public static boolean busy() {
		ChessGame g = ChessGame.current;
		return g != null && !g.over && g.mode == ChessGame.Mode.ONLINE;
	}

	// ============================================================================================ outgoing
	public static boolean challenge(String player, TimeControl tc, String color, boolean rematch) {
		if (!ChessNet.online()) {
			ChessClient.msg("Join a multiplayer server to challenge players.");
			return false;
		}
		outgoing.removeIf(i -> i.player.equalsIgnoreCase(player));
		Invite inv = new Invite(player, ChessProtocol.newGameId(RNG), tc, color, myRating(), false, rematch);
		if (!ChessNet.send(player, "ch", inv.game, tc.id, color, String.valueOf(myRating()), rematch ? "r" : "n")) {
			return false;
		}
		outgoing.add(inv);
		return true;
	}

	/** Invites up to 6 online players known to have the mod; the first to accept gets the game. */
	public static int quickMatch(TimeControl tc) {
		if (!ChessNet.online()) {
			return 0;
		}
		List<String> online = ChessNet.onlineNames();
		Invite inv = new Invite("Quick Match", ChessProtocol.newGameId(RNG), tc, "r", myRating(), true, false);
		for (String n : online) {
			if (ChessConfig.get().knows(n) && inv.targets.size() < 6) {
				inv.targets.add(n);
			}
		}
		if (inv.targets.isEmpty()) {
			return 0;
		}
		outgoing.removeIf(i -> i.quick);
		for (String t : inv.targets) {
			ChessNet.send(t, "qm", inv.game, tc.id, String.valueOf(myRating()));
		}
		outgoing.add(inv);
		return inv.targets.size();
	}

	public static void cancel(Invite inv) {
		outgoing.remove(inv);
		if (inv.quick) {
			for (String t : inv.targets) {
				ChessNet.send(t, "cx", inv.game);
			}
		} else {
			ChessNet.send(inv.player, "cx", inv.game);
		}
	}

	public static void accept(Invite inv) {
		incoming.remove(inv);
		if (joining != null) {
			return;
		}
		joiningColor = switch (inv.color) {
			case "w" -> ChessEngine.BLACK;
			case "b" -> ChessEngine.WHITE;
			default -> RNG.nextBoolean() ? ChessEngine.WHITE : ChessEngine.BLACK;
		};
		joining = inv;
		ChessNet.send(inv.player, "ac", inv.game, joiningColor == ChessEngine.WHITE ? "w" : "b", String.valueOf(myRating()));
	}

	public static void decline(Invite inv) {
		incoming.remove(inv);
		ChessNet.send(inv.player, "dc", inv.game);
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
			if (!i.quick && i.player.equalsIgnoreCase(player)) {
				return i;
			}
		}
		return null;
	}

	public static void ping(String player) {
		if (ChessNet.send(player, "pi", "ping")) {
			pinged.add(player.toLowerCase(java.util.Locale.ROOT));
		}
	}

	public static void tick() {
		long now = System.currentTimeMillis();
		incoming.removeIf(i -> now - i.at > INVITE_TTL);
		outgoing.removeIf(i -> now - i.at > INVITE_TTL);
		if (joining != null && now - joining.at > INVITE_TTL + 20_000) {
			joining = null;
		}
		if (!ChessNet.online()) {
			incoming.clear();
			outgoing.clear();
			joining = null;
		}
	}

	// ============================================================================================ incoming
	static void receive(ChessProtocol.Packet p) {
		String from = p.from();
		ChessConfig cfg = ChessConfig.get();
		if (!cfg.enabled) {
			return;
		}
		cfg.markKnown(from);
		ChessGame g = ChessGame.current;
		boolean inThisGame = g != null && g.mode == ChessGame.Mode.ONLINE && g.opponent.equalsIgnoreCase(from) && g.gameId.equals(p.game());
		switch (p.type()) {
			case "pi" -> {
				// Discovery pings are no longer answered (no automatic outgoing whispers).
			}
			case "po" -> {
				if (pinged.remove(from.toLowerCase(java.util.Locale.ROOT))) {
					ChessClient.msg(from + " has Minecraft Chess - challenge them in the Players tab!");
				}
			}
			case "ch", "qm" -> {
				TimeControl tc = TimeControl.byId(p.arg(0));
				if (tc == null) {
					return;
				}
				boolean quick = p.type().equals("qm");
				String color = quick ? "r" : p.arg(1);
				if (!color.equals("w") && !color.equals("b")) {
					color = "r";
				}
				int rating = Math.max(100, Math.min(4000, p.intArg(quick ? 1 : 2, 1200)));
				boolean rematch = !quick && p.arg(3).equals("r");
				if (busy() || !cfg.allowChallenges && !rematch) {
					ChessNet.send(from, "dc", p.game());
					return;
				}
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from));
				Invite inv = new Invite(from, p.game(), tc, color, rating, quick, rematch);
				incoming.add(inv);
				if (cfg.lookingForMatch && joining == null) {
					accept(inv);
					ChessClient.msg("Auto-accepted " + (quick ? "quick match" : "challenge") + " from " + from + " (" + tc.label + ")");
					return;
				}
				announce(inv);
			}
			case "ac" -> {
				Invite mine = null;
				for (Invite i : outgoing) {
					if (i.game.equals(p.game()) && (i.quick ? containsIgnoreCase(i.targets, from) : i.player.equalsIgnoreCase(from))) {
						mine = i;
					}
				}
				if (mine == null || busy()) {
					ChessNet.send(from, "cx", p.game());
					return;
				}
				outgoing.remove(mine);
				int theirColor = p.arg(0).equals("w") ? ChessEngine.WHITE : ChessEngine.BLACK;
				int myColor = theirColor ^ 1;
				int rating = Math.max(100, Math.min(4000, p.intArg(1, 1200)));
				ChessNet.send(from, "go", p.game(), String.valueOf(myRating()));
				if (mine.quick) {
					for (String t : mine.targets) {
						if (!t.equalsIgnoreCase(from)) {
							ChessNet.send(t, "cx", mine.game);
						}
					}
				}
				startOnline(from, rating, mine.tc, myColor, p.game());
			}
			case "go" -> {
				Invite j = joining;
				if (j != null && j.game.equals(p.game()) && j.player.equalsIgnoreCase(from)) {
					joining = null;
					int rating = Math.max(100, Math.min(4000, p.intArg(0, j.rating)));
					startOnline(from, rating, j.tc, joiningColor, p.game());
				}
			}
			case "dc" -> {
				Iterator<Invite> it = outgoing.iterator();
				while (it.hasNext()) {
					Invite i = it.next();
					if (i.game.equals(p.game())) {
						if (i.quick) {
							i.targets.removeIf(t -> t.equalsIgnoreCase(from));
							if (i.targets.isEmpty()) {
								it.remove();
							}
						} else {
							it.remove();
							ChessClient.msg(from + " declined your chess challenge.");
						}
					}
				}
			}
			case "cx" -> {
				incoming.removeIf(i -> i.player.equalsIgnoreCase(from) && i.game.equals(p.game()));
				if (joining != null && joining.player.equalsIgnoreCase(from) && joining.game.equals(p.game())) {
					joining = null;
					ChessClient.msg(from + "'s match was already taken or cancelled.");
				}
			}
			case "mv" -> {
				if (inThisGame) {
					g.remoteMove(p.intArg(0, -1), p.arg(1), p.longArg(2, 0));
				}
			}
			case "do", "da", "dd", "rs", "to", "lv" -> {
				if (inThisGame) {
					g.remoteEnd(p.type());
				}
			}
			default -> {
			}
		}
	}

	private static boolean containsIgnoreCase(Set<String> s, String n) {
		for (String x : s) {
			if (x.equalsIgnoreCase(n)) {
				return true;
			}
		}
		return false;
	}

	private static void startOnline(String opponent, int rating, TimeControl tc, int myColor, String game) {
		incoming.removeIf(i -> i.player.equalsIgnoreCase(opponent));
		ChessGame.startOnline(opponent, rating, tc, myColor, game);
		Minecraft mc = Minecraft.getInstance();
		Screen open = mc.gui.screen();
		if (open instanceof ChessScreen cs) {
			cs.showPlay();
		} else if (open == null || open instanceof ChessSettingsScreen || open instanceof net.minecraft.client.gui.screens.ChatScreen) {
			mc.gui.setScreen(new ChessScreen(null));
		} else {
			ChessClient.msg("Your game vs " + opponent + " has started - type /chess to play.");
		}
	}

	private static void announce(Invite inv) {
		Minecraft mc = Minecraft.getInstance();
		String what = inv.rematch ? "wants a rematch" : inv.quick ? "invites you to a quick match" : "challenges you to chess";
		String detail = inv.tc.label + ", you play " + inv.receiverColorLabel() + ", rated " + inv.rating;
		try {
			SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("\u265F " + inv.player + " " + what), Component.literal(detail));
		} catch (RuntimeException ignored) {
		}
		if (mc.player != null) {
			Component accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent.RunCommand("/chess accept " + inv.player)));
			Component decline = Component.literal("[Decline]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withBold(true).withClickEvent(new ClickEvent.RunCommand("/chess decline " + inv.player)));
			mc.player.sendSystemMessage(Component.literal("[Minecraft Chess] " + inv.player + " " + what + " (" + detail + ") ").append(accept).append(" ").append(decline));
		}
		if (ChessConfig.get().moveSounds) {
			try {
				Ver.ui(Ver.sfx("block.note_block.pling"), 1.5f, 0.7f);
			} catch (RuntimeException ignored) {
			}
		}
	}
}
