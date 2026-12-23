package dev.glchd.holidaycosmetics.client;

import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the client-side holiday wardrobe in 3D on players: Santa Hat, Reindeer Antlers (+ Rudolph nose),
 * Frost Halo, Candy Cane Wings, Festive Scarf. Everything is rotated with the player and only drawn on your screen.
 */
public final class CosmeticsRenderer {
	private static final double PX = 1.0 / 16.0;

	private CosmeticsRenderer() {
	}

	static void render(Minecraft mc, Camera camera, DeltaTracker delta) {
		CosmeticsConfig c = CosmeticsStore.get();
		if (!c.enabled || mc.level == null || mc.player == null) {
			return;
		}
		int mask = c.mask() & ~CosmeticMath.SNOW_TRAIL;
		if (mask == 0) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		boolean firstPerson = !camera.isDetached();
		double time = (mc.level.getGameTime() + partial) / 20.0 * c.animationSpeed;
		for (var e : mc.level.players()) {
			if (!(e instanceof Player p) || !p.isAlive() || p.isInvisible() || p.isSpectator()) {
				continue;
			}
			boolean self = p == mc.player;
			if (self ? (!c.showOnSelf || firstPerson) : !c.showOnOthers) {
				continue;
			}
			if (!self && p.distanceToSqr(mc.player) > 64 * 64) {
				continue;
			}
			try {
				drawPlayer(p, partial, c, mask, time);
			} catch (Throwable t) {
				HolidayCosmeticsClient.LOGGER.debug("Cosmetic render failed: {}", t.toString());
			}
		}
	}

	private static void drawPlayer(Player p, float partial, CosmeticsConfig c, int mask, double time) {
		Vec3 feet = p.getPosition(partial);
		double h = p.getBbHeight();
		// Head: follow head yaw. Body: follow body yaw (wings, scarf).
		double headYaw = p.getViewYRot(partial);
		double bodyYaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
		double s = c.scale;
		double off = c.heightOffset;
		// Top of the head (the head box is 8px tall and sits at the top of the hitbox).
		double headTop = feet.y + h + off;
		Frame head = new Frame(feet.x, headTop, feet.z, headYaw, s);
		Frame body = new Frame(feet.x, headTop, feet.z, bodyYaw, s);

		boolean halo = (mask & CosmeticMath.FROST_HALO) != 0;
		double hatLift = halo ? 0 : 0;
		if ((mask & CosmeticMath.SANTA_HAT) != 0) {
			santaHat(head, c);
		}
		if ((mask & CosmeticMath.ANTLERS) != 0) {
			antlers(head, c, (mask & CosmeticMath.SANTA_HAT) != 0);
		}
		if ((mask & CosmeticMath.ANTLERS) != 0 && c.rudolphNose) {
			// nose on the front of the face (face front is z = +4px, nose centre ~ y = -4px from top)
			box(head, -1, -5, 4.0, 1, -3, 5.2, opaque(c.noseColor));
		}
		if (halo) {
			frostHalo(head, c, time, hatLift);
		}
		if ((mask & CosmeticMath.SCARF) != 0) {
			scarf(body, c, time);
		}
		if ((mask & CosmeticMath.CANDY_WINGS) != 0) {
			Vec3 v = p.getDeltaMovement();
			double hs = Math.sqrt(v.x * v.x + v.z * v.z);
			boolean flying = p.isFallFlying() || p.getAbilities().flying;
			double act = CosmeticMath.activity(hs, p.isSprinting(), flying);
			boolean air = !p.onGround();
			double flap = Math.toRadians(CosmeticMath.wingFlap(time, act, air));
			wings(body, c, flap);
		}
	}

	// ---------------------------------------------------------------- cosmetics (model pixels, y=0 at top of head, +z forward)

	private static void santaHat(Frame f, CosmeticsConfig c) {
		int red = opaque(c.hatPrimary);
		int redDark = opaque(shade(c.hatPrimary, 0.82));
		int white = opaque(c.hatTrim);
		// white brim
		box(f, -4.8, -0.6, -4.8, 4.8, 1.8, 4.8, white);
		// tapering cone leaning back
		double[][] tiers = {{-4.0, 4.0, 1.8, 3.6}, {-3.4, 3.2, 3.6, 5.4}, {-2.6, 2.4, 5.4, 7.0}, {-1.6, 1.6, 7.0, 8.4}};
		for (int i = 0; i < tiers.length; i++) {
			double[] t = tiers[i];
			double shift = -0.6 * i;
			box(f, t[0], t[2], t[0] + shift, t[1], t[3], t[1] + shift, i % 2 == 0 ? red : redDark);
		}
		// flopped tip and pom-pom
		box(f, -1.2, 7.8, -4.6, 1.2, 9.2, -2.2, red);
		box(f, -1.6, 6.2, -6.0, 1.6, 8.6, -3.8, white);
	}

