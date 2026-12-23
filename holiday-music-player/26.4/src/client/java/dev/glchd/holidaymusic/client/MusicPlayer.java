package dev.glchd.holidaymusic.client;

import dev.glchd.holidaymusic.core.HolidaySongs;
import dev.glchd.holidaymusic.core.MusicConfig;
import dev.glchd.holidaymusic.core.MusicSequencer;
import dev.glchd.holidaymusic.core.MusicSequencer.Event;
import dev.glchd.holidaymusic.core.MusicSequencer.Style;
import dev.glchd.holidaymusic.core.MusicSequencer.Voice;
import dev.glchd.holidaymusic.core.Pitch;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Client-side note-block music box: drives the sequencer and plays Minecraft's built-in note-block sounds. */
public final class MusicPlayer {
	private static final MusicSequencer SEQ = new MusicSequencer();
	private static boolean loaded;

	private MusicPlayer() {
	}

	public static MusicSequencer seq() {
		if (!loaded) {
			loaded = true;
			MusicConfig c = MusicConfigStore.get();
			SEQ.setMode(MusicSequencer.Mode.values()[c.mode]);
			SEQ.select(c.lastSong);
			SEQ.stop();
		}
		return SEQ;
	}

	public static void play() {
		seq().play();
	}

	public static void pause() {
		seq().pause();
	}

	public static void toggle() {
		seq().togglePlay();
	}

	public static void stop() {
		seq().stop();
	}

	public static void next() {
		seq().next();
		remember();
	}

	public static void prev() {
		seq().prev();
		remember();
	}

	public static void song(int index) {
		seq().select(index);
		remember();
	}

	private static void remember() {
		MusicConfig c = MusicConfigStore.get();
		if (c.lastSong != SEQ.track()) {
			c.lastSong = SEQ.track();
			MusicConfigStore.save();
		}
	}

	static void tick(Minecraft mc) {
		MusicSequencer s = seq();
		MusicConfig c = MusicConfigStore.get();
		if (!c.enabled) {
			if (s.isPlaying()) {
				s.pause();
			}
			return;
		}
		if (mc.level == null) {
			return;
		}
		int before = s.track();
		for (Event e : s.tick(c.tempo)) {
			playEvent(e, c);
		}
		if (s.track() != before) {
			remember();
		}
		if (s.isPlaying() && c.suppressVanillaMusic) {
			mc.getMusicManager().stopPlaying();
		}
	}

	private static void playEvent(Event e, MusicConfig c) {
		float vol = c.volume / 100f;
		if (vol <= 0f) {
			return;
		}
		Style style = Style.values()[c.style];
		float pitch = Pitch.of(e.note());
		if (e.voice() == Voice.BASS) {
			if (!c.bass) {
				return;
			}
			SoundEvent snd = style == Style.BELL_CHIME ? SoundEvents.NOTE_BLOCK_CHIME.value() : SoundEvents.NOTE_BLOCK_BASS.value();
			Ver.ui(snd, pitch, vol * 0.55f);
			return;
		}
		switch (style) {
			case BELL_CHIME -> Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), pitch, vol);
			case HARP -> Ver.ui(SoundEvents.NOTE_BLOCK_HARP.value(), pitch, vol);
			case ENSEMBLE -> {
				Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), pitch, vol * 0.8f);
				Ver.ui(SoundEvents.NOTE_BLOCK_HARP.value(), pitch, vol * 0.6f);
				Ver.ui(SoundEvents.NOTE_BLOCK_CHIME.value(), pitch, vol * 0.35f);
			}
		}
	}

	public static String status() {
		MusicSequencer s = seq();
		HolidaySongs.Song song = s.song();
		String st = switch (s.state()) {
			case PLAYING -> "Playing";
			case PAUSED -> "Paused";
			case STOPPED -> "Stopped";
		};
		int total = (int) Math.round(song.seconds(MusicConfigStore.get().tempo));
		int cur = (int) Math.round(total * s.progress());
		return st + ": " + (s.track() + 1) + ". " + song.title() + " (" + fmt(cur) + " / " + fmt(total) + ", " + s.mode().label + ")";
	}

	public static String fmt(int s) {
		return (s / 60) + ":" + String.format("%02d", s % 60);
	}
}
