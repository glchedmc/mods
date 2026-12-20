package dev.glchd.laptop.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/**
 * Phone-compatible transport, used only when the Phone mod is NOT installed (with Phone installed, Phone owns the chat hook
 * and the laptop goes through PhoneBridge). Same wire format as Phone's PhoneNet: an ordinary private message
 * "/msg Friend ~ph1~<type>:<you>:<text>". Hidden from chat, friends only, rate limited both ways. No server mod.
 */
public final class LaptopNet {
	public static final String MARK = "~ph1~";
	public static final int MAX_TEXT = 150;
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	private static final long MIN_GAP_MS = 1500;
	private static final int MAX_PER_MIN = 24;
	private static final ArrayDeque<String> OUT = new ArrayDeque<>();
	private static final ArrayDeque<Long> SENT = new ArrayDeque<>();
	private static long lastSend;
	private static final Map<String, ArrayDeque<Long>> SEEN = new HashMap<>();
	private static final ArrayDeque<Long> SEEN_ALL = new ArrayDeque<>();
	static final Map<String, Long> TYPING = new HashMap<>();
	private static final Pattern DRAFT = Pattern.compile("#([a-z0-9]{1,12})\\|([a-z0-9]{0,12})\\|(.*)", Pattern.DOTALL);

	private LaptopNet() {
	}

	public static String me() {
		return Minecraft.getInstance().getUser().getName();
	}

	public static boolean online(String name) {
		Minecraft mc = Minecraft.getInstance();
		return mc.getConnection() != null && mc.getConnection().getPlayerInfoIgnoreCase(name) != null;
	}

