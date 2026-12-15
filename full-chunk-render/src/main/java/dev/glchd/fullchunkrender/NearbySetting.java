package dev.glchd.fullchunkrender;

import net.minecraft.client.Minecraft;
import net.minecraft.client.PrioritizeChunkUpdates;

/**
 * "Build nearby sections instantly": vanilla's Chunk Builder option set to Fully Blocking for sections near you, or
 * Sodium's chunk build defer mode set to zero frames. The old value is saved and put back when switched off.
 */
public final class NearbySetting {
	private NearbySetting() {
	}

	private static Boolean applied;

	public static boolean wanted() {
		FcrConfig c = FcrConfig.get();
		return c.enabled && c.instantNearby;
	}

	public static void sync(Minecraft mc) {
		boolean want = wanted();
		if (applied != null && applied == want) {
			return;
		}
		FcrConfig c = FcrConfig.get();
		if (FullChunkRender.sodiumLoaded()) {
			dev.glchd.fullchunkrender.sodium.SodiumBackend.setInstantNearby(want);
		} else {
			var opt = mc.options.prioritizeChunkUpdates();
			if (want) {
				if (opt.get() != PrioritizeChunkUpdates.NEARBY) {
					c.prevPrioritize = opt.get().name();
					opt.set(PrioritizeChunkUpdates.NEARBY);
					mc.options.save();
				}
			} else if (applied != null && !c.prevPrioritize.isEmpty()) {
				try {
					opt.set(PrioritizeChunkUpdates.valueOf(c.prevPrioritize));
				} catch (IllegalArgumentException e) {
					opt.set(PrioritizeChunkUpdates.NONE);
				}
				c.prevPrioritize = "";
				mc.options.save();
			}
		}
		FcrConfig.save();
		applied = want;
	}

	/** Current state as text for the menu. */
	public static String describe() {
		if (FullChunkRender.sodiumLoaded()) {
			return "Sodium defer: " + dev.glchd.fullchunkrender.sodium.SodiumBackend.deferMode();
		}
		return "Chunk Builder: " + Minecraft.getInstance().options.prioritizeChunkUpdates().get().name().toLowerCase(java.util.Locale.ROOT);
	}
}
