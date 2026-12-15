package dev.glchd.voicechanger.dsp;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Built-in presets, tuned by ear on rendered samples. */
public final class Presets {
	private Presets() {
	}

	public static final Map<String, VoiceSettings> BUILT_IN = new LinkedHashMap<>();

	private static void add(String name, Consumer<VoiceSettings> f) {
		VoiceSettings s = new VoiceSettings();
		f.accept(s);
		s.sanitize();
		BUILT_IN.put(name, s);
	}

	static {
		add("Off", s -> {
		});
		add("Deep Voice", s -> {
			s.pitch = -5;
			s.formant = -3;
			s.bass = 3;
			s.gainDb = 1;
		});
		add("Chipmunk", s -> {
			s.pitch = 8;
			s.formant = 8;
			s.treble = 1;
		});
		add("Robot", s -> {
			s.robot = 70;
			s.robotHz = 55;
			s.echoMs = 12;
			s.echoFeedback = 55;
			s.echoMix = 40;
			s.bits = 12;
			s.lowCut = 120;
		});
		add("Radio", s -> {
			s.lowCut = 400;
			s.highCut = 3200;
			s.drive = 35;
			s.bits = 10;
			s.crushRate = 2;
			s.treble = 2;
			s.gainDb = 2;
		});
		add("Demon", s -> {
			s.pitch = -9;
			s.formant = -5;
			s.drive = 25;
			s.bass = 4;
			s.reverb = 30;
			s.roomSize = 70;
			s.gainDb = 2;
		});
		add("Girl-ish", s -> {
			s.pitch = 5;
			s.formant = 2.5;
			s.lowCut = 90;
			s.treble = 1.5;
		});
		add("Cave Echo", s -> {
			s.echoMs = 320;
			s.echoFeedback = 40;
			s.echoMix = 45;
			s.reverb = 45;
			s.roomSize = 85;
			s.treble = -2;
		});
	}
}
