package dev.glchd.mobguesswho.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The online protocol. Every packet is an ordinary private message ("/msg Friend ~mgw1~qa:Me:g7k2:3") so it works on
 * any server with no plugin; the receiving mod hides the line from chat. Fields are separated by ':'.
 *
 * pi/po presence ping, qm/qx queue join/leave, ch/ac/go/dc/cx challenge handshake, cm secret commitment,
 * qa/an question and yes/no answer, gs/gr final guess and result (gr reveals the secret + nonce for checking),
 * rm rematch request, lv leave.
 */
public final class GwProtocol {
	public static final String MARK = "~mgw1~";
	public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	private static final Pattern GAME = Pattern.compile("[a-z0-9]{1,8}");
	private static final Pattern ARG = Pattern.compile("[A-Za-z0-9+=._-]{0,40}");

	public static final Set<String> TYPES = Set.of("pi", "po", "qm", "qx", "ch", "ac", "go", "dc", "cx", "cm", "qa", "an", "gs", "gr", "rm", "lv");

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

	private GwProtocol() {
	}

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

	public static String newId(java.util.Random r) {
		String a = "abcdefghijklmnopqrstuvwxyz0123456789";
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 6; i++) {
			sb.append(a.charAt(r.nextInt(a.length())));
		}
		return sb.toString();
	}

	public static String newNonce(java.util.Random r) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 12; i++) {
			sb.append("0123456789abcdef".charAt(r.nextInt(16)));
		}
		return sb.toString();
	}

	/** Commitment to a secret mob: first 16 hex chars of SHA-256(mob id + ':' + nonce). Hides the secret until revealed. */
	public static String commit(Mobs.Mob m, String nonce) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] h = md.digest(("mgw1:" + m.id() + ":" + nonce).getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < 8; i++) {
				sb.append(String.format("%02x", h[i]));
			}
			return sb.toString();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Queue pairing rule (same on every client): among players known to be in the queue, the alphabetically first name
	 * is paired with the alphabetically second. Returns the partner for "me", or null if me is not one of the first two.
	 */
	public static String queuePartner(String me, java.util.Collection<String> queued) {
		java.util.TreeSet<String> s = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		s.add(me);
		for (String q : queued) {
			s.add(q);
		}
		if (s.size() < 2) {
			return null;
		}
		java.util.Iterator<String> it = s.iterator();
		String a = it.next();
		String b = it.next();
		if (a.equalsIgnoreCase(me)) {
			return b;
		}
		if (b.equalsIgnoreCase(me)) {
			return a;
		}
		return null;
	}

	/** The alphabetically first of the pair hosts the handshake (sends the challenge). */
	public static boolean isQueueHost(String me, String partner) {
		return String.CASE_INSENSITIVE_ORDER.compare(me, partner) < 0;
	}
}
