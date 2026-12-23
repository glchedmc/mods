package dev.glchd.holidaymusic.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The five built-in holiday melodies, sequenced as note-block notes (0-24, where 12 = F#4, the note block's base pitch).
 * Traditional public-domain carols, played with Minecraft's own note-block sounds, so no audio files are bundled.
 * Pure Java so the self-test can check every song.
 */
public final class HolidaySongs {
	public static final int TICKS_PER_BEAT = 10; // quarter note at 120 BPM
	public static final int REST = -1;

	/** One note: {@code start} and {@code len} in beats, {@code note} 0-24. */
	public record Note(double start, double len, int note) {
	}

	/** A song with a melody voice and an optional bass voice. */
	public record Song(String title, List<Note> melody, List<Note> bass, double beats) {
		public double seconds(double tempo) {
			return beats * TICKS_PER_BEAT / 20.0 / tempo;
		}

		public String durationText(double tempo) {
			int s = (int) Math.round(seconds(tempo));
			return (s / 60) + ":" + String.format("%02d", s % 60);
		}
	}

	// Note-block indices: note 0 = F#3, 12 = F#4, 24 = F#5.
	private static final int G3 = 1, A3 = 3, B3 = 5, C4 = 6, D4 = 8, E4 = 10, FS4 = 12, G4 = 13, GS4 = 14, A4 = 15,
		B4 = 17, C5 = 18, D5 = 20, DS5 = 21, E5 = 22, FS5 = 24;
	private static final int R = REST;

	private HolidaySongs() {
	}

	/** Parses "note/beats" tokens; note is a note-block index or "r" for a rest. Returns the voice and its length in beats. */
	static List<Note> parse(String s) {
		List<Note> out = new ArrayList<>();
		double t = 0;
		for (String tok : s.trim().split("\\s+")) {
			int slash = tok.indexOf('/');
			String n = tok.substring(0, slash);
			double len = Double.parseDouble(tok.substring(slash + 1));
			int note = n.equals("r") ? REST : Integer.parseInt(n);
			if (note != REST) {
				out.add(new Note(t, len, note));
			}
			t += len;
		}
		return out;
	}

	static double length(String s) {
		double t = 0;
		for (String tok : s.trim().split("\\s+")) {
			t += Double.parseDouble(tok.substring(tok.indexOf('/') + 1));
		}
		return t;
	}

	private static Song song(String title, String melody, String bass) {
		return new Song(title, parse(melody), bass == null ? List.of() : parse(bass), length(melody));
	}

	// ------------------------------------------------------------------ 1. Jingle Bells
	private static final String JB_MEL =
		E5 + "/1 " + E5 + "/1 " + E5 + "/2 " + E5 + "/1 " + E5 + "/1 " + E5 + "/2 "
		+ E5 + "/1 " + G4 + "/1 " + C5 + "/1.5 " + D5 + "/0.5 " + E5 + "/4 "
		+ "r/0.5 " + "r/0.5 "
		+ E5 + "/1 " + E5 + "/1 " + E5 + "/2 "
		+ FS4 + "/1 " + FS4 + "/1 " + FS4 + "/1 " + FS4 + "/1 "
		+ FS4 + "/1 " + E5 + "/1 " + E5 + "/1 " + E5 + "/0.5 " + E5 + "/0.5 "
		+ E5 + "/1 " + D5 + "/1 " + D5 + "/1 " + E5 + "/1 " + D5 + "/2 " + G4 + "/2 "
		// chorus: Jingle bells, jingle bells, jingle all the way
		+ E5 + "/1 " + E5 + "/1 " + E5 + "/2 " + E5 + "/1 " + E5 + "/1 " + E5 + "/2 "
		+ E5 + "/1 " + G4 + "/1 " + C5 + "/1.5 " + D5 + "/0.5 " + E5 + "/4 "
		+ FS4 + "/1 " + FS4 + "/1 " + FS4 + "/1 " + FS4 + "/1 "
		+ FS4 + "/1 " + E5 + "/1 " + E5 + "/1 " + E5 + "/0.5 " + E5 + "/0.5 "
		+ G4 + "/1 " + G4 + "/1 " + FS4 + "/1 " + D5 + "/1 " + C5 + "/4";
	private static final String JB_BASS =
		C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 "
		+ "r/1 " + C4 + "/2 " + G3 + "/1 "
		+ D4 + "/2 " + A3 + "/2 " + G3 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/1 " + G3 + "/1 " + G3 + "/2 " + D4 + "/2 "
		+ C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 " + C4 + "/2 " + G3 + "/2 "
		+ D4 + "/2 " + A3 + "/2 " + G3 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + C4 + "/4";

	// ------------------------------------------------------------------ 2. We Wish You a Merry Christmas
	private static final String WW_MEL =
		G4 + "/1 " + C5 + "/1 " + C5 + "/0.5 " + D5 + "/0.5 " + C5 + "/0.5 " + B4 + "/0.5 " + A4 + "/1 " + A4 + "/1 "
		+ A4 + "/1 " + D5 + "/1 " + D5 + "/0.5 " + E5 + "/0.5 " + D5 + "/0.5 " + C5 + "/0.5 " + B4 + "/1 " + G4 + "/1 "
		+ G4 + "/1 " + E5 + "/1 " + E5 + "/0.5 " + FS5 + "/0.5 " + E5 + "/0.5 " + D5 + "/0.5 " + C5 + "/1 " + A4 + "/1 "
		+ G4 + "/0.5 " + G4 + "/0.5 " + A4 + "/1 " + D5 + "/1 " + B4 + "/1 " + C5 + "/2 ";
	private static final String WW_BASS =
		G3 + "/3 " + D4 + "/3 " + D4 + "/3 " + G3 + "/3 " + C4 + "/3 " + G3 + "/2 " + D4 + "/1 " + G3 + "/1 " + G3 + "/2 ";

	// ------------------------------------------------------------------ 3. Silent Night
	private static final String SN_MEL =
		G4 + "/1.5 " + A4 + "/0.5 " + G4 + "/1 " + E4 + "/3 "
		+ G4 + "/1.5 " + A4 + "/0.5 " + G4 + "/1 " + E4 + "/3 "
		+ D5 + "/2 " + D5 + "/1 " + B4 + "/3 "
		+ C5 + "/2 " + C5 + "/1 " + G4 + "/3 "
		+ A4 + "/2 " + A4 + "/1 " + C5 + "/1.5 " + B4 + "/0.5 " + A4 + "/1 "
		+ G4 + "/1.5 " + A4 + "/0.5 " + G4 + "/1 " + E4 + "/3 "
		+ A4 + "/2 " + A4 + "/1 " + C5 + "/1.5 " + B4 + "/0.5 " + A4 + "/1 "
		+ G4 + "/1.5 " + A4 + "/0.5 " + G4 + "/1 " + E4 + "/3 "
		+ D5 + "/2 " + D5 + "/1 " + FS5 + "/1.5 " + D5 + "/0.5 " + B4 + "/1 "
		+ C5 + "/3 " + E5 + "/3 "
		+ C5 + "/1 " + G4 + "/1 " + E4 + "/1 " + G4 + "/1.5 " + FS4 + "/0.5 " + D4 + "/1 "
		+ C4 + "/3 ";
	private static final String SN_BASS =
		C4 + "/3 " + C4 + "/3 " + C4 + "/3 " + C4 + "/3 " + G3 + "/3 " + G3 + "/3 " + C4 + "/3 " + C4 + "/3 "
		+ C4 + "/3 " + A3 + "/3 " + G3 + "/3 " + C4 + "/3 " + C4 + "/3 " + A3 + "/3 " + G3 + "/3 " + C4 + "/3 "
		+ G3 + "/3 " + C4 + "/3 " + C4 + "/3 " + G3 + "/3 " + G3 + "/3 " + C4 + "/3 ";

	// ------------------------------------------------------------------ 4. Deck the Halls
	private static final String DH_MEL =
		C5 + "/1.5 " + B4 + "/0.5 " + A4 + "/1 " + G4 + "/1 "
		+ FS4 + "/1 " + G4 + "/1 " + A4 + "/1 " + FS4 + "/1 "
		+ G4 + "/0.5 " + A4 + "/0.5 " + B4 + "/0.5 " + G4 + "/0.5 " + A4 + "/1.5 " + G4 + "/0.5 " + FS4 + "/1 " + E4 + "/1 "
		+ FS4 + "/1 " + G4 + "/1 " + A4 + "/1 " + FS4 + "/1 "
		+ D5 + "/1.5 " + E5 + "/0.5 " + FS5 + "/1 " + D5 + "/1 "
		+ E5 + "/0.5 " + D5 + "/0.5 " + C5 + "/0.5 " + B4 + "/0.5 " + A4 + "/1 " + G4 + "/1 "
		+ A4 + "/0.5 " + B4 + "/0.5 " + A4 + "/0.5 " + G4 + "/0.5 " + FS4 + "/1 " + E4 + "/1 "
		+ D4 + "/1 " + E4 + "/1 " + FS4 + "/1 " + D4 + "/1 " + G4 + "/4 "
		+ C5 + "/1.5 " + B4 + "/0.5 " + A4 + "/1 " + G4 + "/1 "
		+ FS4 + "/1 " + G4 + "/1 " + A4 + "/1 " + FS4 + "/1 "
		+ G4 + "/0.5 " + A4 + "/0.5 " + B4 + "/0.5 " + G4 + "/0.5 " + A4 + "/1.5 " + G4 + "/0.5 " + FS4 + "/1 " + E4 + "/1 "
		+ FS4 + "/1 " + G4 + "/1 " + A4 + "/1 " + FS4 + "/1 "
		+ D5 + "/1.5 " + E5 + "/0.5 " + FS5 + "/1 " + D5 + "/1 "
		+ E5 + "/0.5 " + D5 + "/0.5 " + C5 + "/0.5 " + B4 + "/0.5 " + A4 + "/1 " + FS4 + "/1 "
		+ G4 + "/0.5 " + A4 + "/0.5 " + G4 + "/0.5 " + FS4 + "/0.5 " + E4 + "/1 " + FS4 + "/1 "
		+ G4 + "/2 " + FS4 + "/1 " + D4 + "/1 " + G4 + "/4 ";
	private static final String DH_BASS =
		C4 + "/2 " + G3 + "/2 " + D4 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + D4 + "/2 " + A3 + "/2 "
		+ D4 + "/2 " + D4 + "/2 " + G3 + "/2 " + G3 + "/2 " + G3 + "/2 " + D4 + "/2 " + D4 + "/2 " + D4 + "/2 "
		+ G3 + "/2 " + D4 + "/2 " + G3 + "/4 "
		+ C4 + "/2 " + G3 + "/2 " + D4 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + D4 + "/2 " + A3 + "/2 "
		+ D4 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + G3 + "/2 " + D4 + "/2 " + G3 + "/4 ";

	// ------------------------------------------------------------------ 5. Carol of the Bells
	private static String carolOstinato(int times) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < times; i++) {
			sb.append(B4).append("/0.5 ").append(A4).append("/0.5 ").append(B4).append("/0.5 ").append(FS4).append("/0.5 ");
		}
		return sb.toString();
	}

	// The four-note bell ostinato with the "Hark! how the bells" melody over it.
	private static final String CB_MEL =
		carolOstinato(4)
		+ B4 + "/1 " + B4 + "/0.5 " + A4 + "/0.5 " + B4 + "/1 " + FS4 + "/1 "
		+ B4 + "/1 " + B4 + "/0.5 " + A4 + "/0.5 " + B4 + "/1 " + FS4 + "/1 "
		+ B4 + "/1 " + B4 + "/0.5 " + A4 + "/0.5 " + B4 + "/1 " + FS4 + "/1 "
		+ B4 + "/1 " + B4 + "/0.5 " + A4 + "/0.5 " + B4 + "/1 " + FS4 + "/1 "
		+ D5 + "/0.5 " + "19/0.5 "
		+ carolOstinato(2)
		+ FS5 + "/1 " + FS5 + "/1 " + FS5 + "/1 " + E5 + "/0.5 " + DS5 + "/0.5 "
		+ E5 + "/1 " + E5 + "/1 " + E5 + "/1 " + D5 + "/0.5 " + "19/0.5 "
		+ D5 + "/1 " + D5 + "/0.5 " + "19/0.5 " + D5 + "/1 " + B4 + "/1 "
		+ FS5 + "/1 " + FS5 + "/1 " + FS5 + "/1 " + E5 + "/0.5 " + DS5 + "/0.5 "
		+ E5 + "/1 " + E5 + "/1 " + E5 + "/1 " + D5 + "/0.5 " + "19/0.5 "
		+ D5 + "/1 " + D5 + "/0.5 " + "19/0.5 " + D5 + "/1 " + B4 + "/1 "
		+ B4 + "/2 " + B4 + "/4 ";
	private static final String CB_BASS =
		B3 + "/2 " + B3 + "/2 " + B3 + "/2 " + B3 + "/2 "
		+ B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 "
		+ B3 + "/1 " + B3 + "/1 "
		+ B3 + "/2 " + B3 + "/2 "
		+ B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 "
		+ B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + FS4 + "/2 " + B3 + "/2 " + B3 + "/4 ";

	public static final List<Song> SONGS = List.of(
		song("Jingle Bells", JB_MEL, JB_BASS),
		song("We Wish You a Merry Christmas", WW_MEL, WW_BASS),
		song("Silent Night", SN_MEL, SN_BASS),
		song("Deck the Halls", DH_MEL, DH_BASS),
		song("Carol of the Bells", CB_MEL, CB_BASS)
	);

	public static int count() {
		return SONGS.size();
	}

	public static Song get(int i) {
		return SONGS.get(Math.floorMod(i, SONGS.size()));
	}
}
