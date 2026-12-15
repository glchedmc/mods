package dev.glchd.obscontrol;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.obscontrol.ObsHud.Elem;
import dev.glchd.obscontrol.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Drag the REC dot, the LIVE indicator and the toast where you want them. */
public class HudEditScreen extends Screen {
	private static final String SAMPLE = "Clipped: Death";
	private final @Nullable Screen parent;
	private @Nullable Elem dragging;
	private int grabX, grabY;
	private int mx, my;

	public HudEditScreen(@Nullable Screen parent) {
		super(Component.literal("Move OBS HUD"));
		this.parent = parent;
	}

	private int[] rect(Elem e) {
		int[] p = ObsHud.pos(font, e, width, height, SAMPLE);
		int[] s = ObsHud.size(font, e, SAMPLE);
		return new int[]{p[0], p[1], s[0], s[1]};
	}

	private @Nullable Elem at(double x, double y) {
		Elem[] order = {Elem.TOAST, Elem.STREAM, Elem.REC};
		for (Elem e : order) {
			int[] r = rect(e);
			if (x >= r[0] - 2 && x < r[0] + r[2] + 2 && y >= r[1] - 2 && y < r[1] + r[3] + 2) {
				return e;
			}
		}
		return null;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		g.fill(0, 0, width, height, 0x88000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mouseX = g.mouseX(); int mouseY = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		mx = mouseX;
		my = mouseY;
		String hint = "Drag the elements where you want them.  R = reset   Esc = done";
		g.text(font, hint, (width - font.width(hint)) / 2, height / 2 - 4, Ui.C_SUB, false);
		Elem hover = dragging != null ? dragging : at(mouseX, mouseY);
		for (Elem e : Elem.values()) {
			int[] r = rect(e);
			ObsHud.drawElem(g, font, e, r[0], r[1], 1f, SAMPLE, Ui.C_GOOD);
			int outline = e == hover ? Ui.C_ACCENT : 0x55FFFFFF;
			g.fill(r[0] - 2, r[1] - 2, r[0] + r[2] + 2, r[1] - 1, outline);
			g.fill(r[0] - 2, r[1] + r[3] + 1, r[0] + r[2] + 2, r[1] + r[3] + 2, outline);
			g.fill(r[0] - 2, r[1] - 2, r[0] - 1, r[1] + r[3] + 2, outline);
			g.fill(r[0] + r[2] + 1, r[1] - 2, r[0] + r[2] + 2, r[1] + r[3] + 2, outline);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			Elem e = at(event.x(), event.y());
			if (e != null) {
				int[] r = rect(e);
				dragging = e;
				grabX = (int) event.x() - r[0];
				grabY = (int) event.y() - r[1];
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging != null) {
			int[] s = ObsHud.size(font, dragging, SAMPLE);
			double x = event.x() - grabX;
			double y = event.y() - grabY;
			ObsConfig c = ObsConfig.get();
			double fx = Math.max(0, Math.min(1, (x + (dragging == Elem.TOAST ? s[0] / 2.0 : 0)) / width));
			double fy = Math.max(0, Math.min(1, y / height));
			switch (dragging) {
				case REC -> {
					c.recX = fx;
					c.recY = fy;
				}
				case STREAM -> {
					c.streamX = fx;
					c.streamY = fy;
				}
				default -> {
					c.toastX = fx;
					c.toastY = fy;
				}
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			ObsConfig.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_R) {
			resetPositions();
			return true;
		}
		return super.keyPressed(event);
	}

	public static void resetPositions() {
		ObsConfig c = ObsConfig.get();
		c.recX = 0.012;
		c.recY = 0.025;
		c.streamX = 0.012;
		c.streamY = 0.085;
		c.toastX = 0.5;
		c.toastY = 0.1;
		ObsConfig.save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		ObsConfig.save();
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
