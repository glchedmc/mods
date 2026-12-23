package dev.glchd.holidaymusic.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Tick-based player state for the holiday playlist. Pure Java: every client tick, {@link #tick(double)} returns the
 * notes that should sound now; the Minecraft side plays them.
 */
public final class MusicSequencer {
	public enum State { STOPPED, PLAYING, PAUSED }

	public enum Mode {
		LOOP_PLAYLIST("Loop Playlist"), LOOP_SINGLE("Loop Single"), SHUFFLE("Shuffle");
		public final String label;
		Mode(String label) {
			this.label = label;
		}
	}

	public enum Style {
		BELL_CHIME("Bell & Chime"), HARP("Music Box Harp"), ENSEMBLE("Full Cozy Ensemble");
		public final String label;
		Style(String label) {
			this.label = label;
		}
	}

	public enum Voice { MELODY, BASS }

	/** A note to play: voice + note-block index. */
	public record Event(Voice voice, int note) {
	}

	private static final double END_GAP_BEATS = 2.0; // breath between songs

	private final Random random;
	private State state = State.STOPPED;
	private Mode mode = Mode.LOOP_PLAYLIST;
	private int track = 0;
	private double posBeats = 0;
	private final List<Integer> shuffleOrder = new ArrayList<>();
	private int shuffleIdx = 0;

	public MusicSequencer() {
		this(new Random());
	}

	public MusicSequencer(Random random) {
		this.random = random;
	}

	public State state() {
		return state;
	}

	public boolean isPlaying() {
		return state == State.PLAYING;
	}

	public Mode mode() {
		return mode;
	}

	public void setMode(Mode m) {
		mode = m;
		if (m == Mode.SHUFFLE) {
			reshuffle();
		}
	}

	public Mode cycleMode() {
		setMode(Mode.values()[(mode.ordinal() + 1) % Mode.values().length]);
		return mode;
	}

	public int track() {
		return track;
	}

	public HolidaySongs.Song song() {
		return HolidaySongs.get(track);
	}

	public double positionBeats() {
		return posBeats;
	}

	/** 0..1 progress through the current song. */
	public double progress() {
		double len = song().beats();
		return len <= 0 ? 0 : Math.max(0, Math.min(1, posBeats / len));
	}

	public void play() {
		state = State.PLAYING;
	}

	public void pause() {
		if (state == State.PLAYING) {
			state = State.PAUSED;
		}
	}

	public void togglePlay() {
		if (state == State.PLAYING) {
			state = State.PAUSED;
		} else {
			state = State.PLAYING;
		}
	}

	public void stop() {
		state = State.STOPPED;
		posBeats = 0;
	}

	/** Selects a track (0-based) and starts it from the beginning. */
	public void select(int index) {
		track = Math.floorMod(index, HolidaySongs.count());
		posBeats = 0;
		state = State.PLAYING;
		if (mode == Mode.SHUFFLE) {
			int i = shuffleOrder.indexOf(track);
			if (i >= 0) {
				shuffleIdx = i;
			}
		}
	}

	private void changeTo(int index) {
		boolean was = state != State.STOPPED;
		track = Math.floorMod(index, HolidaySongs.count());
		posBeats = 0;
		if (!was) {
			state = State.STOPPED;
		}
	}

	public void next() {
		if (mode == Mode.SHUFFLE) {
			if (shuffleOrder.isEmpty()) {
				reshuffle();
			}
			shuffleIdx++;
			if (shuffleIdx >= shuffleOrder.size()) {
				// new cycle: the order starts on the song that just finished, so skip it
				reshuffle();
				shuffleIdx = shuffleOrder.size() > 1 ? 1 : 0;
			}
			changeTo(shuffleOrder.get(shuffleIdx));
		} else {
			changeTo(track + 1);
		}
	}

	public void prev() {
		if (posBeats > 3.0) {
			posBeats = 0; // like most players: restart the song first
			return;
		}
		if (mode == Mode.SHUFFLE && !shuffleOrder.isEmpty()) {
			shuffleIdx = Math.floorMod(shuffleIdx - 1, shuffleOrder.size());
			changeTo(shuffleOrder.get(shuffleIdx));
		} else {
			changeTo(track - 1);
		}
	}

	private void reshuffle() {
		int keep = track;
		shuffleOrder.clear();
		for (int i = 0; i < HolidaySongs.count(); i++) {
			shuffleOrder.add(i);
		}
		Collections.shuffle(shuffleOrder, random);
		// start the shuffled order on the current track so it does not repeat straight away
		shuffleOrder.remove((Integer) keep);
		shuffleOrder.add(0, keep);
		shuffleIdx = 0;
	}

	List<Integer> shuffleOrder() {
		return shuffleOrder;
	}

	/**
	 * Advances one game tick at the given tempo (0.75..1.5) and returns the notes starting in this tick.
	 * Returns an empty list when not playing.
	 */
	public List<Event> tick(double tempo) {
		if (state != State.PLAYING) {
			return List.of();
		}
		double t = Double.isFinite(tempo) ? Math.max(0.75, Math.min(1.5, tempo)) : 1.0;
		double from = posBeats;
		double to = from + t / HolidaySongs.TICKS_PER_BEAT;
		List<Event> out = new ArrayList<>();
		HolidaySongs.Song s = song();
		collect(s.melody(), Voice.MELODY, from, to, out);
		collect(s.bass(), Voice.BASS, from, to, out);
		posBeats = to;
		if (posBeats >= s.beats() + END_GAP_BEATS) {
			switch (mode) {
				case LOOP_SINGLE -> posBeats = 0;
				case LOOP_PLAYLIST, SHUFFLE -> next();
			}
			if (state == State.STOPPED) {
				state = State.PLAYING;
			}
		}
		return out;
	}

	private static void collect(List<HolidaySongs.Note> notes, Voice v, double from, double to, List<Event> out) {
		for (HolidaySongs.Note n : notes) {
			if (n.start() >= from - 1e-9 && n.start() < to - 1e-9) {
				out.add(new Event(v, n.note()));
			}
		}
	}
}
