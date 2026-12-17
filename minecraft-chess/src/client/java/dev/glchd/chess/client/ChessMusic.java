package dev.glchd.chess.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * Background music while the Chess screen (or its settings) is open: Pigstep by default, or any music disc you pick.
 * It loops, follows the volume slider live, switches cleanly when you pick another track and stops as soon as you
 * leave. Vanilla background music is held off while it plays. Uses the Jukebox/Note Blocks volume channel.
 */
public final class ChessMusic {
	public record Track(String id, String name, String artist, @Nullable Holder<SoundEvent> sound) {
	}

	public static final List<Track> TRACKS = List.of(
		new Track("pigstep", "Pigstep", "Lena Raine", SoundEvents.MUSIC_DISC_PIGSTEP),
		new Track("otherside", "Otherside", "Lena Raine", SoundEvents.MUSIC_DISC_OTHERSIDE),
		new Track("creator", "Creator", "Lena Raine", SoundEvents.MUSIC_DISC_CREATOR),
		new Track("creator_music_box", "Creator (Music Box)", "Lena Raine", SoundEvents.MUSIC_DISC_CREATOR_MUSIC_BOX),
		new Track("relic", "Relic", "Aaron Cherof", SoundEvents.MUSIC_DISC_RELIC),
		new Track("precipice", "Precipice", "Aaron Cherof", SoundEvents.MUSIC_DISC_PRECIPICE),
		new Track("tears", "Tears", "Amos Roddy", SoundEvents.MUSIC_DISC_TEARS),
		new Track("lava_chicken", "Lava Chicken", "Hyper Potions", SoundEvents.MUSIC_DISC_LAVA_CHICKEN),
		new Track("mellohi", "Mellohi", "C418", SoundEvents.MUSIC_DISC_MELLOHI),
		new Track("chirp", "Chirp", "C418", SoundEvents.MUSIC_DISC_CHIRP),
		new Track("stal", "Stal", "C418", SoundEvents.MUSIC_DISC_STAL),
		new Track("cat", "Cat", "C418", SoundEvents.MUSIC_DISC_CAT),
		new Track("blocks", "Blocks", "C418", SoundEvents.MUSIC_DISC_BLOCKS),
		new Track("wait", "Wait", "C418", SoundEvents.MUSIC_DISC_WAIT),
		new Track("far", "Far", "C418", SoundEvents.MUSIC_DISC_FAR),
		new Track("mall", "Mall", "C418", SoundEvents.MUSIC_DISC_MALL),
		new Track("strad", "Strad", "C418", SoundEvents.MUSIC_DISC_STRAD),
		new Track("ward", "Ward", "C418", SoundEvents.MUSIC_DISC_WARD),
		new Track("13", "13", "C418", SoundEvents.MUSIC_DISC_13),
		new Track("off", "Off", "", null));

	private static @Nullable Loop playing;
	private static String playingId = "";
	private static long checkAfter;

	private ChessMusic() {
	}

	public static @Nullable Track byId(String id) {
		for (Track t : TRACKS) {
			if (t.id.equals(id)) {
				return t;
			}
		}
		return null;
	}

	public static Track current() {
		Track t = byId(ChessConfig.get().track);
		return t == null ? TRACKS.get(0) : t;
	}

	public static void select(String id) {
		if (byId(id) != null) {
			ChessConfig.get().track = id;
			ChessConfig.save();
			tick(Minecraft.getInstance());
		}
	}

	public static void cycle(int dir) {
		int i = TRACKS.indexOf(current());
		select(TRACKS.get(Math.floorMod(i + dir, TRACKS.size())).id);
	}

	private static float volume() {
		return Math.max(0f, Math.min(1f, ChessConfig.get().musicVolume / 100f));
	}

	public static boolean wanted(@Nullable Screen s) {
		ChessConfig c = ChessConfig.get();
		return c.enabled && c.musicVolume > 0 && current().sound() != null && (s instanceof ChessScreen || s instanceof ChessSettingsScreen);
	}

	public static void tick(Minecraft mc) {
		if (!wanted(mc.gui.screen())) {
			stop(mc);
			return;
		}
		Track t = current();
		if (playing != null && !playingId.equals(t.id())) {
			stop(mc);
		}
		long now = System.currentTimeMillis();
		if (playing == null || now > checkAfter && !mc.getSoundManager().isActive(playing)) {
			if (playing != null) {
				mc.getSoundManager().stop(playing);
			}
			playing = new Loop(t.sound().value());
			playingId = t.id();
			checkAfter = now + 4000;
			mc.getSoundManager().play(playing);
		}
		if (mc.getMusicManager().getCurrentMusicTranslationKey() != null) {
			mc.getMusicManager().stopPlaying();
		}
	}

	public static void stop(Minecraft mc) {
		if (playing != null) {
			playing.end();
			mc.getSoundManager().stop(playing);
			playing = null;
			playingId = "";
		}
	}

	public static boolean isPlaying() {
		return playing != null;
	}

	static final class Loop extends AbstractTickableSoundInstance {
		Loop(SoundEvent event) {
			super(event, SoundSource.RECORDS, RandomSource.create());
			this.looping = true;
			this.delay = 0;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
			this.x = 0;
			this.y = 0;
			this.z = 0;
			this.volume = volume();
		}

		@Override
		public void tick() {
			this.volume = volume();
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		void end() {
			stop();
		}
	}
}
