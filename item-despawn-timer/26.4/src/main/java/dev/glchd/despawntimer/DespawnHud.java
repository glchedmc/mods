package dev.glchd.despawntimer;

import dev.glchd.despawntimer.ui.Ui;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/** World-space countdown labels above dropped items. */
public final class DespawnHud {
	private static final double NEAR = 0.05;
	private static final Set<String> VALUABLE = Set.of(
		"minecraft:diamond", "minecraft:diamond_block", "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore",
		"minecraft:emerald", "minecraft:emerald_block", "minecraft:netherite_ingot", "minecraft:netherite_scrap",
		"minecraft:netherite_block", "minecraft:ancient_debris", "minecraft:nether_star", "minecraft:beacon",
		"minecraft:elytra", "minecraft:totem_of_undying", "minecraft:enchanted_golden_apple", "minecraft:golden_apple",
		"minecraft:shulker_box", "minecraft:netherite_sword", "minecraft:netherite_pickaxe", "minecraft:netherite_axe",
		"minecraft:netherite_shovel", "minecraft:netherite_hoe", "minecraft:netherite_helmet", "minecraft:netherite_chestplate",
		"minecraft:netherite_leggings", "minecraft:netherite_boots", "minecraft:trident", "minecraft:mace",
		"minecraft:heavy_core", "minecraft:enchanted_book", "minecraft:dragon_egg", "minecraft:dragon_head",
		"minecraft:wither_skeleton_skull", "minecraft:heart_of_the_sea", "minecraft:conduit"
	);

	private DespawnHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		DespawnConfig cfg = DespawnConfig.get();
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
		g.pose().pushMatrix();
		g.pose().scale((float) (1.0 / s), (float) (1.0 / s));
		try {
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof ItemEntity item) || !item.isAlive()) {
					continue;
				}
				double x = Mth.lerp(pt, item.xOld, item.getX());
				double y = Mth.lerp(pt, item.yOld, item.getY());
				double z = Mth.lerp(pt, item.zOld, item.getZ());
				if (cam.position().distanceToSqr(x, y, z) > range * range) {
					continue;
				}
				ItemStack stack = item.getItem();
				if (stack.isEmpty() || (cfg.valuableOnly && !isValuable(stack, cfg))) {
					continue;
				}
				int age = item.getAge();
				String timer = formatTimer(age, cfg.lifetimeTicks);
				int color = 0xFF000000 | timerColor(age, cfg);
				String label = cfg.showName ? stack.getHoverName().getString() + "  " + timer : timer;
				if (stack.getCount() > 1 && cfg.showName) {
					label = stack.getCount() + "× " + label;
				}
				double[] camP = toCam(cam, new Vec3(x, y + item.getBbHeight() + 0.35, z));
				if (camP[2] < NEAR) {
					continue;
				}
				double[] scr = toScreen(camP, tanX, tanY, w, h);
				if (scr[0] < -200 || scr[0] > w + 200 || scr[1] < -80 || scr[1] > h + 80) {
					continue;
				}
				int tw = font.width(label);
				int tx = (int) Math.round(scr[0] - tw / 2.0);
				int ty = (int) Math.round(scr[1] - 9);
				int pad = 3;
				int bg = Ui.alpha(Ui.C_PANEL, cfg.panelOpacity);
				int border = Ui.alpha(Ui.C_PANEL_BORDER, cfg.panelOpacity);
				Ui.rrb(g, tx - pad, ty - 2, tw + pad * 2, 12, 3, bg, border);
				g.text(font, label, tx, ty, color, false);
			}
		} finally {
			g.pose().popMatrix();
		}
	}

	static boolean isValuable(ItemStack stack, DespawnConfig cfg) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.hasFoil()) {
			return true;
		}
		Rarity rarity = stack.getRarity();
		if (rarity == Rarity.RARE || rarity == Rarity.EPIC || rarity == Rarity.UNCOMMON) {
			return true;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		if (VALUABLE.contains(id) || id.contains("shulker_box") || id.contains("netherite") || id.endsWith("_head") || id.endsWith("_skull")) {
			return true;
		}
		return cfg.filterIds.contains(id);
	}

	static String formatTimer(int age, int lifetime) {
		if (age < 0) {
			return "∞";
		}
		int left = Math.max(0, lifetime - age);
		int sec = left / 20;
		int m = sec / 60;
		int s = sec % 60;
		return String.format(Locale.ROOT, "%d:%02d", m, s);
	}

	static int timerColor(int age, DespawnConfig cfg) {
		if (age < 0) {
			return cfg.safeColor;
		}
		int left = Math.max(0, cfg.lifetimeTicks - age);
		float t = 1.0F - Math.clamp(left / (float) cfg.lifetimeTicks, 0.0F, 1.0F);
		if (t < 0.5F) {
			return lerp(cfg.safeColor, cfg.warnColor, t * 2.0F);
		}
		return lerp(cfg.warnColor, cfg.urgentColor, (t - 0.5F) * 2.0F);
	}

	private static int lerp(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		int r = (int) (ar + (br - ar) * t);
		int g = (int) (ag + (bg - ag) * t);
		int bl = (int) (ab + (bb - ab) * t);
		return (r << 16) | (g << 8) | bl;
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
}
