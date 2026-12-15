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
	}

	// ============================================================================================ incoming
	/** Chat hook: returns false to hide the chat line. signed = a real player chat message (never trusted). */
	public static boolean allow(Component message, boolean signed) {
		PhoneData d = PhoneData.get();
		if (!d.enabled) {
			return true;
		}
		String full = message.getString();
		int i = full.indexOf(MARK);
		if (i < 0) {
			return true;
		}
		if (signed) {
			return false;
		}
		try {
			handle(full.substring(0, i), full.substring(i + MARK.length()));
		} catch (RuntimeException ignored) {
		}
		return false;
	}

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
		if (d.blocked.containsKey(k) || !senderChecksOut(pre, from) || flooded(from)) {
			return;
		}
		text = clean(text);
		if (text.length() > MAX_TEXT) {
			text = text.substring(0, MAX_TEXT);
		}
		boolean friend = d.isFriend(from);
		switch (type) {
			case "m" -> {
				if (friend && !text.isEmpty()) {
					d.addMessage(from, text, false, true);
					PhoneScreen.onMessage(from);
					notify(Component.literal("Messages"), Component.literal(from + ": " + text), 1.4f);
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
