package dev.glchd.holidaymusic.selftest;

import dev.glchd.holidaymusic.core.HolidaySongs;
import dev.glchd.holidaymusic.core.HolidaySongs.Note;
import dev.glchd.holidaymusic.core.HolidaySongs.Song;
import dev.glchd.holidaymusic.core.MusicConfig;
import dev.glchd.holidaymusic.core.MusicSequencer;
import dev.glchd.holidaymusic.core.MusicSequencer.Event;
import dev.glchd.holidaymusic.core.Pitch;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public final class SelfTest {
	static int pass, fail;

	static void check(String name, boolean ok) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL: " + name);
		}
	}

	public static void main(String[] args) throws Exception {
		// Pitch math
		check("pitch note 12 = 1.0", Math.abs(Pitch.of(12) - 1.0f) < 1e-6);
		check("pitch note 0 = 0.5", Math.abs(Pitch.of(0) - 0.5f) < 1e-6);
		check("pitch note 24 = 2.0", Math.abs(Pitch.of(24) - 2.0f) < 1e-6);
		check("pitch note 22 = 2^(10/12)", Math.abs(Pitch.of(22) - Math.pow(2, 10 / 12.0)) < 1e-6);
		check("pitch below range clamps to 0.5", Pitch.of(-5) == 0.5f);
		check("pitch above range clamps to 2.0", Pitch.of(40) == 2.0f);
		boolean inRange = true;
		for (int n = -30; n <= 60; n++) {
			inRange &= Pitch.of(n) >= 0.5f && Pitch.of(n) <= 2.0f;
		}
		check("pitch always within 0.5..2.0", inRange);

		// Songs
		check("5 songs", HolidaySongs.count() == 5);
		String[] titles = {"Jingle Bells", "We Wish You a Merry Christmas", "Silent Night", "Deck the Halls", "Carol of the Bells"};
		for (int i = 0; i < 5; i++) {
			Song s = HolidaySongs.get(i);
			check("title " + titles[i], s.title().equals(titles[i]));
			check(s.title() + " melody non-empty", !s.melody().isEmpty());
			check(s.title() + " bass non-empty", !s.bass().isEmpty());
			boolean ok = true, sorted = true;
			double prev = -1, end = 0;
			Set<Integer> distinct = new HashSet<>();
			for (List<Note> voice : List.of(s.melody(), s.bass())) {
				prev = -1;
				for (Note n : voice) {
					ok &= n.note() >= 0 && n.note() <= 24 && n.len() > 0 && n.start() >= 0;
					sorted &= n.start() >= prev;
					prev = n.start();
					end = Math.max(end, n.start() + n.len());
					distinct.add(n.note());
				}
			}
			check(s.title() + " notes in 0-24 with positive length", ok);
			check(s.title() + " notes in time order", sorted);
			check(s.title() + " uses several pitches (melody-like)", distinct.size() >= 4);
			check(s.title() + " length matches last note", Math.abs(end - s.beats()) < 1e-9 || end <= s.beats() + 1e-9);
			double secs = s.seconds(1.0);
			check(s.title() + " duration 8-90 s (" + s.durationText(1.0) + ")", secs >= 8 && secs <= 90);
			check(s.title() + " faster tempo shortens", s.seconds(1.5) < secs && s.seconds(0.75) > secs);
		}
		check("song index wraps", HolidaySongs.get(5).title().equals("Jingle Bells") && HolidaySongs.get(-1).title().equals("Carol of the Bells"));

		// Sequencer
		MusicSequencer q = new MusicSequencer(new Random(1));
		check("starts stopped", q.state() == MusicSequencer.State.STOPPED && q.track() == 0);
		check("no notes while stopped", q.tick(1.0).isEmpty());
		q.play();
		List<Event> first = q.tick(1.0);
		check("first tick plays the first note", !first.isEmpty());
		check("playing", q.isPlaying());
		double p1 = q.positionBeats();
		q.pause();
		q.tick(1.0);
		check("pause holds position", q.positionBeats() == p1 && q.state() == MusicSequencer.State.PAUSED);
		check("no notes while paused", q.tick(1.0).isEmpty());
		q.togglePlay();
		check("toggle resumes", q.isPlaying());
		q.togglePlay();
		check("toggle pauses", q.state() == MusicSequencer.State.PAUSED);

		// every note of every song is emitted exactly once per play-through at tempo 1
		for (int song = 0; song < 5; song++) {
			MusicSequencer s = new MusicSequencer(new Random(2));
			s.setMode(MusicSequencer.Mode.LOOP_SINGLE);
			s.select(song);
			int expect = HolidaySongs.get(song).melody().size() + HolidaySongs.get(song).bass().size();
			int got = 0;
			int ticks = 0;
			while (ticks < 100000) {
				got += s.tick(1.0).size();
				ticks++;
				if (s.positionBeats() == 0 && ticks > 5) {
					break; // looped
				}
			}
			check(HolidaySongs.get(song).title() + " emits all " + expect + " notes once per loop (got " + got + ")", got == expect);
			double expectedTicks = (HolidaySongs.get(song).beats() + 2) * HolidaySongs.TICKS_PER_BEAT;
			check(HolidaySongs.get(song).title() + " loop length matches duration", Math.abs(ticks - expectedTicks) <= 1.5);
		}

		// tempo: faster tempo finishes sooner
		int tSlow = ticksToLoop(0.75), tFast = ticksToLoop(1.5);
		check("tempo 1.5x finishes in about half the ticks of 0.75x", tFast < tSlow && Math.abs(tSlow / (double) tFast - 2.0) < 0.05);
		MusicSequencer tp = new MusicSequencer();
		tp.select(0);
		tp.tick(99);
		check("tempo is clamped to 1.5", Math.abs(tp.positionBeats() - 1.5 / 10) < 1e-9);

		// next / prev / stop / select
		MusicSequencer n = new MusicSequencer();
		n.setMode(MusicSequencer.Mode.LOOP_PLAYLIST);
		n.select(0);
		n.next();
		check("next goes to song 2", n.track() == 1 && n.positionBeats() == 0 && n.isPlaying());
		n.next();
		n.next();
		n.next();
		n.next();
		check("next wraps 5 -> 1", n.track() == 0);
		n.prev();
		check("prev wraps 1 -> 5", n.track() == 4);
		for (int i = 0; i < 40; i++) {
			n.tick(1.0);
		}
		n.prev();
		check("prev mid-song restarts it", n.track() == 4 && n.positionBeats() == 0);
		n.select(9);
		check("select wraps", n.track() == 4);
		n.select(2);
		check("song 3 selected and playing", n.track() == 2 && n.isPlaying());
		n.stop();
		check("stop resets", n.state() == MusicSequencer.State.STOPPED && n.positionBeats() == 0);
		n.next();
		check("next while stopped stays stopped", n.track() == 3 && n.state() == MusicSequencer.State.STOPPED);
		n.play();
		check("play after stop starts", n.isPlaying());

		// playlist loop advances at end
		MusicSequencer pl = new MusicSequencer();
		pl.setMode(MusicSequencer.Mode.LOOP_PLAYLIST);
		pl.select(4);
		runToEnd(pl);
		check("loop playlist: last song -> first", pl.track() == 0 && pl.isPlaying());
		MusicSequencer ls = new MusicSequencer();
		ls.setMode(MusicSequencer.Mode.LOOP_SINGLE);
		ls.select(2);
		runToEnd(ls);
		check("loop single: repeats same song", ls.track() == 2 && ls.isPlaying());

		// shuffle: visits every song before repeating, never repeats the same song twice in a row
		MusicSequencer sh = new MusicSequencer(new Random(7));
		sh.setMode(MusicSequencer.Mode.SHUFFLE);
		sh.select(1);
		Set<Integer> seen = new HashSet<>();
		seen.add(sh.track());
		boolean noRepeat = true;
		for (int i = 0; i < 4; i++) {
			int before = sh.track();
			sh.next();
			noRepeat &= sh.track() != before;
			seen.add(sh.track());
		}
		check("shuffle visits all 5 songs", seen.size() == 5);
		check("shuffle never repeats the current song", noRepeat);
		sh.next();
		check("shuffle continues after a full cycle", sh.isPlaying());
		check("mode cycle", new MusicSequencer().cycleMode() == MusicSequencer.Mode.LOOP_SINGLE);

		// Config
		Path dir = Files.createTempDirectory("holiday-music-selftest");
		Path f = dir.resolve("holiday_music_player.json");
		MusicConfig def = MusicConfig.load(f);
		check("defaults: enabled, vol 70, tempo 1, bell style, loop playlist, suppress on, hud on", def.enabled && def.volume == 70 && def.tempo == 1.0 && def.style == 0 && def.mode == 0 && def.suppressVanillaMusic && def.hud);
		MusicConfig c = new MusicConfig();
		c.volume = 250;
		c.tempo = 3.0;
		c.style = 5;
		c.mode = -1;
		c.lastSong = 7;
		c.corner = -2;
		c.hudScale = 9;
		c.offsetX = -4;
		c.hudAccent = 0xFF112233;
		c.bass = false;
		c.suppressVanillaMusic = false;
		c.save(f);
		MusicConfig l = MusicConfig.load(f);
		check("clamp volume", l.volume == 100);
		check("clamp tempo", l.tempo == 1.5);
		check("style wraps", l.style == 2);
		check("mode wraps", l.mode == 2);
		check("last song wraps", l.lastSong == 2);
		check("corner wraps", l.corner == 2);
		check("clamp hud scale", l.hudScale == 2.0);
		check("clamp offset", l.offsetX == 0);
		check("color stored as RGB", l.hudAccent == 0x112233);
		check("booleans round-trip", !l.bass && !l.suppressVanillaMusic);
		c.tempo = Double.NaN;
		c.volume = -5;
		c.save(f);
		l = MusicConfig.load(f);
		check("NaN tempo -> default", l.tempo == 1.0);
		check("negative volume -> 0", l.volume == 0);
		Files.writeString(f, "{ not json");
		check("corrupt config -> defaults", MusicConfig.load(f).volume == 70);

		System.out.println("Self-test: " + pass + " passed, " + fail + " failed");
		if (fail > 0) {
			System.exit(1);
		}
	}

	static int ticksToLoop(double tempo) {
		MusicSequencer s = new MusicSequencer();
		s.setMode(MusicSequencer.Mode.LOOP_SINGLE);
		s.select(0);
		int t = 0;
		while (t < 100000) {
			s.tick(tempo);
			t++;
			if (s.positionBeats() < 0.2 && t > 5) {
				return t;
			}
		}
		return t;
	}

	static void runToEnd(MusicSequencer s) {
		int start = s.track();
		for (int i = 0; i < 100000; i++) {
			s.tick(1.0);
			if (s.track() != start || (s.positionBeats() < 0.2 && i > 5)) {
				return;
			}
		}
	}
}
