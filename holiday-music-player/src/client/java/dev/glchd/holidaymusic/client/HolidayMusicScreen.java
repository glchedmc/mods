package dev.glchd.holidaymusic.client;

import dev.glchd.holidaymusic.client.ui.ThemedScreen;
import dev.glchd.holidaymusic.core.HolidaySongs;
import dev.glchd.holidaymusic.core.MusicConfig;
import dev.glchd.holidaymusic.core.MusicSequencer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

/** Dark clickable player & settings screen (Mod Hub, Mod Menu, /holidaymusic). */
public final class HolidayMusicScreen extends ThemedScreen {
	public HolidayMusicScreen(@Nullable Screen parent) {
		super("Holiday Music Player", parent);
	}

	@Override
	protected String subtitle() {
		return "Cozy Note-Block Music Box";
	}

	@Override
	protected String footerRight() {
		return "config/holiday_music_player.json";
	}

	@Override
	protected int preferredWidth() {
		return 520;
	}

	@Override
	protected int preferredHeight() {
		return 330;
	}

	@Override
	protected void save() {
		MusicConfigStore.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return HolidayMusicClient.OPEN != null && HolidayMusicClient.OPEN.matches(event);
	}

	@Override
	protected void build() {
		MusicConfig c = MusicConfigStore.get();
		MusicSequencer s = MusicPlayer.seq();
		master(() -> c.enabled, v -> {
			c.enabled = v;
			if (!v && s.isPlaying()) {
				s.pause();
			}
		}, "Turn the holiday music player on or off (also in Mod Hub)");

		Section songs = section("Holiday Songs");
		info(songs, "Now", MusicPlayer::status);
		for (int i = 0; i < HolidaySongs.count(); i++) {
			final int idx = i;
			HolidaySongs.Song song = HolidaySongs.get(i);
			buttons(songs, new String[]{(i + 1) + ". " + song.title() + "   " + song.durationText(c.tempo)},
				new Runnable[]{() -> MusicPlayer.song(idx)}, new String[]{"Play this song"});
		}

		Section controls = section("Playback");
		buttons(controls, new String[]{"|<< Prev", s.isPlaying() ? "Pause" : "Play", "Next >>|", "Stop"},
			new Runnable[]{() -> {
				MusicPlayer.prev();
				MusicPlayer.play();
			}, MusicPlayer::toggle, () -> {
				MusicPlayer.next();
				MusicPlayer.play();
			}, MusicPlayer::stop}, null);
		segmented(controls, "Mode", MusicConfig.MODES, () -> c.mode, v -> {
			c.mode = v;
			s.setMode(MusicSequencer.Mode.values()[v]);
		}, "Loop Playlist, Loop Single, or Shuffle");
		slider(controls, "Volume", 0, 100, 1, () -> c.volume, v -> c.volume = (int) Math.round(v), "%", "/holidaymusic vol <0-100>");
		slider(controls, "Tempo", 0.75, 1.5, 0.05, () -> c.tempo, v -> c.tempo = Math.round(v * 20) / 20.0, "x", null);
		segmented(controls, "Instrument", MusicConfig.STYLES, () -> c.style, v -> c.style = v, "Bell & Chime, Music Box Harp, or Full Cozy Ensemble");
		toggle(controls, "Bass line", () -> c.bass, v -> c.bass = v, "Adds a soft bass accompaniment");
		toggle(controls, "Suppress vanilla music while playing", () -> c.suppressVanillaMusic, v -> c.suppressVanillaMusic = v, "Stops Minecraft's background music while a holiday song plays");

		Section hud = section("Now Playing HUD");
		toggle(hud, "Show Now Playing HUD", () -> c.hud, v -> c.hud = v, "Small corner badge with the song title, play/pause state and animated note bars");
		segmented(hud, "Corner", MusicConfig.CORNERS, () -> c.corner, v -> c.corner = v, null);
		slider(hud, "X offset", 0, 200, 1, () -> c.offsetX, v -> c.offsetX = (int) Math.round(v), "px", null);
		slider(hud, "Y offset", 0, 200, 1, () -> c.offsetY, v -> c.offsetY = (int) Math.round(v), "px", null);
		slider(hud, "Scale", 0.5, 2.0, 0.05, () -> c.hudScale, v -> c.hudScale = Math.round(v * 100) / 100.0, "x", null);
		color(hud, "Accent", () -> c.hudAccent, v -> c.hudAccent = v, 0xE23B3B, null);

		Section about = section("About");
		note(about, "Plays only on your computer with Minecraft's own note-block sounds, so it works on any server and nobody else hears it.");
		note(about, "Commands: /holidaymusic or /hmusic (opens this screen), play, pause, stop, next, prev, vol <0-100>, song <1-5>");
		if (HolidayMusicClient.OPEN != null) {
			keyInfo(about, "Player key", HolidayMusicClient.OPEN);
		}
	}
}
