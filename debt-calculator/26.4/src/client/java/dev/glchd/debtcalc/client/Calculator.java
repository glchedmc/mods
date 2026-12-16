package dev.glchd.debtcalc.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.core.component.DataComponents;

/** Turns inventory and ender chest contents into a suggested payment. Pure calculation; never touches real items. */
public final class Calculator {
	private Calculator() {
	}

	public enum Source { INVENTORY, ENDER_CHEST }

	/** One kind of item in one place. */
	public static final class Entry {
		public final String id;
		public final String name;
		public final Source source;
		public int count;
		public ItemStack icon;

		public Entry(String id, String name, Source source, int count, ItemStack icon) {
			this.id = id;
			this.name = name;
			this.source = source;
			this.count = count;
			this.icon = icon;
		}

		public double unit() {
			return DebtData.get().worthOf(id);
		}
	}

	public static final class Pick {
		public final Entry entry;
		public final int count;

		public Pick(Entry entry, int count) {
			this.entry = entry;
			this.count = count;
		}
	}

	public static final class Result {
		public final List<Pick> picks = new ArrayList<>();
		public double total;
		public double owed;
		public double available;
		public boolean enough;

		public double shortfall() {
			return Math.max(0, owed - total);
		}
	}

	public static String idOf(ItemStack s) {
		Identifier id = BuiltInRegistries.ITEM.getKey(s.getItem());
		return id == null ? "minecraft:air" : id.toString();
	}

	/** Merge stacks of the same item per source, adding container contents as their own entries when enabled. */
	public static List<Entry> entries(List<ItemStack> stacks, Source source) {
		Map<String, Entry> map = new LinkedHashMap<>();
		for (ItemStack s : stacks) {
			add(map, s, source, 0);
		}
		return new ArrayList<>(map.values());
	}

	private static void add(Map<String, Entry> map, ItemStack s, Source source, int depth) {
		if (s == null || s.isEmpty()) {
			return;
		}
		String id = idOf(s);
		Entry e = map.get(id);
		if (e == null) {
			map.put(id, new Entry(id, s.getHoverName().getString(), source, s.getCount(), s.copyWithCount(1)));
		} else {
			e.count += s.getCount();
		}
		if (DebtData.get().countContents && depth < 2) {
			ItemContainerContents c = s.get(DataComponents.CONTAINER);
			if (c != null) {
				c.nonEmptyItemCopyStream().forEach(inner -> add(map, inner.copyWithCount(inner.getCount() * s.getCount()), source, depth + 1));
			}
			BundleContents b = s.get(DataComponents.BUNDLE_CONTENTS);
			if (b != null) {
				b.itemCopies().forEach(inner -> add(map, inner.copyWithCount(inner.getCount() * s.getCount()), source, depth + 1));
			}
		}
	}

	/**
	 * Suggest items whose total worth covers {@code owed}, with the smallest overshoot; ties prefer inventory items and fewer
	 * stacks. Uses a bounded knapsack on hundredths; falls back to a greedy pick when the numbers get huge.
	 */
	public static Result suggest(List<Entry> entries, double owed) {
		Result r = new Result();
		r.owed = owed;
		List<Entry> usable = new ArrayList<>();
		for (Entry e : entries) {
			if (e.unit() > 0 && e.count > 0) {
				usable.add(e);
				r.available += e.unit() * e.count;
			}
		}
		if (owed <= 0) {
			r.enough = true;
			return r;
		}
		long target = Math.round(owed * 100);
		int n = usable.size();
		long[] unit = new long[n];
		boolean ok = n > 0 && target <= 2_000_000;
		for (int i = 0; i < n; i++) {
			unit[i] = Math.max(1, Math.round(usable.get(i).unit() * 100));
		}
		if (r.available + 1e-9 < owed) {
			// Not enough: suggest everything of worth.
			for (Entry e : usable) {
				r.picks.add(new Pick(e, e.count));
				r.total += e.unit() * e.count;
			}
			r.enough = false;
			sortPicks(r);
			return r;
		}
		if (ok) {
			int T = (int) target;
			long maxUnit = 1;
			for (long u : unit) {
				maxUnit = Math.max(maxUnit, u);
			}
			int S = (int) Math.min(4_000_000L, T + maxUnit);
			int INF = Integer.MAX_VALUE / 4;
			int[] best = new int[S + 1];
			int[] ender = new int[S + 1];
			java.util.Arrays.fill(best, INF);
			best[0] = 0;
			short[][] choice = new short[n][];
			for (int i = 0; i < n; i++) {
				int[] nb = best.clone();
				int[] ne = ender.clone();
				short[] ch = new short[S + 1];
				Entry e = usable.get(i);
				int cnt = (int) Math.min(e.count, S / unit[i] + 1);
				int isEnder = e.source == Source.ENDER_CHEST ? 1 : 0;
				for (int s = 0; s <= S; s++) {
					if (best[s] >= INF) {
						continue;
					}
					for (int k = 1; k <= cnt; k++) {
						long ns = s + k * unit[i];
						if (ns > S) {
							break;
						}
						int cand = best[s] + k;
						int candE = ender[s] + k * isEnder;
						if (cand < nb[(int) ns] || (cand == nb[(int) ns] && candE < ne[(int) ns])) {
							nb[(int) ns] = cand;
							ne[(int) ns] = candE;
							ch[(int) ns] = (short) k;
						}
					}
				}
				choice[i] = ch;
				best = nb;
				ender = ne;
			}
			// Smallest sum at or above the target; among equal sums, the DP already keeps the fewest items.
			int pick = -1;
			for (int s = T; s <= S; s++) {
				if (best[s] < INF) {
					pick = s;
					break;
				}
			}
			if (pick >= 0) {
				int s = pick;
				for (int i = n - 1; i >= 0 && s > 0; i--) {
					int k = choice[i][s];
					if (k > 0) {
						Entry e = usable.get(i);
						r.picks.add(new Pick(e, k));
						r.total += e.unit() * k;
						s = (int) Math.max(0, s - k * unit[i]);
					}
				}
				r.enough = true;
				sortPicks(r);
				return r;
			}
		}
		// Greedy fallback: biggest items first, then trim extras.
		usable.sort(Comparator.comparingDouble(Entry::unit).reversed());
		Map<Entry, Integer> take = new HashMap<>();
		double total = 0;
		for (Entry e : usable) {
			if (total + 1e-9 >= owed) {
				break;
			}
			int need = (int) Math.ceil((owed - total) / e.unit() - 1e-9);
			int k = Math.min(e.count, Math.max(1, need));
			take.put(e, k);
			total += k * e.unit();
		}
		for (Entry e : usable) {
			int k = take.getOrDefault(e, 0);
			while (k > 0 && total - e.unit() + 1e-9 >= owed) {
				k--;
				total -= e.unit();
			}
			if (k > 0) {
				r.picks.add(new Pick(e, k));
			}
		}
		r.total = total;
		r.enough = total + 1e-9 >= owed;
		sortPicks(r);
		return r;
	}

	private static void sortPicks(Result r) {
		r.picks.sort(Comparator.comparing((Pick p) -> p.entry.source.ordinal()).thenComparing(p -> -p.entry.unit() * p.count));
	}

	public static String describe(Result r) {
		if (r.picks.isEmpty()) {
			return "nothing";
		}
		StringBuilder sb = new StringBuilder();
		for (Pick p : r.picks) {
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(p.count).append("x ").append(p.entry.name).append(p.entry.source == Source.ENDER_CHEST ? " (ender chest)" : " (inventory)");
		}
		return sb.toString();
	}
}
