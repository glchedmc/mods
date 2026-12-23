package dev.glchd.holiday.client;

import dev.glchd.holiday.core.HolidayMath;
import net.minecraft.sounds.SoundEvents;

/** Plays a short client-side Jingle Bells opening motif on the note-block bell. */
public final class HolidayChime {
	// Semitone offsets from F#4: E5, G5, C5, D5
	private static final int E = 10, G = 13, C = 6, D = 8;
	private static final int[] NOTES = {E, E, E, E, E, E, E, G, C, D, E};
	private static final int[] AT_TICKS = {0, 3, 6, 10, 13, 16, 20, 23, 26, 28, 31};
	private static int cursor = -1;
	private static int tick;

	private HolidayChime() {
	}

	public static void play() {
		cursor = 0;
		tick = 0;
	}

	static void tick() {
		if (cursor < 0) {
			return;
		}
		while (cursor < NOTES.length && AT_TICKS[cursor] <= tick) {
			float vol = (float) (0.25 + 0.75 * HolidayConfigStore.get().chimeVolume);
			Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), HolidayMath.notePitch(NOTES[cursor]), vol);
			cursor++;
		}
		tick++;
		if (cursor >= NOTES.length) {
			cursor = -1;
		}
	}
}
