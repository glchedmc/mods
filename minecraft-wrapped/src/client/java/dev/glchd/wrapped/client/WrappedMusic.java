package dev.glchd.wrapped.client;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/** Background music for the Wrapped slideshow: a looping music disc track, Pigstep by default. */
public final class WrappedMusic {
	/** Track id -> display name, in picker order. "off" = no music. */
	public static final Map<String, String> TRACKS = new LinkedHashMap<>();

	static {
		TRACKS.put("pigstep", "Pigstep");
		TRACKS.put("otherside", "Otherside");
		TRACKS.put("creator", "Creator");
		TRACKS.put("creator_music_box", "Creator (Music Box)");
		TRACKS.put("relic", "Relic");
		TRACKS.put("precipice", "Precipice");
		TRACKS.put("tears", "Tears");
		TRACKS.put("lava_chicken", "Lava Chicken");
		TRACKS.put("5", "5");
		TRACKS.put("mellohi", "Mellohi");
		TRACKS.put("chirp", "Chirp");
		TRACKS.put("stal", "Stal");
		TRACKS.put("cat", "Cat");
		TRACKS.put("blocks", "Blocks");
		TRACKS.put("wait", "Wait");
		TRACKS.put("off", "Off");
	}

	private static @Nullable SimpleSoundInstance current;
	private static boolean muted;
	private static boolean active;

	private WrappedMusic() {
	}

	public static String normalize(@Nullable String id) {
		if (id == null) {
			return "pigstep";
		}
		String s = id.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
		return TRACKS.containsKey(s) ? s : "pigstep";
	}

	public static String name(String id) {
		return TRACKS.getOrDefault(normalize(id), id);
	}

	private static @Nullable Holder<SoundEvent> sound(String id) {
		return switch (normalize(id)) {
			case "pigstep" -> SoundEvents.MUSIC_DISC_PIGSTEP;
			case "otherside" -> SoundEvents.MUSIC_DISC_OTHERSIDE;
			case "creator" -> SoundEvents.MUSIC_DISC_CREATOR;
			case "creator_music_box" -> SoundEvents.MUSIC_DISC_CREATOR_MUSIC_BOX;
			case "relic" -> SoundEvents.MUSIC_DISC_RELIC;
			case "precipice" -> SoundEvents.MUSIC_DISC_PRECIPICE;
			case "tears" -> SoundEvents.MUSIC_DISC_TEARS;
			case "lava_chicken" -> SoundEvents.MUSIC_DISC_LAVA_CHICKEN;
			case "5" -> SoundEvents.MUSIC_DISC_5;
			case "mellohi" -> SoundEvents.MUSIC_DISC_MELLOHI;
			case "chirp" -> SoundEvents.MUSIC_DISC_CHIRP;
			case "stal" -> SoundEvents.MUSIC_DISC_STAL;
			case "cat" -> SoundEvents.MUSIC_DISC_CAT;
			case "blocks" -> SoundEvents.MUSIC_DISC_BLOCKS;
			case "wait" -> SoundEvents.MUSIC_DISC_WAIT;
			default -> null;
		};
	}

	/** Starts the configured track (called when the slideshow opens). */
	public static void start() {
		active = true;
		muted = false;
		play();
	}

	private static void play() {
		Minecraft mc = Minecraft.getInstance();
		stopSound();
		WrappedConfig cfg = WrappedConfig.get();
		String id = normalize(cfg.musicTrack);
		Holder<SoundEvent> snd = sound(id);
		if (!active || muted || snd == null || cfg.musicVolume <= 0.001f) {
			return;
		}
		try {
			mc.getMusicManager().stopPlaying(); // no vanilla music on top of the track
			float vol = Math.max(0f, Math.min(1f, cfg.musicVolume));
			current = new SimpleSoundInstance(snd.value().location(), SoundSource.MUSIC, vol, 1.0f, RandomSource.create(), true, 0,
				SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true);
			mc.getSoundManager().play(current);
		} catch (Throwable t) {
			WrappedClient.LOGGER.warn("Could not play Wrapped music", t);
			current = null;
		}
	}

	/** Keeps vanilla background music from starting over the track while the slideshow is open. */
	public static void tick() {
		if (!active || current == null) {
			return;
		}
		try {
			Minecraft.getInstance().getMusicManager().stopPlaying();
		} catch (Throwable ignored) {
		}
	}

	/** Restarts the track after the track or volume changed. */
	public static void restart() {
		if (active) {
			play();
		}
	}

	public static void toggleMute() {
		muted = !muted;
		play();
	}

	public static boolean muted() {
		return muted;
	}

	/** Next track in the list (wraps around), saved to the config, and played right away. */
	public static String cycleTrack() {
		WrappedConfig cfg = WrappedConfig.get();
		String[] ids = TRACKS.keySet().toArray(new String[0]);
		int i = 0;
		String cur = normalize(cfg.musicTrack);
		for (int k = 0; k < ids.length; k++) {
			if (ids[k].equals(cur)) {
				i = k;
			}
		}
		cfg.musicTrack = ids[(i + 1) % ids.length];
		WrappedConfig.save();
		muted = false;
		play();
		return cfg.musicTrack;
	}

	/** Label for the slideshow button. */
	public static String buttonLabel() {
		WrappedConfig cfg = WrappedConfig.get();
		String id = normalize(cfg.musicTrack);
		if (id.equals("off")) {
			return "\u266A Music: Off";
		}
		return muted ? "\u266A Muted" : "\u266A " + name(id);
	}

	private static void stopSound() {
		if (current != null) {
			try {
				Minecraft.getInstance().getSoundManager().stop(current);
			} catch (Throwable ignored) {
			}
			current = null;
		}
	}

	/** Stops the track (called when the slideshow closes or another screen replaces it). */
	public static void stop() {
		active = false;
		stopSound();
	}
}
