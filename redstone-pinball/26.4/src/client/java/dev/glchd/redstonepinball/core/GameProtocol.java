package dev.glchd.redstonepinball.core;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The online protocol, modeled on Minecraft Chess. Every packet is an ordinary private message
 * ("/msg Friend MARK...") so it works on any server with no plugin; the receiving mod hides the line from chat.
 * Fields are separated by ':'.
 *
 * Lobby: pi/po (who has the mod), qm (queue announce), qy (queued reply), lk (pair/lock offer), qx (queue cancel),
 * ch (challenge), ac (accept), go:<seed> (start with the shared seed), dc (decline), cx (cancel), lv (leave), rm (rematch).
 * Score Battle: pr:<score>:<ball>:<multiball> live score/ball sync, fn:<score> finished game.
 */
public final class GameProtocol {
	public static final String MARK = "~rpb1~";
	public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	private static final Pattern GAME = Pattern.compile("[a-z0-9]{1,8}");
	private static final Pattern ARG = Pattern.compile("[A-Za-z0-9+=._,-]{0,200}");

	public static final Set<String> TYPES = Set.of("pi", "po", "qm", "qy", "lk", "jn", "lb", "ch", "ac", "go", "dc", "cx", "lv", "rm", "pr", "fn", "qx");

	public record Packet(String type, String from, String game, List<String> args) {
		public String arg(int i) {
			return i < args.size() ? args.get(i) : "";
		}

		public int intArg(int i, int def) {
			try {
				return Integer.parseInt(arg(i));
			} catch (NumberFormatException e) {
				return def;
			}
		}
	}

	private GameProtocol() {
	}

	public static String encode(String type, String from, String game, String... args) {
		if (!TYPES.contains(type) || !NAME.matcher(from).matches() || !GAME.matcher(game).matches()) {
			throw new IllegalArgumentException("bad packet " + type + " " + from + " " + game);
		}
		StringBuilder sb = new StringBuilder(MARK).append(type).append(':').append(from).append(':').append(game);
		for (String a : args) {
			if (a == null || !ARG.matcher(a).matches()) {
				throw new IllegalArgumentException("bad arg " + a);
			}
			sb.append(':').append(a);
		}
		return sb.toString();
	}

	public static String command(String whisperCmd, String to, String type, String from, String game, String... args) {
		return whisperCmd + " " + to + " " + encode(type, from, game, args);
	}

	public static int find(String line) {
		return line == null ? -1 : line.indexOf(MARK);
	}

	public static Packet decode(String afterMark) {
		if (afterMark == null || afterMark.length() > 240) {
			return null;
		}
		String s = afterMark.strip();
		int sp = s.indexOf(' ');
		if (sp >= 0) {
			s = s.substring(0, sp);
		}
		String[] p = s.split(":", -1);
		if (p.length < 3 || p.length > 16 || !TYPES.contains(p[0]) || !NAME.matcher(p[1]).matches() || !GAME.matcher(p[2]).matches()) {
			return null;
		}
		List<String> args = Arrays.asList(Arrays.copyOfRange(p, 3, p.length));
		for (String a : args) {
			if (!ARG.matcher(a).matches()) {
				return null;
			}
		}
		return new Packet(p[0], p[1], p[2], List.copyOf(args));
	}

	public static Packet decodeLine(String line) {
		int i = find(line);
		return i < 0 ? null : decode(line.substring(i + MARK.length()));
	}

	/** True when the text in front of the marker names the claimed sender (the server's own whisper prefix). */
	public static boolean prefixNames(String line, String from) {
		int i = find(line);
		if (i < 0) {
			return false;
		}
		String pre = line.substring(0, i);
		return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(from) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE).matcher(pre).find();
	}

	public static String newGameId(java.util.Random r) {
		String a = "abcdefghijklmnopqrstuvwxyz0123456789";
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 6; i++) {
			sb.append(a.charAt(r.nextInt(a.length())));
		}
		return sb.toString();
	}

	/** Case-insensitive name order decides who initiates pairing (the smaller name hosts). */
	public static boolean smaller(String a, String b) {
		return a.compareToIgnoreCase(b) < 0;
	}

	// ------------------------------------------------------------------ queue pairing rules (pure, unit-tested)
	/**
	 * A queued player that hears qm/qy from another queued player: the smaller name sends the lock offer.
	 * Returns "lk" (send lock), "wait" (the other side will offer) or "no".
	 */
	public static String onQueueHeard(boolean meQueued, boolean busyPairing, String me, String other) {
		if (!meQueued || busyPairing || me.equalsIgnoreCase(other)) {
			return "no";
		}
		return smaller(me, other) ? "lk" : "wait";
	}

	/** A queued player receives a lock offer: accept only while still queued and not already pairing. */
	public static boolean acceptLock(boolean meQueued, boolean busyPairing) {
		return meQueued && !busyPairing;
	}
}
