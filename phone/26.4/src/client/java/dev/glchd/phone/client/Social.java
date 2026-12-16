package dev.glchd.phone.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Group chats, reactions and replies, all over the hidden whisper channel between friends.
 * Group packets: gi = invite/update (id|name|owner|m1,m2..), gm = text (id|msgId|replyTo|senderShown|text), gl = leave.
 */
public final class Social {
	private Social() {
	}

	public static String convKey(String gid) {
		return "#" + gid;
	}

	public static boolean inGroup(String gid, String who) {
		PhoneData.Group g = PhoneData.get().groups.get(gid);
		if (g == null) {
			return false;
		}
		for (String m : g.members) {
			if (m.equalsIgnoreCase(who)) {
				return true;
			}
		}
		return false;
	}

	private static String members(PhoneData.Group g) {
		return String.join(",", g.members);
	}

	/** Create a group with the given friends and tell them. */
	public static String create(String name, List<String> friends) {
		PhoneData d = PhoneData.get();
		String gid = PhoneData.newId();
		PhoneData.Group g = new PhoneData.Group();
		g.name = name.isEmpty() ? "Group" : name;
		g.owner = PhoneNet.me();
		g.members.add(PhoneNet.me());
		for (String f : friends) {
			if (d.isFriend(f) && !g.members.contains(f)) {
				g.members.add(f);
			}
		}
		d.groups.put(gid, g);
		d.touch();
		String body = gid + "|" + g.name.replace("|", " ") + "|" + g.owner + "|" + members(g);
		for (String m : g.members) {
			if (!m.equalsIgnoreCase(PhoneNet.me())) {
				PhoneNet.send(m, "gi", body);
			}
		}
		return gid;
	}

	public static void sendGroup(String gid, String text, String replyTo) {
		PhoneData d = PhoneData.get();
		PhoneData.Group g = d.groups.get(gid);
		if (g == null) {
			return;
		}
		String id = PhoneData.newId();
		boolean any = false;
		for (String m : g.members) {
			if (!m.equalsIgnoreCase(PhoneNet.me()) && d.isFriend(m)) {
				any |= PhoneNet.send(m, "gm", gid + "|" + id + "|" + replyTo + "|" + text);
			}
		}
		d.addMessage(convKey(gid), text, true, any);
		PhoneData.Conv c = d.conv(convKey(gid));
		PhoneData.Msg mm = c.msgs.get(c.msgs.size() - 1);
		mm.id = id;
		mm.from = PhoneNet.me();
		PhoneData.Msg rp = d.byId(convKey(gid), replyTo);
		if (rp != null) {
			mm.reply = rp.t;
		}
	}

	public static void leave(String gid) {
		PhoneData d = PhoneData.get();
		PhoneData.Group g = d.groups.get(gid);
		if (g != null) {
			for (String m : g.members) {
				if (!m.equalsIgnoreCase(PhoneNet.me()) && d.isFriend(m)) {
					PhoneNet.send(m, "gl", gid);
				}
			}
		}
		d.groups.remove(gid);
		d.convs.remove(convKey(gid));
		d.touch();
	}

	/** Send or clear a reaction on a message. convKey is a friend name or "#gid". */
	public static void react(String convKey, PhoneData.Msg m, String react) {
		m.react = m.react.equals(react) ? "" : react;
		PhoneData.get().touch();
		PhoneData d = PhoneData.get();
		String body = convKey + "|" + m.id + "|" + m.react;
		if (convKey.startsWith("#")) {
			PhoneData.Group g = d.groups.get(convKey.substring(1));
			if (g != null) {
				for (String p : g.members) {
					if (!p.equalsIgnoreCase(PhoneNet.me()) && d.isFriend(p)) {
						PhoneNet.sendSignal(p, "rx", body);
					}
				}
			}
		} else {
			PhoneNet.sendSignal(convKey, "rx", body);
		}
	}

	static void receive(String type, String from, String text) {
		PhoneData d = PhoneData.get();
		String[] q = text.split("\\|", 5);
		if (q.length == 0 || !q[0].matches("[a-z0-9]{1,16}")) {
			return;
		}
		String gid = q[0];
		switch (type) {
			case "gi" -> {
				if (q.length < 4) {
					return;
				}
				List<String> ms = new ArrayList<>();
				for (String m : q[3].split(",")) {
					if (m.matches("[A-Za-z0-9_.]{1,17}") && (d.isFriend(m) || m.equalsIgnoreCase(PhoneNet.me()) || m.equalsIgnoreCase(from))) {
						ms.add(m);
					}
				}
				if (!ms.stream().anyMatch(m -> m.equalsIgnoreCase(PhoneNet.me()))) {
					return;
				}
				PhoneData.Group g = d.groups.get(gid);
				boolean isNew = g == null;
				if (g == null) {
					if (d.groups.size() >= 30) {
						return;
					}
					g = new PhoneData.Group();
					d.groups.put(gid, g);
				} else if (!inGroup(gid, from)) {
					return;
				}
				g.name = q[1].isEmpty() ? "Group" : q[1];
				g.owner = q[2];
				g.members = ms;
				d.touch();
				if (isNew) {
					PhoneNet.notify(Component.literal("Messages"), Component.literal(from + " added you to " + g.name), 1.4f);
				}
			}
			case "gm" -> {
				if (q.length < 4 || !inGroup(gid, from)) {
					return;
				}
				String ck = convKey(gid);
				String body = q[3];
				if (body.isEmpty()) {
					return;
				}
				d.addMessage(ck, body, false, true);
				PhoneData.Conv c = d.conv(ck);
				PhoneData.Msg mm = c.msgs.get(c.msgs.size() - 1);
				mm.id = q[1];
				mm.from = from;
				PhoneData.Msg rp = d.byId(ck, q[2]);
				if (rp != null) {
					mm.reply = rp.t;
				}
				PhoneScreen.onMessage(ck);
				PhoneData.Group g = d.groups.get(gid);
				PhoneNet.notify(Component.literal("Messages"), Component.literal((g == null ? "Group" : g.name) + " - " + from + ": " + body), 1.4f);
			}
			case "gl" -> {
				PhoneData.Group g = d.groups.get(gid);
				if (g != null && inGroup(gid, from)) {
					g.members.removeIf(m -> m.equalsIgnoreCase(from));
					d.addMessage(convKey(gid), from + " left the group", false, true);
					d.touch();
				}
			}
			default -> {
			}
		}
	}
}
