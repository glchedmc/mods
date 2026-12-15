package dev.glchd.donutpay;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Live auction / loot-drop timer and bid totals for the current item. */
public final class AuctionState {
	public enum Mode {
		BLOCK_AUCTION("Block Auction"),
		LOOT_DROP("Loot Drop Early Access");

		public final String label;

		Mode(String label) {
			this.label = label;
		}
	}

	public enum Phase {
		IDLE,
		RUNNING,
		PAUSED,
		ENDED
	}

	public record Bidder(String player, long total, int count) {
	}

	private static final AuctionState INSTANCE = new AuctionState();

	private Phase phase = Phase.IDLE;
	private Mode mode = Mode.BLOCK_AUCTION;
	private ItemStack item = ItemStack.EMPTY;
	private long startedAt;
	private long endAt;
	private long remainingWhenPaused;
	private @Nullable Bidder winner;
	private final List<PaymentLog.Entry> bids = new ArrayList<>();
	private boolean sectionVisible = true;

	public static AuctionState get() {
		return INSTANCE;
	}

	public Phase phase() {
		return phase;
	}

	public Mode mode() {
		return mode;
	}

	public void setMode(Mode mode) {
		this.mode = mode;
		DonutPayConfig cfg = DonutPayConfig.get();
		cfg.setMode(mode);
		DonutPayConfig.save();
	}

	public ItemStack item() {
		return item;
	}

	public void setItem(ItemStack stack) {
		item = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
		DonutPayConfig cfg = DonutPayConfig.get();
		cfg.setAuctionItem(item);
		DonutPayConfig.save();
	}

	public boolean sectionVisible() {
		return sectionVisible;
	}

	public void setSectionVisible(boolean visible) {
		sectionVisible = visible;
		DonutPayConfig cfg = DonutPayConfig.get();
		cfg.auctionSectionVisible = visible;
		DonutPayConfig.save();
	}

	/** Hydrate mode, item and visibility from config after load. */
	public void hydrate(DonutPayConfig cfg) {
		mode = cfg.mode();
		item = cfg.auctionItem();
		sectionVisible = cfg.auctionSectionVisible;
	}

	public @Nullable Bidder winner() {
		return winner;
	}

	public synchronized void start() {
		int duration = Money.clampDuration(DonutPayConfig.get().auctionDurationSec);
		long now = System.currentTimeMillis();
		if (phase == Phase.PAUSED) {
			endAt = now + remainingWhenPaused;
			phase = Phase.RUNNING;
			return;
		}
		bids.clear();
		winner = null;
		startedAt = now;
		endAt = now + duration * 1000L;
		phase = Phase.RUNNING;
	}

	public synchronized void pause() {
		if (phase != Phase.RUNNING) {
			return;
		}
		tick();
		if (phase != Phase.RUNNING) {
			return;
		}
		remainingWhenPaused = Math.max(0, endAt - System.currentTimeMillis());
		phase = Phase.PAUSED;
	}

	public synchronized void reset() {
		bids.clear();
		winner = null;
		startedAt = 0;
		endAt = 0;
		remainingWhenPaused = 0;
		phase = Phase.IDLE;
	}

	public synchronized void addSeconds(int sec) {
		if (phase == Phase.RUNNING) {
			endAt += sec * 1000L;
		} else if (phase == Phase.PAUSED) {
			remainingWhenPaused += sec * 1000L;
		} else {
			DonutPayConfig cfg = DonutPayConfig.get();
			cfg.setDuration(cfg.auctionDurationSec + sec);
			DonutPayConfig.save();
		}
	}

	public synchronized void tick() {
		if (phase != Phase.RUNNING) {
			return;
		}
		if (System.currentTimeMillis() >= endAt) {
			endAt = System.currentTimeMillis();
			winner = overallLeader();
			phase = Phase.ENDED;
		}
	}

	public synchronized void onPayment(PaymentLog.Entry entry) {
		if (phase == Phase.RUNNING || phase == Phase.PAUSED) {
			bids.add(entry);
		}
	}

	/** Remaining milliseconds for the countdown, or the configured length when idle. */
	public synchronized long remainingMillis() {
		return switch (phase) {
			case RUNNING -> Math.max(0, endAt - System.currentTimeMillis());
			case PAUSED -> Math.max(0, remainingWhenPaused);
			case ENDED -> 0;
			case IDLE -> DonutPayConfig.get().auctionDurationSec * 1000L;
		};
	}

	public synchronized int remainingSeconds() {
		return (int) Math.ceil(remainingMillis() / 1000.0);
	}

	public synchronized List<PaymentLog.Entry> bids() {
		return new ArrayList<>(bids);
	}

	public synchronized @Nullable Bidder overallLeader() {
		return leaderSince(0L);
	}

	public synchronized @Nullable Bidder windowLeader() {
		int window = DonutPayConfig.get().bidWindowSec;
		long start = System.currentTimeMillis() - window * 1000L;
		if (phase == Phase.ENDED) {
			start = endAt - window * 1000L;
		} else if (phase == Phase.PAUSED) {
			start = System.currentTimeMillis() - remainingWhenPaused - window * 1000L;
			// During pause, "now" is frozen at the pause moment for the window? Use wall clock minus window still,
			// so the window keeps sliding even while paused. That's fine for a stream.
			start = System.currentTimeMillis() - window * 1000L;
		}
		if (startedAt > 0) {
			start = Math.max(start, startedAt);
		}
		return leaderSince(start);
	}

	private @Nullable Bidder leaderSince(long startInclusive) {
		Map<String, long[]> totals = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (PaymentLog.Entry e : bids) {
			if (e.time < startInclusive) {
				continue;
			}
			String key = e.player.toLowerCase(java.util.Locale.ROOT);
			long[] t = totals.computeIfAbsent(key, k -> new long[2]);
			t[0] += e.amount;
			t[1] += 1;
			names.putIfAbsent(key, e.player);
		}
		return totals.entrySet().stream()
			.max(Comparator.comparingLong((Map.Entry<String, long[]> e) -> e.getValue()[0])
				.thenComparingLong(e -> e.getValue()[1]))
			.map(e -> new Bidder(names.get(e.getKey()), e.getValue()[0], (int) e.getValue()[1]))
			.orElse(null);
	}

	public synchronized List<Bidder> bidLeaders() {
		Map<String, long[]> totals = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (PaymentLog.Entry e : bids) {
			String key = e.player.toLowerCase(java.util.Locale.ROOT);
			long[] t = totals.computeIfAbsent(key, k -> new long[2]);
			t[0] += e.amount;
			t[1] += 1;
			names.putIfAbsent(key, e.player);
		}
		List<Bidder> list = new ArrayList<>();
		for (var en : totals.entrySet()) {
			list.add(new Bidder(names.get(en.getKey()), en.getValue()[0], (int) en.getValue()[1]));
		}
		list.sort(Comparator.comparingLong(Bidder::total).reversed());
		return list;
	}
}
