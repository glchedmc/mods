package dev.glchd.voicechanger.dsp;

/** Every slider of the voice changer. Plain fields so Gson can save it and presets can copy it. */
public final class VoiceSettings {
	/** Pitch shift in semitones, -12..+12 (speed stays the same). */
	public double pitch = 0;
	/** Formant (voice character / throat size) shift in semitones, -12..+12. 0 = keep your natural formants. */
	public double formant = 0;
	/** Distortion drive, 0..100 %. */
	public double drive = 0;
	/** Ring modulation (robot) amount 0..100 % and carrier frequency 20..400 Hz. */
	public double robot = 0;
	public double robotHz = 50;
	/** Bitcrush: 16 = clean, down to 3 bits. Rate crush 1 = clean, up to 16x sample hold. */
	public double bits = 16;
	public double crushRate = 1;
	/** EQ in dB, -12..+12. */
	public double bass = 0;
	public double treble = 0;
	/** Band limits: low cut 20 Hz (off) .. 1000 Hz, high cut 20000 Hz (off) down to 1500 Hz. */
	public double lowCut = 20;
	public double highCut = 20000;
	/** Echo: delay 10..1000 ms, feedback 0..90 %, mix 0..100 %. */
	public double echoMs = 250;
	public double echoFeedback = 35;
	public double echoMix = 0;
	/** Reverb mix 0..100 %, room size 0..100 %. */
	public double reverb = 0;
	public double roomSize = 60;
	/** Output volume in dB, -12..+12 (a soft limiter stops clipping). */
	public double gainDb = 0;
	/** Dry/wet mix 0..100 % (100 = fully changed voice). */
	public double mix = 100;

	public VoiceSettings copy() {
		VoiceSettings s = new VoiceSettings();
		s.copyFrom(this);
		return s;
	}

	public void copyFrom(VoiceSettings o) {
		pitch = o.pitch;
		formant = o.formant;
		drive = o.drive;
		robot = o.robot;
		robotHz = o.robotHz;
		bits = o.bits;
		crushRate = o.crushRate;
		bass = o.bass;
		treble = o.treble;
		lowCut = o.lowCut;
		highCut = o.highCut;
		echoMs = o.echoMs;
		echoFeedback = o.echoFeedback;
		echoMix = o.echoMix;
		reverb = o.reverb;
		roomSize = o.roomSize;
		gainDb = o.gainDb;
		mix = o.mix;
	}

	public void sanitize() {
		pitch = c(pitch, -12, 12);
		formant = c(formant, -12, 12);
		drive = c(drive, 0, 100);
		robot = c(robot, 0, 100);
		robotHz = c(robotHz, 20, 400);
		bits = c(bits, 3, 16);
		crushRate = c(crushRate, 1, 16);
		bass = c(bass, -12, 12);
		treble = c(treble, -12, 12);
		lowCut = c(lowCut, 20, 1000);
		highCut = c(highCut, 1500, 20000);
		echoMs = c(echoMs, 10, 1000);
		echoFeedback = c(echoFeedback, 0, 90);
		echoMix = c(echoMix, 0, 100);
		reverb = c(reverb, 0, 100);
		roomSize = c(roomSize, 0, 100);
		gainDb = c(gainDb, -12, 12);
		mix = c(mix, 0, 100);
	}

	/** True when nothing would change the sound (then audio is passed through untouched, no added delay). */
	public boolean isNeutral() {
		return Math.abs(pitch) < 0.01 && Math.abs(formant) < 0.01 && drive < 0.5 && robot < 0.5 && bits > 15.5 && crushRate < 1.5
			&& Math.abs(bass) < 0.1 && Math.abs(treble) < 0.1 && lowCut <= 21 && highCut >= 19999 && echoMix < 0.5 && reverb < 0.5
			&& Math.abs(gainDb) < 0.1 || mix < 0.5 && Math.abs(gainDb) < 0.1;
	}

	private static double c(double v, double lo, double hi) {
		if (Double.isNaN(v)) {
			return lo;
		}
		return Math.max(lo, Math.min(hi, v));
	}
}
