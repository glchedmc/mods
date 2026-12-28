package dev.glchd.discordvc.core;

/** Which microphone channel(s) your voice goes to. */
public enum MicMode {
	DISCORD("Discord", true, false, 0xFF5865F2),
	VOICE_CHAT("Voice Chat", false, true, 0xFF4F8CFF),
	BOTH("Both", true, true, 0xFF7DDC9A),
	MUTED("Muted", false, false, 0xFFFF6B6B);

	public final String label;
	/** Discord mic should be live in this mode. */
	public final boolean discordLive;
	/** Simple Voice Chat mic should be live in this mode. */
	public final boolean vcLive;
	public final int color;

	MicMode(String label, boolean discordLive, boolean vcLive, int color) {
		this.label = label;
		this.discordLive = discordLive;
		this.vcLive = vcLive;
		this.color = color;
	}

	public static final String[] LABELS = {"Discord", "Voice Chat", "Both", "Muted"};

	public MicMode next() {
		return values()[(ordinal() + 1) % values().length];
	}

	public static MicMode parse(String s, MicMode def) {
		if (s == null) {
			return def;
		}
		for (MicMode m : values()) {
			if (m.name().equalsIgnoreCase(s.trim()) || m.label.equalsIgnoreCase(s.trim())) {
				return m;
			}
		}
		String t = s.trim().toLowerCase();
		if (t.equals("vc") || t.equals("voicechat") || t.equals("voice chat") || t.equals("game")) {
			return VOICE_CHAT;
		}
		if (t.equals("mute") || t.equals("none") || t.equals("off")) {
			return MUTED;
		}
		if (t.equals("all")) {
			return BOTH;
		}
		return def;
	}
}