	public static List<String> onlineNames() {
		List<String> l = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			for (PlayerInfo i : mc.getConnection().getOnlinePlayers()) {
				String n = i.getProfile().name();
				if (!n.equalsIgnoreCase(me())) {
					l.add(n);
				}
			}
		}
		l.sort(String.CASE_INSENSITIVE_ORDER);
		return l;
	}

	public static boolean validName(String s) {
		return NAME.matcher(s).matches();
	}

	public static String clean(String s) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 32 && c != 127 && c != '\u00a7') {
				b.append(c);
			}
		}
		return b.toString().strip();
	}

	public static boolean send(String to, String type, String text) {
		if (!LaptopData.get().enabled || !validName(to) || OUT.size() >= 12) {
			return false;
		}
		String body = clean(text);
		if (body.length() > MAX_TEXT) {
			body = body.substring(0, MAX_TEXT);
		}
		String cmd = LaptopData.WHISPER_CMDS[Math.floorMod(LaptopData.get().whisperCmd, LaptopData.WHISPER_CMDS.length)];
		String line = cmd + " " + to + " " + MARK + type + ":" + me() + ":" + body;
		if (type.equals("m")) {
			OUT.add(line);
		} else {
			OUT.addFirst(line);
		}
		return true;
	}

	/** Social packets (and photo pieces): appended behind messages, same throttle, up to 200 characters. */
	public static boolean sendRaw(String to, String type, String body) {
		if (!LaptopData.get().enabled || !validName(to) || OUT.size() >= 40 || body.length() > 200) {
			return false;
		}
		String cmd = LaptopData.WHISPER_CMDS[Math.floorMod(LaptopData.get().whisperCmd, LaptopData.WHISPER_CMDS.length)];
		OUT.add(cmd + " " + to + " " + MARK + type + ":" + me() + ":" + clean(body));
		return true;
	}

	public static int queued() {
		return OUT.size();
	}

	/** Lines that were queued (for tests). */
	static List<String> outbox() {
		return new ArrayList<>(OUT);
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null) {
			OUT.clear();
			return;
		}
		if (OUT.isEmpty()) {
			return;
		}
		long now = System.currentTimeMillis();
		while (!SENT.isEmpty() && now - SENT.peekFirst() > 60_000) {
			SENT.pollFirst();
		}
		if (now - lastSend < MIN_GAP_MS || SENT.size() >= MAX_PER_MIN) {
			return;
		}
		lastSend = now;
		SENT.addLast(now);
		mc.getConnection().sendCommand(OUT.poll());
	}

	public static String pendingOut() {
		return OUT.peek();
	}

	public static void reset() {
		OUT.clear();
		SEEN.clear();
		SEEN_ALL.clear();
		SEEN_PIECES.clear();
		TYPING.clear();
	}

	/** Chat hook (only registered without the Phone mod): false hides the line. */
	public static boolean allow(Component message, boolean signed) {
		return allow(message, signed, false);
	}

	public static boolean allow(Component message, boolean signed, boolean whisperChatType) {
		if (!LaptopData.get().enabled) {
			return true;
		}
		String full = message.getString();
		int i = full.indexOf(MARK);
		if (i < 0) {
			return true;
		}
		if (signed && !whisperChatType) {
			return false; // public chat lines are never trusted
		}
		try {
			handle(full.substring(0, i), full.substring(i + MARK.length()));
		} catch (RuntimeException ignored) {
		}
		return false;
	}

	private static final Map<String, ArrayDeque<Long>> SEEN_PIECES = new HashMap<>();
	private static final java.util.LinkedHashMap<String, Long> DEDUP = new java.util.LinkedHashMap<>();

	public static synchronized boolean isDuplicate(String from, String type, String text) {
		long now = System.currentTimeMillis();
		DEDUP.entrySet().removeIf(e -> now - e.getValue() > 30_000L);
		String key = from.toLowerCase(Locale.ROOT) + ":" + type + ":" + text;
		if (DEDUP.containsKey(key)) return true;
		DEDUP.put(key, now);
		return false;
	}

	/**
	 * With the Phone mod installed, Phone owns the chat hook and hides every phone line. This runs just before it and only
	 * looks at Social packets (sp, sl, sc), so the laptop feed works whether or not Phone understands them. Never hides.
	 */
	public static boolean observeSocial(Component message, boolean signed) {
		if (signed || !LaptopData.get().enabled) {
			return true;
		}
		String full = message.getString();
		int i = full.indexOf(MARK);
		if (i < 0) {
			return true;
		}
		String rest = full.substring(i + MARK.length());
		if (rest.length() > 3 && rest.charAt(2) == ':' && java.util.Set.of(Feed.POST, Feed.LIKE, Feed.COMMENT, FindMy.REQUEST, FindMy.ANSWER, FindMy.LOCATION, FindMy.STOP).contains(rest.substring(0, 2))) {
			try {
				handle(full.substring(0, i), rest);
			} catch (RuntimeException ignored) {
			}
		}
		return true;
	}

	private static boolean flooded(String from, boolean piece) {
		long now = System.currentTimeMillis();
		if (piece) {
			// photo pieces have their own allowance (a photo is up to 90 pieces, sent 1.5 s apart)
			ArrayDeque<Long> q = SEEN_PIECES.computeIfAbsent(LaptopData.key(from), k -> new ArrayDeque<>());
			while (!q.isEmpty() && now - q.peekFirst() > 10_000) {
				q.pollFirst();
			}
			if (q.size() >= 30 || SEEN_PIECES.size() > 64) {
				if (SEEN_PIECES.size() > 64) {
					SEEN_PIECES.clear();
				}
				return true;
			}
			q.addLast(now);
			return false;
		}
		while (!SEEN_ALL.isEmpty() && now - SEEN_ALL.peekFirst() > 10_000) {
			SEEN_ALL.pollFirst();
		}
		ArrayDeque<Long> q = SEEN.computeIfAbsent(LaptopData.key(from), k -> new ArrayDeque<>());
		while (!q.isEmpty() && now - q.peekFirst() > 10_000) {
			q.pollFirst();
		}
		if (SEEN_ALL.size() >= 40 || q.size() >= 12) {
			return true;
		}
		SEEN_ALL.addLast(now);
		q.addLast(now);
		return false;
	}

	private static boolean senderChecksOut(String pre, String from) {
		if (!pre.toLowerCase(Locale.ROOT).contains(from.toLowerCase(Locale.ROOT))) {
			return false;
		}
		if (!LaptopData.get().strictSender) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) {
			return false;
		}
		String me = me();
		for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
			String n = info.getProfile().name();
			if (n.equalsIgnoreCase(from) || n.equalsIgnoreCase(me)) {
				continue;
			}
			if (Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(n) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE).matcher(pre).find()) {
				return false;
			}
		}
		return true;
	}

	static void handle(String pre, String rest) {
		String[] p = rest.split(":", 3);
		if (p.length < 2) {
			return;
		}
		String type = p[0], from = p[1], text = p.length > 2 ? clean(p[2]) : "";
		if (!validName(from) || from.equalsIgnoreCase(me())) {
			return;
		}
		LaptopData d = LaptopData.get();
		String k = LaptopData.key(from);
		boolean piece = (type.equals("p") || type.equals(Feed.POST)) && p.length > 2 && p[2].indexOf('|') < 0;
		if (d.blocked.containsKey(k) || !senderChecksOut(pre, from) || flooded(from, piece)) {
			return;
		}
		boolean friend = d.isFriend(from);
		if (text.length() > 200) {
			text = text.substring(0, 200);
		}
		switch (type) {
			case "m" -> {
				if (friend && !text.isEmpty()) {
					var dm = DRAFT.matcher(text);
					String body = dm.matches() ? dm.group(3) : text;
					if (body.length() > MAX_TEXT) {
						body = body.substring(0, MAX_TEXT);
					}
					if (!body.isEmpty()) {
						d.addMessage(from, body, false, true);
						TYPING.remove(k);
						send(from, "dl", "");
						LaptopClient.notify("Messages", from + ": " + body, 1.4f);
					}
				}
			}
			case "p" -> {
				// photo pieces from a phone: the laptop does not rebuild photos, it shows a note once per photo
				if (friend && text.contains(".0.")) {
					d.addMessage(from, "[sent a photo - open it on the Phone]", false, true);
				}
			}
			case Feed.POST, Feed.LIKE, Feed.COMMENT -> Feed.receive(from, type, text);
			case FindMy.REQUEST, FindMy.ANSWER, FindMy.LOCATION, FindMy.STOP -> FindMy.receive(from, type, text);
			case "fr" -> {
				if (friend) {
					send(from, "ok", "");
				} else if (d.outgoing.containsKey(k)) {
					d.outgoing.remove(k);
					d.friends.put(k, from);
					LaptopData.touch();
					send(from, "ok", "");
					LaptopClient.notify("Contacts", from + " is now your friend", 1.6f);
				} else if (d.incoming.size() < 20 && !d.incoming.containsKey(k)) {
					d.incoming.put(k, from);
					LaptopData.touch();
					LaptopClient.notify("Friend request", from + " wants to be your friend", 1.2f);
				}
			}
			case "ok" -> {
				if (d.outgoing.remove(k) != null) {
					d.friends.put(k, from);
					LaptopData.touch();
					LaptopClient.notify("Contacts", from + " accepted your request", 1.6f);
				}
			}
			case "no" -> {
				if (d.friends.remove(k) != null | d.outgoing.remove(k) != null) {
					LaptopData.touch();
				}
				if (from.equalsIgnoreCase(LaptopCall.peer)) {
					LaptopCall.end(false);
				}
			}
			case "ca" -> {
				if (friend) {
					if (LaptopCall.state != LaptopCall.State.IDLE) {
						send(from, "cn", "busy");
					} else {
						LaptopCall.incoming(from);
						LaptopClient.notify("FaceTime", from + " is calling", 0.8f);
					}
				}
			}
			case "cy" -> {
				if (friend && LaptopCall.state == LaptopCall.State.CALLING && from.equalsIgnoreCase(LaptopCall.peer)) {
					LaptopCall.connect();
				}
			}
			case "cn" -> {
				if (friend && from.equalsIgnoreCase(LaptopCall.peer)) {
					LaptopCall.end(false);
				}
			}
			case "ty" -> {
				if (friend) {
					if (text.equals("0")) {
						TYPING.remove(k);
					} else {
						TYPING.put(k, System.currentTimeMillis());
					}
				}
			}
			default -> {
				// mi (message ids), dl/rd (receipts), rx (reactions), g* (groups and games) are Phone-only extras
			}
		}
	}
}
