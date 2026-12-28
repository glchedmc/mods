package dev.glchd.discordvc.core;

/**
 * Pure state machine for mic switching (no Minecraft / Discord dependencies, unit tested).
 * Keeps the chosen mode, remembers the last un-muted mode for quick mute, and handles push-to-switch (hold).
 */
public final class SwitchMachine {
	private MicMode mode = MicMode.BOTH;
	private MicMode lastLive = MicMode.BOTH;
	private MicMode beforeQuickMute;
	private MicMode beforeHold;
	private boolean holding;

	public MicMode mode() {
		return mode;
	}

	public boolean holding() {
		return holding;
	}

	public void set(MicMode m) {
		if (m == null) {
			return;
		}
		mode = m;
		if (m != MicMode.MUTED) {
			lastLive = m;
			beforeQuickMute = null;
		}
		// a manual choice while holding wins; releasing will not undo it
		beforeHold = null;
		holding = false;
	}

	/** Cycle Discord -> Voice Chat -> Both -> Muted -> Discord. */
	public MicMode cycle() {
		set(mode.next());
		return mode;
	}

	/** Quick mute: mute both, or go back to the mode you were in before. */
	public MicMode quickMute() {
		if (mode == MicMode.MUTED) {
			MicMode back = beforeQuickMute != null ? beforeQuickMute : lastLive;
			beforeQuickMute = null;
			set(back == MicMode.MUTED ? MicMode.BOTH : back);
		} else {
			MicMode prev = mode;
			set(MicMode.MUTED);
			beforeQuickMute = prev;
		}
		return mode;
	}

	/**
	 * Push-to-switch pressed. Target: the configured hold target, or "the other channel":
	 * Discord -> Voice Chat, Voice Chat -> Discord, Both -> Discord, Muted -> last live mode.
	 */
	public MicMode holdStart(MicMode configuredTarget) {
		if (holding) {
			return mode;
		}
		MicMode target = configuredTarget != null ? configuredTarget : other(mode);
		MicMode prev = mode;
		mode = target;
		beforeHold = prev;
		holding = true;
		return mode;
	}

	/** Push-to-switch released: back to the mode from before the hold. */
	public MicMode holdEnd() {
		if (!holding) {
			return mode;
		}
		holding = false;
		if (beforeHold != null) {
			mode = beforeHold;
			beforeHold = null;
		}
		return mode;
	}

	public MicMode other(MicMode m) {
		return switch (m) {
			case DISCORD -> MicMode.VOICE_CHAT;
			case VOICE_CHAT -> MicMode.DISCORD;
			case BOTH -> MicMode.DISCORD;
			case MUTED -> lastLive == MicMode.MUTED ? MicMode.BOTH : lastLive;
		};
	}
}
