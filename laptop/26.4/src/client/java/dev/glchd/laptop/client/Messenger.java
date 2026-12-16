package dev.glchd.laptop.client;

import dev.glchd.laptop.LaptopMod;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * Messages + FaceTime back end. With the Phone mod installed the laptop uses Phone's own friends, chats and calls (one
 * shared inbox, Phone keeps the chat hook). Without it the laptop runs the same protocol itself (LaptopNet).
 */
public abstract class Messenger {
	public record Line(String text, boolean mine, boolean ok, long ts) {
	}

	private static @Nullable Messenger instance;

	public static Messenger get() {
		if (instance == null) {
			Messenger m = null;
			if (FabricLoader.getInstance().isModLoaded("phone")) {
				try {
					m = new PhoneBridge();
					LaptopMod.LOGGER.info("Laptop: Phone mod found, sharing its friends, chats and FaceTime");
				} catch (Throwable t) {
					LaptopMod.LOGGER.warn("Laptop: could not link to the Phone mod, using the laptop's own inbox", t);
				}
			}
			instance = m != null ? m : new Own();
		}
		return instance;
	}

	public static boolean phoneLinked() {
		return get() instanceof PhoneBridge;
	}

	public abstract List<String> friends();

	public abstract List<String> requests();

	public abstract List<String> pending();

	public abstract List<Line> thread(String name);

	public abstract int unread(String name);

	public int totalUnread() {
		int n = 0;
		for (String f : friends()) {
			n += unread(f);
		}
		return n;
	}

	public abstract void markRead(String name);

	public abstract boolean send(String to, String text);

	public abstract boolean typing(String name);

	public abstract void sendTyping(String to, boolean on);

	public abstract void request(String name);

	public abstract void accept(String name);

	public abstract void decline(String name);

	/** IDLE, CALLING, RINGING or ACTIVE. */
	public abstract String callState();

	public abstract @Nullable String callPeer();

	public abstract void call(String friend);

	public abstract void answer();

	public abstract void hangUp();

	public abstract long callSeconds();

	// ============================================================================================ laptop's own
	static final class Own extends Messenger {
		@Override
		public List<String> friends() {
			return new ArrayList<>(LaptopData.get().friends.values());
		}

		@Override
		public List<String> requests() {
			return new ArrayList<>(LaptopData.get().incoming.values());
		}

		@Override
		public List<String> pending() {
			return new ArrayList<>(LaptopData.get().outgoing.values());
		}

		@Override
		public List<Line> thread(String name) {
			List<Line> l = new ArrayList<>();
			LaptopData.Conv c = LaptopData.get().convs.get(LaptopData.key(name));
			if (c != null) {
				for (LaptopData.Msg m : c.msgs) {
					l.add(new Line(m.t, m.mine, m.ok, m.ts));
				}
			}
			return l;
		}

		@Override
		public int unread(String name) {
			LaptopData.Conv c = LaptopData.get().convs.get(LaptopData.key(name));
			return c == null ? 0 : c.unread;
		}

		@Override
		public void markRead(String name) {
			LaptopData.Conv c = LaptopData.get().convs.get(LaptopData.key(name));
			if (c != null && c.unread > 0) {
				c.unread = 0;
				LaptopData.touch();
				LaptopNet.send(name, "rd", "");
			}
		}

		@Override
		public boolean send(String to, String text) {
			String t = LaptopNet.clean(text);
			if (t.isEmpty()) {
				return false;
			}
			if (t.length() > LaptopNet.MAX_TEXT) {
				t = t.substring(0, LaptopNet.MAX_TEXT);
			}
			boolean ok = LaptopNet.send(to, "m", t);
			LaptopData.get().addMessage(to, t, true, ok);
			return ok;
		}

		@Override
		public boolean typing(String name) {
			Long t = LaptopNet.TYPING.get(LaptopData.key(name));
			return t != null && System.currentTimeMillis() - t < 8000;
		}

		@Override
		public void sendTyping(String to, boolean on) {
			LaptopNet.send(to, "ty", on ? "1" : "0");
		}

