package dev.glchd.combatclock;

import dev.glchd.combatclock.ui.Ui;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;

public final class ClockHud {
	private ClockHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		ClockConfig cfg = ClockConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		LocalPlayer player = mc.player;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float scale = player.getAttackStrengthScale(partial);
		float delay = player.getCurrentItemAttackStrengthDelay();
		float secondsLeft = scale >= 1.0F ? 0.0F : (1.0F - scale) * delay / 20.0F;

		int accent = scale >= 1.0F
			? Ui.withAlpha(cfg.readyColor, 255)
			: Ui.mix(Ui.withAlpha(cfg.chargeColor, 255), Ui.withAlpha(cfg.readyColor, 255), scale);
		accent = Ui.alpha(accent, cfg.opacity);
		int track = Ui.alpha(Ui.withAlpha(cfg.trackColor, 255), cfg.opacity);
		int text = Ui.alpha(Ui.withAlpha(cfg.textColor, 255), Math.min(1f, cfg.opacity + 0.05f));

		int[] pos = anchor(g, cfg);
		int cx = pos[0];
		int cy = pos[1];
		int size = cfg.size;

		switch (cfg.style) {
			case RING -> drawRing(g, cx, cy, size, Math.max(2, size / 6), scale, accent, track);
			case BAR -> drawBar(g, cx, cy, size, scale, accent, track);
			case NUMBER -> {
				// Number-only style draws in the text block below.
			}
		}

		Font font = mc.font;
		int y = textTop(cfg, cy, size);
		if (cfg.style == ClockConfig.Style.NUMBER) {
			String num = cfg.showPercent
				? String.format(Locale.ROOT, "%d%%", Math.round(scale * 100))
				: (scale >= 1.0F ? "READY" : String.format(Locale.ROOT, "%.2f", secondsLeft));
			int color = scale >= 1.0F ? accent : text;
			g.centeredText(font, num, cx, cy - 4, color);
			y = cy + 8;
		} else if (cfg.showPercent) {
			String pct = String.format(Locale.ROOT, "%d%%", Math.round(scale * 100));
			g.centeredText(font, pct, cx, y, scale >= 1.0F ? accent : text);
			y += 10;
		}

		if (cfg.showSeconds && scale < 1.0F && cfg.style != ClockConfig.Style.NUMBER) {
			g.centeredText(font, String.format(Locale.ROOT, "%.2fs", secondsLeft), cx, y, text);
			y += 10;
		}

		int flash = ClockMod.readyFlashTicks();
		if (cfg.showReadyText && flash > 0 && scale >= 1.0F) {
			float pulse = 0.65f + 0.35f * (flash / 12.0F);
			int flashColor = Ui.alpha(Ui.withAlpha(cfg.readyColor, 255), pulse);
			g.centeredText(font, "READY", cx, y, flashColor);
			y += 10;
		}

		if (cfg.showWeaponStats) {
			double speed = player.getAttributeValue(Attributes.ATTACK_SPEED);
			double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
			double crit = damage * 1.5;
			g.centeredText(font, String.format(Locale.ROOT, "%.2f APS   %.1f DMG", speed, damage), cx, y, text);
			y += 10;
			g.centeredText(font, String.format(Locale.ROOT, "crit  %.1f", crit), cx, y, Ui.alpha(Ui.withAlpha(cfg.critColor, 255), cfg.opacity));
			y += 10;
		}

		boolean critReady = cfg.critHint && isCritReady(player) && scale > 0.9F;
		if (critReady) {
			g.centeredText(font, "CRIT READY", cx, y, Ui.alpha(Ui.withAlpha(cfg.critColor, 255), cfg.opacity));
			y += 10;
		}

		if (cfg.shieldHint && canDisableShield(player)) {
			int color = Ui.alpha(Ui.withAlpha(cfg.shieldColor, 255), cfg.opacity);
			String label = scale > 0.9F ? "DISABLES SHIELD" : "AXE  (shields)";
			g.centeredText(font, label, cx, y, color);
		}
	}

	private static int textTop(ClockConfig cfg, int cy, int size) {
		return switch (cfg.style) {
			case RING -> cy + size + 4;
			case BAR -> cy + Math.max(5, size / 3) + 4;
			case NUMBER -> cy + 8;
		};
	}

	private static int[] anchor(GuiGraphicsExtractor g, ClockConfig cfg) {
		int cx = g.guiWidth() / 2 + cfg.offsetX;
		int cy = g.guiHeight() / 2 + cfg.offsetY;
		int gap = Math.max(14, cfg.size + 2);
		switch (cfg.position) {
			case BELOW -> cy += gap;
			case ABOVE -> cy -= gap;
			case LEFT -> cx -= gap + 8;
			case RIGHT -> cx += gap + 8;
			case CUSTOM -> {
				// offsets only
			}
		}
		return new int[] {cx, cy};
	}

	private static void drawBar(GuiGraphicsExtractor g, int cx, int cy, int size, float scale, int fill, int track) {
		int w = Math.max(40, size * 4);
		int h = Math.max(3, size / 4);
		int x = cx - w / 2;
		int y = cy - h / 2;
		Ui.rr(g, x - 1, y - 1, w + 2, h + 2, 2, track);
		int fw = Math.max(0, Math.round(w * Math.clamp(scale, 0.0F, 1.0F)));
		if (fw > 0) {
			Ui.rr(g, x, y, fw, h, 2, fill);
		}
	}

	private static void drawRing(GuiGraphicsExtractor g, int cx, int cy, int radius, int thickness, float scale, int fill, int track) {
		int outer = radius;
		int inner = Math.max(1, radius - thickness);
		int outerSq = outer * outer;
		int innerSq = inner * inner;
		float progress = Math.clamp(scale, 0.0F, 1.0F);
		for (int dy = -outer; dy <= outer; dy++) {
			for (int dx = -outer; dx <= outer; dx++) {
				int d2 = dx * dx + dy * dy;
				if (d2 > outerSq || d2 < innerSq) {
					continue;
				}
				// 0 at the top, clockwise
				double ang = Math.atan2(dx, -dy);
				if (ang < 0) {
					ang += Math.PI * 2;
				}
				double p = ang / (Math.PI * 2);
				int col = p <= progress ? fill : track;
				g.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, col);
			}
		}
	}

	/** Same conditions as Player.canCriticalAttack, minus the living-target check. */
	private static boolean isCritReady(LocalPlayer player) {
		return player.fallDistance > 0.0
			&& !player.onGround()
			&& !player.onClimbable()
			&& !player.isInWater()
			&& !player.isMobilityRestricted()
			&& !player.isPassenger()
			&& !player.isSprinting();
	}

	private static boolean canDisableShield(LocalPlayer player) {
		ItemStack weapon = player.getWeaponItem();
		if (weapon.isEmpty()) {
			return false;
		}
		Weapon data = weapon.get(DataComponents.WEAPON);
		if (data != null && data.disableBlockingForSeconds() > 0.0F) {
			return true;
		}
		return weapon.is(ItemTags.AXES);
	}
}
