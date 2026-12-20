package dev.glchd.phone.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * eBay-style Player Marketplace shared between Phone and Laptop via {@code config/glchd_devices/market.json}
 * and synced with other players over hidden whispers:
 * <ul>
 *   <li>{@code mk}: {@code id|qty|price|title|itemId|desc} — publish/update listing</li>
 *   <li>{@code md}: {@code id} — remove/deactivate listing</li>
 *   <li>{@code mo}: {@code orderId|listingId|qty|note} — place order with seller</li>
 *   <li>{@code ms}: {@code orderId|status} — order status update (ACCEPTED/READY/COMPLETED/DECLINED)</li>
 *   <li>{@code mq}: empty — request active listings from online players</li>
 * </ul>
 */
public final class Market {
	public static final String LISTING = "mk", DELETE = "md", ORDER = "mo", STATUS = "ms", SYNC = "mq";
	public static final String ST_PENDING = "PENDING", ST_ACCEPTED = "ACCEPTED", ST_READY = "READY", ST_COMPLETED = "COMPLETED", ST_DECLINED = "DECLINED";
	public static final int MAX_LISTINGS = 120, MAX_ORDERS = 120;
	private static final Pattern ID_PAT = Pattern.compile("[a-z0-9]{1,14}");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final class Listing {
		public String id = "", seller = "", title = "", itemId = "", price = "", desc = "";
		public int qty = 1;
		public long created;
		public boolean active = true;
	}

	public static final class Order {
		public String id = "", listingId = "", title = "", seller = "", buyer = "", price = "", note = "";
		public int qty = 1;
		public String status = ST_PENDING;
		public long created, updated;
		public boolean qtyDeducted;
	}

	private static final class Store {
		List<Listing> listings = new ArrayList<>();
		List<Order> orders = new ArrayList<>();
		int unseen;
	}

	@FunctionalInterface
	public interface Sender {
		boolean send(String to, String type, String body);
	}

	private static Store store;
	private static long lastMtime = -1L;
	private static long lastPollMs;
	private static long lastSyncMs;
	private static int seq;
	private static @Nullable String testMe;
	private static @Nullable Sender testSender;

	private Market() {
	}

	/** Pure-Java test hooks. */
	public static void setTestHooks(@Nullable String meName, @Nullable Sender sender) {
		testMe = meName;
		testSender = sender;
		store = null;
		lastMtime = -1L;
		lastPollMs = 0L;
	}

	static String me() {
		return testMe != null ? testMe : PhoneNet.me();
	}

	private static boolean sendPacket(String to, String type, String body) {
		if (testSender != null) {
			return testSender.send(to, type, body);
		}
		return PhoneNet.sendRaw(to, type, body);
	}

	private static void notifyUser(String title, String body, float pitch) {
		if (testMe != null) {
			return;
		}
		PhoneNet.notify(Component.literal(title), Component.literal(body), pitch);
	}

	private static synchronized Store store() {
		if (store == null) {
			reloadNow();
		}
		return store;
	}