	private static void antlers(Frame f, CosmeticsConfig c, boolean underHat) {
		int col = opaque(c.antlerColor);
		double base = underHat ? 1.0 : 0.0;
		for (int side = -1; side <= 1; side += 2) {
			double x = side * 3.0;
			// main beam going up and outward
			line(f, x, base, 0, side * 4.2, base + 7.5, -0.5, col, 4.5f);
			line(f, side * 4.2, base + 7.5, -0.5, side * 5.2, base + 10.0, -0.2, col, 3.8f);
			// front tine
			line(f, side * 3.4, base + 2.6, 0, side * 4.6, base + 4.2, 3.2, col, 3.4f);
			line(f, side * 4.6, base + 4.2, 3.2, side * 4.8, base + 6.2, 3.8, col, 3.0f);
			// middle / back tines
			line(f, side * 3.9, base + 5.0, -0.3, side * 6.4, base + 6.4, -2.4, col, 3.4f);
			line(f, side * 4.8, base + 8.4, -0.4, side * 7.0, base + 9.2, 0.8, col, 3.0f);
		}
	}

	private static void frostHalo(Frame f, CosmeticsConfig c, double time, double lift) {
		double ang = Math.toRadians(CosmeticMath.haloAngle(time, 1.0));
		double y = 3.2 + lift + CosmeticMath.haloBob(time) * 16.0;
		double r = 4.6;
		int n = 24;
		int a = opaque(c.haloPrimary) & 0xB0FFFFFF;
		int b = opaque(c.haloAccent) & 0xB0FFFFFF;
		int glow = (opaque(c.haloPrimary) & 0xFFFFFF) | 0x30000000;
		Vec3[] pts = new Vec3[n];
		for (int i = 0; i < n; i++) {
			double t = i * Math.PI * 2 / n;
			pts[i] = f.p(Math.cos(t) * r, y, Math.sin(t) * r);
		}
		for (int i = 0; i < n; i++) {
			// sparkle travels around the ring with the rotation
			double phase = (i * Math.PI * 2 / n) - ang;
			float k = (float) (0.5 + 0.5 * Math.cos(phase));
			int col = mix(a, b, k);
			Vec3 p0 = pts[i], p1 = pts[(i + 1) % n];
			Gizmos.line(p0, p1, col, 3.0f);
			Gizmos.line(p0, p1, glow, 7.0f);
		}
	}

	private static void scarf(Frame f, CosmeticsConfig c, double time) {
		int p = opaque(c.scarfPrimary);
		int a = opaque(c.scarfAccent);
		// neck band from y=-8 (chin) down, wrapped around the neck/shoulders
		for (int i = 0; i < 3; i++) {
			double y1 = -8.2 - i * 1.3, y0 = y1 - 1.3;
			box(f, -4.6, y0, -4.6, 4.6, y1, 4.6, i == 1 ? a : p);
		}
		// knot at the front
		box(f, -1.6, -12.6, 3.6, 1.6, -9.8, 5.4, a);
		// two trailing ends hanging down the chest, gently swaying
		double sway = Math.sin(time * 3.0) * 0.5;
		for (int i = 0; i < 4; i++) {
			double y1 = -12.4 - i * 2.4, y0 = y1 - 2.4;
			double dz = sway * (i + 1) * 0.25;
			box(f, -2.6, y0, 4.0 + dz, -0.4, y1, 5.0 + dz, CosmeticMath.stripeIsAccent(i) ? a : p);
			box(f, 0.6, y0, 4.0 - dz, 2.8, y1, 5.0 - dz, CosmeticMath.stripeIsAccent(i + 1) ? a : p);
		}
	}

	private static void wings(Frame f, CosmeticsConfig c, double flap) {
		// back of the player is -z; wings attach near the shoulder blades (y ~ -10 from top of head)
		double attachY = -10.0, attachZ = -2.6;
		for (int side = -1; side <= 1; side += 2) {
			// wing local coords: u outward along the wing, v up. Flap rotates around the vertical axis at the root.
			double[][] segs = {
				// u0, v0, u1, v1
				{0.0, -1.0, 4.0, 3.0},
				{4.0, -2.0, 8.0, 4.5},
				{8.0, -3.5, 11.5, 5.0},
				{11.5, -5.0, 14.0, 3.5},
				{3.0, -6.0, 7.0, -2.0},
				{7.0, -8.0, 10.5, -3.5},
				{10.5, -9.0, 13.0, -5.0},
			};
			for (int i = 0; i < segs.length; i++) {
				double[] g = segs[i];
				int col = opaque(CosmeticMath.stripeIsAccent(i) ? c.wingAccent : c.wingPrimary);
				wingBox(f, side, attachY, attachZ, flap, g[0], g[1], g[2], g[3], col);
			}
		}
	}

