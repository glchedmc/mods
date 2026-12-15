package dev.glchd.autoominous;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Client-side only sounds (nothing is sent to the server). */
public final class Sounds {
	private Sounds() {
	}

	public record Choice(String label, SoundEvent event, float pitch) {
	}

	public static final Choice[] FINISH = {
		new Choice("Fanfare", SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f),
		new Choice("Level", SoundEvents.PLAYER_LEVELUP, 1.0f),
		new Choice("Bell", SoundEvents.NOTE_BLOCK_BELL.value(), 1.0f),
		new Choice("Horn", SoundEvents.RAID_HORN.value(), 1.0f),
		new Choice("Orb", SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f)
	};

	public static final Choice[] WARN = {
		new Choice("No", SoundEvents.VILLAGER_NO, 1.0f),
		new Choice("Bass", SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f),
		new Choice("Anvil", SoundEvents.ANVIL_LAND, 1.0f),
		new Choice("Bell", SoundEvents.BELL_BLOCK, 1.0f)
	};

	/** Number of sounds actually played, for tests. */
	public static int playedFinish;
	public static int playedWarn;

	public static String[] labels(Choice[] list) {
		String[] out = new String[list.length];
		for (int i = 0; i < list.length; i++) {
			out[i] = list[i].label();
		}
		return out;
	}

	private static void play(Choice c, int volumePercent) {
		if (volumePercent <= 0) {
			return;
		}
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(c.event(), c.pitch(), volumePercent / 100f));
	}

	public static void playFinish(AutoOminousConfig cfg) {
		playedFinish++;
		play(FINISH[cfg.finishSound], cfg.finishVolume);
	}

	public static void playWarn(AutoOminousConfig cfg) {
		playedWarn++;
		play(WARN[cfg.warnSound], cfg.warnVolume);
	}
}
