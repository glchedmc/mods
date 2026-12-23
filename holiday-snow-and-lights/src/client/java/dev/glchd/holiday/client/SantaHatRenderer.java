package dev.glchd.holiday.client;

import dev.glchd.holiday.core.HolidayConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws a small red-and-white Santa hat (white trim, red tiers, fluffy pom-pom) above players' and optionally mobs' heads. Client-only. */
public final class SantaHatRenderer {
	private static final int RED = 0xFFD92632;
	private static final int RED_DARK = 0xFFB81E28;
	private static final int WHITE = 0xFFF6F6FA;

	private SantaHatRenderer() {
	}

	static void render(Minecraft mc, Camera camera, DeltaTracker delta) {
		HolidayConfig c = HolidayConfigStore.get();
		if (!c.enabled || !c.hats || mc.level == null || mc.player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		boolean firstPerson = !camera.isDetached();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity le) || !le.isAlive() || le.isInvisible() || le instanceof ArmorStand) {
				continue;
			}
			if (le instanceof Player p) {
				if (!c.hatsOnPlayers || p.isSpectator()) {
					continue;
				}
			} else if (!c.hatsOnMobs) {
				continue;
			}
			if (le == mc.player && (!c.hatOnSelf || firstPerson)) {
				continue;
			}
			if (le.distanceToSqr(mc.player) > 64 * 64) {
				continue;
			}
			Vec3 p = le.getPosition(partial);
			double top = p.y + le.getBbHeight();
			double s = Math.max(0.35, Math.min(1.0, le.getBbWidth() / 0.6)) * c.hatSize;
			hat(p.x, top, p.z, s);
		}
	}

	private static void box(double cx, double y0, double cz, double half, double h, int color) {
		Gizmos.cuboid(new AABB(cx - half, y0, cz - half, cx + half, y0 + h, cz + half), GizmoStyle.fill(color));
	}

	private static void hat(double cx, double top, double cz, double s) {
		double y = top + 0.02 * s;
		double trim = 0.30 * s, trimH = 0.09 * s;
		box(cx, y, cz, trim, trimH, WHITE);
		y += trimH;
		double[] halves = {0.24, 0.20, 0.15, 0.10};
		double tierH = 0.10 * s;
		for (int i = 0; i < halves.length; i++) {
			box(cx, y, cz, halves[i] * s, tierH, i % 2 == 0 ? RED : RED_DARK);
			y += tierH;
		}
		// tip flopping to one side, with the pom-pom
		double tx = cx + 0.12 * s;
		box(tx, y - 0.02 * s, cz, 0.07 * s, 0.08 * s, RED);
		box(tx + 0.05 * s, y - 0.10 * s, cz, 0.075 * s, 0.15 * s, WHITE);
	}
}
