package dev.glchd.pearlkey;

import dev.glchd.pearlkey.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Small HUD: pearl icon, pearl count and (while cooling down) a cooldown bar. */
public final class PearlHud {
	private static final ItemStack PEARL = new ItemStack(Items.ENDER_PEARL);

	private PearlHud() {
	}

	public static int width(Font font, PearlConfig c, String text) {
		return (c.hudBackground ? 8 : 2) + (c.hudShowIcon ? 18 : 0) + font.width(text) + (c.hudBackground ? 6 : 2);
	}

	public static int height(PearlConfig c) {
		return 20;
	}

	public static int[] pos(Font font, PearlConfig c, int W, int H, String text) {
		float s = (float) c.hudScale;
		int w = Math.round(width(font, c, text) * s), h = Math.round(height(c) * s);
		int x = (int) Math.round(c.hudX * Math.max(0, W - w));
		int y = (int) Math.round(c.hudY * Math.max(0, H - h));
		return new int[]{x, y, w, h};
	}

	/** Draw the HUD at x, y (screen pixels), scaled by the config scale. */
	public static void draw(GuiGraphicsExtractor g, Font font, PearlConfig c, int x, int y, String text, float cooldown) {
		float s = (float) c.hudScale;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(s, s);
		int w = width(font, c, text), h = height(c);
		if (c.hudBackground) {
			Ui.rrb(g, 0, 0, w, h, 4, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		}
		int tx = c.hudBackground ? 4 : 1;
		if (c.hudShowIcon) {
			g.item(PEARL, tx, 2);
			tx += 18;
		}
		int color = cooldown > 0f && c.hudShowCooldown ? c.hudCooldownColor : c.hudColor;
		g.text(font, text, tx, (h - 8) / 2 - (cooldown > 0f && c.hudShowCooldown ? 1 : 0), color, true);
		if (cooldown > 0f && c.hudShowCooldown) {
			int bw = font.width(text);
			g.fill(tx, h - 5, tx + bw, h - 3, 0x66000000);
			g.fill(tx, h - 5, tx + Math.round(bw * (1f - cooldown)), h - 3, c.hudCooldownColor);
		}
		pose.popMatrix();
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		PearlConfig c = PearlConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.enabled || !c.showHud || mc.player == null || mc.level == null || mc.gui.hud.isHidden()) {
			return;
		}
		int count = PearlThrower.countPearls(mc.player.getInventory());
		if (count == 0 && c.hudHideWhenEmpty) {
			return;
		}
		float cd = c.hudShowCooldown ? mc.player.getCooldowns().getCooldownPercent(PEARL, 0f) : 0f;
		String text = "x" + count;
		int[] p = pos(mc.font, c, g.guiWidth(), g.guiHeight(), text);
		draw(g, mc.font, c, p[0], p[1], text, cd);
	}
}
