package dev.glchd.voicechanger;

import dev.glchd.voicechanger.dsp.Presets;
import dev.glchd.voicechanger.dsp.VoiceProcessor;
import dev.glchd.voicechanger.dsp.VoiceSettings;
import dev.glchd.voicechanger.ui.ThemedScreen;
import dev.glchd.voicechanger.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

public class VoiceChangerScreen extends ThemedScreen {
	private String newName = "";
	private double meterIn, meterOut;

	public VoiceChangerScreen(@Nullable Screen parent) {
		super("Voice Changer", parent);
	}

	@Override
	protected String subtitle() {
		return "change your voice in Simple Voice Chat";
	}

	private static VcConfig c() {
		return VcConfig.get();
	}

	private static VoiceSettings v() {
		return VcConfig.get().voice;
	}

	/** A slider that marks the preset as "Custom" when moved. */
	private void vs(Section s, String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, String unit, @Nullable String tip) {
		slider(s, label, min, max, step, get, val -> {
			if (Math.abs(get.getAsDouble() - val) > 1e-9) {
				set.accept(val);
				c().preset = "Custom";
			}
		}, unit, tip);
	}

	@Override
	protected void build() {
		VcConfig c = c();
		master(() -> c.enabled, on -> c.enabled = on, "Master switch: off = your mic goes out untouched (toggle key: " + VoiceChanger.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var st = section("STATUS");
		info(st, "Simple Voice Chat", SvcBridge::status);
		if (!SvcBridge.installed()) {
			note(st, "Simple Voice Chat is required. Install it (Modrinth: simple-voice-chat) for this Minecraft version, then restart. Until then this mod does nothing.");
		}
		info(st, "Voice", () -> !c.enabled ? "OFF" : c.voice.isNeutral() ? "ON, but no effect set" : "ON · " + c.preset);
		row(st, 30, this::drawMeter);
		info(st, "Added delay", () -> c.enabled && !c.voice.isNeutral() ? String.format(Locale.ROOT, "%.0f ms", VoiceProcessor.latencyMs()) : "none");

		var pre = section("PRESETS");
		List<String> names = new ArrayList<>(Presets.BUILT_IN.keySet());
		for (int i = 0; i < names.size(); i += 3) {
			List<String> part = names.subList(i, Math.min(names.size(), i + 3));
			String[] labels = part.toArray(String[]::new);
			Runnable[] acts = new Runnable[labels.length];
			String[] tips = new String[labels.length];
			for (int j = 0; j < labels.length; j++) {
				String n = labels[j];
				acts[j] = () -> {
					c.apply(n);
					if (!n.equals("Off")) {
						c.enabled = true;
					}
				};
				tips[j] = tipFor(n);
			}
			buttons(pre, labels, acts, tips);
		}
		info(pre, "Current", () -> c.preset);
		textField(pre, "Save the sliders as my preset", () -> newName, s -> newName = s, "name, e.g. Villager", 24, "Type a name, then click Save preset");
		buttons(pre, new String[]{"Save preset"}, new Runnable[]{() -> {
			c.saveAs(newName);
			newName = "";
			rebuild();
		}}, new String[]{"Saves every slider below under that name"});
		if (!c.custom.isEmpty()) {
			var mine = section("MY PRESETS");
			for (String n : new ArrayList<>(c.custom.keySet())) {
				buttons(mine, new String[]{n, "Delete " + n}, new Runnable[]{() -> {
					c.apply(n);
					c.enabled = true;
				}, () -> {
					c.custom.remove(n);
					if (c.preset.equals(n)) {
						c.preset = "Custom";
					}
					rebuild();
				}}, new String[]{"Load " + n, "Remove this preset"});
			}
		}

		var pitch = section("PITCH");
		vs(pitch, "Pitch", -12, 12, 0.5, () -> v().pitch, x -> v().pitch = x, " st", "Semitones. Speed stays the same. -5 = deeper, +5 = higher, 12 = one octave");
		vs(pitch, "Formant", -12, 12, 0.5, () -> v().formant, x -> v().formant = x, " st",
			"The size of your 'throat'. 0 keeps your natural voice character; set it equal to Pitch for a cartoon chipmunk/giant sound");
		buttons(pitch, new String[]{"Cartoon", "Natural", "Reset"}, new Runnable[]{
			() -> {
				v().formant = v().pitch;
				c.preset = "Custom";
			},
			() -> {
				v().formant = 0;
				c.preset = "Custom";
			},
			() -> {
				v().pitch = 0;
				v().formant = 0;
				c.preset = "Custom";
			}
		}, new String[]{"Formant = pitch: cartoon chipmunk / giant sound", "Formant 0: keep your own voice character", "Pitch and formant back to 0"});

		var tone = section("TONE");
		vs(tone, "Bass", -12, 12, 0.5, () -> v().bass, x -> v().bass = x, " dB", "Low shelf at 200 Hz");
		vs(tone, "Treble", -12, 12, 0.5, () -> v().treble, x -> v().treble = x, " dB", "High shelf at 3.5 kHz");
		vs(tone, "Low cut", 20, 1000, 10, () -> v().lowCut, x -> v().lowCut = x, " Hz", "Removes rumble below this. 20 = off. 300-500 = phone/radio");
		vs(tone, "High cut", 1500, 20000, 250, () -> v().highCut, x -> v().highCut = x, " Hz", "Removes highs above this. 20000 = off. 3000 = radio");

		var fx = section("EFFECTS");
		vs(fx, "Distortion", 0, 100, 1, () -> v().drive, x -> v().drive = x, " %", "Warm overdrive (soft clipping, then a gentle filter so it stays smooth)");
		vs(fx, "Robot", 0, 100, 1, () -> v().robot, x -> v().robot = x, " %", "Ring modulation: the classic robot/Dalek sound");
		vs(fx, "Robot tone", 20, 400, 5, () -> v().robotHz, x -> v().robotHz = x, " Hz", "Low = buzzy robot, high = metallic alien");
		vs(fx, "Bit depth", 3, 16, 1, () -> v().bits, x -> v().bits = x, " bits", "Bitcrush. 16 = clean, 4-6 = crunchy retro game");
		vs(fx, "Sample crush", 1, 16, 1, () -> v().crushRate, x -> v().crushRate = x, "x", "Lower sample rate. 1 = clean");

		var sp = section("ECHO & REVERB");
		vs(sp, "Echo", 0, 100, 1, () -> v().echoMix, x -> v().echoMix = x, " %", "How loud the echoes are");
		vs(sp, "Echo delay", 10, 1000, 10, () -> v().echoMs, x -> v().echoMs = x, " ms", "Time between echoes. 10-20 ms = metallic, 300 = cave");
		vs(sp, "Echo feedback", 0, 90, 1, () -> v().echoFeedback, x -> v().echoFeedback = x, " %", "How many times it repeats");
		vs(sp, "Reverb", 0, 100, 1, () -> v().reverb, x -> v().reverb = x, " %", "Room sound");
		vs(sp, "Room size", 0, 100, 1, () -> v().roomSize, x -> v().roomSize = x, " %", "Small room to huge hall");

		var out = section("OUTPUT");
		vs(out, "Volume", -12, 12, 0.5, () -> v().gainDb, x -> v().gainDb = x, " dB", "A soft limiter stops it from ever clipping");
		vs(out, "Mix", 0, 100, 1, () -> v().mix, x -> v().mix = x, " %", "100 = fully changed voice, 0 = your normal voice");

		var test = section("HEAR MYSELF");
		toggle(test, "Hear myself while talking", () -> c.monitor, on -> c.monitor = on, "Plays your changed voice back to you while you talk on a server with voice chat. Use headphones");
		slider(test, "Hear-myself volume", 0, 100, 5, () -> c.monitorVolume, x -> c.monitorVolume = x, " %", null);
		buttons(test, new String[]{"Open SVC mic test"}, new Runnable[]{() -> {
			Screen s = SvcBridge.settingsScreen(this);
			if (s != null) {
				Minecraft.getInstance().gui.setScreen(s);
			}
		}}, new String[]{SvcBridge.installed() ? "Voice chat settings: click 'Test microphone' to hear the changed voice, works in the main menu too" : "Needs Simple Voice Chat"});
		note(test, "SVC's Test microphone button plays your voice WITH the changer. Others hear exactly what you hear there.");

		var keys = section("KEYS");
		keyInfo(keys, "Open this menu", VoiceChanger.MENU);
		keyInfo(keys, "Voice changer on / off", VoiceChanger.TOGGLE);
		toggle(keys, "Show a message when toggled", () -> c.toggleMessage, on -> c.toggleMessage = on, null);
		note(keys, "Also in Mod Hub (F8, Fn+F8 on a Mac) and Mod Menu.");
	}

	private static String tipFor(String n) {
		return switch (n) {
			case "Off" -> "Your normal voice";
			case "Deep Voice" -> "5 semitones lower with a bigger chest, still clear";
			case "Chipmunk" -> "Fast-cartoon squeak, pitch and formants up";
			case "Robot" -> "Ring modulator with a metallic comb";
			case "Radio" -> "Walkie-talkie: narrow band, a bit of crunch";
			case "Demon" -> "9 semitones down, gritty, in a big room";
			case "Girl-ish" -> "Higher pitch, formants up a little so it stays natural";
			case "Cave Echo" -> "Long echoes in a huge cave";
			default -> n;
		};
	}

	private void rebuild() {
		save();
		rebuildWidgets();
	}

	private void drawMeter(GuiGraphicsExtractor g, int x, int y, int w) {
		AudioEngine.Stream s = AudioEngine.recent();
		boolean live = AudioEngine.audioRecently();
		double in = live ? s.inPeak() : 0, out = live ? s.outPeak() : 0;
		meterIn = Math.max(in, meterIn * 0.9);
		meterOut = Math.max(out, meterOut * 0.9);
		bar(g, x, y, w, "Mic", meterIn);
		bar(g, x, y + 14, w, "Out", meterOut);
		RECTS.put("meter", new int[]{x, y, w, 28});
	}

	private void bar(GuiGraphicsExtractor g, int x, int y, int w, String label, double peak) {
		g.text(font, label, x + 8, y + 3, 0xFFB0B0C4, false);
		int bx = x + 34, bw = w - 42;
		Ui.rr(g, bx, y + 4, bw, 6, 3, Ui.C_TRACK);
		double db = peak <= 1e-5 ? -60 : 20 * Math.log10(peak);
		float frac = (float) Math.max(0, Math.min(1, (db + 60) / 60));
		int col = db > -3 ? Ui.C_BAD : db > -12 ? Ui.C_WARN : Ui.C_GOOD;
		if (frac > 0.01f) {
			Ui.rr(g, bx, y + 4, Math.max(4, (int) (bw * frac)), 6, 3, col);
		}
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return VoiceChanger.MENU.matches(event);
	}

	@Override
	protected void save() {
		VcConfig.save();
	}

	@Override
	protected String footerLeft() {
		return VoiceChanger.MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return AudioEngine.audioRecently() ? "mic live" : SvcBridge.installed() ? "talk to see the meter" : "needs Simple Voice Chat";
	}
}