		@Override
		public void request(String name) {
			LaptopData d = LaptopData.get();
			String k = LaptopData.key(name);
			if (d.incoming.containsKey(k)) {
				accept(name);
				return;
			}
			d.outgoing.put(k, name);
			LaptopData.touch();
			LaptopNet.send(name, "fr", "");
		}

		@Override
		public void accept(String name) {
			LaptopData d = LaptopData.get();
			String k = LaptopData.key(name);
			String n = d.incoming.remove(k);
			d.friends.put(k, n != null ? n : name);
			LaptopData.touch();
			LaptopNet.send(name, "ok", "");
		}

		@Override
		public void decline(String name) {
			LaptopData d = LaptopData.get();
			d.incoming.remove(LaptopData.key(name));
			LaptopData.touch();
		}

		@Override
		public String callState() {
			return LaptopCall.state.name();
		}

		@Override
		public @Nullable String callPeer() {
			return LaptopCall.peer;
		}

		@Override
		public void call(String friend) {
			LaptopCall.start(friend);
		}

		@Override
		public void answer() {
			LaptopCall.accept();
		}

		@Override
		public void hangUp() {
			LaptopCall.end(true);
		}

		@Override
		public long callSeconds() {
			return Math.max(0, (System.currentTimeMillis() - LaptopCall.startedActive) / 1000);
		}
	}

	// ============================================================================================ Phone mod link
	/** Reflection link to Phone's public classes (PhoneData, PhoneNet, Call). Nothing in Phone is changed. */
	static final class PhoneBridge extends Messenger {
		private final Method get, addMessage, send, callStart, callAccept, callEnd;
		private final Field friends, incoming, outgoing, convs, msgs, unread, mT, mMine, mOk, mTs, state, peer, startedActive;
		private final @Nullable Method touch;
		private final @Nullable Field mImg;

		PhoneBridge() throws Exception {
			Class<?> pd = Class.forName("dev.glchd.phone.client.PhoneData");
			Class<?> conv = Class.forName("dev.glchd.phone.client.PhoneData$Conv");
			Class<?> msg = Class.forName("dev.glchd.phone.client.PhoneData$Msg");
			Class<?> net = Class.forName("dev.glchd.phone.client.PhoneNet");
			Class<?> call = Class.forName("dev.glchd.phone.client.Call");
			get = pd.getMethod("get");
			addMessage = pd.getMethod("addMessage", String.class, String.class, boolean.class, boolean.class);
			Method t = null;
			try {
				t = pd.getMethod("touch");
			} catch (NoSuchMethodException ignored) {
			}
			touch = t;
			friends = pd.getField("friends");
			incoming = pd.getField("incoming");
			outgoing = pd.getField("outgoing");
			convs = pd.getField("convs");
			msgs = conv.getField("msgs");
			unread = conv.getField("unread");
			mT = msg.getField("t");
			mMine = msg.getField("mine");
			mOk = msg.getField("ok");
			mTs = msg.getField("ts");
			Field img = null;
			try {
				img = msg.getField("img");
			} catch (NoSuchFieldException ignored) {
			}
			mImg = img;
			send = net.getMethod("send", String.class, String.class, String.class);
			callStart = call.getMethod("start", String.class);
			callAccept = call.getMethod("accept");
			callEnd = call.getMethod("end", boolean.class);
			state = call.getField("state");
			peer = call.getField("peer");
			startedActive = call.getField("startedActive");
			get.invoke(null);
		}

		private Object data() throws Exception {
			return get.invoke(null);
		}

		@SuppressWarnings("unchecked")
		private Map<String, Object> map(Field f) {
			try {
				return (Map<String, Object>) f.get(data());
			} catch (Exception e) {
				return Map.of();
			}
		}

		private void touched() {
			try {
				if (touch != null) {
					touch.invoke(data());
				}
			} catch (Exception ignored) {
			}
		}

		private void net(String to, String type, String text) {
			try {
				send.invoke(null, to, type, text);
			} catch (Exception ignored) {
			}
		}

