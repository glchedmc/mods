package dev.glchd.donutpay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Persistent list of incoming payments, stored in config/donutpay/payments.json. */
public final class PaymentLog {
	public enum Filter {
		ALL("All time"),
		SESSION("This session"),
		HOUR("Last hour");

		public final String label;

		Filter(String label) {
			this.label = label;
		}
	}

	public static final class Entry {
		public long time;
		public String player = "";
		public long amount;
		public boolean test;

		public Entry() {
		}

		public Entry(long time, String player, long amount, boolean test) {
			this.time = time;
			this.player = player;
			this.amount = amount;
			this.test = test;
		}
	}

	public record Rank(int place, String player, long total, int count) {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final List<Entry> ENTRIES = new ArrayList<>();
	private static long sessionStart = System.currentTimeMillis();
	private static long lastPlayerTime;
	private static String lastPlayer = "";
	private static long lastAmount;

	private PaymentLog() {
	}

	private static Path file() {
		return DonutPayConfig.dir().resolve("payments.json");
	}

	public static synchronized void markSession() {
		sessionStart = System.currentTimeMillis();
	}

	public static synchronized long sessionStart() {
		return sessionStart;
	}

	public static synchronized void load() {
		ENTRIES.clear();
		Path f = file();
		if (!Files.exists(f)) {
			return;
		}
		try {
			List<Entry> loaded = GSON.fromJson(Files.readString(f), new TypeToken<List<Entry>>() {
			}.getType());
			if (loaded != null) {
				for (Entry e : loaded) {
					if (e != null && e.player != null && !e.player.isBlank() && e.amount > 0) {
						ENTRIES.add(e);
					}
				}
			}
		} catch (Exception e) {
			DonutPayMod.LOGGER.warn("Could not read payment log: {}", e.toString());
		}
	}

	private static synchronized void save() {
		try {
			Files.createDirectories(DonutPayConfig.dir());
			Path tmp = file().resolveSibling("payments.json.tmp");
			Files.writeString(tmp, GSON.toJson(ENTRIES));
			Files.move(tmp, file(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			try {
				Files.writeString(file(), GSON.toJson(ENTRIES));
			} catch (Exception e2) {
				DonutPayMod.LOGGER.warn("Could not save payment log: {}", e2.toString());
			}
		}
	}

	/** @return the new entry, or null if it was a duplicate or rejected */
	public static @Nullable Entry record(String player, long amount, boolean test) {
		if (player == null || player.isBlank() || amount <= 0) {
			return null;
		}
		long now = System.currentTimeMillis();
		synchronized (PaymentLog.class) {
			if (!test
				&& player.equalsIgnoreCase(lastPlayer)
				&& amount == lastAmount
				&& now - lastPlayerTime < 400) {
				return null;
			}
			lastPlayer = player;
			lastAmount = amount;
			lastPlayerTime = now;
			Entry e = new Entry(now, player, amount, test);
			ENTRIES.add(e);
			save();
			return e;
		}
	}

	public static synchronized void clear() {
		ENTRIES.clear();
		save();
	}

	public static synchronized int size() {
		return ENTRIES.size();
	}

	public static synchronized List<Entry> since(long startInclusive) {
		List<Entry> out = new ArrayList<>();
		for (Entry e : ENTRIES) {
			if (e.time >= startInclusive) {
				out.add(e);
			}
		}
		return out;
	}

	public static List<Rank> leaderboard(Filter filter, String query) {
		long start = switch (filter) {
			case ALL -> 0L;
			case SESSION -> sessionStart;
			case HOUR -> System.currentTimeMillis() - 60L * 60L * 1000L;
		};
		String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
		Map<String, long[]> totals = new HashMap<>(); // [total, count]
		Map<String, String> names = new HashMap<>();
		synchronized (PaymentLog.class) {
			for (Entry e : ENTRIES) {
				if (e.time < start) {
					continue;
				}
				String key = e.player.toLowerCase(Locale.ROOT);
				if (!q.isEmpty() && !key.contains(q)) {
					continue;
				}
				long[] t = totals.computeIfAbsent(key, k -> new long[2]);
				t[0] += e.amount;
				t[1] += 1;
				names.putIfAbsent(key, e.player);
			}
		}
		List<Rank> ranks = new ArrayList<>();
		for (var en : totals.entrySet()) {
			ranks.add(new Rank(0, names.get(en.getKey()), en.getValue()[0], (int) en.getValue()[1]));
		}
		ranks.sort(Comparator.comparingLong(Rank::total).reversed().thenComparing(r -> r.player().toLowerCase(Locale.ROOT)));
		List<Rank> numbered = new ArrayList<>(ranks.size());
		for (int i = 0; i < ranks.size(); i++) {
			Rank r = ranks.get(i);
			numbered.add(new Rank(i + 1, r.player(), r.total(), r.count()));
		}
		return numbered;
	}
}
