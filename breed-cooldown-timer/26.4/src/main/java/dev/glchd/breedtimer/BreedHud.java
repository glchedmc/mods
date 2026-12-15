package dev.glchd.breedtimer;

import dev.glchd.breedtimer.ui.Ui;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** World-space labels over nearby breedable animals. */
public final class BreedHud {
	private static final double NEAR = 0.05;

	private BreedHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		try {
			renderInner(g);
		} catch (Exception e) {
			BreedMod.LOGGER.debug("HUD render failed: {}", e.toString());
		}
	}

	private static void renderInner(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		BreedConfig cfg = BreedConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		float pt = delta.getGameTimeDeltaPartialTick(false);
		Camera cam = mc.gameRenderer.mainCamera();
		double s = mc.getWindow().getGuiScale();
		double w = g.guiWidth() * s;
		double h = g.guiHeight() * s;
		double tanY = Math.tan(Math.toRadians(cam.getFov()) / 2.0);
		double tanX = tanY * w / h;
		Font font = mc.font;
		double range = cfg.radius;
		Entity lookedAt = lookedAtEntity(mc);
		String world = BreedTracker.worldKey(mc);
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		try {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (!isTrackable(entity) || !entity.isAlive()) {
					continue;
				}
				if (cfg.mode == BreedConfig.Mode.LOOKING && entity != lookedAt) {
					continue;
				}
				double x = Mth.lerp(pt, entity.xOld, entity.getX());
				double y = Mth.lerp(pt, entity.yOld, entity.getY());
				double z = Mth.lerp(pt, entity.zOld, entity.getZ());
				if (cam.position().distanceToSqr(x, y, z) > range * range) {
					continue;
				}
				BreedTracker.Entry entry = BreedTracker.get(entity.getUUID(), world);
				Label label = labelFor(entity, entry, cfg);
				if (label == null) {
					continue;
				}
				double[] camP = toCam(cam, new Vec3(x, y + entity.getBbHeight() + 0.35, z));
				if (camP[2] < NEAR) {
					continue;
				}
				double[] scr = toScreen(camP, tanX, tanY, w, h);
				if (scr[0] < -200 || scr[0] > w + 200 || scr[1] < -80 || scr[1] > h + 80) {
					continue;
				}
				int tw = font.width(label.text);
				int pad = 3;
				float scale = cfg.labelScale;
				g.pose().pushMatrix();
				g.pose().translate((float) scr[0], (float) scr[1]);
				g.pose().scale(scale, scale);
				int tx = -tw / 2;
				int ty = -9;
				int boxX = tx - pad;
				int boxY = ty - 2;
				int boxW = tw + pad * 2;
				int boxH = 12;
				if (cfg.showBackground || cfg.showOutline) {
					int bg = Ui.alpha(Ui.C_PANEL, cfg.labelOpacity);
					int border = Ui.alpha(Ui.C_PANEL_BORDER, cfg.labelOpacity);
					if (cfg.showBackground && cfg.showOutline) {
						Ui.rrb(g, boxX, boxY, boxW, boxH, 3, bg, border);
					} else if (cfg.showBackground) {
						Ui.rr(g, boxX, boxY, boxW, boxH, 3, bg);
					} else {
						Ui.outline(g, boxX, boxY, boxW, boxH, 3, border);
					}
				}
				g.text(font, label.text, tx, ty, 0xFF000000 | label.color, false);
				g.pose().popMatrix();
			}
		} finally {
			g.pose().popMatrix();
		}
	}

	private static boolean isTrackable(Entity entity) {
		return entity instanceof Animal || entity instanceof Tadpole;
	}

	private static @Nullable Entity lookedAtEntity(Minecraft mc) {
		HitResult hit = mc.hitResult;
		if (hit instanceof EntityHitResult er && isTrackable(er.getEntity())) {
			return er.getEntity();
		}
		if (isTrackable(mc.crosshairPickEntity)) {
			return mc.crosshairPickEntity;
		}
		return null;
	}

	private static @Nullable Label labelFor(Entity entity, BreedTracker.@Nullable Entry entry, BreedConfig cfg) {
		boolean baby = entity instanceof Tadpole || (entity instanceof Animal animal && animal.isBaby());
		boolean locked = false;
		try {
			if (entity instanceof Animal animal) {
				locked = animal.isAgeLocked();
			} else if (entity instanceof Tadpole tadpole) {
				locked = tadpole.isAgeLocked();
			}
		} catch (Exception ignored) {
		}

		if (locked) {
			return new Label("Growth locked", cfg.lockedColor);
		}

		if (entry == null) {
			if (baby) {
				return cfg.showUnknown ? new Label("Baby · unknown", cfg.unknownColor) : null;
			}
			return cfg.showUnknown ? new Label("Unknown", cfg.unknownColor) : null;
		}

		return switch (entry.status) {
			case GROWTH_LOCKED -> new Label("Growth locked", cfg.lockedColor);
			case GROWING -> {
				String text = "grows up in " + formatTimer(entry.remainingTicks);
				if (entry.estimated) {
					text += " ~";
				}
				yield new Label(text, cfg.babyColor);
			}
			case COOLDOWN -> {
				String text = "can breed in " + formatTimer(entry.remainingTicks);
				if (entry.estimated) {
					text += " ~";
				}
				yield new Label(text, cfg.cooldownColor);
			}
			case IN_LOVE -> cfg.showInLove ? new Label("In love", cfg.loveColor) : null;
			case READY -> cfg.showReady ? new Label("Ready", cfg.readyColor) : null;
			case UNKNOWN -> {
				if (!cfg.showUnknown) {
					yield null;
				}
				if (baby || entry.kind == BreedTracker.Kind.BABY || entry.kind == BreedTracker.Kind.TADPOLE) {
					yield new Label("Baby · unknown", cfg.unknownColor);
				}
				yield new Label("Unknown", cfg.unknownColor);
			}
		};
	}

	static String formatTimer(int ticks) {
		int sec = Math.max(0, ticks) / 20;
		int m = sec / 60;
		int s = sec % 60;
		return String.format(Locale.ROOT, "%d:%02d", m, s);
	}

	private static double[] toCam(Camera cam, Vec3 p) {
		Vec3 cp = cam.position();
		double vx = p.x - cp.x, vy = p.y - cp.y, vz = p.z - cp.z;
		Vector3fc f = cam.forwardVector();
		Vector3fc u = cam.upVector();
		Vector3fc l = cam.leftVector();
		return new double[] {vx * l.x() + vy * l.y() + vz * l.z(), vx * u.x() + vy * u.y() + vz * u.z(), vx * f.x() + vy * f.y() + vz * f.z()};
	}

	private static double[] toScreen(double[] c, double tanX, double tanY, double w, double h) {
		double nx = -c[0] / c[2] / tanX;
		double ny = c[1] / c[2] / tanY;
		return new double[] {(nx * 0.5 + 0.5) * w, (0.5 - ny * 0.5) * h};
	}

	private record Label(String text, int color) {
	}
}
