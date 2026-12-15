package dev.glchd.skinchanger;

import net.minecraft.client.Minecraft;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/**
 * What your own player looks like on your screen. Used right after Apply (so you see the new skin at once, without
 * relogging) and for the Local only preview. Only ever touches your own profile, and only on your screen.
 */
public final class SkinOverride {
	public enum Kind {NONE, APPLIED, LOCAL}

	private static @Nullable Tex tex;
	private static Kind kind = Kind.NONE;
	private static boolean slim;
	private static int[] pixels;

	private SkinOverride() {
	}

	public static void set(int[] px, boolean isSlim, Kind k) {
		if (tex == null) {
			tex = new Tex("own_skin", 64, 64);
		}
		pixels = px.clone();
		tex.upload(pixels);
		slim = isSlim;
		kind = k;
	}

	public static void clear() {
		kind = Kind.NONE;
	}

	/** Called on disconnect: after rejoining, Mojang's own copy of an applied skin is shown anyway. */
	public static void clearApplied() {
		if (kind == Kind.APPLIED) {
			kind = Kind.NONE;
		}
	}

	public static Kind kind() {
		return kind;
	}

	public static int @Nullable [] pixels() {
		return kind == Kind.NONE ? null : pixels;
	}

	public static PlayerSkin modify(java.util.UUID profileId, PlayerSkin original) {
		if (kind == Kind.NONE || tex == null || !Cfg.get().enabled) {
			return original;
		}
		Minecraft mc = Minecraft.getInstance();
		if (!profileId.equals(mc.getUser().getProfileId())) {
			return original;
		}
		ClientAsset.Texture body = new ClientAsset.ResourceTexture(tex.id, tex.id);
		return new PlayerSkin(body, original.cape(), original.elytra(), slim ? PlayerModelType.SLIM : PlayerModelType.WIDE, original.secure());
	}

	public static net.minecraft.resources.@Nullable Identifier textureId() {
		return tex == null ? null : tex.id;
	}
}
