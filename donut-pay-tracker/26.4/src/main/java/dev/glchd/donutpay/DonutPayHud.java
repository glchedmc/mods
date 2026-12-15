package dev.glchd.donutpay;

import dev.glchd.donutpay.ui.HudPanel;
import dev.glchd.donutpay.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** Stream overlay: auction item, countdown, and current top bidder. */
public final class DonutPayHud {
	private DonutPayHud() {
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		DonutPayConfig cfg = DonutPayConfig.get();
		if (!cfg.enabled || !cfg.hudEnabled) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() instanceof DonutPayScreen || mc.gui.screen() instanceof DonutPaySettingsScreen) {
			return;
		}
		AuctionState auction = AuctionState.get();
		auction.tick();
		AuctionState.Phase phase = auction.phase();
		if (phase == AuctionState.Phase.IDLE && auction.item().isEmpty()) {
			return;
		}

		Font font = mc.font;
		int accent = Ui.withAlpha(cfg.accentColor, 255);
		List<HudPanel.Line> lines = new ArrayList<>();
		lines.add(HudPanel.Line.title(auction.mode().label));

		ItemStack item = auction.item();
		if (!item.isEmpty()) {
			lines.add(HudPanel.Line.of(item.getHoverName().getString(), Ui.C_TEXT));
		} else {
			lines.add(HudPanel.Line.of("No item set", Ui.C_SUB));
		}

		String timer = Money.formatTime(auction.remainingSeconds());
		int timerColor = switch (phase) {
			case RUNNING -> auction.remainingSeconds() <= 10 ? Ui.C_BAD : Ui.C_GOOD;
			case PAUSED -> Ui.C_WARN;
			case ENDED -> Ui.C_BAD;
			case IDLE -> Ui.C_SUB;
		};
		String phaseLabel = switch (phase) {
			case RUNNING -> timer;
			case PAUSED -> "Paused  " + timer;
			case ENDED -> "Ended";
			case IDLE -> "Ready  " + timer;
		};
		lines.add(HudPanel.Line.of(phaseLabel, timerColor));

		if (phase == AuctionState.Phase.ENDED) {
			AuctionState.Bidder win = auction.winner();
			if (win == null) {
				lines.add(HudPanel.Line.of("No bids", Ui.C_SUB));
			} else {
				lines.add(HudPanel.Line.of("Winner  " + win.player() + "  " + Money.format(win.total()), Ui.C_WARN));
			}
		} else {
			AuctionState.Bidder top = auction.overallLeader();
			AuctionState.Bidder hot = auction.windowLeader();
			if (top != null) {
				lines.add(HudPanel.Line.of("Highest  " + top.player() + "  " + Money.format(top.total()), Ui.C_TEXT));
			} else {
				lines.add(HudPanel.Line.of("Waiting for bids", Ui.C_SUB));
			}
			if (hot != null) {
				lines.add(HudPanel.Line.of("Last " + DonutPayConfig.get().bidWindowSec + "s  " + hot.player() + "  " + Money.format(hot.total()), accent));
			}
		}

		int x = cfg.hudX;
		int y = cfg.hudY;
		int textX = x;
		int iconPad = 0;
		if (!item.isEmpty()) {
			iconPad = 22;
		}
		// Draw the panel first so we know width, then the item on the left
		int w = HudPanel.width(font, lines) + iconPad;
		int h = Math.max(HudPanel.height(font, lines), iconPad + 8);
		int bg = Ui.alpha(Ui.C_PANEL, cfg.hudOpacity);
		int border = Ui.alpha(Ui.C_PANEL_BORDER, cfg.hudOpacity);
		Ui.rrb(g, x, y, w, h, 4, bg, border);
		Ui.rr(g, x + 3, y + 4, 2, h - 8, 1, accent);
		int tx = x + 9 + iconPad;
		int ty = y + 4;
		if (!item.isEmpty()) {
			g.item(item, x + 8, y + 6);
		}
		for (HudPanel.Line l : lines) {
			g.text(font, l.text(), tx, ty, l.color(), false);
			if (l.title()) {
				g.fill(tx, ty + 10, x + w - 4, ty + 11, Ui.alpha(0xFF2E2E3E, cfg.hudOpacity));
				ty += 13;
			} else {
				ty += 10;
			}
		}
	}
}
