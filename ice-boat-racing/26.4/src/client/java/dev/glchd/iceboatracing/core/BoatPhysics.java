package dev.glchd.iceboatracing.core;

/**
 * Top-down blue-ice boat drift physics, stepped at a fixed 60 Hz.
 *
 * Like a Minecraft boat on blue ice, the hull keeps its momentum: the velocity vector is separate from the heading, so
 * steering turns the bow while the boat keeps sliding in its old direction and slowly grips. Blue ice has very little
 * drag and little lateral grip (long slides), packed-snow shoulders slow the boat and grip harder, the space-bar
 * handbrake breaks the stern loose for tight drifts, and snow-wall barriers bounce the boat back with a speed loss.
 * Boost pads kick the boat forward and raise its top speed for a moment.
 */
public final class BoatPhysics {
	public static final double DT = 1.0 / 60.0;
	public static final double MAX_SPEED = 17.0;          // blocks/s on blue ice
	public static final double BOOST_MAX_SPEED = 27.0;
	public static final double ENGINE_ACCEL = 15.0;
	public static final double REVERSE_ACCEL = 7.0;
	public static final double BRAKE_DECEL = 16.0;
	public static final double ICE_FORWARD_DRAG = 0.22;
	public static final double ICE_LATERAL_GRIP = 1.35;    // 1/s
	public static final double SNOW_FORWARD_DRAG = 1.6;
	public static final double SNOW_LATERAL_GRIP = 3.6;
	public static final double TURN_RATE = 2.7;            // rad/s
	public static final double HANDBRAKE_TURN = 1.45;
	public static final double BOOST_TIME = 1.25;          // s
	public static final double BOOST_KICK = 7.0;           // blocks/s added along the heading
	public static final double WALL_RESTITUTION = 0.45;

	public static final class Input {
		public double throttle;  // -1..1 (S = brake/reverse)
		public double steer;     // -1..1 (A = left = negative? see step: positive turns clockwise on screen... we use +1 = left (counter-clockwise in math coords))
		public boolean handbrake;

		public Input() {
		}

		public Input(double throttle, double steer, boolean handbrake) {
			this.throttle = throttle;
			this.steer = steer;
			this.handbrake = handbrake;
		}

		public Input copy() {
			return new Input(throttle, steer, handbrake);
		}
	}

	public final Track track;
	public double x, y;
	public double heading;
	public double vx, vy;
	public double boostTimer;
	public int boostPad = -1;
	public int wallBumps;
	public boolean bumpedThisStep;
	public double lastBumpStrength;
	public boolean drifting;
	public double slipAngle;
	public Track.Surface surface = Track.Surface.ICE;
	public Track.Hit hit;
	/** Steering multiplier from settings (0.5 .. 1.5). */
	public double steerSensitivity = 1.0;

	public BoatPhysics(Track track) {
		this.track = track;
		reset(0);
	}

	public void reset(int gridSlot) {
		double[] g = track.gridPos(gridSlot);
		x = g[0];
		y = g[1];
		heading = g[2];
		vx = vy = 0;
		boostTimer = 0;
		boostPad = -1;
		wallBumps = 0;
		bumpedThisStep = false;
		drifting = false;
		slipAngle = 0;
		hit = track.nearest(x, y);
		surface = hit.surface;
	}

	public double speed() {
		return Math.hypot(vx, vy);
	}

	/** Signed forward speed along the heading. */
	public double forwardSpeed() {
		return vx * Math.cos(heading) + vy * Math.sin(heading);
	}

	public double lateralSpeed() {
		return -vx * Math.sin(heading) + vy * Math.cos(heading);
	}

	public boolean boosting() {
		return boostTimer > 0;
	}

	private static double wrapAngle(double a) {
		while (a > Math.PI) a -= 2 * Math.PI;
		while (a < -Math.PI) a += 2 * Math.PI;
		return a;
	}

