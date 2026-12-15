package dev.glchd.fullchunkrender;

import dev.glchd.fullchunkrender.ui.HudPanel;
import dev.glchd.fullchunkrender.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small status card: sections built vs waiting in render distance. */
public final class StatusHud {
	private StatusHud() {
	}

	public static long rendered;

	public static List<HudPanel.Line> lines(Minecraft mc) {
		List<HudPanel.Line> out = new ArrayList<>();
		out.add(HudPanel.Line.title("Full Chunk Render"));
		int t = Stats.total, b = Stats.built;
		out.add(HudPanel.Line.of("Built " + b + " / " + t + " sections (" + Stats.pct(b, t) + ")", b >= t ? Ui.C_GOOD : Ui.C_WARN));
		out.add(HudPanel.Line.of("Below Y 0: " + Stats.deepBuilt + " / " + Stats.deepTotal + " (" + Stats.pct(Stats.deepBuilt, Stats.deepTotal) + ")",
			Stats.deepBuilt >= Stats.deepTotal ? Ui.C_GOOD : Ui.C_WARN));
		out.add(HudPanel.Line.of("Pending " + Stats.pendingCount() + "  ·  chunks " + Stats.chunks + (Stats.edgeChunks + Stats.missingChunks > 0
			? " (+" + (Stats.edgeChunks + Stats.missingChunks) + " loading)" : ""), Ui.C_SUB));
		if (Preload.running && Preload.active(mc)) {
			out.add(HudPanel.Line.of("Pre-load " + Preload.ready + " / " + Preload.total + " chunks (r " + Preload.radius + ")", Preload.ready >= Preload.total ? Ui.C_GOOD : Ui.C_WARN));
		}
		return out;
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		FcrConfig c = FcrConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.status || mc.gui.hud.isHidden() || mc.level == null) {
			return;
		}
		rendered++;
		float s = c.statusScale / 100f;
		g.pose().pushMatrix();
		g.pose().translate(c.statusX, c.statusY);
		g.pose().scale(s, s);
		HudPanel.draw(g, mc.font, 0, 0, lines(mc), Ui.C_ACCENT, 0.85f);
		g.pose().popMatrix();
	}
}
