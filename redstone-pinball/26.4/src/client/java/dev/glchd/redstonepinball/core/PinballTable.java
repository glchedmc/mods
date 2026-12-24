package dev.glchd.redstonepinball.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Redstone Pinball rules + sub-stepped 2D physics (pure Java, no Minecraft classes, so it can be self-tested).
 *
 * Table coordinates: 340 x 620 units, y grows downward. The shooter lane is on the right. Physics runs at 240 Hz
 * (4 sub-steps per 60 Hz frame). Circles (ball) collide with line segments (walls, guides, targets, slingshots),
 * circles (posts, slime bumpers) and tapered capsules (flippers, with the flipper's angular surface velocity).
 */
public final class PinballTable {
	public static final double W = 340, H = 620;
	public static final double R = 7.0;
	public static final int SUBSTEPS = 4;
	public static final double FRAME = 1.0 / 60.0;
	public static final double SUB = FRAME / SUBSTEPS;
	public static final double GRAVITY = 760;
	public static final double MAX_SPEED = 1650;
	public static final int BALLS_PER_GAME = 3;
	public static final double BALL_SAVE_SECONDS = 8.0;
	public static final int[] MULTIPLIERS = {1, 2, 3, 5, 8};

	// ------------------------------------------------------------------ events (sound + popups)
	public enum Ev {
		LAUNCH, FLIPPER, BUMPER, SLING, TARGET, TARGETS_DONE, LANE, MULTIPLIER, SPINNER, RAMP, DRAIN, SAVE, KICKBACK,
		MULTIBALL, TILT_WARN, TILT, BALL_START, GAME_OVER, POST, GATE, EXTRA_BALL
	}

	public static final class Event {
		public final Ev type;
		public final double x, y;
		public final String text;
		Event(Ev type, double x, double y, String text) { this.type = type; this.x = x; this.y = y; this.text = text; }
	}

	// ------------------------------------------------------------------ geometry
	public static final class Seg {
		public final double ax, ay, bx, by;
		public final double rest, kick;
		public final int kind; // 0 wall, 1 slingshot, 2 drop target, 3 guide
		public final int id;
		public final double nx, ny; // left normal of a->b
		Seg(double ax, double ay, double bx, double by, double rest, double kick, int kind, int id) {
			this.ax = ax; this.ay = ay; this.bx = bx; this.by = by; this.rest = rest; this.kick = kick; this.kind = kind; this.id = id;
			double dx = bx - ax, dy = by - ay, l = Math.hypot(dx, dy);
			this.nx = -dy / l; this.ny = dx / l;
		}
	}

	public static final class Circle {
		public final double x, y, r, rest, kick;
		public final int kind; // 0 post, 1 slime bumper
		public final int id;
		Circle(double x, double y, double r, double rest, double kick, int kind, int id) {
			this.x = x; this.y = y; this.r = r; this.rest = rest; this.kick = kick; this.kind = kind; this.id = id;
		}
	}

	public static final class Flipper {
		public final double px, py, len, rBase, rTip;
		public final double restAngle, activeAngle;
		public final int dir; // +1 left flipper (tip to the right), -1 right flipper
		public double angle, omega;
		public boolean pressed;
		Flipper(double px, double py, int dir) {
			this.px = px; this.py = py; this.dir = dir; this.len = 52; this.rBase = 7.5; this.rTip = 5;
			this.restAngle = Math.toRadians(28);
			this.activeAngle = Math.toRadians(-30);
			this.angle = restAngle;
		}
		public double tx() { return px + dir * len * Math.cos(angle); }
		public double ty() { return py + len * Math.sin(angle); }
	}

	public static final class Ball {
		public double x, y, vx, vy;
		public boolean inLane;
		public final List<double[]> trail = new ArrayList<>();
		double slowTime, anchorX, anchorY;
		Ball(double x, double y) { this.x = x; this.y = y; }
		public double speed() { return Math.hypot(vx, vy); }
	}

	public enum Phase { READY, PLUNGER, PLAY, BALL_OVER, GAME_OVER }

	public final List<Seg> segs = new ArrayList<>();
	public final List<Circle> circles = new ArrayList<>();
	public final Flipper left = new Flipper(88, 556, 1);
	public final Flipper right = new Flipper(212, 556, -1);
	public final List<Ball> balls = new ArrayList<>();
	private final Random rng;

	// zones
	public static final double LANE_X = 315;          // shooter lane centre
	public static final double LANE_SPLIT = 291;      // lane divider
	public static final double[] LANE_XS = {116, 150, 184}; // rollover lane centres
	public static final double ROLLOVER_Y = 84;
	public static final double SPINNER_X1 = 250, SPINNER_X2 = 274, SPINNER_Y = 318;
	public static final double DRAIN_Y = 612;
	/** End of the sloped inlane guides (left side; right side is mirrored about x = 150). */
	public static final double INLANE_GUIDE_END_X = 84, INLANE_GUIDE_END_Y = 531;
	public static final double KICKBACK_Y = 566;
	public static final double PLUNGER_TOP = 548, PLUNGER_TRAVEL = 26;

	// ------------------------------------------------------------------ state
	public Phase phase = Phase.READY;
	public long score;
	public int ballNumber = 1;
	public int multiplierIndex = 0;
	public final boolean[] lanes = new boolean[3];
	public final boolean[] targets = new boolean[4];
	public int multiballsStarted;
	public boolean kickbackLit = true;
	public boolean tilted;
	public int tiltWarnings;
	public double plungerPull;      // 0..1
	public boolean plungerHeld;
	public double ballSaveTimer;
	public boolean ballSaveUsed;
	public double time;             // seconds since game start
	public double playTime;         // seconds of current ball in play
	public double phaseTimer;
	public int spinnerAngle;        // visual, degrees
	public double spinnerSpin;
	public final double[] bumperFlash = new double[3];
	public final double[] targetFlash = new double[4];
	public double slingFlashL, slingFlashR;
	public double laneFlash;
	public double kickbackFlash;
	public boolean extraBallAwarded;
	public int ballsLocked;         // for multiball visuals
	private double stuckTimer;
	private double laneCooldown;
	private double nudgeCooldown;
	private double tiltResetTimer;
	private boolean savedBallPending;
	private final List<Event> events = new ArrayList<>();

	public PinballTable(Random rng) {
		this.rng = rng;
		buildTable();
	}

	public int multiplier() { return MULTIPLIERS[Math.min(multiplierIndex, MULTIPLIERS.length - 1)]; }

	public List<Event> drainEvents() {
		List<Event> e = new ArrayList<>(events);
		events.clear();
		return e;
	}

	private void ev(Ev t, double x, double y, String text) { events.add(new Event(t, x, y, text)); }

	private void wall(double ax, double ay, double bx, double by) { segs.add(new Seg(ax, ay, bx, by, 0.42, 0, 0, 0)); }
	private void guide(double ax, double ay, double bx, double by) { segs.add(new Seg(ax, ay, bx, by, 0.3, 0, 3, 0)); }

	private void arc(double cx, double cy, double rad, double a0, double a1, int n) {
		double px = cx + rad * Math.cos(a0), py = cy + rad * Math.sin(a0);
		for (int i = 1; i <= n; i++) {
			double t = a0 + (a1 - a0) * i / n;
			double x = cx + rad * Math.cos(t), y = cy + rad * Math.sin(t);
			wall(px, py, x, y);
			px = x; py = y;
		}
	}

	private void buildTable() {
		// outer boundary: left wall, top arch over the rollover lanes, right wall of the shooter lane
		wall(8, 614, 8, 150);
		arc(170, 150, 162, Math.PI, 2 * Math.PI, 44);
		wall(332, 150, 332, 614);
		// shooter lane divider + plunger floor
		wall(LANE_SPLIT, 118, LANE_SPLIT, 604);
		wall(LANE_SPLIT, 604, 332, 604);

		// three top Redstone Lamp rollover lanes (dividers + rounded posts)
		for (double x : new double[]{99, 133, 167, 201}) {
			wall(x, 24, x, 78);
			circles.add(new Circle(x, 78, 3, 0.5, 0, 0, 0));
		}
		// upper-left guide funnelling balls from the arch down the left side
		guide(14, 104, 30, 128);

		// 4 Creeper drop targets flush against the left wall (no pocket behind them)
		for (int i = 0; i < 4; i++) {
			double y1 = 232 + i * 27, y2 = y1 + 21;
			segs.add(new Seg(17, y1, 17, y2, 0.45, 0, 2, i));
		}
		guide(8, 226, 17, 232);
		guide(17, 340, 8, 346);

		// 3 Slime Block pop bumpers
		circles.add(new Circle(118, 196, 16, 0.55, 250, 1, 0));
		circles.add(new Circle(182, 196, 16, 0.55, 250, 1, 1));
		circles.add(new Circle(150, 250, 16, 0.55, 250, 1, 2));

		// Nether Portal spinner lane on the right
		guide(SPINNER_X1, SPINNER_Y - 26, SPINNER_X1, SPINNER_Y + 26);
		guide(SPINNER_X2, SPINNER_Y - 26, SPINNER_X2, SPINNER_Y + 26);
		guide(SPINNER_X1, SPINNER_Y - 26, SPINNER_X1 - 10, SPINNER_Y - 50);
		// continues to the shooter-lane divider with a slight fall, so no ball can balance on the guide's top end
		guide(SPINNER_X2, SPINNER_Y - 26, SPINNER_X2 + 8, SPINNER_Y - 50);
		guide(SPINNER_X2 + 8, SPINNER_Y - 50, LANE_SPLIT, SPINNER_Y - 60);

		// piston slingshots (triangles above the flippers), kicker face toward the middle
		segs.add(new Seg(44, 444, 76, 506, 0.5, 330, 1, 0));
		wall(44, 444, 44, 506);
		wall(44, 506, 76, 506);
		segs.add(new Seg(256, 444, 224, 506, 0.5, 330, 1, 1));
		wall(256, 444, 256, 506);
		wall(256, 506, 224, 506);

		// left outlane (8..30) and inlane (30..44)
		guide(30, 432, 30, 520);
		guide(30, 432, 38, 420);
		guide(30, 520, 62, 524);   // inlane floor feeds the left flipper
		// right inlane (256..272) and outlane (272..291)
		guide(272, 432, 272, 520);
		guide(272, 432, 264, 420);
		guide(272, 520, 238, 524); // inlane floor feeds the right flipper

		// lower inlane guides: a smooth slope that ends just above/outside each flipper pivot, leaving > 2.2 ball radii
		// of clearance between the guide end and the raised flipper so there is no pinch pocket.
		guide(62, 524, INLANE_GUIDE_END_X, INLANE_GUIDE_END_Y);
		guide(W - 40 - 62, 524, W - 40 - INLANE_GUIDE_END_X, INLANE_GUIDE_END_Y);
	}

	// ------------------------------------------------------------------ game flow
	public void newGame() {
		score = 0;
		ballNumber = 1;
		multiplierIndex = 0;
		java.util.Arrays.fill(lanes, false);
		java.util.Arrays.fill(targets, false);
		multiballsStarted = 0;
		tilted = false;
		tiltWarnings = 0;
		extraBallAwarded = false;
		time = 0;
		events.clear();
		kickbackLit = true;
		serveBall();
	}

	private void serveBall() {
		balls.clear();
		Ball b = new Ball(LANE_X, PLUNGER_TOP - R + 1);
		b.inLane = true;
		balls.add(b);
		phase = Phase.PLUNGER;
		plungerPull = 0;
		plungerHeld = false;
		ballSaveTimer = 0;
		ballSaveUsed = false;
		playTime = 0;
		tilted = false;
		tiltWarnings = 0;
		left.pressed = right.pressed = false;
		ev(Ev.BALL_START, LANE_X, 540, "Ball " + ballNumber);
	}

	public boolean waitingForPlunger() { return phase == Phase.PLUNGER; }

	// ------------------------------------------------------------------ input
	public void setLeft(boolean p) {
		if (tilted || phase == Phase.GAME_OVER) p = false;
		if (p && !left.pressed) ev(Ev.FLIPPER, left.px, left.py, null);
		left.pressed = p;
	}

	public void setRight(boolean p) {
		if (tilted || phase == Phase.GAME_OVER) p = false;
		if (p && !right.pressed) ev(Ev.FLIPPER, right.px, right.py, null);
		right.pressed = p;
	}

	public void setPlunger(boolean held) {
		if (phase != Phase.PLUNGER) { plungerHeld = false; return; }
		if (plungerHeld && !held) {
			launch(plungerPull);
		}
		plungerHeld = held;
		if (!held) plungerPull = 0;
	}

	private void launch(double power) {
		if (balls.isEmpty()) return;
		Ball b = balls.get(0);
		double p = Math.max(0.12, Math.min(1, power));
		b.vy = -(900 + 900 * p);
		b.vx = 0;
		ev(Ev.LAUNCH, b.x, b.y, null);
		phase = Phase.PLAY;
		playTime = 0;
		ballSaveTimer = BALL_SAVE_SECONDS;
	}

	/** Side nudge: dir -1 left, +1 right, 0 up (from below). */
	public void nudge(int dir) {
		if (phase != Phase.PLAY || nudgeCooldown > 0) return;
		nudgeCooldown = 0.25;
		if (tilted) return;
		tiltWarnings++;
		for (Ball b : balls) {
			b.vx += dir * 110 + (rng.nextDouble() - 0.5) * 30;
			b.vy -= 70;
		}
		if (tiltWarnings >= 3) {
			tilted = true;
			left.pressed = right.pressed = false;
			ev(Ev.TILT, 150, 300, "TILT!");
		} else {
			ev(Ev.TILT_WARN, 150, 300, "TILT WARNING " + tiltWarnings);
		}
	}

	// ------------------------------------------------------------------ stepping
	private double acc;

	/** Advance by a frame time (seconds); runs fixed 1/240 s sub-steps. */
	public void update(double dt) {
		if (dt > 0.1) dt = 0.1;
		acc += dt;
		int guard = 0;
		while (acc >= SUB - 1e-9 && guard++ < 64) {
			step(SUB);
			acc -= SUB;
		}
	}

	public void stepFrame() { update(FRAME); }

	private void step(double dt) {
		if (phase == Phase.READY || phase == Phase.GAME_OVER) {
			moveFlipper(left, dt);
			moveFlipper(right, dt);
			return;
		}
		time += dt;
		phaseTimer += dt;
		nudgeCooldown = Math.max(0, nudgeCooldown - dt);
		for (int i = 0; i < 3; i++) bumperFlash[i] = Math.max(0, bumperFlash[i] - dt * 4);
		for (int i = 0; i < 4; i++) targetFlash[i] = Math.max(0, targetFlash[i] - dt * 3);
		slingFlashL = Math.max(0, slingFlashL - dt * 5);
		slingFlashR = Math.max(0, slingFlashR - dt * 5);
		laneFlash = Math.max(0, laneFlash - dt * 2);
		kickbackFlash = Math.max(0, kickbackFlash - dt * 2);
		laneCooldown = Math.max(0, laneCooldown - dt);
		spinnerSpin *= Math.pow(0.2, dt);
		spinnerAngle = (int) ((spinnerAngle + spinnerSpin * dt * 360) % 360);

		if (phase == Phase.PLUNGER && plungerHeld) {
			plungerPull = Math.min(1, plungerPull + dt / 1.1);
		}
		moveFlipper(left, dt);
		moveFlipper(right, dt);

		if (phase == Phase.BALL_OVER) {
			if (phaseTimer > 1.6) {
				phaseTimer = 0;
				if (savedBallPending) {
					savedBallPending = false;
					serveBall();
				} else if (ballNumber >= BALLS_PER_GAME) {
					phase = Phase.GAME_OVER;
					ev(Ev.GAME_OVER, 150, 300, "GAME OVER");
				} else {
					ballNumber++;
					serveBall();
				}
			}
			return;
		}

		if (phase == Phase.PLAY) {
			playTime += dt;
			ballSaveTimer = Math.max(0, ballSaveTimer - dt);
		}

		for (int bi = 0; bi < balls.size(); bi++) {
			Ball b = balls.get(bi);
			b.trail.add(new double[]{b.x, b.y});
			if (b.trail.size() > 14) b.trail.remove(0);
			if (phase == Phase.PLUNGER && b.inLane) {
				// sit on the plunger
				b.x = LANE_X;
				b.vx = 0;
				b.vy = 0;
				b.y = PLUNGER_TOP - R + 1 + plungerPull * PLUNGER_TRAVEL;
				continue;
			}
			integrate(b, dt);
		}
		for (int i = 0; i < balls.size(); i++) {
			for (int j = i + 1; j < balls.size(); j++) {
				ballBall(balls.get(i), balls.get(j));
			}
		}
		checkDrains();
		checkStuck(dt);
	}

	private void moveFlipper(Flipper f, double dt) {
		double target = f.pressed ? f.activeAngle : f.restAngle;
		double speed = f.pressed ? Math.toRadians(1500) : Math.toRadians(900);
		double before = f.angle;
		double d = target - f.angle;
		double maxStep = speed * dt;
		if (Math.abs(d) <= maxStep) f.angle = target;
		else f.angle += Math.signum(d) * maxStep;
		f.omega = (f.angle - before) / dt;
	}

	private void integrate(Ball b, double dt) {
		b.vy += GRAVITY * dt;
		// rolling resistance
		b.vx *= (1 - 0.12 * dt);
		b.vy *= (1 - 0.12 * dt);
		double sp = b.speed();
		if (sp > MAX_SPEED) {
			b.vx *= MAX_SPEED / sp;
			b.vy *= MAX_SPEED / sp;
		}
		b.x += b.vx * dt;
		b.y += b.vy * dt;

		for (int iter = 0; iter < 3; iter++) {
			boolean any = false;
			for (Seg s : segs) {
				if (s.kind == 2 && targets[s.id]) continue; // dropped target
				any |= collideSeg(b, s);
			}
			for (Circle c : circles) any |= collideCircle(b, c);
			any |= collideFlipper(b, left);
			any |= collideFlipper(b, right);
			// one-way gate at the top of the shooter lane
			any |= gate(b);
			if (!any) break;
		}
		sensors(b);
	}

	private boolean collideSeg(Ball b, Seg s) {
		double dx = s.bx - s.ax, dy = s.by - s.ay;
		double l2 = dx * dx + dy * dy;
		double t = ((b.x - s.ax) * dx + (b.y - s.ay) * dy) / l2;
		t = Math.max(0, Math.min(1, t));
		double qx = s.ax + t * dx, qy = s.ay + t * dy;
		double ddx = b.x - qx, ddy = b.y - qy;
		double d = Math.hypot(ddx, ddy);
		if (d >= R) return false;
		double nx, ny;
		if (d < 1e-6) {
			nx = s.nx; ny = s.ny;
			// pick side the ball came from
			if (b.vx * nx + b.vy * ny > 0) { nx = -nx; ny = -ny; }
		} else {
			nx = ddx / d; ny = ddy / d;
		}
		b.x += nx * (R - d + 0.01);
		b.y += ny * (R - d + 0.01);
		double vn = b.vx * nx + b.vy * ny;
		if (vn < 0) {
			double e = s.rest;
			if (s.kind == 1) {
				// slingshot kicker
				double k = s.kick;
				b.vx -= (1 + e) * vn * nx;
				b.vy -= (1 + e) * vn * ny;
				b.vx += nx * k;
				b.vy += ny * k;
				addScore(10);
				if (s.id == 0) slingFlashL = 1; else slingFlashR = 1;
				ev(Ev.SLING, qx, qy, "+" + 10 * multiplier());
				return true;
			}
			if (s.kind == 2) {
				targets[s.id] = true;
				targetFlash[s.id] = 1;
				addScore(250);
				ev(Ev.TARGET, qx, qy, "+" + 250 * multiplier());
				b.vx -= (1 + e) * vn * nx;
				b.vy -= (1 + e) * vn * ny;
				checkTargets();
				return true;
			}
			double impact = -vn;
			b.vx -= (1 + e) * vn * nx;
			b.vy -= (1 + e) * vn * ny;
			// friction
			double tx = -ny, ty = nx;
			double vt = b.vx * tx + b.vy * ty;
			b.vx -= vt * 0.004 * tx;
			b.vy -= vt * 0.004 * ty;
			if (impact > 260 && s.kind == 0) ev(Ev.POST, qx, qy, null);
		}
		return true;
	}

	private boolean collideCircle(Ball b, Circle c) {
		double dx = b.x - c.x, dy = b.y - c.y;
		double d = Math.hypot(dx, dy);
		double min = R + c.r;
		if (d >= min) return false;
		double nx = d < 1e-6 ? 0 : dx / d, ny = d < 1e-6 ? -1 : dy / d;
		b.x = c.x + nx * (min + 0.01);
		b.y = c.y + ny * (min + 0.01);
		double vn = b.vx * nx + b.vy * ny;
		if (vn < 0) {
			b.vx -= (1 + c.rest) * vn * nx;
			b.vy -= (1 + c.rest) * vn * ny;
			if (c.kind == 1) {
				b.vx += nx * c.kick;
				b.vy += ny * c.kick;
				bumperFlash[c.id] = 1;
				addScore(100);
				ev(Ev.BUMPER, c.x, c.y, "+" + 100 * multiplier());
			}
		}
		return true;
	}

	private boolean collideFlipper(Ball b, Flipper f) {
		double tx = f.tx(), ty = f.ty();
		double dx = tx - f.px, dy = ty - f.py;
		double l2 = dx * dx + dy * dy;
		double t = ((b.x - f.px) * dx + (b.y - f.py) * dy) / l2;
		t = Math.max(0, Math.min(1, t));
		double qx = f.px + t * dx, qy = f.py + t * dy;
		double rr = f.rBase + (f.rTip - f.rBase) * t;
		double ddx = b.x - qx, ddy = b.y - qy;
		double d = Math.hypot(ddx, ddy);
		if (d >= R + rr) return false;
		double nx, ny;
		if (d < 1e-6) { nx = 0; ny = -1; }
		else { nx = ddx / d; ny = ddy / d; }
		double pen = R + rr - d;
		b.x += nx * (pen + 0.01);
		b.y += ny * (pen + 0.01);
		// surface velocity at the contact point: omega_screen * (-ry, rx)
		double rx = qx - f.px, ry = qy - f.py;
		double svx = f.omega * (-ry), svy = f.omega * rx;
		double rvx = b.vx - svx, rvy = b.vy - svy;
		double vn = rvx * nx + rvy * ny;
		if (vn < 0) {
			boolean moving = Math.abs(f.omega) > 0.5;
			double e = moving ? 0.42 : 0.25;
			double j = -(1 + e) * vn;
			b.vx += j * nx;
			b.vy += j * ny;
			// friction along the flipper
			double ttx = -ny, tty = nx;
			double vt = (b.vx - svx) * ttx + (b.vy - svy) * tty;
			double fr = moving ? 0.08 : 0.22;
			b.vx -= vt * fr * ttx;
			b.vy -= vt * fr * tty;
			if (moving && -vn > 80) ev(Ev.POST, qx, qy, null);
		}
		return true;
	}

	/**
	 * One-way gate on the shooter lane divider (divider top y=118 up to y=44). A ball travelling up/left out of the
	 * lane passes freely; a ball coming from the playfield side (left) is pushed back, so balls can never re-enter the lane.
	 */
	private boolean gate(Ball b) {
		double gx = LANE_SPLIT;
		if (b.y < 44 - R || b.y > 118 + R) return false;
		double cy = Math.max(44, Math.min(118, b.y));
		double dx = b.x - gx, dy = b.y - cy;
		double d = Math.hypot(dx, dy);
		if (d >= R) return false;
		if (b.x >= gx) return false; // lane side: free passage out
		double nx = d < 1e-6 ? -1 : dx / d, ny = d < 1e-6 ? 0 : dy / d;
		b.x += nx * (R - d + 0.01);
		b.y += ny * (R - d + 0.01);
		double vn = b.vx * nx + b.vy * ny;
		if (vn < 0) {
			b.vx -= 1.4 * vn * nx;
			b.vy -= 1.4 * vn * ny;
		}
		return true;
	}

	private void sensors(Ball b) {
		if (b.inLane && b.y < 96 && b.x < LANE_SPLIT + 12) {
			// still on arch; the ball leaves the lane when it crosses left of the divider
		}
		if (b.inLane && b.x + R < LANE_SPLIT) {
			b.inLane = false;
			ev(Ev.GATE, b.x, b.y, null);
		}
		// rollover lanes
		if (!b.inLane && b.y < ROLLOVER_Y + 30 && b.y > 30 && laneCooldown <= 0) {
			for (int i = 0; i < 3; i++) {
				if (Math.abs(b.x - LANE_XS[i]) < 15 && !lanes[i]) {
					lanes[i] = true;
					laneCooldown = 0.2;
					addScore(500);
					ev(Ev.LANE, LANE_XS[i], 60, "+" + 500 * multiplier());
					if (lanes[0] && lanes[1] && lanes[2]) {
						java.util.Arrays.fill(lanes, false);
						if (multiplierIndex < MULTIPLIERS.length - 1) multiplierIndex++;
						laneFlash = 1;
						ev(Ev.MULTIPLIER, 150, 60, multiplier() + "x MULTIPLIER!");
					}
					break;
				}
			}
		}
		// spinner
		if (Math.abs(b.y - SPINNER_Y) < 4 && b.x > SPINNER_X1 && b.x < SPINNER_X2 && Math.abs(b.vy) > 60 && spinnerCooldown <= 0) {
			spinnerCooldown = 0.25;
			int spins = 1 + (int) (Math.abs(b.vy) / 400);
			spinnerSpin = Math.signum(b.vy) * (4 + spins * 2);
			addScore(100L * spins);
			ev(Ev.SPINNER, (SPINNER_X1 + SPINNER_X2) / 2, SPINNER_Y, "+" + 100L * spins * multiplier());
		}
		spinnerCooldown = Math.max(0, spinnerCooldown - SUB);
	}

	private double spinnerCooldown;

	private void checkTargets() {
		for (boolean t : targets) if (!t) return;
		// all down -> multiball
		multiballsStarted++;
		kickbackLit = true;
		ev(Ev.TARGETS_DONE, 30, 290, null);
		int add = multiballsStarted == 1 ? 1 : 2; // 2-ball, then 3-ball
		for (int i = 0; i < add && balls.size() < 3; i++) {
			Ball nb = new Ball(150 + (i == 0 ? -30 : 30), 330);
			nb.vx = (i == 0 ? -1 : 1) * 160;
			nb.vy = -300;
			balls.add(nb);
		}
		addScore(2500);
		ev(Ev.MULTIBALL, 150, 300, balls.size() + "-BALL MULTIBALL!");
		// reset targets shortly after
		java.util.Arrays.fill(targets, false);
	}

	private void addScore(long base) { score += base * multiplier(); }

	private void checkDrains() {
		if (phase != Phase.PLAY && phase != Phase.PLUNGER) return;
		boolean drainedAny = false;
		for (int i = balls.size() - 1; i >= 0; i--) {
			Ball b = balls.get(i);
			// left-outlane Kickback saver: fires the ball back up the outlane (once per lighting)
			if (kickbackLit && phase == Phase.PLAY && b.x < 30 && b.y > KICKBACK_Y && b.x > 8) {
				kickbackLit = false;
				kickbackFlash = 1;
				b.y = KICKBACK_Y;
				b.vy = -820;
				b.vx = 20;
				addScore(100);
				ev(Ev.KICKBACK, b.x, b.y, "KICKBACK!");
				continue;
			}
			if (b.y - R > DRAIN_Y || b.y > H + 20) {
				balls.remove(i);
				drainedAny = true;
			}
		}
		if (!drainedAny || !balls.isEmpty()) return;
		// last ball drained
		if (ballSaveTimer > 0 && !ballSaveUsed && phase == Phase.PLAY) {
			ballSaveUsed = true;
			savedBallPending = true;
			phase = Phase.BALL_OVER;
			phaseTimer = 0;
			ev(Ev.SAVE, 150, 560, "BALL SAVED!");
			return;
		}
		ev(Ev.DRAIN, 150, 600, null);
		phase = Phase.BALL_OVER;
		phaseTimer = 0;
	}

	/** True when the ball rests on a flipper (a held cradle is allowed to keep the ball still). */
	private boolean onFlipper(Ball b, Flipper f) {
		double tx = f.tx(), ty = f.ty();
		double dx = tx - f.px, dy = ty - f.py;
		double t = ((b.x - f.px) * dx + (b.y - f.py) * dy) / (dx * dx + dy * dy);
		t = Math.max(0, Math.min(1, t));
		double rr = f.rBase + (f.rTip - f.rBase) * t;
		return Math.hypot(b.x - (f.px + t * dx), b.y - (f.py + t * dy)) < R + rr + 1.5;
	}

	public int stuckKicks;

	/**
	 * Gentle anti-stuck safety kick: a ball whose speed stays near zero for more than 1.5 s while it is not held in a
	 * pressed flipper cradle gets a small nudge toward the middle and upward.
	 */
	private void checkStuck(double dt) {
		if (phase != Phase.PLAY) return;
		for (Ball b : balls) {
			boolean cradle = (left.pressed && onFlipper(b, left)) || (right.pressed && onFlipper(b, right));
			if (b.speed() < 22 && !cradle && !b.inLane) {
				if (b.slowTime == 0) {
					b.anchorX = b.x;
					b.anchorY = b.y;
				}
				b.slowTime += dt;
				// a ball that keeps creeping along (e.g. rolling down a resting flipper) is not stuck: restart the window
				if (Math.hypot(b.x - b.anchorX, b.y - b.anchorY) > R) {
					b.slowTime = 0;
				}
			} else {
				b.slowTime = 0;
			}
			if (b.slowTime > 1.5) {
				b.slowTime = 0;
				stuckKicks++;
				b.vy -= 170;
				b.vx += (b.x < 150 ? 1 : -1) * (60 + rng.nextDouble() * 50);
			}
		}
	}

	private void ballBall(Ball a, Ball b) {
		double dx = b.x - a.x, dy = b.y - a.y;
		double d = Math.hypot(dx, dy);
		if (d >= 2 * R || d < 1e-6) return;
		double nx = dx / d, ny = dy / d;
		double pen = 2 * R - d;
		a.x -= nx * pen / 2; a.y -= ny * pen / 2;
		b.x += nx * pen / 2; b.y += ny * pen / 2;
		double vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
		if (vn < 0) {
			double j = -(1 + 0.9) * vn / 2;
			a.vx -= j * nx; a.vy -= j * ny;
			b.vx += j * nx; b.vy += j * ny;
		}
	}

	public boolean isMultiball() { return balls.size() > 1; }

	public int ballsLeft() { return Math.max(0, BALLS_PER_GAME - ballNumber + 1); }

	/** Place a ball directly (tests / debugging). */
	public void putBall(double x, double y, double vx, double vy) {
		balls.clear();
		Ball b = new Ball(x, y);
		b.vx = vx; b.vy = vy;
		balls.add(b);
		phase = Phase.PLAY;
		ballSaveTimer = 0;
		ballSaveUsed = true;
	}

	public boolean finite() {
		for (Ball b : balls) {
			if (!Double.isFinite(b.x) || !Double.isFinite(b.y) || !Double.isFinite(b.vx) || !Double.isFinite(b.vy)) return false;
		}
		return true;
	}
}