	public static synchronized void reloadNow() {
		Path f = DeviceSync.marketFile();
		Store loaded = null;
		try {
			if (Files.exists(f)) {
				loaded = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Store.class);
				lastMtime = DeviceSync.mtime(f);
			}
		} catch (Exception ignored) {
		}
		if (loaded == null) {
			loaded = new Store();
		}
		if (loaded.listings == null) {
			loaded.listings = new ArrayList<>();
		}
		if (loaded.orders == null) {
			loaded.orders = new ArrayList<>();
		}
		store = loaded;
	}

	public static synchronized void save() {
		if (store == null) {
			return;
		}
		try {
			Path f = DeviceSync.marketFile();
			DeviceSync.atomicWrite(f, GSON.toJson(store));
			lastMtime = DeviceSync.mtime(f);
		} catch (Exception ignored) {
		}
	}

	public static void tick() {
		long now = System.currentTimeMillis();
		if (now - lastPollMs >= 250) {
			lastPollMs = now;
			Path f = DeviceSync.marketFile();
			long mt = DeviceSync.mtime(f);
			if (mt > 0 && mt != lastMtime) {
				reloadNow();
			}
		}
	}

	public static String newId() {
		return "m" + Long.toString(System.currentTimeMillis() % 1_000_000_000L, 36) + Integer.toString(++seq % 1296, 36);
	}

	public static String sanitize(String s, int max) {
		if (s == null) {
			return "";
		}
		String c = PhoneNet.clean(s).replace('|', '/').replace(':', ';');
		return c.length() > max ? c.substring(0, max) : c;
	}

	public static synchronized int unseen() {
		return store().unseen;
	}

	public static synchronized void markSeen() {
		Store s = store();
		if (s.unseen != 0) {
			s.unseen = 0;
			save();
		}
	}

	public static synchronized List<Listing> activeListings(@Nullable String query) {
		String q = query == null ? "" : query.toLowerCase(Locale.ROOT).strip();
		List<Listing> out = new ArrayList<>();
		for (Listing l : store().listings) {
			if (!l.active || l.qty <= 0) {
				continue;
			}
			if (q.isEmpty()
				|| l.title.toLowerCase(Locale.ROOT).contains(q)
				|| l.seller.toLowerCase(Locale.ROOT).contains(q)
				|| l.itemId.toLowerCase(Locale.ROOT).contains(q)
				|| l.price.toLowerCase(Locale.ROOT).contains(q)
				|| l.desc.toLowerCase(Locale.ROOT).contains(q)) {
				out.add(l);
			}
		}
		out.sort((a, b) -> Long.compare(b.created, a.created));
		return out;
	}

	public static synchronized List<Order> orders() {
		List<Order> out = new ArrayList<>(store().orders);
		out.sort((a, b) -> Long.compare(b.updated, a.updated));
		return out;
	}

	public static synchronized @Nullable Listing findListing(String id) {
		for (Listing l : store().listings) {
			if (l.id.equals(id)) {
				return l;
			}
		}
		return null;
	}

	public static synchronized @Nullable Order findOrder(String id) {
		for (Order o : store().orders) {
			if (o.id.equals(id)) {
				return o;
			}
		}
		return null;
	}

	private static Set<String> recipients() {
		Set<String> out = new LinkedHashSet<>();
		if (testMe != null) {
			return out;
		}
		String self = me();
		for (String f : PhoneData.get().friends.values()) {
			if (PhoneNet.online(f) && !f.equalsIgnoreCase(self)) {
				out.add(f);
			}
		}
		// Also reach up to 12 other online players on the server who aren't blocked
		for (String n : PhoneNet.onlineNames()) {
			if (out.size() >= 16) {
				break;
			}
			if (!PhoneData.get().blocked.containsKey(PhoneData.key(n)) && !n.equalsIgnoreCase(self)) {
				out.add(n);
			}
		}
		return out;
	}

	public static String encodeListing(Listing l) {
		String body = l.id + "|" + l.qty + "|" + sanitize(l.price, 24) + "|" + sanitize(l.title, 36) + "|" + sanitize(l.itemId, 36) + "|" + sanitize(l.desc, 64);
		return body.length() > 195 ? body.substring(0, 195) : body;
	}

	/** Publish a new listing and broadcast it to online players/friends. */
	public static synchronized @Nullable Listing publish(String title, String itemId, int qty, String price, String desc) {
		String t = sanitize(title, 36);
		String pr = sanitize(price, 24);
		if (t.isEmpty() || pr.isEmpty()) {
			return null;
		}
		Listing l = new Listing();
		l.id = newId();
		l.seller = me();
		l.title = t;
		l.itemId = sanitize(itemId, 36);
		l.qty = Math.max(1, Math.min(9999, qty));
		l.price = pr;
		l.desc = sanitize(desc, 64);
		l.created = System.currentTimeMillis();
		l.active = true;
		Store s = store();
		s.listings.add(0, l);
		while (s.listings.size() > MAX_LISTINGS) {
			s.listings.remove(s.listings.size() - 1);
		}
		save();
		String payload = encodeListing(l);
		for (String to : recipients()) {
			sendPacket(to, LISTING, payload);
		}
		return l;
	}

	/** Remove your own listing and notify online players/friends. */
	public static synchronized boolean removeListing(String id) {
		Listing l = findListing(id);
		if (l == null || !l.seller.equalsIgnoreCase(me())) {
			return false;
		}
		l.active = false;
		save();
		for (String to : recipients()) {
			sendPacket(to, DELETE, l.id);
		}
		return true;
	}

	/** Place an order on a listing and send it to the seller. */
	public static synchronized @Nullable Order placeOrder(String listingId, int qty, String note) {
		Listing l = findListing(listingId);
		if (l == null || !l.active || l.qty <= 0) {
			return null;
		}
		int q = Math.max(1, Math.min(l.qty, qty));
		Order o = new Order();
		o.id = newId();
		o.listingId = l.id;
		o.title = l.title;
		o.seller = l.seller;
		o.buyer = me();
		o.qty = q;
		o.price = l.price;
		o.note = sanitize(note, 80);
		o.status = ST_PENDING;
		o.created = System.currentTimeMillis();
		o.updated = o.created;
		Store s = store();
		s.orders.add(0, o);
		while (s.orders.size() > MAX_ORDERS) {
			s.orders.remove(s.orders.size() - 1);
		}
		save();
		if (!l.seller.equalsIgnoreCase(me())) {
			String payload = o.id + "|" + o.listingId + "|" + o.qty + "|" + o.note;
			sendPacket(l.seller, ORDER, payload.length() > 195 ? payload.substring(0, 195) : payload);
		}
		return o;
	}

	/** Seller updates an order status (ACCEPTED, READY, COMPLETED, DECLINED). */
	public static synchronized boolean updateOrderStatus(String orderId, String newStatus) {
		Order o = findOrder(orderId);
		if (o == null || !o.seller.equalsIgnoreCase(me())) {
			return false;
		}
		if (!isValidTransition(o.status, newStatus)) {
			return false;
		}
		o.status = newStatus;
		o.updated = System.currentTimeMillis();
		if (ST_COMPLETED.equals(newStatus) && !o.qtyDeducted) {
			o.qtyDeducted = true;
			Listing l = findListing(o.listingId);
			if (l != null) {
				l.qty = Math.max(0, l.qty - o.qty);
				if (l.qty <= 0) {
					l.active = false;
				}
				for (String to : recipients()) {
					if (l.active) {
						sendPacket(to, LISTING, encodeListing(l));
					} else {
						sendPacket(to, DELETE, l.id);
					}
				}
			}
		}
		save();
		if (!o.buyer.equalsIgnoreCase(me())) {
			sendPacket(o.buyer, STATUS, o.id + "|" + newStatus);
		}
		return true;
	}

	public static boolean isValidTransition(String from, String to) {
		if (ST_PENDING.equals(from)) {
			return ST_ACCEPTED.equals(to) || ST_DECLINED.equals(to) || ST_COMPLETED.equals(to);
		}
		if (ST_ACCEPTED.equals(from)) {
			return ST_READY.equals(to) || ST_COMPLETED.equals(to) || ST_DECLINED.equals(to);
		}
		if (ST_READY.equals(from)) {
			return ST_COMPLETED.equals(to) || ST_DECLINED.equals(to);
		}
		return false;
	}

	/** Request active listings from online players/friends (throttled). */
	public static void requestSync(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && now - lastSyncMs < 20_000) {
			return;
		}
		lastSyncMs = now;
		for (String to : recipients()) {
			sendPacket(to, SYNC, "");
		}
	}

	/** Receive a marketplace whisper packet from another player. */
	public static synchronized void receive(String from, String type, String text) {
		switch (type) {
			case LISTING -> {
				String[] p = text.split("\\|", 6);
				if (p.length < 4 || !ID_PAT.matcher(p[0]).matches()) {
					return;
				}
				int qty;
				try {
					qty = Integer.parseInt(p[1]);
				} catch (NumberFormatException e) {
					return;
				}
				if (qty <= 0) {
					return;
				}
				Listing l = findListing(p[0]);
				boolean fresh = l == null;
				if (fresh) {
					l = new Listing();
					l.id = p[0];
					l.seller = from;
					l.created = System.currentTimeMillis();
					store().listings.add(0, l);
					while (store().listings.size() > MAX_LISTINGS) {
						store().listings.remove(store().listings.size() - 1);
					}
				} else if (!l.seller.equalsIgnoreCase(from)) {
					return;
				}
				l.qty = Math.min(9999, qty);
				l.price = sanitize(p[2], 24);
				l.title = sanitize(p[3], 36);
				l.itemId = p.length > 4 ? sanitize(p[4], 36) : "";
				l.desc = p.length > 5 ? sanitize(p[5], 64) : "";
				l.active = true;
				save();
			}
			case DELETE -> {
				Listing l = findListing(text.strip());
				if (l != null && l.seller.equalsIgnoreCase(from)) {
					l.active = false;
					save();
				}
			}
			case ORDER -> {
				String[] p = text.split("\\|", 4);
				if (p.length < 3 || !ID_PAT.matcher(p[0]).matches() || !ID_PAT.matcher(p[1]).matches()) {
					return;
				}
				Listing l = findListing(p[1]);
				if (l == null || !l.seller.equalsIgnoreCase(me()) || !l.active || l.qty <= 0) {
					return;
				}
				if (findOrder(p[0]) != null) {
					return;
				}
				int qty;
				try {
					qty = Integer.parseInt(p[2]);
				} catch (NumberFormatException e) {
					return;
				}
				Order o = new Order();
				o.id = p[0];
				o.listingId = l.id;
				o.title = l.title;
				o.seller = me();
				o.buyer = from;
				o.qty = Math.max(1, Math.min(l.qty, qty));
				o.price = l.price;
				o.note = p.length > 3 ? sanitize(p[3], 80) : "";
				o.status = ST_PENDING;
				o.created = System.currentTimeMillis();
				o.updated = o.created;
				Store s = store();
				s.orders.add(0, o);
				s.unseen++;
				while (s.orders.size() > MAX_ORDERS) {
					s.orders.remove(s.orders.size() - 1);
				}
				save();
				notifyUser("Market Order", from + " ordered " + o.qty + "x " + o.title, 1.5f);
			}
			case STATUS -> {
				String[] p = text.split("\\|", 2);
				if (p.length != 2) {
					return;
				}
				Order o = findOrder(p[0]);
				if (o == null || !o.seller.equalsIgnoreCase(from)) {
					return;
				}
				String ns = p[1].strip();
				if (!isValidTransition(o.status, ns)) {
					return;
				}
				o.status = ns;
				o.updated = System.currentTimeMillis();
				if (ST_COMPLETED.equals(ns) && !o.qtyDeducted) {
					o.qtyDeducted = true;
					Listing l = findListing(o.listingId);
					if (l != null) {
						l.qty = Math.max(0, l.qty - o.qty);
						if (l.qty <= 0) {
							l.active = false;
						}
					}
				}
				store().unseen++;
				save();
				notifyUser("Market Order", o.title + " -> " + ns, 1.4f);
			}
			case SYNC -> {
				// Reply with up to 6 of our active listings
				int sent = 0;
				for (Listing l : store().listings) {
					if (l.active && l.qty > 0 && l.seller.equalsIgnoreCase(me())) {
						sendPacket(from, LISTING, encodeListing(l));
						if (++sent >= 6) {
							break;
						}
					}
				}
			}
		}
	}
}
