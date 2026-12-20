package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Invisible, non-pausing screen used only to free the mouse and capture typing while the phone is held. The phone itself is drawn
 * by the HUD. While you are not typing, the movement keys keep working.
 */
public class HeldScreen extends Screen {
	private final boolean typing;

	public HeldScreen(boolean typing) {
		super(Component.literal("Phone"));
		this.typing = typing;
	}

	@Override
	protected void init() {
		if (typing) {
			Held.screen().focusInput();
		} else {
			// keys that are already held (W while you press Alt) keep working
			Held.movementSync();
		}
	}

	private static void setMove(KeyEvent event, boolean down) {
		var o = net.minecraft.client.Minecraft.getInstance().options;
		for (var m : new net.minecraft.client.KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) {
			if (m.matches(event)) {
				m.setDown(down);
			}
		}
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		setMove(event, false);
		if (!typing && PhoneClient.CURSOR.matches(event) && !Held.screen().isTyping()) {
			Held.leaveFocus();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
	}

	@Override
	public void tick() {
		PhoneScreen s = Held.screen();
		if (!Held.up) {
			Held.leaveFocus();
			return;
		}
	}

	private MouseButtonEvent local(MouseButtonEvent e) {
		double[] l = Held.toLocal(e.x(), e.y());
		return l == null ? null : new MouseButtonEvent(l[0], l[1], e.buttonInfo());
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		MouseButtonEvent l = local(event);
		return l != null && Held.screen().mouseClicked(l, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		MouseButtonEvent l = local(event);
		return l != null && Held.screen().mouseReleased(l);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		MouseButtonEvent l = local(event);
		return l != null && Held.screen().mouseDragged(l, dx / 1.0, dy / 1.0);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		double[] l = Held.toLocal(mx, my);
		return l != null && Held.screen().mouseScrolled(l[0], l[1], sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		PhoneScreen s = Held.screen();
		int key = event.key();
		if (!s.isTyping()) {
			setMove(event, true);
		}
		if (!s.isTyping() && PhoneClient.OPEN.matches(event)) {
			Held.lower();
			return true;
		}
		if (key == InputConstants.KEY_ESCAPE) {
			Held.leaveFocus();
			return true;
		}
		if (!s.isTyping() && PhoneClient.INTERACT.matches(event) && s.hasSel()) {
			s.activateSel();
			return true;
		}
		if (!s.isTyping()) {
			if (PhoneClient.NAV_UP.matches(event)) {
				s.navigate(0, -1);
				return true;
			} else if (PhoneClient.NAV_DOWN.matches(event)) {
				s.navigate(0, 1);
				return true;
			} else if (PhoneClient.NAV_LEFT.matches(event)) {
				s.navigate(-1, 0);
				return true;
			} else if (PhoneClient.NAV_RIGHT.matches(event)) {
				s.navigate(1, 0);
				return true;
			}
		}
		return s.keyPressed(event);
	}

	@Override
	public boolean capturesInput() {
		return Held.screen().isTyping();
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return Held.screen().charTyped(event);
	}
}
