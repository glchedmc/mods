package dev.glchd.festivemobhats.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.glchd.festivemobhats.core.MobHatsConfig;
import dev.glchd.festivemobhats.core.MobHatsConfig.Category;
import dev.glchd.festivemobhats.core.MobHatsLogic;
import dev.glchd.festivemobhats.core.MobHatsLogic.HeadFit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Draws 3D festive hats (Santa Hat, Elf Hat, sculpted 3D Reindeer Antlers) client-side on nearby mobs.
 * Solid 3D meshes are submitted via RenderTypes.entitySolid in the opaque entity pass (COLLECT_SUBMITS),
 * so they depth-test correctly against mobs and terrain.
 */
public final class MobHatsRenderer {
	private static final Identifier WHITE_TEX = Identifier.fromNamespaceAndPath(FestiveMobHatsClient.MOD_ID, "textures/white.png");
	private static final int FULL_BRIGHT = 0x00F000F0;

	private record Quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, float nx, float ny, float nz, int light) {
	}

	private MobHatsRenderer() {
	}

	static void submitSolid(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector, LevelRenderState levelState) {
		MobHatsConfig c = MobHatsStore.get();
		if (!c.enabled || mc.level == null || mc.player == null) {
			return;
		}
		CameraRenderState cam = levelState.cameraRenderState;
		float partial = levelState.worldPartialTicks;
		Vec3 camPos = cam.pos;
		Vec3 me = mc.player.getPosition(partial);
		double range = c.renderDistance;

		List<Quad> out = new ArrayList<>(256);
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity le) || !le.isAlive() || le.isInvisible() || le.isRemoved() || le.isDeadOrDying()) {
				continue;
			}
			boolean self = le == mc.player;
			if (self) {
				continue; // never on yourself (Holiday Cosmetics dresses you)
			}
			boolean isPlayer = le instanceof Player;
			if (isPlayer && ((Player) le).isSpectator()) {
				continue;
			}
			String type = isPlayer ? "player" : EntityType.getKey(le.getType()).getPath();
			if (!MobHatsLogic.shouldHat(c, type, false)) {
				continue;
			}
			Vec3 feet = le.getPosition(partial);
			double dx = feet.x - me.x, dy = feet.y - me.y, dz = feet.z - me.z;
			if (!MobHatsLogic.inRange(dx * dx + dy * dy + dz * dz, range)) {
				continue;
			}
			if (le.isSleeping()) {
				continue;
			}
			boolean sheared = le instanceof Sheep s && s.isSheared();
			HeadFit fit = MobHatsLogic.headFit(type, le.isBaby(), le.isCrouching(), sheared);
			if (fit == null) {
				continue;
			}
			try {
				int light = levelStateLight(le, partial);
				build(out, le, feet, partial, c, fit, type, light);
			} catch (Throwable t) {
				FestiveMobHatsClient.LOGGER.debug("Hat build failed: {}", t.toString());
			}
		}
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

	private static int levelStateLight(LivingEntity le, float partial) {
		try {
			return Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(le, partial);
		} catch (Throwable t) {
			return 0x00F000F0;
		}
	}

	private static void emitQuad(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
			int argb, float nx, float ny, float nz, int light) {
		vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) d.x, (float) d.y, (float) d.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	private static void build(List<Quad> out, LivingEntity le, Vec3 feet, float partial, MobHatsConfig c, HeadFit fit, String type, int light) {
		double entScale = le.getScale() * fit.modelScale;
		double bodyYaw = Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot);
		double headYaw = Mth.rotLerp(partial, le.yHeadRotO, le.yHeadRot);
		double headPitch = le.getXRot(partial);
		headPitch = Math.max(-60.0, Math.min(60.0, headPitch));

		// Head pivot in world space (attached to the body, so it follows body yaw)
		double[] off = new double[3];
		MobHatsLogic.modelToWorld(fit.pivotX, fit.pivotY, fit.pivotZ, bodyYaw, entScale, off);
		double px = feet.x + off[0], py = feet.y + off[1], pz = feet.z + off[2];

		double hatScale = c.hatScale * fit.fitScale();
		// Frame units: player-model pixels scaled by entity scale; lx/ly/lz = head-local (right, up, forward)
		Frame head = new Frame(px, py, pz, headYaw, headPitch + fit.restPitch, entScale * hatScale);
		// shift so that the authored hat (made for a player head: top at y=8, centred) sits on this head's top centre
		Frame f = head.shifted(fit.topX, fit.topY - 8.0, fit.topZ);

		int hat = MobHatsLogic.hatFor(c.hatStyle, le.getUUID());
		switch (hat) {
			case MobHatsLogic.SANTA -> santaHat(out, f, c, light);
			case MobHatsLogic.ELF -> elfHat(out, f, c, light);
			default -> antlers(out, f, c, light);
		}
		Category cat = MobHatsLogic.category(type);
		if (MobHatsLogic.showNose(c, hat, cat)) {
			// nose on the front of the face, in head-local coords of the unshifted head frame
			Frame nf = head.shifted(fit.topX, fit.faceY - 2.85, fit.faceZ - 4.0);
			rudolphNose(out, nf, c);
		}
	}

	// ---------------------------------------------------------------- hats (Head Frame: y=0 neck, y=8 top of head, +z forward)

	private static void santaHat(List<Quad> out, Frame f, MobHatsConfig c, int light) {
		int red = opaque(c.santaColor);
		int redDark = opaque(shade(c.santaColor, 0.86));
		int white = opaque(c.trimColor);
		int whiteSoft = opaque(shade(c.trimColor, 0.94));

		// Snug fur brim hugging the forehead, sides, and crown (zero gap)
		box(out, f, -4.72, 6.20, -4.72, 4.72, 8.65, 4.72, white, light);
		box(out, f, -4.92, 6.55, -4.40, 4.92, 8.25, 4.40, whiteSoft, light);
		box(out, f, -4.40, 6.55, -4.92, 4.40, 8.25, 4.92, whiteSoft, light);

		// Tapering cap starting embedded inside the brim at y=8.40 and curving back & slightly right
		box(out, f, -4.00, 8.40, -4.00, 4.00, 10.25, 4.00, red, light);
		box(out, f, -3.25, 10.25, -4.15, 3.55, 12.00, 2.70, redDark, light);
		box(out, f, -2.35, 12.00, -4.45, 2.95, 13.55, 1.15, red, light);
		box(out, f, -1.40, 13.55, -4.85, 2.35, 14.85, -0.65, redDark, light);

		// Flopped tip drooping back and slightly to the right
		box(out, f, -0.45, 13.20, -6.25, 2.65, 14.70, -3.35, red, light);
		box(out, f, 0.45, 11.90, -7.25, 3.25, 13.85, -4.65, redDark, light);

		// Chunky 3D pom-pom
		box(out, f, 1.00, 10.45, -7.85, 3.90, 13.25, -5.05, white, light);
		box(out, f, 1.40, 10.85, -8.15, 3.50, 12.85, -4.75, whiteSoft, light);
	}

	private static void elfHat(List<Quad> out, Frame f, MobHatsConfig c, int light) {
		int green = opaque(c.elfColor);
		int greenDark = opaque(shade(c.elfColor, 0.86));
		int gold = opaque(c.elfTrimColor);
		int goldSoft = opaque(tint(c.elfTrimColor, 0.25));

		// Gold band seated flush around the head
		box(out, f, -4.62, 6.40, -4.62, 4.62, 8.55, 4.62, gold, light);
		box(out, f, -4.80, 6.75, -4.35, 4.80, 8.20, 4.35, goldSoft, light);
		box(out, f, -4.35, 6.75, -4.80, 4.35, 8.20, 4.80, goldSoft, light);

		// Tall pointed cone tapering upward and leaning back
		box(out, f, -3.95, 8.30, -3.95, 3.95, 10.10, 3.95, green, light);
		box(out, f, -3.10, 10.10, -3.45, 3.10, 11.90, 3.15, greenDark, light);
		box(out, f, -2.25, 11.90, -3.05, 2.25, 13.70, 2.25, green, light);
		box(out, f, -1.45, 13.70, -2.85, 1.45, 15.40, 1.25, greenDark, light);
		box(out, f, -0.80, 15.40, -2.95, 0.80, 16.90, 0.15, green, light);

		// Floppy tip curling back down with a gold jingle pom
		box(out, f, -0.70, 15.60, -4.35, 0.70, 16.80, -2.75, greenDark, light);
		box(out, f, -1.25, 13.90, -5.55, 1.25, 16.40, -3.15, gold, light);
		box(out, f, -0.85, 14.30, -5.85, 0.85, 16.00, -2.85, goldSoft, light);
	}

	private static void antlers(List<Quad> out, Frame f, MobHatsConfig c, int light) {
		int baseCol = opaque(shade(c.antlerColor, 0.78));
		int midCol = opaque(c.antlerColor);
		int tipCol = opaque(tint(c.antlerColor, 0.28));

		for (int side = -1; side <= 1; side += 2) {
			// Thick pedicle embedded directly into the head crown (y=7.2) so there is zero gap
			segBox(out, f, side * 2.4, 7.2, -0.2, side * 4.2, 9.7, -0.4, 0.95, 0.88, baseCol, light);
			segBox(out, f, side * 4.0, 9.4, -0.4, side * 6.0, 12.6, -0.8, 0.85, 0.76, midCol, light);
			segBox(out, f, side * 5.8, 12.3, -0.8, side * 7.2, 15.5, -0.4, 0.74, 0.62, midCol, light);
			segBox(out, f, side * 7.0, 15.2, -0.4, side * 7.8, 17.5, 0.2, 0.60, 0.45, tipCol, light);
			// Brow tine
			segBox(out, f, side * 4.3, 9.9, -0.4, side * 5.2, 11.4, 2.0, 0.68, 0.58, midCol, light);
			segBox(out, f, side * 5.1, 11.2, 1.8, side * 5.4, 13.1, 2.7, 0.56, 0.42, tipCol, light);
			// Middle outer/back tine
			segBox(out, f, side * 5.6, 12.1, -0.7, side * 8.1, 13.7, -1.9, 0.66, 0.56, midCol, light);
			segBox(out, f, side * 7.9, 13.5, -1.8, side * 9.0, 15.4, -2.1, 0.54, 0.40, tipCol, light);
			// Upper outward/forward tine
			segBox(out, f, side * 6.7, 14.5, -0.5, side * 8.7, 16.0, 1.1, 0.58, 0.42, tipCol, light);
		}
	}

	private static void rudolphNose(List<Quad> out, Frame f, MobHatsConfig c) {
		int nose = opaque(c.noseColor);
		int shine = opaque(tint(c.noseColor, 0.42));
		box(out, f, -0.88, 2.05, 4.00, 0.88, 3.65, 5.25, nose, FULL_BRIGHT);
		box(out, f, -0.45, 2.65, 5.22, 0.45, 3.30, 5.42, shine, FULL_BRIGHT);
	}

	// ---------------------------------------------------------------- geometry helpers

	private static final class Frame {
		final double ox, oy, oz, s;
		final double sinY, cosY, sinP, cosP;
		final double shX, shY, shZ;

		Frame(double ox, double oy, double oz, double yawDeg, double pitchDeg, double scale) {
			this(ox, oy, oz, yawDeg, pitchDeg, scale, 0, 0, 0);
		}

		private Frame(double ox, double oy, double oz, double yawDeg, double pitchDeg, double scale, double shX, double shY, double shZ) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.s = scale / 16.0;
			double yaw = Math.toRadians(yawDeg);
			double pitch = Math.toRadians(pitchDeg);
			this.sinY = Math.sin(yaw);
			this.cosY = Math.cos(yaw);
			this.sinP = Math.sin(pitch);
			this.cosP = Math.cos(pitch);
			this.shX = shX;
			this.shY = shY;
			this.shZ = shZ;
		}

		/** Same pivot and rotation, with geometry coordinates offset by (dx, dy, dz) head-local pixels. */
		Frame shifted(double dx, double dy, double dz) {
			double yaw = Math.toDegrees(Math.atan2(sinY, cosY));
			double pitch = Math.toDegrees(Math.atan2(sinP, cosP));
			return new Frame(ox, oy, oz, yaw, pitch, s * 16.0, dx, dy, dz);
		}

		Vec3 p(double lx, double ly, double lz) {
			lx += shX;
			ly += shY;
			lz += shZ;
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
		int top = col;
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
