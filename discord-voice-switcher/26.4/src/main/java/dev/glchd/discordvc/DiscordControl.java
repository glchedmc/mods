package dev.glchd.discordvc;

import dev.glchd.discordvc.core.DvcConfig;
import dev.glchd.discordvc.discord.AppVolume;
import dev.glchd.discordvc.discord.DiscordRpc;
import dev.glchd.discordvc.discord.HotkeySender;

/**
 * Applies the wanted Discord mic / output state using the best available method:
 * RPC (full control) or the hotkey fallback (presses Discord's own mute toggle) plus the OS mixer for output volume.
 */
public final class DiscordControl {
	private final DiscordRpc rpc;
	/** What we believe Discord's mute state is in hotkey mode (toggle keys give no feedback). */
	private Boolean assumedMuted;
	private Boolean lastWantMute;
	private double lastOutputSent = -1;
	private long lastOutputSentAt;
	private volatile String lastFallback = "";

	public DiscordControl(DiscordRpc rpc) {
		this.rpc = rpc;
	}

	public boolean rpcUsable() {
		return rpc.ready();
	}

	public String method(DvcConfig c) {
		if (c.discordControl.equals("RPC")) {
			return rpc.ready() ? "Discord RPC" : "Discord RPC (not authorized)";
		}
		if (c.discordControl.equals("HOTKEY")) {
			return "Hotkey fallback";
		}
		return rpc.ready() ? "Discord RPC" : "Hotkey fallback";
	}

	private boolean useRpc(DvcConfig c) {
		return !c.discordControl.equals("HOTKEY") && rpc.ready();
	}

	public Boolean discordMuted(DvcConfig c) {
		if (useRpc(c) && rpc.voiceKnown()) {
			return rpc.voice().mute;
		}
		return assumedMuted;
	}

	/** Make the Discord mic live (live=true) or muted. */
	public void applyMic(DvcConfig c, boolean live) {
		boolean wantMute = !live;
		if (useRpc(c)) {
			if (lastWantMute != null && lastWantMute == wantMute) {
				// already asked for this; don't fight the user if they changed it in Discord by hand
				return;
			}
			rpc.setMute(wantMute);
			lastWantMute = wantMute;
			assumedMuted = wantMute;
			return;
		}
		if (c.discordControl.equals("RPC")) {
			return;
		}
		if (lastWantMute != null && lastWantMute == wantMute) {
			return;
		}
		lastWantMute = wantMute;
		if (assumedMuted != null && assumedMuted == wantMute) {
			return;
		}
		if (assumedMuted == null && !wantMute) {
			// unknown state and we want it live: assume Discord is live already, don't toggle blindly
			assumedMuted = false;
			return;
		}
		assumedMuted = wantMute;
		HotkeySender.pressAsync(c.discordMuteHotkey, r -> lastFallback = r);
	}

	/** Tell the fallback what Discord's mute state is, if the user knows (setup panel buttons). */
	public void assumeMuted(boolean muted) {
		assumedMuted = muted;
	}

	public String lastFallback() {
		return lastFallback;
	}

	public void setDeafen(DvcConfig c, boolean deaf) {
		c.discordDeafen = deaf;
		if (useRpc(c)) {
			rpc.setDeaf(deaf);
		} else if (!c.discordDeafenHotkey.isEmpty()) {
			HotkeySender.pressAsync(c.discordDeafenHotkey, r -> lastFallback = r);
		}
	}

	public void setInputVolume(DvcConfig c, double v) {
		c.discordInputVolume = v;
		if (useRpc(c)) {
			rpc.setInputVolume(v);
		}
	}

	public void setOutputVolume(DvcConfig c, double v) {
		c.discordOutputVolume = v;
		applyOutput(c, v, true);
	}

	/** Output volume including ducking. gain 0..1. */
	public void applyOutput(DvcConfig c, double base, double gain) {
		applyOutput(c, base * gain, false);
	}

	private void applyOutput(DvcConfig c, double v, boolean force) {
		long now = System.currentTimeMillis();
		if (!force && Math.abs(v - lastOutputSent) < 1.5) {
			return;
		}
		if (!force && now - lastOutputSentAt < 120) {
			return;
		}
		lastOutputSent = v;
		lastOutputSentAt = now;
		if (useRpc(c)) {
			rpc.setOutputVolume(v);
		} else if (AppVolume.supported()) {
			AppVolume.setDiscordOutputAsync(v);
		}
	}

	public void resetTracking() {
		lastWantMute = null;
	}
}
