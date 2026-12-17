package dev.glchd.chess.core;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The online protocol. Every packet is an ordinary private message ("/msg Friend ~mcc1~mv:Me:g7k2:5:e2e4:178000") so it
 * works on any server with no plugin; the receiving mod hides the line from chat. Fields are separated by ':'.
 */
public final class ChessProtocol {
	public static final String MARK = "~mcc1~";
	public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	private static final Pattern GAME = Pattern.compile("[a-z0-9]{1,8}");
	private static final Pattern ARG = Pattern.compile("[A-Za-z0-9+=._-]{0,24}");

	/** challenge, quick-match invite, accept, start confirmation, decline, cancel, move, draw offer/accept/decline, resign, timeout, leave, ping, pong. */
	public static final Set<String> TYPES = Set.of("ch", "qm", "ac", "go", "dc", "cx", "mv", "do", "da", "dd", "rs", "to", "lv", "pi", "po");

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

		public long longArg(int i, long def) {
			try {
				return Long.parseLong(arg(i));
			} catch (NumberFormatException e) {
				return def;
			}
		}
	}

	private ChessProtocol() {
	}

	/** The text that goes after the whisper command and target, e.g. "~mcc1~mv:Me:g7k2:5:e2e4:178000". */
	public static String encode(String type, String from, String game, String... args) {
		if (!TYPES.contains(type) || !NAME.matcher(from).matches() || !GAME.matcher(game).matches()) {
			throw new IllegalArgumentException("bad packet " + type + " " + from + " " + game);
		}
		StringBuilder sb = new StringBuilder(MARK).append(type).append(':').append(from).append(':').append(game);
		for (String a : args) {
			if (!ARG.matcher(a).matches()) {
				throw new IllegalArgumentException("bad arg " + a);
			}
			sb.append(':').append(a);
		}
		return sb.toString();
	}

	public static String command(String whisperCmd, String to, String type, String from, String game, String... args) {
		return whisperCmd + " " + to + " " + encode(type, from, game, args);
	}

	/** Index of the protocol marker in a chat line, or -1. */
	public static int find(String line) {
		return line == null ? -1 : line.indexOf(MARK);
	}

	/** Decodes the part after the marker; null if anything is malformed. */
	public static Packet decode(String afterMark) {
		if (afterMark == null || afterMark.length() > 200) {
			return null;
		}
		String s = afterMark.strip();
		int sp = s.indexOf(' ');
		if (sp >= 0) {
			s = s.substring(0, sp);
		}
		String[] p = s.split(":", -1);
		if (p.length < 3 || p.length > 10 || !TYPES.contains(p[0]) || !NAME.matcher(p[1]).matches() || !GAME.matcher(p[2]).matches()) {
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

	/** Decodes a whole chat line (whatever the server put in front, e.g. "[Friend -> me] "). Returns null when not ours. */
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
}
