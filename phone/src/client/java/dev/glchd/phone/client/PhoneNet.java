package dev.glchd.phone.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * The transport. A phone message is an ordinary private message ("/msg Friend ~ph1~m:Me:hello") that works on any server
 * with no server mod. The receiving phone recognises the hidden prefix, removes the line from chat and turns it into a
 * phone message. Anything from someone who is not an accepted friend is dropped (except a friend request, which is only
 * shown in Contacts). Traffic is rate limited both ways.
 */
public final class PhoneNet {
	public static final String MARK = "~ph1~";
	public static final int MAX_TEXT = 150;
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,17}");
	/** At most one outgoing command per this many ms, and at most MAX_PER_MIN per minute. */
	private static final long MIN_GAP_MS = 1500;
	private static final int MAX_PER_MIN = 24;

	private static final ArrayDeque<String> OUT = new ArrayDeque<>();
	private static final ArrayDeque<Long> SENT = new ArrayDeque<>();
	private static long lastSend;

	private static final Map<String, ArrayDeque<Long>> SEEN = new HashMap<>();
	private static final ArrayDeque<Long> SEEN_ALL = new ArrayDeque<>();
	private static final java.util.LinkedHashMap<String, Long> DEDUP = new java.util.LinkedHashMap<>();

	private PhoneNet() {
	}

	// ============================================================================================ outgoing
	public static String me() {
		Minecraft mc = Minecraft.getInstance();
		return mc.getUser().getName();
	}

	public static boolean connected() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.getConnection() != null && !mc.hasSingleplayerServer();
	}

	/** True when the named player is in the tab list of the server you are on. */
	public static boolean online(String name) {
		Minecraft mc = Minecraft.getInstance();
		return mc.getConnection() != null && mc.getConnection().getPlayerInfoIgnoreCase(name) != null;
	}

	public static List<String> onlineNames() {
		List<String> l = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			String me = me();
			for (PlayerInfo i : mc.getConnection().getOnlinePlayers()) {
				String n = i.getProfile().name();
				if (!n.equalsIgnoreCase(me)) {
					l.add(n);
				}
			}
		}
		l.sort(String.CASE_INSENSITIVE_ORDER);
		return l;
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

	/** Queue one phone packet for a friend (or a request target). Returns false if it cannot be sent now. */
	public static boolean send(String to, String type, String text) {
		if (!PhoneData.get().enabled || !NAME.matcher(to).matches()) {
			return false;
		}
		String body = clean(text);
		if (body.length() > MAX_TEXT) {
			body = body.substring(0, MAX_TEXT);
		}
		if (OUT.size() >= 12) {
			return false;
		}
		return enqueue(to, type, body);
	}

	/** Photo pieces: queued ahead of the normal limit, sent with the same throttle, and they may be longer than a text. */
	public static boolean sendPhoto(String to, String body) {
		if (!PhoneData.get().enabled || !NAME.matcher(to).matches() || OUT.size() >= 40 || body.length() > 200) {
			return false;
		}
		return enqueue(to, "p", body);
	}

	/** Social / Find My packets: bodies up to 200 chars (photo pieces are 170+), not cut to the text limit. */
	public static boolean sendRaw(String to, String type, String body) {
		if (!PhoneData.get().enabled || !NAME.matcher(to).matches() || OUT.size() >= 60 || body.length() > 200) {
			return false;
		}
		return enqueue(to, type, body);
	}

	/** Group photo pieces (type gp). */
	public static boolean sendGroupPhoto(String to, String body) {
		if (!PhoneData.get().enabled || !NAME.matcher(to).matches() || OUT.size() >= 40 || body.length() > 200) {
			return false;
		}
		return enqueue(to, "gp", body);
	}

	/** Control signals (typing, delivered, read) never wait behind a photo. */
	public static boolean sendSignal(String to, String type, String text) {
		if (!PhoneData.get().enabled || !NAME.matcher(to).matches() || OUT.size() >= 40) {
			return false;
		}
		String cmd = PhoneData.WHISPER_CMDS[Math.floorMod(PhoneData.get().whisperCmd, PhoneData.WHISPER_CMDS.length)];
		OUT.addFirst(cmd + " " + to + " " + MARK + type + ":" + me() + ":" + clean(text));
		return true;
	}

	public static int queued() {
		return OUT.size();
	}

	private static boolean enqueue(String to, String type, String body) {
		String cmd = PhoneData.WHISPER_CMDS[Math.floorMod(PhoneData.get().whisperCmd, PhoneData.WHISPER_CMDS.length)];
		OUT.add(cmd + " " + to + " " + MARK + type + ":" + me() + ":" + body);
		return true;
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

	/** The next command that would be sent as a private message (for tests), or null. */
	public static String pendingOut() {
		return OUT.peek();
	}

	public static void reset() {
		OUT.clear();
		SEEN.clear();
		SEEN_ALL.clear();
		DEDUP.clear();
	}

	/** Rolling 30-second deduplication so Phone + Laptop or server echoes never double-process a whisper. */
	public static synchronized boolean isDuplicate(String from, String type, String text) {
		long now = System.currentTimeMillis();
		DEDUP.entrySet().removeIf(e -> now - e.getValue() > 30_000L);
		String key = from.toLowerCase(Locale.ROOT) + ":" + type + ":" + text;
		if (DEDUP.containsKey(key)) {
			return true;
		}
		DEDUP.put(key, now);
		return false;
	}

	// ============================================================================================ incoming
	/** Chat hook: returns false to hide the chat line. signed = a real player chat message (only trusted for incoming whispers). */
	public static boolean allow(Component message, boolean signed) {
		return allow(message, signed, false);
	}

	public static boolean allow(Component message, boolean signed, boolean whisperChatType) {
		PhoneData d = PhoneData.get();
		if (!d.enabled) {
			return true;
		}
		String full = message.getString();
		int i = full.indexOf(MARK);
		if (i < 0) {
			return true;
		}
		if (signed && !whisperChatType) {
			return false;
		}
		try {
			handle(full.substring(0, i), full.substring(i + MARK.length()));
		} catch (RuntimeException ignored) {
		}
		return false;
	}

	private static final Map<String, String> PENDING_META = new HashMap<>();
	private static final java.util.regex.Pattern DRAFT = java.util.regex.Pattern.compile("#([a-z0-9]{1,12})\\|([a-z0-9]{0,12})\\|(.*)", java.util.regex.Pattern.DOTALL);

	private static boolean flooded(String from, boolean photo) {
		if (photo) {
			// photo pieces arrive one every 1.5 s, so they get their own, larger budget
			long now = System.currentTimeMillis();
			ArrayDeque<Long> q = SEEN_PHOTO.computeIfAbsent(PhoneData.key(from), k -> new ArrayDeque<>());
			while (!q.isEmpty() && now - q.peekFirst() > 60_000) {
				q.pollFirst();
			}
			if (q.size() >= 120) {
				return true;
			}
			q.addLast(now);
			return false;
		}
		return flooded(from);
	}

	private static final Map<String, ArrayDeque<Long>> SEEN_PHOTO = new HashMap<>();

	private static boolean flooded(String from) {
		long now = System.currentTimeMillis();
		while (!SEEN_ALL.isEmpty() && now - SEEN_ALL.peekFirst() > 10_000) {
			SEEN_ALL.pollFirst();
		}
		ArrayDeque<Long> q = SEEN.computeIfAbsent(PhoneData.key(from), k -> new ArrayDeque<>());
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
		String low = pre.toLowerCase(Locale.ROOT);
		if (!low.contains(from.toLowerCase(Locale.ROOT))) {
			return false;
		}
		if (!PhoneData.get().strictSender) {
			return true;
		}
		// the text in front of the marker may name the sender (and you), nobody else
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

	private static void handle(String pre, String rest) {
		String[] p = rest.split(":", 3);
		if (p.length < 2) {
			return;
		}
		String type = p[0];
		String from = p[1];
		String text = p.length > 2 ? p[2] : "";
		if (!NAME.matcher(from).matches() || from.equalsIgnoreCase(me())) {
			return;
		}
		PhoneData d = PhoneData.get();
		String k = PhoneData.key(from);
		if (d.blocked.containsKey(k) || !senderChecksOut(pre, from) || flooded(from, type.equals("p") || type.equals("gp") || type.equals("sp"))) {
			return;
		}
		if (text.length() > 200) {
			text = text.substring(0, 200);
		}
		if (isDuplicate(from, type, text)) {
			return;
		}
		if (type.equals("sp") || type.equals("sl") || type.equals("sc") || type.equals("sr")) {
			if (d.isFriend(from) && text.length() <= 200) {
				Feed.receive(from, type, text);
			}
			return;
		}
		if (type.equals("mk") || type.equals("md") || type.equals("mo") || type.equals("ms") || type.equals("mq")) {
			Market.receive(from, type, text);
			return;
		}
		if (type.equals("fq") || type.equals("fa") || type.equals("fl") || type.equals("fs")) {
			FindMy.receive(from, type, text);
			return;
		}
		text = clean(text);
		boolean friend = d.isFriend(from);
		if (type.equals("p")) {
			if (friend && text.length() <= 200) {
				PhotoShare.receive(from, text, "");
			}
			return;
		}
		if (type.equals("gp")) {
			// group photo piece: <gid>.<id>.<index>.<total>.<data>
			int dot = text.indexOf('.');
			if (friend && dot > 0 && text.length() <= 200 && Social.inGroup(text.substring(0, dot), from)) {
				PhotoShare.receive(from, text.substring(dot + 1), text.substring(0, dot));
			}
			return;
		}
		if (text.length() > MAX_TEXT) {
			text = text.substring(0, MAX_TEXT);
		}
		switch (type) {
			case "mi" -> {
				// 1.3.0 metadata for the next text from this friend: <id>|<replyToId>. Older phones ignore it.
				if (friend) {
					PENDING_META.put(k, text + "|" + System.currentTimeMillis());
				}
			}
			case "m" -> {
				if (friend && !text.isEmpty()) {
					String id = "", replyTo = "", body = text;
					String meta = PENDING_META.remove(k);
					if (meta != null) {
						String[] mq = meta.split("\\|", 3);
						if (mq.length == 3 && System.currentTimeMillis() - Long.parseLong(mq[2]) < 120_000) {
							id = mq[0];
							replyTo = mq[1];
						}
					}
					// early 1.3.0 draft format: #<id>|<replyToId>|<text>
					java.util.regex.Matcher dm = DRAFT.matcher(text);
					if (id.isEmpty() && dm.matches()) {
						id = dm.group(1);
						replyTo = dm.group(2);
						body = dm.group(3);
					}
					if (!body.isEmpty()) {
						d.addMessage(from, body, false, true);
						PhoneData.Conv cv = d.conv(from);
						PhoneData.Msg mm = cv.msgs.get(cv.msgs.size() - 1);
						if (!id.isEmpty()) {
							mm.id = id;
						}
						PhoneData.Msg rp = d.byId(from, replyTo);
						if (rp != null) {
							mm.reply = rp.img != null && !rp.img.isEmpty() ? "Photo" : rp.t;
						}
						PhoneScreen.onMessage(from);
						PhoneScreen.onTyping(from, false);
						sendSignal(from, "dl", "");
						notify(Component.literal("Messages"), Component.literal(from + ": " + body), 1.4f);
					}
				}
			}
			case "rx" -> {
				// reaction: <convKey>|<msgId>|<reaction or empty to remove>
				if (friend) {
					String[] q = text.split("\\|", 3);
					if (q.length >= 2) {
						String ck = q[0].startsWith("#") ? q[0] : from;
						if (q[0].startsWith("#") && !Social.inGroup(q[0].substring(1), from)) {
							return;
						}
						PhoneData.Msg mm = d.byId(ck, q[1]);
						if (mm != null) {
							mm.react = q.length > 2 ? q[2] : "";
							d.touch();
						}
					}
				}
			}
			case "gi", "gm", "gl", "gx" -> {
				if (friend) {
					Social.receive(type, from, text);
				}
			}
			case "gv" -> {
				if (friend) {
					Games.receive(from, text);
				}
			}
			case "fr" -> {
				if (friend) {
					send(from, "ok", "");
				} else if (d.outgoing.containsKey(k)) {
					d.outgoing.remove(k);
					d.friends.put(k, from);
					d.touch();
					send(from, "ok", "");
					notify(Component.literal("Contacts"), Component.literal(from + " is now your friend"), 1.6f);
				} else if (d.incoming.size() < PhoneData.MAX_REQUESTS && !d.incoming.containsKey(k)) {
					d.incoming.put(k, from);
					d.touch();
					notify(Component.literal("Friend request"), Component.literal(from + " wants to be your friend"), 1.2f);
				}
			}
			case "ok" -> {
				if (d.outgoing.containsKey(k)) {
					d.outgoing.remove(k);
					d.friends.put(k, from);
					d.touch();
					notify(Component.literal("Contacts"), Component.literal(from + " accepted your request"), 1.6f);
				}
			}
			case "no" -> {
				if (friend) {
					d.friends.remove(k);
					d.touch();
				}
				if (d.outgoing.remove(k) != null) {
					d.touch();
				}
				if (Call.peer != null && Call.peer.equalsIgnoreCase(from)) {
					Call.end(false);
				}
			}
			case "ca" -> {
				if (friend) {
					if (Call.state != Call.State.IDLE) {
						send(from, "cn", "busy");
					} else {
						Call.incoming(from);
						notify(Component.literal("FaceTime"), Component.literal(from + " is calling (" + PhoneClient.keyName() + ")"), 0.8f);
						PhoneScreen.onCall();
					}
				}
			}
			case "cy" -> {
				if (friend && Call.state == Call.State.CALLING && from.equalsIgnoreCase(Call.peer)) {
					Call.connect();
				}
			}
			case "ty" -> {
				if (friend) {
					PhoneScreen.onTyping(from, !text.equals("0"));
				}
			}
			case "dl" -> {
				if (friend) {
					d.receipt(from, 1);
				}
			}
			case "rd" -> {
				if (friend) {
					d.receipt(from, 2);
				}
			}
			case "cn" -> {
				if (friend && Call.peer != null && from.equalsIgnoreCase(Call.peer)) {
					Call.end(false);
				}
			}
			default -> {
			}
		}
	}

	public static void notify(Component title, Component body, float pitch) {
		PhoneData d = PhoneData.get();
		Minecraft mc = Minecraft.getInstance();
		if (d.toasts) {
			if (pitch > 0) {
				Banner.push(title.getString(), body.getString(), title.getString().equals("FaceTime"));
			} else {
				SystemToast.addOrUpdate(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, title, body);
			}
		}
		if (d.sounds && pitch > 0) {
			Ver.ui(SoundEvents.NOTE_BLOCK_CHIME, pitch);
		}
	}
}
