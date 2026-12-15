package dev.glchd.chaostools;

import java.util.ArrayList;
import java.util.List;

/** Tiny "run this in N ticks" helper for Echo. Server thread only. */
public final class Scheduler {
	private static final List<Object[]> TASKS = new ArrayList<>();
	private static final List<Object[]> INCOMING = new ArrayList<>();

	private Scheduler() {
	}

	public static void later(int ticks, Runnable r) {
		INCOMING.add(new Object[]{ticks, r});
	}

	public static void tick() {
		TASKS.addAll(INCOMING);
		INCOMING.clear();
		for (int i = TASKS.size() - 1; i >= 0; i--) {
			Object[] t = TASKS.get(i);
			int left = (Integer) t[0] - 1;
			if (left <= 0) {
				TASKS.remove(i);
				try {
					((Runnable) t[1]).run();
				} catch (RuntimeException e) {
					ChaosToolsMod.LOGGER.warn("Scheduled task failed", e);
				}
			} else {
				t[0] = left;
			}
		}
	}
}