	/** A wing segment: flat slab in the wing plane, swept back by the flap angle. */
	private static void wingBox(Frame f, int side, double ay, double az, double flap, double u0, double v0, double u1, double v1, int col) {
		double thick = 0.45;
		// flap: wings swing backward/forward; resting pose is swept back ~35 degrees
		double sweep = Math.toRadians(35.0) + flap * 0.6;
		Vec3[] q = new Vec3[8];
		int k = 0;
		for (int du = 0; du < 2; du++) {
			for (int dv = 0; dv < 2; dv++) {
				for (int dt = 0; dt < 2; dt++) {
					double u = du == 0 ? u0 : u1;
					double v = dv == 0 ? v0 : v1;
					double t = (dt == 0 ? -thick : thick);
					double lx = side * (0.8 + u * Math.cos(sweep));
					double lz = az - u * Math.sin(sweep) + t;
					q[k++] = f.p(lx, ay + v, lz);
				}
			}
		}
		quads(q, col);
	}

	// ---------------------------------------------------------------- geometry helpers

	/** Local frame: origin at top of head, axes rotated by yaw. Coordinates are in model pixels (1/16 block) times scale. */
	private static final class Frame {
		final double ox, oy, oz, s;
		final double sin, cos;

		Frame(double ox, double oy, double oz, double yawDeg, double scale) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.s = PX * scale;
			double yaw = Math.toRadians(yawDeg);
			// Minecraft yaw: 0 = south (+z). Forward = (-sin yaw, cos yaw); right = (-cos yaw, -sin yaw).
			this.sin = Math.sin(yaw);
			this.cos = Math.cos(yaw);
		}

		Vec3 p(double lx, double ly, double lz) {
			double rx = -cos, rz = -sin;
			double fx = -sin, fz = cos;
			return new Vec3(ox + (lx * rx + lz * fx) * s, oy + ly * s, oz + (lx * rz + lz * fz) * s);
		}
	}

	private static void box(Frame f, double x0, double y0, double z0, double x1, double y1, double z1, int col) {
		Vec3[] q = new Vec3[8];
		int k = 0;
		for (int dx = 0; dx < 2; dx++) {
			for (int dy = 0; dy < 2; dy++) {
				for (int dz = 0; dz < 2; dz++) {
					q[k++] = f.p(dx == 0 ? x0 : x1, dy == 0 ? y0 : y1, dz == 0 ? z0 : z1);
				}
			}
		}
		quads(q, col);
	}

	/** 8 corners indexed by (dx*4 + dy*2 + dz). */
	private static void quads(Vec3[] q, int col) {
		GizmoStyle st = GizmoStyle.fill(col);
		quad2(q[0], q[1], q[3], q[2], st); // dx=0
		quad2(q[4], q[5], q[7], q[6], st); // dx=1
		quad2(q[0], q[1], q[5], q[4], st); // dy=0
		quad2(q[2], q[3], q[7], q[6], st); // dy=1
		quad2(q[0], q[2], q[6], q[4], st); // dz=0
		quad2(q[1], q[3], q[7], q[5], st); // dz=1
	}

	private static void quad2(Vec3 a, Vec3 b, Vec3 c, Vec3 d, GizmoStyle st) {
		Gizmos.rect(a, b, c, d, st);
		Gizmos.rect(a, d, c, b, st);
	}

	private static void line(Frame f, double x0, double y0, double z0, double x1, double y1, double z1, int col, float width) {
		Gizmos.line(f.p(x0, y0, z0), f.p(x1, y1, z1), col, width * (float) (f.s / PX));
	}

	static int opaque(int rgb) {
		return 0xFF000000 | (rgb & 0xFFFFFF);
	}

	static int shade(int rgb, double k) {
		int r = (int) ((rgb >> 16 & 255) * k), g = (int) ((rgb >> 8 & 255) * k), b = (int) ((rgb & 255) * k);
		return r << 16 | g << 8 | b;
	}

	static int mix(int a, int b, float t) {
		int aa = (int) ((a >>> 24) + ((b >>> 24) - (a >>> 24)) * t);
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return aa << 24 | r << 16 | g << 8 | bl;
	}
}
