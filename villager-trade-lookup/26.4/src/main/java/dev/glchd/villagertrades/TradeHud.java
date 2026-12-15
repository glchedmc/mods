package dev.glchd.villagertrades;

import dev.glchd.villagertrades.ui.HudPanel;
import dev.glchd.villagertrades.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;

public final class TradeHud {
	private TradeHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		TradeConfig cfg = TradeConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			return;
		}
		TradeCache.ensureLoaded(mc);
		AbstractVillager target = TradeMod.targetedVillager(mc, cfg.maxDistance);
		if (target == null) {
			return;
		}
		Font font = mc.font;
		List<HudPanel.Line> lines = new ArrayList<>();

		String display = target.hasCustomName() ? target.getName().getString() : professionOrType(target);
		lines.add(HudPanel.Line.title(display));

		if (target.isBaby()) {
			lines.add(HudPanel.Line.of("Baby  (doesn't trade yet)", Ui.C_SUB));
			draw(g, font, cfg, lines);
			return;
		}

		String profession = TradeMod.professionName(target);
		int level = TradeMod.levelOf(target);
		String levelName = TradeMod.levelName(level);
		if (target instanceof Villager) {
			if (!display.equals(profession)) {
				if (level > 0 && !levelName.isBlank()) {
					lines.add(HudPanel.Line.of(profession + "  ·  " + levelName, Ui.C_TEXT));
				} else {
					lines.add(HudPanel.Line.of(profession, Ui.C_TEXT));
				}
			} else if (level > 0 && !levelName.isBlank()) {
				lines.add(HudPanel.Line.of(levelName + "  (level " + level + ")", Ui.C_TEXT));
			}
		}

		if (TradeMod.isNitwit(target)) {
			lines.add(HudPanel.Line.of("Doesn't trade", Ui.C_SUB));
			draw(g, font, cfg, lines);
			return;
		}
		if (TradeMod.isUnemployed(target)) {
			lines.add(HudPanel.Line.of("No profession yet", Ui.C_SUB));
			draw(g, font, cfg, lines);
			return;
		}

		TradeCache.Entry cached = TradeCache.get(target.getUUID());
		if (cached != null) {
			TradeCache.touch(target.getUUID(), TradeMod.kindOf(target), target.hasCustomName() ? target.getName().getString() : "", profession, level, levelName);
		}

		if (!cfg.showTrades) {
			if (cached == null) {
				lines.add(HudPanel.Line.of("Open once to learn trades", Ui.C_SUB));
			} else if (cfg.showLastSeen) {
				lines.add(HudPanel.Line.of("Last seen  " + TradeCache.formatRelative(cached.lastSeen), Ui.C_SUB));
			}
			draw(g, font, cfg, lines);
			return;
		}

		if (cached == null || cached.trades == null || cached.trades.isEmpty()) {
			lines.add(HudPanel.Line.of("Open once to learn trades", 0xFF000000 | cfg.warnColor));
			draw(g, font, cfg, lines);
			return;
		}

		if (cfg.showLastSeen) {
			lines.add(HudPanel.Line.of("Last seen  " + TradeCache.formatRelative(cached.lastSeen), Ui.C_SUB));
		}

		int shown = 0;
		int hidden = 0;
		for (TradeCache.Offer offer : cached.trades) {
			if (shown >= cfg.maxTradesShown) {
				hidden++;
				continue;
			}
			String text = TradeCache.offerText(offer);
			int color = Ui.C_TEXT;
			if (offer.outOfStock || (offer.maxUses > 0 && offer.uses >= offer.maxUses)) {
				text = text + "  ·  out of stock";
				color = 0xFF000000 | cfg.stockColor;
			} else if (cfg.showUses && offer.maxUses > 0) {
				int left = Math.max(0, offer.maxUses - offer.uses);
				text = text + "  ·  " + left + "/" + offer.maxUses + " left";
				if (left <= 2) {
					color = 0xFF000000 | cfg.warnColor;
				} else {
					color = 0xFF000000 | cfg.okColor;
				}
			}
			lines.add(HudPanel.Line.of(text, color));
			shown++;
		}
		if (hidden > 0) {
			lines.add(HudPanel.Line.of("+" + hidden + " more trades", Ui.C_SUB));
		}
		draw(g, font, cfg, lines);
	}

	private static String professionOrType(AbstractVillager target) {
		if (target instanceof Villager) {
			return TradeMod.professionName(target);
		}
		return target.getType().getDescription().getString();
	}

	private static void draw(GuiGraphicsExtractor g, Font font, TradeConfig cfg, List<HudPanel.Line> lines) {
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int w = HudPanel.width(font, lines);
		int h = HudPanel.height(font, lines);
		int x = Math.clamp(sw / 2 + cfg.panelOffsetX, 2, Math.max(2, sw - w - 2));
		int y = Math.clamp(sh / 2 + cfg.panelOffsetY, 2, Math.max(2, sh - h - 2));
		HudPanel.draw(g, font, x, y, lines, 0xFF000000 | cfg.accentColor, cfg.panelOpacity);
	}
}
