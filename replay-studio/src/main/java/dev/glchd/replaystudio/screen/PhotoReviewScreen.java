package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.capture.PhotoCapture;
import dev.glchd.replaystudio.core.Pov;
import dev.glchd.replaystudio.core.SaturnMeta;
import dev.glchd.replaystudio.pov.PovCamera;
import dev.glchd.replaystudio.saturn.SaturnBridge;
import dev.glchd.replaystudio.ui.Ui;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Quick photo review: preview, caption, category chips, tags, POV retake, Save or Save & Send to Saturn. */
public class PhotoReviewScreen extends Panel {
	private static final String[] TAGS = {"Shorts", "Clutch", "SMP", "Funny", "Build"};
	private final BufferedImage photo;
	private Ver.Img preview = Ver.NONE;
	private String caption = "";
	private String category;
	private final List<String> tags = new ArrayList<>();
	private boolean typing = true;
	private String status = "";

	public PhotoReviewScreen(@Nullable Screen parent, BufferedImage photo) {
		super("Photo", parent);
		this.photo = photo;
		this.category = SaturnMeta.category(Config.get().photoCategory);
	}

	@Override
	protected void init() {
		if (preview.id() != null) return;
		try {
			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			ImageIO.write(photo, "png", bos);
			preview = Ver.upload(NativeImage.read(new ByteArrayInputStream(bos.toByteArray())));
		} catch (Exception ignored) {
		}
	}

	@Override
	public void removed() {
		if (preview.id() != null) Ver.release(preview);
		preview = Ver.NONE;
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xD0060609);
		int pw = Math.min(width - 16, 560), ph = Math.min(height - 12, 330);
		int px = (width - pw) / 2, py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		// header
		g.text(font, Component.literal("Photo").withStyle(ChatFormatting.BOLD), px + 12, py + 9, Ui.C_TEXT, false);
		String sub = photo.getWidth() + "x" + photo.getHeight() + "  " + (photo.getHeight() > photo.getWidth() ? "9:16" : "16:9") + "  POV: " + Pov.LABELS[PovCamera.preset()];
		label(g, clipText(sub, pw - 84), px + 52, py + 9, Ui.C_SUB);
		button(g, px + pw - 22, py + 6, 14, 14, "x", false, true, this::onClose, "Discard photo (Esc)");

		int sideW = Math.max(150, Math.min(200, pw * 2 / 5));
		int ix = px + 10, iy = py + 26, iw = pw - sideW - 26, ih = ph - 36;
		Ui.rrb(g, ix, iy, iw, ih, 5, 0xFF050508, Ui.C_CARD_BORDER);
		if (preview.id() != null) {
			double a = photo.getWidth() / (double) photo.getHeight();
			int dw = iw - 6, dh = (int) (dw / a);
			if (dh > ih - 6) {
				dh = ih - 6;
				dw = (int) (dh * a);
			}
			Ver.draw(g, preview, ix + (iw - dw) / 2, iy + (ih - dh) / 2, dw, dh);
		}

