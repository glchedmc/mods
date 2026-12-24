package dev.glchd.mobtycoon.core;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The online protocol. Every packet is an ordinary private message ("/msg Friend ~mty1~st:Me:g7k2:...") so it works on
 * any server with no plugin; the receiving mod hides the line from chat. Fields are separated by ':'.
 *
 * <ul>
 * <li>pi / po - "do you have the mod?" ping and pong (badges in the player list)</li>
 * <li>qm - queue announce (I am searching), qx - left the queue</li>
 * <li>ch - challenge, ac - accept, dc - decline, cx - cancel, go - start confirmation (shared bonus-event seed)</li>
 * <li>st - live status (net worth, emeralds/sec, seconds left, state), rm - rematch request, lv - leave</li>
 * </ul>
 */
public final class TycoonProtocol {
	public static final String MARK = "~mty1~";
	public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	private static final Pattern GAME = Pattern.compile("[a-z0-9]{1,8}");
	private static final Pattern ARG = Pattern.compile("[A-Za-z0-9+=._-]{0,24}");

	public static final Set<String> TYPES = Set.of("pi", "po", "qm", "qx", "ch", "ac", "dc", "cx", "go", "st", "rm", "lv");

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

	private TycoonProtocol() {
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

	/** Seed encoded as unsigned base-36 so it always matches the arg pattern. */
	public static String seedArg(long seed) {
		return Long.toUnsignedString(seed, 36);
	}

	public static long parseSeed(String s, long def) {
		try {
			return Long.parseUnsignedLong(s, 36);
		} catch (NumberFormatException e) {
			return def;
		}
	}

	/** Non-negative double encoded as hex bits (fits the arg pattern). */
	public static String numArg(double d) {
		if (!Double.isFinite(d) || d < 0) {
			d = 0;
		}
		return Long.toHexString(Double.doubleToLongBits(d));
	}

	public static double parseNum(String s, double def) {
		try {
			double d = Double.longBitsToDouble(Long.parseUnsignedLong(s, 16));
			return Double.isFinite(d) && d >= 0 ? d : def;
		} catch (NumberFormatException e) {
			return def;
		}
	}
}
