package dev.glchd.steedscope;

import dev.glchd.steedscope.ui.HudPanel;
import dev.glchd.steedscope.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;

public final class SteedScopeHud {
	private SteedScopeHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SteedScopeConfig cfg = SteedScopeConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || !cfg.showHud || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		AbstractHorse horse = SteedStats.findFocus(mc, cfg);
		if (horse == null) {
			return;
		}

		Font font = mc.font;
		List<HudPanel.Line> lines = buildLines(horse, cfg);
		if (lines.isEmpty()) {
			return;
		}

		float scale = cfg.scale;
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int pw = Math.max(1, Math.round(w * scale));
		int ph = Math.max(1, Math.round(h * scale));
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int margin = 6;
		int x;
		int y;
		switch (cfg.corner) {
			case TOP_RIGHT -> {
				x = sw - pw - margin;
				y = margin;
			}
			case BOTTOM_LEFT -> {
				x = margin;
				y = sh - ph - margin;
			}
			case BOTTOM_RIGHT -> {
				x = sw - pw - margin;
				y = sh - ph - margin;
			}
			default -> {
				x = margin;
				y = margin;
			}
		}
		x = Math.clamp(x, 2, Math.max(2, sw - pw - 2));
		y = Math.clamp(y, 2, Math.max(2, sh - ph - 2));

		g.pose().pushMatrix();
		g.pose().translate((float) x, (float) y);
		g.pose().scale(scale, scale);
		HudPanel.draw(g, font, 0, 0, lines, 0xFF000000 | cfg.accentColor, 0.92f);
		g.pose().popMatrix();
	}

	private static List<HudPanel.Line> buildLines(AbstractHorse horse, SteedScopeConfig cfg) {
		List<HudPanel.Line> lines = new ArrayList<>();
		String title = SteedStats.typeName(horse);
		if (horse.isBaby()) {
			title += "  ·  Baby";
		}
		lines.add(HudPanel.Line.title(title));

		SteedStats.Range range = SteedStats.rangeFor(horse);
		boolean bps = cfg.unitsBlocksPerSec;

		if (SteedStats.hasSpeed(horse)) {
			double speed = SteedStats.movementSpeed(horse);
			double q = SteedStats.quality(speed, range.speedMin, range.speedMax, range.speedVaries);
			int color = range.speedVaries ? SteedStats.qualityColor(q) : Ui.C_TEXT;
			String value = bps ? String.format(Locale.ROOT, "%.2f b/s", SteedStats.blocksPerSec(speed))
				: String.format(Locale.ROOT, "%.4f", speed);
			String extra = range.speedVaries ? "  " + SteedStats.stars(q) : "";
			lines.add(HudPanel.Line.of("Speed  " + value + extra, color));
		} else {
			lines.add(HudPanel.Line.of("Speed  ?", Ui.C_SUB));
		}

		if (SteedStats.hasJump(horse)) {
			double jump = SteedStats.jumpStrength(horse);
			double height = SteedStats.jumpHeight(horse);
			double q = SteedStats.quality(jump, range.jumpMin, range.jumpMax, range.jumpVaries);
			int color = range.jumpVaries ? SteedStats.qualityColor(q) : Ui.C_TEXT;
			String value = bps
				? String.format(Locale.ROOT, "%.2f blocks", height)
				: String.format(Locale.ROOT, "%.4f  (%.2f blk)", jump, height);
			String extra = range.jumpVaries ? "  " + SteedStats.stars(q) : "";
			lines.add(HudPanel.Line.of("Jump  " + value + extra, color));
		} else {
			lines.add(HudPanel.Line.of("Jump  ?", Ui.C_SUB));
		}

		float health = horse.getHealth();
		float max = SteedStats.hasMaxHealth(horse) ? horse.getMaxHealth() : 0.0F;
		if (max > 0.0F) {
			double q = SteedStats.quality(max, range.healthMin, range.healthMax, range.healthVaries);
			int color = range.healthVaries ? SteedStats.qualityColor(q) : Ui.C_TEXT;
			String text = String.format(Locale.ROOT, "Health  %.1f / %.1f hearts", health / 2.0F, max / 2.0F);
			if (range.healthVaries) {
				text += "  " + SteedStats.stars(q);
			}
			lines.add(HudPanel.Line.of(text, color));
		} else {
			lines.add(HudPanel.Line.of(String.format(Locale.ROOT, "Health  %.1f hearts  /  ?", health / 2.0F), Ui.C_SUB));
		}

		lines.add(HudPanel.Line.of("Owner  " + SteedStats.ownerText(horse), Ui.C_TEXT));

		if (horse instanceof Llama llama) {
			int strength = llama.getStrength();
			int slots = Math.max(0, strength) * 3;
			String chest = llama instanceof AbstractChestedHorse chested && chested.hasChest() ? "  ·  Chested" : "";
			lines.add(HudPanel.Line.of("Strength  " + strength + "  ·  " + slots + " slots" + chest, Ui.C_TEXT));
		} else if (horse instanceof AbstractChestedHorse chested && chested.hasChest()) {
			lines.add(HudPanel.Line.of("Chest  Equipped", Ui.C_TEXT));
		}

		List<String> status = new ArrayList<>();
		status.add(horse.isBaby() ? "Baby" : "Adult");
		if (horse.isSaddled()) {
			status.add("Saddled");
		}
		lines.add(HudPanel.Line.of(String.join("  ·  ", status), Ui.C_SUB));

		double overall = SteedStats.overallQuality(horse);
		if (!Double.isNaN(overall)) {
			int pct = (int) Math.round(overall * 100.0);
			lines.add(HudPanel.Line.of("Rating  " + SteedStats.stars(overall) + "  " + pct + "%", SteedStats.qualityColor(overall)));
		}

		return lines;
	}
}