		int sx = px + pw - sideW - 8, w = sideW;
		int sideView = ih;
		sideScroll = Math.max(0, Math.min(sideScroll, Math.max(0, sideContent - sideView)));
		g.enableScissor(sx - 2, iy - 1, px + pw - 1, iy + ih + 1);
		clip(sx - 2, iy - 1, px + pw - 1, iy + ih + 1);
		int y = iy - sideScroll;
		int sideStart = y;
		header(g, sx, y, w, "Caption");
		y += 13;
		Ui.rrb(g, sx, y, w, 16, 5, 0xFF10131C, typing ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
		String shown = caption.isEmpty() && !typing ? "Add a caption..." : caption + (typing && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
		label(g, clipText(shown, w - 8), sx + 4, y + 4, caption.isEmpty() && !typing ? Ui.C_SUB : Ui.C_TEXT);
		Hit ch = hit(sx, y, w, 16);
		if (ch != null) ch.left = () -> typing = true;
		y += 22;
		header(g, sx, y, w, "Category");
		y += 13;
		int cols = 3, bw = (w - (cols - 1) * 3) / cols;
		for (int i = 0; i < SaturnMeta.CATEGORIES.length; i++) {
			String c = SaturnMeta.CATEGORIES[i];
			String lab = Character.toUpperCase(c.charAt(0)) + c.substring(1);
			button(g, sx + (i % cols) * (bw + 3), y + (i / cols) * 17, bw, 15, lab, category.equals(c), true, () -> {
				category = c;
				Config.get().photoCategory = c;
			}, null);
		}
		y += 36;
		header(g, sx, y, w, "Tags");
		y += 13;
		int tw = (w - 4 * 3) / 5;
		for (int i = 0; i < TAGS.length; i++) {
			String t = TAGS[i];
			button(g, sx + i * (tw + 3), y, tw, 15, t, tags.contains(t.toLowerCase()), true, () -> {
				String k = t.toLowerCase();
				if (!tags.remove(k)) tags.add(k);
			}, null);
		}
		y += 21;
		header(g, sx, y, w, "Custom POV");
		y += 13;
		int pcols = w >= 186 ? 2 : 1;
		int pbw = (w - (pcols - 1) * 3) / pcols;
		for (int i = 0; i < Pov.LABELS.length; i++) {
			final int pi = i;
			button(g, sx + (i % pcols) * (pbw + 3), y + (i / pcols) * 16, pbw, 14, Pov.LABELS[i], PovCamera.preset() == i, true, () -> PovCamera.set(pi),
				"Use this POV for the retake");
		}
		y += ((Pov.LABELS.length + pcols - 1) / pcols) * 16 + 3;
		int hw = (w - 3) / 2;
		button(g, sx, y, hw, 15, "Retake", false, true, () -> {
			Minecraft.getInstance().gui.setScreen(null);
			PhotoCapture.retake();
		}, "Take the photo again with the selected POV");
		toggle(g, sx + hw + 3, y, hw, photo.getHeight() > photo.getWidth() ? "9:16" : "16:9", Config.get().photoVertical, () -> {
			Config.get().photoVertical = !Config.get().photoVertical;
			Config.save();
		}, "Switch between vertical 9:16 and widescreen. Applies to the retake.");
		y += 22;
		button(g, sx, y, w, 18, "Post Now", true, true, this::postNow, "Save the photo and open Quick Publish: caption, category chips, platform pills, one click to post");
		y += 21;
		int phw = (w - 3) / 2;
		button(g, sx, y, phw, 15, "Save & Saturn", false, true, () -> save(true), "Save the PNG + caption metadata where Saturn's Clips & Photo Studio finds it");
		button(g, sx + phw + 3, y, phw, 15, "Save only", false, true, () -> save(false), "Save to replaystudio/photos without marking it for Saturn");
		y += 19;
		if (!status.isEmpty()) label(g, clipText(status, w), sx, y, Ui.C_GOOD);
		if (status.isEmpty()) label(g, "Enter = save & send", sx, y, Ui.C_SUB);
		y += 11;
		sideContent = y - sideStart;
		g.disableScissor();
		clip(0, 0, width, height);
		if (sideContent > sideView) {
			int knobH = Math.max(12, sideView * sideView / sideContent);
			int knobY = iy + (sideView - knobH) * sideScroll / Math.max(1, sideContent - sideView);
			Ui.rr(g, px + pw - 5, iy, 3, sideView, 1, Ui.C_TRACK);
			Ui.rr(g, px + pw - 5, knobY, 3, knobH, 1, Ui.C_ACCENT);
		}
	}

	private int sideScroll, sideContent;

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		sideScroll = Math.max(0, sideScroll - (int) Math.round(sy * 18));
		return true;
	}

	private void postNow() {
		try {
			Path p = PhotoCapture.save(photo, caption, category, tags, true);
			Minecraft.getInstance().gui.setScreen(new PublishScreen(parent, p, "photo"));
		} catch (Exception e) {
			status = "Save failed: " + e.getMessage();
		}
	}

	private void save(boolean saturn) {
		try {
			Path p = PhotoCapture.save(photo, caption, category, tags, saturn);
			Hud.toast((saturn ? "Photo sent to Saturn: " : "Photo saved: ") + p.getFileName(), Hud.GOOD);
			Minecraft.getInstance().gui.setScreen(parent);
		} catch (Exception e) {
			status = "Save failed: " + e.getMessage();
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) {
			save(true);
			return true;
		}
		if (typing && k == InputConstants.KEY_BACKSPACE) {
			if (!caption.isEmpty()) caption = caption.substring(0, caption.length() - 1);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		int cp = event.codepoint();
		if (typing && cp >= 32 && caption.length() < 120) {
			caption += new String(Character.toChars(cp));
			return true;
		}
		return super.charTyped(event);
	}
}
