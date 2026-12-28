package dev.glchd.replaystudio.capture;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.Ver;
import dev.glchd.replaystudio.core.Pov;
import dev.glchd.replaystudio.core.SaturnMeta;
import dev.glchd.replaystudio.pov.PovCamera;
import dev.glchd.replaystudio.saturn.SaturnBridge;
import dev.glchd.replaystudio.screen.PhotoReviewScreen;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * One-click photo capture: full-resolution PNG in 16:9 or 9:16 (centred on the crosshair), optional HUD hide, taken from the
 * current custom POV. Saved to replaystudio/photos with a Saturn sidecar JSON. Unless instant-save is on, a quick review
 * overlay lets you add a caption, category/tags and change the POV (retake) before saving.
 */
public final class PhotoCapture {
	private static int countdown = -1;
	private static boolean pending;
	private static boolean hudWasHidden;
	private static boolean hudChanged;
	private static volatile @Nullable BufferedImage lastPhoto;
	private static volatile @Nullable Path lastSaved;

	private PhotoCapture() {
	}

	public static @Nullable BufferedImage lastPhoto() {
		return lastPhoto;
	}

	public static @Nullable Path lastSaved() {
		return lastSaved;
	}

	/** Keybind / button: starts a photo. */
	public static void request() {
		if (pending) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			Hud.toast("Join a world to take a photo", Hud.WARN);
			return;
		}
		pending = true;
		countdown = 2; // let the POV camera settle for a frame
		if (Config.get().photoHideHud && !mc.gui.hud.isHidden()) {
			toggleHud(mc);
			hudChanged = true;
			countdown = 3;
		}
	}

	static void toggleHud(Minecraft mc) {
		try {
			// F1 toggles hud visibility; calling the same toggle keeps vanilla state consistent
			((dev.glchd.replaystudio.mixin.HudAccessor) mc.gui.hud).replaystudio$setHidden(!mc.gui.hud.isHidden());
			hudWasHidden = mc.gui.hud.isHidden();
		} catch (Throwable t) {
			ReplayStudio.LOG.debug("photo hud toggle failed: {}", t.toString());
		}
	}

	public static void tick() {
		if (!pending || countdown < 0) return;
		if (countdown-- == 0) {
			// capture happens in onFrame
		}
	}

	private static boolean wantBeforeGui() {
		return Config.get().photoHideHud;
	}

	/** Called from GameRendererMixin for every frame, before and after the GUI. */
	public static void onFrame(RenderTarget target, boolean afterGui) {
		if (!pending || countdown >= 0) return;
		if (afterGui == wantBeforeGui()) return;
		pending = false;
		countdown = -1;
		try {
			Ver.readback(target, (data, w, h) -> {
				byte[] copy = Capture.copy(data, w, h);
				Minecraft.getInstance().execute(() -> finish(copy, w, h));
			});
		} catch (Throwable t) {
			restoreHud();
			Hud.toast("Photo failed: " + t.getMessage(), Hud.BAD);
		}
	}

	private static void restoreHud() {
		if (hudChanged) {
			hudChanged = false;
			Minecraft mc = Minecraft.getInstance();
			if (mc.gui.hud.isHidden()) toggleHud(mc);
		}
	}

	private static void finish(byte[] rgba, int w, int h) {
		restoreHud();
		try {
			BufferedImage img = fullImage(rgba, w, h, Config.get().photoVertical);
			lastPhoto = img;
			if (Config.get().photoInstantSave) {
				Path p = save(img, "", Config.get().photoCategory, java.util.List.of(), Config.get().photoSendToSaturn);
				Hud.toast("Photo saved: " + p.getFileName(), Hud.GOOD);
			} else {
				Minecraft.getInstance().gui.setScreen(new PhotoReviewScreen(null, img));
			}
		} catch (Throwable t) {
			Hud.toast("Photo failed: " + t.getMessage(), Hud.BAD);
		}
	}

	/** Full-res conversion of the GPU readback (RGBA, bottom-up) to RGB, optionally cropped to centred 9:16. */
	public static BufferedImage fullImage(byte[] rgba, int w, int h, boolean vertical) {
		int cx = 0, cw = w, ch = h;
		if (vertical && (long) w * 16 > (long) h * 9) {
			cw = (int) Math.round(h * 9.0 / 16.0);
			cx = (w - cw) / 2;
		} else if (vertical) {
			ch = (int) Math.round(w * 16.0 / 9.0);
		}
		int cyTop = (h - ch) / 2;
		BufferedImage img = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < ch; y++) {
			int srcY = h - 1 - (y + cyTop); // bottom-up
			for (int x = 0; x < cw; x++) {
				int i = (srcY * w + x + cx) * 4;
				int r = rgba[i] & 0xFF, gg = rgba[i + 1] & 0xFF, b = rgba[i + 2] & 0xFF;
				img.setRGB(x, y, (r << 16) | (gg << 8) | b);
			}
		}
		return img;
	}

	/** Saves the PNG + sidecar into replaystudio/photos. */
	public static Path save(BufferedImage img, String caption, String category, java.util.List<String> tags, boolean forSaturn) throws Exception {
		boolean vertical = img.getHeight() > img.getWidth();
		String base = "Photo_" + Studio.stamp() + (vertical ? "_9x16" : "") + "_" + Pov.IDS[PovCamera.preset()];
		Path out = Studio.unique(SaturnBridge.photos(), base, ".png");
		Path tmp = out.resolveSibling(out.getFileName() + ".part");
		ImageIO.write(img, "png", tmp.toFile());
		Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
		SaturnMeta.Meta m = new SaturnMeta.Meta();
		SaturnBridge.fillCommon(m, "photo");
		m.width = img.getWidth();
		m.height = img.getHeight();
		m.aspect = vertical ? "9:16" : SaturnMeta.aspectOf(m.width, m.height);
		m.caption = caption == null ? "" : caption;
		m.category = SaturnMeta.category(category);
		m.title = m.caption.isBlank() ? "Photo " + Studio.stamp() : m.caption;
		if (tags != null) m.tags.addAll(tags);
		if (vertical && !m.tags.contains("shorts")) m.tags.add("shorts");
		if (!forSaturn) m.tags.add("local");
		SaturnBridge.writeSidecar(out, m);
		Capture.writeThumb(img, out);
		lastSaved = out;
		return out;
	}

	/** Retake from the review screen with the current settings. */
	public static void retake() {
		request();
	}
}