		@Override
		public List<String> friends() {
			List<String> l = new ArrayList<>();
			for (Object o : map(friends).values()) {
				l.add(String.valueOf(o));
			}
			return l;
		}

		@Override
		public List<String> requests() {
			List<String> l = new ArrayList<>();
			for (Object o : map(incoming).values()) {
				l.add(String.valueOf(o));
			}
			return l;
		}

		@Override
		public List<String> pending() {
			List<String> l = new ArrayList<>();
			for (Object o : map(outgoing).values()) {
				l.add(String.valueOf(o));
			}
			return l;
		}

		private @Nullable Object conv(String name) {
			return map(convs).get(LaptopData.key(name));
		}

		@Override
		public List<Line> thread(String name) {
			List<Line> l = new ArrayList<>();
			try {
				Object c = conv(name);
				if (c != null) {
					for (Object m : (List<?>) msgs.get(c)) {
						String text = (String) mT.get(m);
						if (mImg != null) {
							Object img = mImg.get(m);
							if (img instanceof String s && !s.isEmpty() && (text == null || text.isEmpty())) {
								text = "[Photo - open it on the Phone]";
							}
						}
						l.add(new Line(text == null ? "" : text, mMine.getBoolean(m), mOk.getBoolean(m), mTs.getLong(m)));
					}
				}
			} catch (Exception ignored) {
			}
			return l;
		}

		@Override
		public int unread(String name) {
			try {
				Object c = conv(name);
				return c == null ? 0 : unread.getInt(c);
			} catch (Exception e) {
				return 0;
			}
		}

		@Override
		public void markRead(String name) {
			try {
				Object c = conv(name);
				if (c != null && unread.getInt(c) > 0) {
					unread.setInt(c, 0);
					touched();
					net(name, "rd", "");
				}
			} catch (Exception ignored) {
			}
		}

		@Override
		public boolean send(String to, String text) {
			String t = LaptopNet.clean(text);
			if (t.isEmpty()) {
				return false;
			}
			if (t.length() > LaptopNet.MAX_TEXT) {
				t = t.substring(0, LaptopNet.MAX_TEXT);
			}
			boolean ok;
			try {
				ok = (boolean) send.invoke(null, to, "m", t);
				addMessage.invoke(data(), to, t, true, ok);
			} catch (Exception e) {
				ok = false;
			}
			return ok;
		}

		@Override
		public boolean typing(String name) {
			return false;
		}

		@Override
		public void sendTyping(String to, boolean on) {
			net(to, "ty", on ? "1" : "0");
		}

		@Override
		public void request(String name) {
			String k = LaptopData.key(name);
			if (map(incoming).containsKey(k)) {
				accept(name);
				return;
			}
			map(outgoing).put(k, name);
			touched();
			net(name, "fr", "");
		}

		@Override
		public void accept(String name) {
			String k = LaptopData.key(name);
			Object n = map(incoming).remove(k);
			map(friends).put(k, n != null ? n : name);
			touched();
			net(name, "ok", "");
		}

		@Override
		public void decline(String name) {
			map(incoming).remove(LaptopData.key(name));
			touched();
		}

		@Override
		public String callState() {
			try {
				return String.valueOf(state.get(null));
			} catch (Exception e) {
				return "IDLE";
			}
		}

		@Override
		public @Nullable String callPeer() {
			try {
				return (String) peer.get(null);
			} catch (Exception e) {
				return null;
			}
		}

		@Override
		public void call(String friend) {
			try {
				callStart.invoke(null, friend);
			} catch (Exception ignored) {
			}
		}

		@Override
		public void answer() {
			try {
				callAccept.invoke(null);
			} catch (Exception ignored) {
			}
		}

		@Override
		public void hangUp() {
			try {
				callEnd.invoke(null, true);
			} catch (Exception ignored) {
			}
		}

		@Override
		public long callSeconds() {
			try {
				return Math.max(0, (System.currentTimeMillis() - startedActive.getLong(null)) / 1000);
			} catch (Exception e) {
				return 0;
			}
		}
	}
}
