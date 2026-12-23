package dev.glchd.weatherforecast.core;

import dev.glchd.weatherforecast.core.Forecast.State;

/**
 * Multiplayer: servers never send the future weather timers, so this watches the live rain/thunder levels
 * (which the server does sync while they fade in/out over 5 s) and times the current state.
 * Pure Java; one tracker per server address.
 */
public final class ServerTracker {
	public enum Alert { NONE, RAIN_STARTING, THUNDER_STARTING, CLEARING, THUNDER_ENDING }

	private boolean init;
	private float lastRain, lastThunder;
	public State state = State.CLEAR;
	public int stateTicks;
	public boolean rainRising, rainFalling;
	private boolean onsetArmed = true, clearArmed = true, thunderArmed = true;

	public void reset() {
		init = false;
		stateTicks = 0;
	}

	private static State classify(float rain, float thunder) {
		if (rain > 0.2f) {
			return thunder > 0.9f ? State.THUNDER : State.RAIN;
		}
		return State.CLEAR;
	}

	/** Call once per client tick with level.getRainLevel(1) and level.getThunderLevel(1). */
	public Alert tick(float rain, float thunder) {
		Alert alert = Alert.NONE;
		if (!init) {
			init = true;
			lastRain = rain;
			lastThunder = thunder;
			state = classify(rain, thunder);
			stateTicks = 0;
			rainRising = rainFalling = false;
			return Alert.NONE;
		}
		boolean rising = rain > lastRain + 1e-4f;
		boolean falling = rain < lastRain - 1e-4f;
		// Early onset: rain level starts climbing from (almost) nothing, ~4 s before vanilla calls it rain.
		if (rain <= 0.0f) {
			onsetArmed = true;
		}
		if (rain >= 1.0f) {
			clearArmed = true;
		}
		if (thunder <= 0.0f) {
			thunderArmed = true;
		}
		if (onsetArmed && rising && lastRain <= 0.01f && rain > 0.0f && state == State.CLEAR) {
			alert = Alert.RAIN_STARTING;
			onsetArmed = false;
		}
		// Early clearing: rain level starts dropping from full.
		if (clearArmed && falling && lastRain >= 0.99f && state != State.CLEAR) {
			alert = Alert.CLEARING;
			clearArmed = false;
		}
		boolean thunderRising = thunder > lastThunder + 1e-4f;
		boolean thunderFalling = thunder < lastThunder - 1e-4f;
		if (alert == Alert.NONE && thunderArmed && thunderRising && lastThunder <= 0.01f && thunder > 0f && state != State.THUNDER && rain > 0.2f) {
			alert = Alert.THUNDER_STARTING;
			thunderArmed = false;
		}
		if (alert == Alert.NONE && thunderFalling && lastThunder >= 0.85f && state == State.THUNDER && !falling) {
			alert = Alert.THUNDER_ENDING;
		}
		rainRising = rising && rain < 0.99f;
		rainFalling = falling && rain > 0.01f;
		State now = classify(rain, thunder);
		if (now != state) {
			state = now;
			stateTicks = 0;
		} else {
			stateTicks++;
		}
		lastRain = rain;
		lastThunder = thunder;
		return alert;
	}
}
