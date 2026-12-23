package dev.glchd.holidaycosmetics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.glchd.holidaycosmetics.core.CosmeticMath;
import dev.glchd.holidaycosmetics.core.CosmeticsConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the client-side holiday wardrobe in 3D on players: Christmas Sweater (full torso + sleeve overlay),
 * Santa Hat, chunky 3D Reindeer Antlers (+ Rudolph nose), Frost Halo, Candy Cane Wings, and Festive Scarf.
 * Solid 3D meshes render via RenderTypes.entitySolid in the opaque entity pass so they properly depth-test
 * and cleanly overlay the player model with zero z-fighting.
 */
public final class CosmeticsRenderer {
	/** Exact vanilla player model pixel size in world blocks: (1/16) * 0.9375. */
	private static final double MODEL_PX = 0.9375 / 16.0;
	private static final Identifier WHITE_TEX = Identifier.fromNamespaceAndPath(HolidayCosmeticsClient.MOD_ID, "textures/white.png");
	private static final int FULL_BRIGHT = 0x00F000F0;

	private record Quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb, float nx, float ny, float nz, int light) {
	}

	private CosmeticsRenderer() {
	}

	/** Submits all opaque 3D cosmetic quads in the main entity render pass with full depth testing. */
	static void submitSolid(Minecraft mc, PoseStack poseStack, SubmitNodeCollector collector, LevelRenderState levelState) {
		CosmeticsConfig c = CosmeticsStore.get();
		if (!c.enabled || mc.level == null || mc.player == null) {
			return;
		}
		int mask = c.mask() & ~(CosmeticMath.SNOW_TRAIL | CosmeticMath.FROST_HALO);
		if (mask == 0) {
			return;
		}
		CameraRenderState cam = levelState.cameraRenderState;
		boolean firstPerson = cam.isFirstPerson;
		float partial = levelState.worldPartialTicks;
		double time = (mc.level.getGameTime() + partial) / 20.0 * c.animationSpeed;
		Vec3 camPos = cam.pos;

		List<Quad> out = new ArrayList<>(128);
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
				BlockPos lp = p.blockPosition().above();
				int light = (mc.level.getBrightness(LightLayer.SKY, lp) << 20) | (mc.level.getBrightness(LightLayer.BLOCK, lp) << 4);
				buildPlayerSolid(out, p, partial, c, mask, time, light);
			} catch (Throwable t) {
				HolidayCosmeticsClient.LOGGER.debug("Cosmetic solid build failed: {}", t.toString());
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

	private static void emitQuad(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
			int argb, float nx, float ny, float nz, int light) {
		vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		vc.addVertex(pose, (float) d.x, (float) d.y, (float) d.z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	/** Renders the glowing Frost Halo ring via Gizmos. */
	static void renderHalo(Minecraft mc, Camera camera, DeltaTracker delta) {
		CosmeticsConfig c = CosmeticsStore.get();
		if (!c.enabled || !c.frostHalo || mc.level == null || mc.player == null) {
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
			Vec3 feet = p.getPosition(partial);
			boolean crouch = p.isCrouching();
			double headYaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot);
			double headPitch = p.getViewXRot(partial);
			double headPivotY = feet.y + (crouch ? 19.8 : 24.0) * MODEL_PX + c.heightOffset;
			Frame head = new Frame(feet.x, headPivotY, feet.z, headYaw, headPitch, c.scale);
			frostHalo(head, c, time, c.santaHat ? 5.6 : 0.0);
		}
	}

	private static void buildPlayerSolid(List<Quad> out, Player p, float partial, CosmeticsConfig c, int mask, double time, int light) {
		Vec3 feet = p.getPosition(partial);
		boolean crouch = p.isCrouching();
		double s = c.scale;
		double off = c.heightOffset;

		// Exact HumanoidModel head & body pivots (standing neck = 24px above feet; crouching lowers head 4.2px, body 3.2px)
		double headYaw = Mth.rotLerp(partial, p.yHeadRotO, p.yHeadRot);
		double headPitch = p.getViewXRot(partial);
		double bodyYaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
		double bodyPitch = crouch ? Math.toDegrees(0.5) : 0.0;

		double headPivotY = feet.y + (crouch ? 19.8 : 24.0) * MODEL_PX + off;
		double bodyPivotY = feet.y + (crouch ? 20.8 : 24.0) * MODEL_PX + off;

		Frame head = new Frame(feet.x, headPivotY, feet.z, headYaw, headPitch, s);
		Frame body = new Frame(feet.x, bodyPivotY, feet.z, bodyYaw, bodyPitch, s);

		boolean hasHat = (mask & CosmeticMath.SANTA_HAT) != 0;
		boolean hasSweater = (mask & CosmeticMath.CHRISTMAS_SWEATER) != 0;

		if (hasSweater) {
			float walkPos = p.walkAnimation.position(partial);
			float walkSpeed = Math.min(1.0f, p.walkAnimation.speed(partial));
			double rightArmSwing = Math.toDegrees(Math.cos(walkPos * 0.6662 + Math.PI) * walkSpeed);
			double leftArmSwing = Math.toDegrees(Math.cos(walkPos * 0.6662) * walkSpeed);
			christmasSweater(out, body, bodyYaw, bodyPitch, s, rightArmSwing, leftArmSwing, c, light);
		}
		if (hasHat) {
			santaHat(out, head, c, light);
		}
		if ((mask & CosmeticMath.ANTLERS) != 0) {
			antlers(out, head, c, light);
		}
		if ((mask & CosmeticMath.ANTLERS) != 0 && c.rudolphNose) {
			rudolphNose(out, head, c);
		}
		if ((mask & CosmeticMath.SCARF) != 0) {
			scarf(out, body, c, time, hasSweater, light);
		}
		if ((mask & CosmeticMath.CANDY_WINGS) != 0) {
			Vec3 v = p.getDeltaMovement();
			double hs = Math.sqrt(v.x * v.x + v.z * v.z);
			boolean flying = p.isFallFlying() || p.getAbilities().flying;
			double act = CosmeticMath.activity(hs, p.isSprinting(), flying);
			boolean air = !p.onGround();
			double flap = Math.toRadians(CosmeticMath.wingFlap(time, act, air));
			wings(out, body, c, flap, hasSweater, light);
		}
	}

	// ---------------------------------------------------------------- cosmetics (Head Frame: y=0 chin/neck, y=8 top of head, +z forward)

	private static void christmasSweater(List<Quad> out, Frame body, double bodyYaw, double bodyPitch, double scale,
			double rightArmSwing, double leftArmSwing, CosmeticsConfig c, int light) {
		int primary = opaque(c.sweaterPrimary);
		int accent = opaque(c.sweaterAccent);
		int trim = opaque(c.sweaterTrim);
		int gold = opaque(0xFFD24A);
		int trunk = opaque(0x6E4220);

		// Torso shell (vanilla outer jacket layer is x=±4.25, y=-12.25..+0.25, z=±2.25)
		double xW = 4.58, zD = 2.62;
		box(out, body, -xW, -0.90, -zD, xW, 0.36, zD, trim, light);       // ribbed crew-neck collar
		box(out, body, -xW, -2.00, -zD, xW, -0.90, zD, accent, light);    // upper festive knit stripe
		box(out, body, -xW, -10.30, -zD, xW, -2.00, zD, primary, light);  // main sweater body
		box(out, body, -xW, -11.30, -zD, xW, -10.30, zD, accent, light);  // lower festive knit stripe
		box(out, body, -xW, -12.42, -zD, xW, -11.30, zD, trim, light);    // ribbed waist hem

		// Front & back raised chunky pixel-art knit pattern (0.16px proud of torso, zero z-fighting)
		for (int face = -1; face <= 1; face += 2) {
			double z0 = face > 0 ? zD : -(zD + 0.16);
			double z1 = face > 0 ? (zD + 0.16) : -zD;
			double oz0 = face > 0 ? (zD + 0.16) : -(zD + 0.25);
			double oz1 = face > 0 ? (zD + 0.25) : -(zD + 0.16);

			// White pixel knit diamonds along the upper and lower green bands
			for (double dx = -3.2; dx <= 3.21; dx += 1.6) {
				box(out, body, dx - 0.32, -1.72, z0, dx + 0.32, -1.18, z1, trim, light);
				box(out, body, dx - 0.32, -11.08, z0, dx + 0.32, -10.52, z1, trim, light);
			}

			// Chunky pixel-art Christmas Tree centered on chest and back
			box(out, body, -0.58, -3.25, z0, 0.58, -2.25, z1, gold, light);     // gold star topper
			box(out, body, -1.25, -4.45, z0, 1.25, -3.25, z1, accent, light);   // tree tier 1
			box(out, body, -2.15, -6.05, z0, 2.15, -4.45, z1, accent, light);   // tree tier 2
			box(out, body, -3.05, -7.85, z0, 3.05, -6.05, z1, accent, light);   // tree tier 3
			box(out, body, -0.68, -9.45, z0, 0.68, -7.85, z1, trunk, light);    // tree trunk

			// Ornaments on the tree
			box(out, body, -0.28, -4.15, oz0, 0.28, -3.60, oz1, trim, light);
			box(out, body, -1.25, -5.55, oz0, -0.70, -5.00, oz1, gold, light);
			box(out, body, 0.70, -5.55, oz0, 1.25, -5.00, oz1, trim, light);
			box(out, body, -2.05, -7.25, oz0, -1.45, -6.65, oz1, trim, light);
			box(out, body, -0.30, -7.10, oz0, 0.30, -6.50, oz1, gold, light);
			box(out, body, 1.45, -7.25, oz0, 2.05, -6.65, oz1, gold, light);

			// Flanking white knit snowflakes on upper chest
			for (int side = -1; side <= 1; side += 2) {
				double sx = side * 3.35;
				box(out, body, sx - 0.55, -4.45, z0, sx + 0.55, -4.05, z1, trim, light);
				box(out, body, sx - 0.20, -4.80, z0, sx + 0.20, -3.70, z1, trim, light);
			}
		}

		// Full-overlay sleeves (left & right arms, swinging with walk animation; hands stay visible below cuffs)
		for (int side = -1; side <= 1; side += 2) {
			Vec3 pivot = body.p(side * 6.0, -2.0, 0.0);
			double armPitch = bodyPitch + (side > 0 ? rightArmSwing : leftArmSwing);
			Frame arm = new Frame(pivot.x, pivot.y, pivot.z, bodyYaw, armPitch, scale);
			double aw = 2.58;
			box(out, arm, -aw, -0.25, -aw, aw, 2.36, aw, primary, light);    // shoulder & upper sleeve
			box(out, arm, -aw, -1.25, -aw, aw, -0.25, aw, accent, light);    // green sleeve stripe
			box(out, arm, -aw, -1.85, -aw, aw, -1.25, aw, trim, light);      // white sleeve accent
			box(out, arm, -aw, -6.65, -aw, aw, -1.85, aw, primary, light);   // lower sleeve
			box(out, arm, -aw, -7.85, -aw, aw, -6.65, aw, trim, light);      // ribbed knit wrist cuff
		}
	}

	private static void santaHat(List<Quad> out, Frame f, CosmeticsConfig c, int light) {
		int red = opaque(c.hatPrimary);
		int redDark = opaque(shade(c.hatPrimary, 0.86));
		int white = opaque(c.hatTrim);
		int whiteSoft = opaque(shade(c.hatTrim, 0.94));

		// Snug white fur brim hugging the forehead, sides, and crown (zero gap!)
		box(out, f, -4.72, 6.20, -4.72, 4.72, 8.65, 4.72, white, light);
		box(out, f, -4.92, 6.55, -4.40, 4.92, 8.25, 4.40, whiteSoft, light);
		box(out, f, -4.40, 6.55, -4.92, 4.40, 8.25, 4.92, whiteSoft, light);

		// Tapering red cap starting embedded inside the brim at y=8.40 (zero gap) and curving back & slightly right
		box(out, f, -4.00, 8.40, -4.00, 4.00, 10.25, 4.00, red, light);
		box(out, f, -3.25, 10.25, -4.15, 3.55, 12.00, 2.70, redDark, light);
		box(out, f, -2.35, 12.00, -4.45, 2.95, 13.55, 1.15, red, light);
		box(out, f, -1.40, 13.55, -4.85, 2.35, 14.85, -0.65, redDark, light);

		// Flopped red tip drooping back and slightly to the right so the pom-pom shows cleanly in front F5 view
		box(out, f, -0.45, 13.20, -6.25, 2.65, 14.70, -3.35, red, light);
		box(out, f, 0.45, 11.90, -7.25, 3.25, 13.85, -4.65, redDark, light);

		// Chunky 3D white pom-pom
		box(out, f, 1.00, 10.45, -7.85, 3.90, 13.25, -5.05, white, light);
		box(out, f, 1.40, 10.85, -8.15, 3.50, 12.85, -4.75, whiteSoft, light);
	}

	private static void antlers(List<Quad> out, Frame f, CosmeticsConfig c, int light) {
		int baseCol = opaque(shade(c.antlerColor, 0.78));
		int midCol = opaque(c.antlerColor);
		int tipCol = opaque(tint(c.antlerColor, 0.28));

		for (int side = -1; side <= 1; side += 2) {
			// Thick pedicle embedded directly into the head crown (y=7.2) so there is zero gap
			segBox(out, f, side * 2.4, 7.2, -0.2, side * 4.2, 9.7, -0.4, 0.95, 0.88, baseCol, light);
			// Lower main beam sweeping outward and upward
			segBox(out, f, side * 4.0, 9.4, -0.4, side * 6.0, 12.6, -0.8, 0.85, 0.76, midCol, light);
			// Upper main beam
			segBox(out, f, side * 5.8, 12.3, -0.8, side * 7.2, 15.5, -0.4, 0.74, 0.62, midCol, light);
			// Crown tip (lighter shaded tip)
			segBox(out, f, side * 7.0, 15.2, -0.4, side * 7.8, 17.5, 0.2, 0.60, 0.45, tipCol, light);

			// Brow tine (chunky forward-curving lower branch)
			segBox(out, f, side * 4.3, 9.9, -0.4, side * 5.2, 11.4, 2.0, 0.68, 0.58, midCol, light);
			segBox(out, f, side * 5.1, 11.2, 1.8, side * 5.4, 13.1, 2.7, 0.56, 0.42, tipCol, light);

			// Middle outer/back tine
			segBox(out, f, side * 5.6, 12.1, -0.7, side * 8.1, 13.7, -1.9, 0.66, 0.56, midCol, light);
			segBox(out, f, side * 7.9, 13.5, -1.8, side * 9.0, 15.4, -2.1, 0.54, 0.40, tipCol, light);

			// Upper outward/forward tine
			segBox(out, f, side * 6.7, 14.5, -0.5, side * 8.7, 16.0, 1.1, 0.58, 0.42, tipCol, light);
		}
	}

	private static void rudolphNose(List<Quad> out, Frame f, CosmeticsConfig c) {
		int nose = opaque(c.noseColor);
		int shine = opaque(tint(c.noseColor, 0.42));
		// Glowing Rudolph nose seated directly on the front face (z=+4.0..+5.3, centered at y=2.8 below eyes)
		box(out, f, -0.88, 2.05, 4.00, 0.88, 3.65, 5.25, nose, FULL_BRIGHT);
		box(out, f, -0.45, 2.65, 5.22, 0.45, 3.30, 5.42, shine, FULL_BRIGHT);
	}

	private static void frostHalo(Frame f, CosmeticsConfig c, double time, double lift) {
		double ang = Math.toRadians(CosmeticMath.haloAngle(time, 1.0));
		double y = 11.2 + lift + CosmeticMath.haloBob(time) * 16.0;
		double r = 4.8;
		int n = 24;
		int a = opaque(c.haloPrimary) & 0xC8FFFFFF;
		int b = opaque(c.haloAccent) & 0xC8FFFFFF;
		int glow = (opaque(c.haloPrimary) & 0xFFFFFF) | 0x38000000;
		Vec3[] pts = new Vec3[n];
		for (int i = 0; i < n; i++) {
			double t = i * Math.PI * 2 / n;
			pts[i] = f.p(Math.cos(t) * r, y, Math.sin(t) * r);
		}
		for (int i = 0; i < n; i++) {
			double phase = (i * Math.PI * 2 / n) - ang;
			float k = (float) (0.5 + 0.5 * Math.cos(phase));
			int col = mix(a, b, k);
			Vec3 p0 = pts[i], p1 = pts[(i + 1) % n];
			Gizmos.line(p0, p1, col, 3.0f);
			Gizmos.line(p0, p1, glow, 7.0f);
		}
	}

	private static void scarf(List<Quad> out, Frame f, CosmeticsConfig c, double time, boolean overSweater, int light) {
		int p = opaque(c.scarfPrimary);
		int a = opaque(c.scarfAccent);
		double xW = overSweater ? 4.88 : 4.55;
		double zD = overSweater ? 3.10 : 2.85;
		for (int i = 0; i < 3; i++) {
			double y1 = 0.60 - i * 0.90, y0 = y1 - 0.90;
			box(out, f, -xW, y0, -zD, xW, y1, zD, i == 1 ? a : p, light);
		}
		box(out, f, -1.45, -3.20, zD - 0.3, 1.45, -0.80, zD + 0.95, a, light);
		double sway = Math.sin(time * 3.0) * 0.45;
		for (int i = 0; i < 4; i++) {
			double y1 = -3.15 - i * 1.95, y0 = y1 - 1.95;
			double dz = sway * (i + 1) * 0.22;
			box(out, f, -2.35, y0, zD - 0.05 + dz, -0.35, y1, zD + 0.75 + dz, CosmeticMath.stripeIsAccent(i) ? a : p, light);
			box(out, f, 0.45, y0, zD - 0.05 - dz, 2.45, y1, zD + 0.75 - dz, CosmeticMath.stripeIsAccent(i + 1) ? a : p, light);
		}
	}

	private static void wings(List<Quad> out, Frame f, CosmeticsConfig c, double flap, boolean overSweater, int light) {
		double attachY = -3.0;
		double attachZ = overSweater ? -2.65 : -2.25;
		for (int side = -1; side <= 1; side += 2) {
			double[][] segs = {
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
				wingBox(out, f, side, attachY, attachZ, flap, g[0], g[1], g[2], g[3], col, light);
			}
		}
	}

	private static void wingBox(List<Quad> out, Frame f, int side, double ay, double az, double flap,
			double u0, double v0, double u1, double v1, int col, int light) {
		double thick = 0.45;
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
		quads(out, q, col, light);
	}

	// ---------------------------------------------------------------- geometry helpers

	private static final class Frame {
		final double ox, oy, oz, s;
		final double sinY, cosY, sinP, cosP;

		Frame(double ox, double oy, double oz, double yawDeg, double pitchDeg, double scale) {
			this.ox = ox;
			this.oy = oy;
			this.oz = oz;
			this.s = MODEL_PX * scale;
			double yaw = Math.toRadians(yawDeg);
			double pitch = Math.toRadians(pitchDeg);
			this.sinY = Math.sin(yaw);
			this.cosY = Math.cos(yaw);
			this.sinP = Math.sin(pitch);
			this.cosP = Math.cos(pitch);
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
		int top = col;
		int front = opaque(shade(col, 0.95));
		int side = opaque(shade(col, 0.87));
		int back = opaque(shade(col, 0.82));
		int bot = opaque(shade(col, 0.75));
		addQuad(out, q[0], q[1], q[3], q[2], side, light);  // dx=0
		addQuad(out, q[4], q[5], q[7], q[6], side, light);  // dx=1
		addQuad(out, q[0], q[1], q[5], q[4], bot, light);   // dy=0
		addQuad(out, q[2], q[3], q[7], q[6], top, light);   // dy=1
		addQuad(out, q[0], q[2], q[6], q[4], back, light);  // dz=0
		addQuad(out, q[1], q[3], q[7], q[5], front, light); // dz=1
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

	static int mix(int a, int b, float t) {
		int aa = (int) ((a >>> 24) + ((b >>> 24) - (a >>> 24)) * t);
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return aa << 24 | r << 16 | g << 8 | bl;
	}
}
