package dev.glchd.santasleigh.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.glchd.santasleigh.core.FlightController;
import dev.glchd.santasleigh.core.SleighConfig;
import dev.glchd.santasleigh.core.SleighMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * Santa Sleigh Sky: ticks the flyby scheduler, spawns the sparkle trail and jingle, and draws the 3D sleigh,
 * Santa and reindeer. Solid 3D meshes are submitted via RenderTypes.entitySolid in LevelRenderEvents.COLLECT_SUBMITS
 * (the opaque entity pass), so they depth-test correctly against the world. Everything is client-side only.
 *
 * <p>Model space (pixels, +Z = direction of flight, +Y = up): sleigh around z -24..16, reindeer team ahead at z 26..54.
 */
public final class SleighRenderer {
	private static final Identifier WHITE_TEX = Identifier.fromNamespaceAndPath(SantaSleighClient.MOD_ID, "textures/white.png");
	private static final int FULL_BRIGHT = 0x00F000F0;
	private static final Random RAND = new Random();
	static final FlightController CONTROLLER = new FlightController();
	private static Object lastLevel;

	private record Quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, float nx, float ny, float nz, int light) {
	}

	private SleighRenderer() {
	}

	// ------------------------------------------------------------------ ticking

	static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			CONTROLLER.reset();
			lastLevel = null;
			return;
		}
		if (mc.level != lastLevel) {
			CONTROLLER.reset();
			lastLevel = mc.level;
		}
		if (mc.isPaused()) {
			return;
		}
		SleighConfig c = SleighStore.get();
		try {
			CONTROLLER.tick(c, mc.level.getOverworldClockTime(), mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot());
			if (CONTROLLER.active()) {
				trail(mc, c);
				if (CONTROLLER.jingleDue() && c.jingleSound) {
					jingle();
				}
			}
		} catch (Throwable t) {
			SantaSleighClient.LOGGER.debug("Sleigh tick failed: {}", t.toString());
		}
	}

	/** Starts a flyby now. Returns a chat message describing what happened. */
	static String flyNow(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return "Join a world first.";
		}
		SleighConfig c = SleighStore.get();
		FlightController.Trigger t = CONTROLLER.flyNow(c, mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot() + 90.0);
		return switch (t) {
			case STARTED -> "Here comes Santa! Look up at the sky.";
			case RESTARTED -> "Santa is doing another flyby. Look up!";
			case DISABLED -> "Santa Sleigh Sky is turned off. Turn it on in /santasleigh first.";
		};
	}

	private static void trail(Minecraft mc, SleighConfig c) {
		if (c.trailDensity <= 0) {
			return;
		}
		SleighMath.Flight f = CONTROLLER.flight();
		SleighMath.Pos p = SleighMath.position(f, CONTROLLER.progress(0), CONTROLLER.elapsed());
		double h = Math.toRadians(f.headingDeg());
		double fx = -Math.sin(h), fz = Math.cos(h);
		double back = (SleighMath.TAIL_Z - 2) * SleighMath.MODEL_PX * f.scale();
		int n = SleighMath.trailParticles(c.trailDensity, RAND.nextDouble());
		int dust = c.trailColor & 0xFFFFFF;
		for (int i = 0; i < n; i++) {
			double d = back - RAND.nextDouble() * 6.0 * f.scale();
			double sx = (RAND.nextDouble() - 0.5) * 3.0 * f.scale();
			double sy = (RAND.nextDouble() - 0.3) * 2.0 * f.scale();
			double x = p.x() + fx * d - fz * sx;
			double z = p.z() + fz * d + fx * sx;
			double y = p.y() + sy;
			int kind = RAND.nextInt(3);
			if (kind == 0) {
				mc.level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, -fx * 0.02, -0.01, -fz * 0.02);
			} else if (kind == 1) {
				mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0.0, 0);
			} else {
				mc.level.addParticle(new DustParticleOptions(dust, 1.2f), x, y, z, 0, 0, 0);
			}
		}
	}

	private static void jingle() {
		// Soft, high sleigh-bell chimes (note block bells), only on this client.
		Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), 1.6f, 0.35f);
		Ver.ui(SoundEvents.NOTE_BLOCK_BELL.value(), 1.9f, 0.25f);
	}

	// ------------------------------------------------------------------ rendering

	static void submitSolid(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector, LevelRenderState levelState) {
		SleighConfig c = SleighStore.get();
		if (!c.enabled || !CONTROLLER.active() || mc.level == null || mc.player == null) {
			return;
		}
		CameraRenderState cam = levelState.cameraRenderState;
		float partial = mc.isPaused() ? 0f : levelState.worldPartialTicks;
		double p = CONTROLLER.progress(partial);
		double t = CONTROLLER.elapsed() + partial * 0.05;
		SleighMath.Flight f = CONTROLLER.flight();
		SleighMath.Pos pos = SleighMath.position(f, p, t);
		Vec3 camPos = cam.pos;

		List<Quad> out = new ArrayList<>(512);
		Frame base = new Frame(pos.x(), pos.y(), pos.z(), SleighMath.modelYaw(f.headingDeg()), SleighMath.pitch(p), f.scale(), 0);
		buildSleigh(out, base, c, t);
		buildTeam(out, base, c, t);
		if (out.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
		collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(WHITE_TEX), (pose, vc) -> {
			for (Quad q : out) {
				emitQuad(pose, vc, q.a, q.b, q.c, q.d, q.argb, q.nx, q.ny, q.nz, q.light);
				emitQuad(pose, vc, q.a, q.d, q.c, q.b, q.argb, -q.nx, -q.ny, -q.nz, q.light);
			}
		});
		poseStack.popPose();
	}

	private static void emitQuad(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
			int argb, float nx, float ny, float nz, int light) {
		vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) d.x, (float) d.y, (float) d.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	// ------------------------------------------------------------------ models

	private static final int L = FULL_BRIGHT;

	private static void buildSleigh(List<Quad> out, Frame f, SleighConfig c, double t) {
		int red = c.sleighColor, redDark = shade(red, 0.8), gold = c.trimColor, goldDark = shade(gold, 0.8);
		int wood = 0x6B4226, sack = 0x8A5A2B, sackDark = 0x6E4520;

		// Runners: two long rails with curled-up fronts and little gold bells
		for (int side = -1; side <= 1; side += 2) {
			double x0 = side * 6.5 - 0.9, x1 = side * 6.5 + 0.9;
			box(out, f, x0, 0.0, -22, x1, 1.6, 17, gold, L);
			segBox(out, f, side * 6.5, 0.8, 16.5, side * 6.5, 4.5, 20.5, 0.9, 0.8, gold, L);
			segBox(out, f, side * 6.5, 4.5, 20.5, side * 6.5, 7.5, 18.5, 0.8, 0.6, gold, L);
			// struts up to the body
			box(out, f, x0 + 0.2, 1.6, -17, x1 - 0.2, 5.0, -15.4, goldDark, L);
			box(out, f, x0 + 0.2, 1.6, 10, x1 - 0.2, 5.0, 11.6, goldDark, L);
			// runner bells
			box(out, f, side * 6.5 - 1.0, 5.6, 17.2, side * 6.5 + 1.0, 7.4, 19.2, gold, L);
		}

		// Sleigh body: floor, sides, back and a curved front dashboard
		box(out, f, -7.5, 4.6, -21, 7.5, 6.0, 15, wood, L);            // floor
		box(out, f, -8.0, 5.6, -21, -6.4, 12.5, 13, red, L);            // left wall
		box(out, f, 6.4, 5.6, -21, 8.0, 12.5, 13, red, L);              // right wall
		box(out, f, -8.0, 5.6, -22.2, 8.0, 14.5, -20.6, red, L);        // tall back
		box(out, f, -8.0, 5.6, 12.6, 8.0, 11.0, 15.5, red, L);          // front wall
		segBox(out, f, 0, 8.0, 14.6, 0, 12.5, 17.5, 7.8, 7.2, redDark, L); // upswept front scroll

		// Gold trim: top rails, back cap, side swirls
		box(out, f, -8.3, 12.3, -21.2, -6.1, 13.4, 13.2, gold, L);
		box(out, f, 6.1, 12.3, -21.2, 8.3, 13.4, 13.2, gold, L);
		box(out, f, -8.3, 14.3, -22.5, 8.3, 15.4, -20.3, gold, L);
		box(out, f, -8.0, 5.0, -22.4, 8.0, 6.2, 15.7, goldDark, L);     // lower gold band
		for (int side = -1; side <= 1; side += 2) {
			double xs0 = side < 0 ? -8.35 : 8.05, xs1 = side < 0 ? -8.05 : 8.35;
			box(out, f, xs0, 8.0, -16, xs1, 9.2, -4, gold, L);
			box(out, f, xs0, 8.0, 0, xs1, 9.2, 9, gold, L);
			box(out, f, xs0, 9.2, -11, xs1, 11.2, -9.6, gold, L);
			box(out, f, xs0, 7.0, -2.6, xs1, 9.2, -1.4, gold, L);
		}

		// Seat
		box(out, f, -6.2, 6.0, -8.5, 6.2, 8.0, -3.0, 0x3B2416, L);

		// Gift sack piled behind the seat
		box(out, f, -6.0, 6.0, -20.4, 6.0, 15.0, -9.0, sack, L);
		box(out, f, -4.8, 15.0, -19.4, 4.8, 17.6, -10.0, sackDark, L);
		box(out, f, -5.2, 17.4, -16.6, 5.2, 18.6, -12.6, gold, L);      // tied rope
		// presents peeking out of the sack
		box(out, f, -4.6, 17.6, -19.0, -1.2, 20.8, -15.6, 0x2E9E4F, L);
		box(out, f, -3.2, 17.6, -19.1, -2.6, 20.9, -15.5, 0xF4F4F4, L);
		box(out, f, 1.0, 17.6, -14.6, 4.4, 20.6, -11.2, 0x3A6FE0, L);
		box(out, f, 2.4, 17.6, -14.7, 3.0, 20.7, -11.1, gold, L);

		buildSanta(out, f, c, t);

		// Reins from the front of the sleigh to the team
		for (int side = -1; side <= 1; side += 2) {
			segBox(out, f, side * 4.0, 11.0, 15.0, side * 3.0, 15.0, 44.0, 0.25, 0.25, 0x4A2E1A, L);
		}
	}

	private static void buildSanta(List<Quad> out, Frame f, SleighConfig c, double t) {
		int red = c.sleighColor, white = 0xF4F4F8, skin = 0xF1C27D, black = 0x1A1A1A;
		double sway = Math.sin(t * 2.0) * 0.3;
		// legs and boots
		for (int side = -1; side <= 1; side += 2) {
			box(out, f, side * 3.2 - 1.6, 6.0, -3.0, side * 3.2 + 1.6, 9.0, 3.5, red, L);
			box(out, f, side * 3.2 - 1.8, 6.0, 2.0, side * 3.2 + 1.8, 8.2, 4.6, black, L);
		}
		// coat body with white trim and a black belt with gold buckle
		box(out, f, -4.6, 8.6, -7.6, 4.6, 17.0, -2.2, red, L);
		box(out, f, -4.8, 8.4, -7.8, 4.8, 9.8, -2.0, white, L);
		box(out, f, -4.8, 11.6, -7.8, 4.8, 13.0, -2.0, black, L);
		box(out, f, -1.0, 11.4, -8.0, 1.0, 13.2, -7.6, c.trimColor, L);
		// arms reaching forward holding the reins
		for (int side = -1; side <= 1; side += 2) {
			segBox(out, f, side * 5.4, 15.8, -5.0, side * 4.0 + sway, 13.6, -0.4, 1.6, 1.5, red, L);
			box(out, f, side * 4.0 + sway - 1.5, 12.4, -1.6, side * 4.0 + sway + 1.5, 14.6, 0.6, black, L);
		}
		// white beard, face, eyes
		box(out, f, -3.6, 15.6, -7.2, 3.6, 20.4, -3.0, white, L);
		box(out, f, -3.2, 18.6, -7.4, 3.2, 23.2, -3.4, skin, L);
		box(out, f, -3.7, 16.4, -7.6, 3.7, 19.0, -6.6, white, L);
		box(out, f, -2.2, 21.0, -7.6, -1.2, 22.0, -7.3, black, L);
		box(out, f, 1.2, 21.0, -7.6, 2.2, 22.0, -7.3, black, L);
		// Santa hat: white brim, red cone flopping back, pom-pom
		box(out, f, -3.8, 23.0, -7.8, 3.8, 24.8, -3.0, white, L);
		box(out, f, -3.2, 24.8, -7.2, 3.2, 27.4, -3.6, red, L);
		box(out, f, -2.4, 27.2, -8.4, 2.4, 29.0, -4.6, red, L);
		box(out, f, -1.6, 27.6, -10.4, 1.6, 29.2, -7.6, shade(red, 0.88), L);
		box(out, f, -1.4, 26.2, -11.6, 1.4, 28.8, -9.2, white, L);
	}

	private static void buildTeam(List<Quad> out, Frame base, SleighConfig c, double t) {
		// Two pairs in front; Rudolph leads on the right of the front pair.
		reindeer(out, base, c, t, -4.5, 28.0, 0, false);
		reindeer(out, base, c, t, 4.5, 28.0, 1, false);
		reindeer(out, base, c, t, -4.5, 44.0, 2, false);
		reindeer(out, base, c, t, 4.5, 44.0, 3, true);
		// harness traces between the pairs
		for (int side = -1; side <= 1; side += 2) {
			segBox(out, base, side * 4.5, 9.5, 30.0, side * 4.5, 9.0, 40.0, 0.3, 0.3, 0x4A2E1A, L);
		}
	}

	private static void reindeer(List<Quad> out, Frame base, SleighConfig c, double t, double ox, double oz, int index, boolean rudolph) {
		double bobY = SleighMath.reindeerBob(t, index);
		Frame f = base.child(ox, 6.0 + bobY, oz);
		int fur = 0x8B5A2B, furDark = 0x6E4520, belly = 0xC9A27A, hoof = 0x2A1C12, antler = 0xD9C49A, antlerTip = 0xEFE2C4;

		// body
		box(out, f, -2.6, 4.0, -6.0, 2.6, 9.0, 5.0, fur, L);
		box(out, f, -2.2, 3.6, -5.4, 2.2, 4.4, 4.4, belly, L);
		// neck and head
		segBox(out, f, 0, 7.5, 4.0, 0, 12.0, 6.5, 2.0, 1.7, fur, L);
		box(out, f, -2.0, 11.0, 5.2, 2.0, 14.6, 9.6, fur, L);
		box(out, f, -1.4, 10.8, 9.4, 1.4, 13.0, 11.6, furDark, L);   // muzzle
		// ears
		for (int side = -1; side <= 1; side += 2) {
			box(out, f, side * 2.0, 13.8, 6.0, side * 3.4, 14.8, 7.2, furDark, L);
			// eyes
			box(out, f, side * 2.05, 13.0, 8.0, side * 1.95 + side * 0.2, 13.8, 8.8, 0x111111, L);
		}
		// nose
		if (rudolph) {
			double g = SleighMath.noseGlow(t);
			int glow = tint(0xFF1A1A, 0.35 * g);
			box(out, f, -1.1, 11.0, 11.4, 1.1, 13.0, 13.2, glow, L);
			box(out, f, -0.6, 11.4, 13.1, 0.6, 12.6, 13.6, tint(glow, 0.4), L);
		} else {
			box(out, f, -0.9, 11.4, 11.5, 0.9, 12.6, 12.2, 0x2A1C12, L);
		}
		// tail
		box(out, f, -0.8, 7.4, -7.2, 0.8, 9.0, -5.8, belly, L);
		// collar with a bell
		box(out, f, -2.3, 7.6, 3.8, 2.3, 8.8, 5.6, c.sleighColor, L);
		box(out, f, -0.7, 6.4, 4.6, 0.7, 7.7, 5.9, c.trimColor, L);

		// legs: bobbing gallop (front pair and back pair swing in opposite phases)
		for (int leg = 0; leg < 4; leg++) {
			double lx = (leg % 2 == 0) ? -1.6 : 1.6;
			double lz = (leg < 2) ? 3.4 : -4.4;
			double swing = Math.toRadians(SleighMath.legSwing(t, leg));
			double ky = 2.2, kz = lz + Math.sin(swing) * 1.8;
			double fy = -0.6 + Math.max(0, Math.cos(swing)) * 0.8, fz = lz + Math.sin(swing) * 3.2;
			segBox(out, f, lx, 4.2, lz, lx, ky, kz, 0.9, 0.75, fur, L);
			segBox(out, f, lx, ky, kz, lx, fy + 0.6, fz, 0.7, 0.6, furDark, L);
			box(out, f, lx - 0.75, fy, fz - 0.8, lx + 0.75, fy + 0.8, fz + 0.9, hoof, L);
		}

		// antlers bobbing with the head
		double tilt = Math.sin(t * 4.5 + index * 0.9) * 0.4;
		for (int side = -1; side <= 1; side += 2) {
			segBox(out, f, side * 1.2, 14.4, 7.0, side * 2.6, 17.6 + tilt, 6.4, 0.55, 0.45, antler, L);
			segBox(out, f, side * 2.6, 17.6 + tilt, 6.4, side * 3.8, 20.4 + tilt, 6.0, 0.45, 0.3, antlerTip, L);
			segBox(out, f, side * 2.2, 16.6 + tilt, 6.6, side * 2.8, 18.4 + tilt, 8.8, 0.4, 0.25, antler, L);
			segBox(out, f, side * 3.0, 18.6 + tilt, 6.2, side * 4.4, 19.6 + tilt, 5.0, 0.4, 0.25, antlerTip, L);
		}
	}

	// ------------------------------------------------------------------ geometry helpers

	/** Local model frame: origin, yaw/pitch (degrees) and roll (degrees), units in model pixels * scale. */
	private static final class Frame {
		final double ox, oy, oz, s;
		final double sinY, cosY, sinP, cosP;

		Frame(double ox, double oy, double oz, double yawDeg, double pitchDeg, double scale, double roll) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.s = SleighMath.MODEL_PX * scale;
			double yaw = Math.toRadians(yawDeg);
			double pitch = Math.toRadians(pitchDeg);
			this.sinY = Math.sin(yaw);
			this.cosY = Math.cos(yaw);
			this.sinP = Math.sin(pitch);
			this.cosP = Math.cos(pitch);
		}

		/** Offset frame (model pixels) sharing orientation and scale, for each reindeer. */
		Frame child(double lx, double ly, double lz) {
			Vec3 o = p(lx, ly, lz);
			double yawDeg = Math.toDegrees(Math.atan2(sinY, cosY));
			double pitchDeg = Math.toDegrees(Math.atan2(sinP, cosP));
			return new Frame(o.x, o.y, o.z, yawDeg, pitchDeg, s / SleighMath.MODEL_PX, 0);
		}

		Vec3 p(double lx, double ly, double lz) {
			double py = ly * cosP - lz * sinP;
			double pz = ly * sinP + lz * cosP;
			double rx = -cosY, rz = -sinY;
			double fx = -sinY, fz = cosY;
			return new Vec3(ox + (lx * rx + pz * fx) * s, oy + py * s, oz + (lx * rz + pz * fz) * s);
		}
	}

	private static void box(List<Quad> out, Frame f, double x0, double y0, double z0, double x1, double y1, double z1, int col, int light) {
		Vec3[] q = new Vec3[8];
		int k = 0;
		for (int dx = 0; dx < 2; dx++) {
			for (int dy = 0; dy < 2; dy++) {
				for (int dz = 0; dz < 2; dz++) {
					q[k++] = f.p(dx == 0 ? x0 : x1, dy == 0 ? y0 : y1, dz == 0 ? z0 : z1);
				}
			}
		}
		quads(out, q, col, light);
	}

	private static void segBox(List<Quad> out, Frame f, double x0, double y0, double z0, double x1, double y1, double z1,
			double r0, double r1, int col, int light) {
		double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-6) {
			return;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		double rx = Math.abs(dy) < 0.9 ? 0.0 : 1.0;
		double ry = Math.abs(dy) < 0.9 ? 1.0 : 0.0;
		double rz = 0.0;
		double ux = dy * rz - dz * ry;
		double uy = dz * rx - dx * rz;
		double uz = dx * ry - dy * rx;
		double ulen = Math.sqrt(ux * ux + uy * uy + uz * uz);
		ux /= ulen;
		uy /= ulen;
		uz /= ulen;
		double vx = uy * dz - uz * dy;
		double vy = uz * dx - ux * dz;
		double vz = ux * dy - uy * dx;
		Vec3[] q = new Vec3[8];
		int k = 0;
		for (int end = 0; end < 2; end++) {
			double cx = end == 0 ? x0 : x1;
			double cy = end == 0 ? y0 : y1;
			double cz = end == 0 ? z0 : z1;
			double r = end == 0 ? r0 : r1;
			for (int su = -1; su <= 1; su += 2) {
				for (int sv = -1; sv <= 1; sv += 2) {
					q[k++] = f.p(cx + (su * ux + sv * vx) * r, cy + (su * uy + sv * vy) * r, cz + (su * uz + sv * vz) * r);
				}
			}
		}
		quads(out, q, col, light);
	}

	private static void quads(List<Quad> out, Vec3[] q, int col, int light) {
		int top = opaque(col);
		int front = opaque(shade(col, 0.95));
		int side = opaque(shade(col, 0.87));
		int back = opaque(shade(col, 0.82));
		int bot = opaque(shade(col, 0.75));
		addQuad(out, q[0], q[1], q[3], q[2], side, light);
		addQuad(out, q[4], q[5], q[7], q[6], side, light);
		addQuad(out, q[0], q[1], q[5], q[4], bot, light);
		addQuad(out, q[2], q[3], q[7], q[6], top, light);
		addQuad(out, q[0], q[2], q[6], q[4], back, light);
		addQuad(out, q[1], q[3], q[7], q[5], front, light);
	}

	private static void addQuad(List<Quad> out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, int light) {
		Vec3 e1 = b.subtract(a);
		Vec3 e2 = d.subtract(a);
		Vec3 n = e1.cross(e2);
		double len = n.length();
		float nx = len > 1e-6 ? (float) (n.x / len) : 0f;
		float ny = len > 1e-6 ? (float) (n.y / len) : 1f;
		float nz = len > 1e-6 ? (float) (n.z / len) : 0f;
		out.add(new Quad(a, b, c, d, argb, nx, ny, nz, light));
	}

	static int opaque(int rgb) {
		return 0xFF000000 | (rgb & 0xFFFFFF);
	}

	static int shade(int rgb, double k) {
		int r = Math.min(255, Math.max(0, (int) ((rgb >> 16 & 255) * k)));
		int g = Math.min(255, Math.max(0, (int) ((rgb >> 8 & 255) * k)));
		int b = Math.min(255, Math.max(0, (int) ((rgb & 255) * k)));
		return r << 16 | g << 8 | b;
	}

	static int tint(int rgb, double k) {
		int r = (int) ((rgb >> 16 & 255) + (255 - (rgb >> 16 & 255)) * k);
		int g = (int) ((rgb >> 8 & 255) + (255 - (rgb >> 8 & 255)) * k);
		int b = (int) ((rgb & 255) + (255 - (rgb & 255)) * k);
		return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
	}
}
