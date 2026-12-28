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
		label(g, sub, px + 52, py + 9, Ui.C_SUB);
		button(g, px + pw - 22, py + 6, 14, 14, "x", false, true, this::onClose, "Discard photo (Esc)");

		int sideW = 200;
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

		int sx = px + pw - sideW - 8, y = iy, w = sideW;
		header(g, sx, y, w, "Caption");
		y += 13;
		Ui.rrb(g, sx, y, w, 16, 4, 0xFF10131C, typing ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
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
		button(g, sx, y, 16, 15, "<", false, true, () -> PovCamera.cycle(-1), "Previous POV");
		button(g, sx + w - 16, y, 16, 15, ">", false, true, () -> PovCamera.cycle(1), "Next POV");
		centered(g, Pov.LABELS[PovCamera.preset()], sx + w / 2, y + 4, Ui.C_TEXT);
		y += 18;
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
		label(g, "Enter = save & send", sx, iy + ih - 9, Ui.C_SUB);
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
