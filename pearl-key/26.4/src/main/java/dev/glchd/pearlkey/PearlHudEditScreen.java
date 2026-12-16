package dev.glchd.pearlkey;

import dev.glchd.pearlkey.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

/** Drag the pearl HUD where you want it. */
public class PearlHudEditScreen extends Screen {
	private final @Nullable Screen parent;
	private boolean dragging;
	private int grabX, grabY;

	public PearlHudEditScreen(@Nullable Screen parent) {
		super(Component.literal("Move pearl HUD"));
		this.parent = parent;
	}

	private int[] rect() {
		return PearlHud.pos(font, PearlConfig.get(), width, height, "x16");
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, 0x88000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		String hint = "Drag the pearl HUD where you want it.  R = reset   Esc = done";
		g.text(font, hint, (width - font.width(hint)) / 2, height / 2 - 4, Ui.C_SUB, false);
		int[] r = rect();
		PearlHud.draw(g, font, PearlConfig.get(), r[0], r[1], "x16", 0.6f);
		int col = dragging ? Ui.C_ACCENT : 0x88FFFFFF;
		g.outline(r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2, col);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int[] r = rect();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.x() >= r[0] - 2 && event.x() < r[0] + r[2] + 2 && event.y() >= r[1] - 2 && event.y() < r[1] + r[3] + 2) {
			dragging = true;
			grabX = (int) event.x() - r[0];
			grabY = (int) event.y() - r[1];
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging) {
			int[] r = rect();
			double fx = Math.max(1, width - r[2]), fy = Math.max(1, height - r[3]);
			PearlConfig c = PearlConfig.get();
			c.hudX = Math.max(0, Math.min(1, (event.x() - grabX) / fx));
			c.hudY = Math.max(0, Math.min(1, (event.y() - grabY) / fy));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging) {
			dragging = false;
			PearlConfig.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_R) {
			PearlConfig c = PearlConfig.get();
			c.hudX = 0.5;
			c.hudY = 0.86;
			PearlConfig.save();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		PearlConfig.save();
		minecraft.gui.setScreen(parent);
	}
}