	/** One fixed step. */
	public void step(Input in) {
		double dt = DT;
		bumpedThisStep = false;
		hit = track.nearest(x, y);
		surface = hit.surface;
		boolean snow = surface == Track.Surface.SNOW || surface == Track.Surface.WALL || surface == Track.Surface.OUTSIDE;

		double fx = Math.cos(heading), fy = Math.sin(heading);
		double lx = -fy, ly = fx;
		double vf = vx * fx + vy * fy;
		double vl = vx * lx + vy * ly;

		// steering: the bow turns, the velocity does not follow immediately -> drift
		double speed = Math.hypot(vf, vl);
		double authority = Math.min(1.0, speed / 4.0 + 0.15);
		if (vf < -0.5) authority = -authority; // reversing flips steering like a real boat
		double turn = TURN_RATE * (in.handbrake ? HANDBRAKE_TURN : 1.0) * steerSensitivity;
		heading = wrapAngle(heading + in.steer * turn * authority * dt);

		// engine / brake
		if (in.throttle > 0) {
			vf += ENGINE_ACCEL * in.throttle * dt;
		} else if (in.throttle < 0) {
			if (vf > 0.3) {
				vf = Math.max(0, vf + BRAKE_DECEL * in.throttle * dt);
			} else {
				vf = Math.max(-5.0, vf + REVERSE_ACCEL * in.throttle * dt);
			}
		}
		if (in.handbrake) {
			vf -= Math.signum(vf) * Math.min(Math.abs(vf), 5.0 * dt);
		}

		// boost pads
		int pad = track.padAt(x, y);
		if (pad >= 0 && pad != boostPad) {
			boostTimer = BOOST_TIME;
			vf += BOOST_KICK;
		}
		boostPad = pad;
		if (boostTimer > 0) {
			boostTimer = Math.max(0, boostTimer - dt);
			vf += 6.0 * dt;
		}

		// drag + grip
		double drag = snow ? SNOW_FORWARD_DRAG : ICE_FORWARD_DRAG;
		double grip = snow ? SNOW_LATERAL_GRIP : ICE_LATERAL_GRIP;
		if (in.handbrake && !snow) {
			grip *= 0.35; // break loose
		}
		if (boostTimer <= 0 && in.throttle <= 0) {
			drag += 0.12; // coasting
		}
		vf *= Math.exp(-drag * dt);
		vl *= Math.exp(-grip * dt);

		double cap = boostTimer > 0 ? BOOST_MAX_SPEED : MAX_SPEED;
		if (snow) {
			cap = Math.min(cap, 9.0);
		}
		double sp = Math.hypot(vf, vl);
		if (sp > cap) {
			double k = Math.max(cap, sp - 12.0 * dt) / sp; // gentle bleed-off above the cap
			vf *= k;
			vl *= k;
		}

		// vf/vl live in the PRE-steering frame (axes captured before the heading turned), so put them back into that
		// same frame: the velocity vector keeps its world direction while the bow rotates -> the boat slides/drifts.
		// The lateral grip above only gradually bleeds off the sideways component, so the slip angle builds up.
		vx = vf * fx + vl * lx;
		vy = vf * fy + vl * ly;

		x += vx * dt;
		y += vy * dt;

		collide();

		slipAngle = speed() > 1.0 ? wrapAngle(Math.atan2(vy, vx) - heading) : 0;
		drifting = speed() > 5.0 && Math.abs(slipAngle) > 0.22 && Math.abs(slipAngle) < Math.PI - 0.22;
	}

	private void collide() {
		Track.Hit h = track.nearest(x, y);
		double limit = track.barrierLimit(h);
		if (h.dist <= limit) {
			hit = h;
			surface = h.surface;
			return;
		}
		// outward direction from the lane centre-line to the boat
		double qx = x, qy = y;
		// nearest point = boat - dist * outward
		// find outward by probing: use normal side
		double side = sideOf(h);
		double ox = h.nx * side, oy = h.ny * side;
		if (h.dist < 1e-6) {
			ox = h.nx;
			oy = h.ny;
		}
		double push = h.dist - limit;
		x -= ox * push;
		y -= oy * push;
		double vn = vx * ox + vy * oy;
		if (vn > 0) {
			double impact = vn;
			vx -= (1 + WALL_RESTITUTION) * vn * ox;
			vy -= (1 + WALL_RESTITUTION) * vn * oy;
			// scrape friction along the wall
			vx *= 0.92;
			vy *= 0.92;
			if (impact > 1.5) {
				wallBumps++;
				bumpedThisStep = true;
				lastBumpStrength = impact;
			}
		}
		hit = track.nearest(x, y);
		surface = hit.surface;
	}

	/** +1 if the boat is on the left side of the lane tangent, -1 on the right. */
	private double sideOf(Track.Hit h) {
		double sd = (x - h.qx) * h.nx + (y - h.qy) * h.ny;
		return sd >= 0 ? 1 : -1;
	}

	public void copyFrom(BoatPhysics o) {
		x = o.x; y = o.y; heading = o.heading; vx = o.vx; vy = o.vy;
	}
}
