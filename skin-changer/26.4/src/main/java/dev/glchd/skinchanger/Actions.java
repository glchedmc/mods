package dev.glchd.skinchanger;

import net.minecraft.client.Minecraft;

/** Apply (real skin change through Mojang) and the local-only preview, with a status line for the screens. */
public final class Actions {
	public static volatile String status = "";
	public static volatile boolean busy;
	/** Number of finished uploads (tests wait on it). */
	public static volatile int uploads;

	private Actions() {
	}

	public static void apply(int[] px, boolean slim) {
		if (busy) {
			return;
		}
		busy = true;
		status = "Uploading your skin to Mojang...";
		int[] copy = px.clone();
		Thread t = new Thread(() -> {
			try {
				MojangApi.uploadSkin(copy, slim);
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> {
					SkinOverride.set(copy, slim, SkinOverride.Kind.APPLIED);
					Cfg.get().localPreview = false;
					Cfg.save();
					status = mc.getSingleplayerServer() != null
						? "Done! Your real skin is changed on your account, and you see it here already. On servers, other players see it after you rejoin."
						: "Done! Your real skin is changed, and you see it now. Other players on this server see it after you leave and rejoin (Mojang only sends skins when you join).";
				});
			} catch (MojangApi.ApiException e) {
				status = e.getMessage();
			} catch (Throwable e) {
				status = "Upload failed: " + e.getClass().getSimpleName();
			} finally {
				uploads++;
				busy = false;
			}
		}, "skin-changer-upload");
		t.setDaemon(true);
		t.start();
	}

	public static void preview(int[] px, boolean slim, String file) {
		SkinOverride.set(px, slim, SkinOverride.Kind.LOCAL);
		Cfg c = Cfg.get();
		c.localPreview = true;
		c.localFile = file == null ? "" : file;
		c.localSlim = slim;
		Cfg.save();
		status = "Local preview on: only you see this skin (press F5 to look). Your real skin hasn't changed.";
	}

	public static void stopPreview() {
		if (SkinOverride.kind() == SkinOverride.Kind.LOCAL) {
			SkinOverride.clear();
		}
		Cfg.get().localPreview = false;
		Cfg.save();
		status = "Local preview off.";
	}
}
