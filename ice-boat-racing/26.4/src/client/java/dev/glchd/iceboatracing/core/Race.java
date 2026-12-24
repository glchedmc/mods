package dev.glchd.iceboatracing.core;

import java.util.ArrayList;
import java.util.List;

/**
 * One race: 60 Hz fixed-step simulation, 3-2-1-GO countdown, checkpoint-validated laps (no skipping), split times,
 * boost/wall feedback counters, ghost recording and finish detection.
 */
public final class Race {
	public enum Phase { COUNTDOWN, RACING, FINISHED }

	public static final double COUNTDOWN = 3.0;
	public static final int GHOST_EVERY = 3; // record every 3rd step = 20 Hz

	public final Track track;
	public final BoatPhysics boat;
	public final int laps;
	public final boolean recordGhost;
	public Phase phase = Phase.COUNTDOWN;
	public double countdown = COUNTDOWN;
	public int countdownShown = 3;     // 3,2,1,0(=GO)
	public double time;                // race time in seconds after GO
	public int lap = 1;                // current lap (1..laps)
	public int nextGate;               // index into track.gateS
	public int gatesPassed;
	public int skippedGates;           // forward gate crossings that were out of order (ignored)
	public final List<Double> lapTimes = new ArrayList<>();
	public final List<Double> splits = new ArrayList<>();
	public double lastLapStart;
	public double finishTime = -1;
	public int boosts;
	public int steps;
	private int lastPad = -1;
	public final Ghost rec = new Ghost();

	public Race(Track track, int laps, boolean recordGhost) {
		this.track = track;
		this.laps = laps;
		this.recordGhost = recordGhost;
		this.boat = new BoatPhysics(track);
	}

	/** Progress metric for position ordering: gates passed * big + distance along track. */
	public double progress() {
		double s = boat.hit != null ? boat.hit.s : track.nearest(boat.x, boat.y).s;
		double rel = track.wrapS(s - track.startS);
		return gatesPassed * track.length / track.gateS.length + rel * 0.0 + alongGate(rel);
	}

	private double alongGate(double rel) {
		return rel / track.gateS.length;
	}

	public void step(BoatPhysics.Input in) {
		steps++;
		if (phase == Phase.COUNTDOWN) {
			countdown -= BoatPhysics.DT;
			int shown = (int) Math.ceil(Math.max(0, countdown));
			countdownShown = shown;
			if (countdown <= 0) {
				phase = Phase.RACING;
				countdownShown = 0;
			}
			// boats can rev but not move before GO: simulate with no throttle
			return;
		}
		if (phase == Phase.FINISHED) {
			// keep rolling after the finish line
			boat.step(coast(in));
			time += BoatPhysics.DT;
			return;
		}
		double px = boat.x, py = boat.y;
		boat.step(in);
		time += BoatPhysics.DT;
		if (boat.boosting() && boat.boostPad != lastPad && boat.boostPad >= 0) {
			boosts++;
		}
		lastPad = boat.boosting() ? boat.boostPad : -1;
		if (recordGhost && steps % GHOST_EVERY == 0) {
			rec.add(time, boat.x, boat.y, boat.heading);
		}
		checkGates(px, py, boat.x, boat.y);
	}

	private static BoatPhysics.Input coast(BoatPhysics.Input in) {
		return new BoatPhysics.Input(0, in.steer * 0.5, false);
	}

	private void checkGates(double x0, double y0, double x1, double y1) {
		int n = track.gateS.length;
		for (int g = 0; g < n; g++) {
			if (!track.crossesGateForward(g, x0, y0, x1, y1)) {
				continue;
			}
			if (g != nextGate) {
				skippedGates++;
				continue;
			}
			gatesPassed++;
			if (g == n - 1) {
				lapTimes.add(time - lastLapStart);
				lastLapStart = time;
				if (lap >= laps) {
					phase = Phase.FINISHED;
					finishTime = time;
					if (recordGhost) {
						rec.add(time, boat.x, boat.y, boat.heading);
						rec.finishTime = time;
					}
					return;
				}
				lap++;
				nextGate = 0;
			} else {
				splits.add(time);
				nextGate = g + 1;
			}
		}
	}

	public boolean finished() {
		return phase == Phase.FINISHED;
	}

	public static String formatTime(double seconds) {
		if (seconds < 0 || Double.isNaN(seconds)) {
			return "--:--.---";
		}
		int ms = (int) Math.round(seconds * 1000);
		int m = ms / 60000;
		int s = (ms / 1000) % 60;
		return String.format("%d:%02d.%03d", m, s, ms % 1000);
	}
}
