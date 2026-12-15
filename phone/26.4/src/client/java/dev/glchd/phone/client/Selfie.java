package dev.glchd.phone.client;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.jspecify.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The live "front camera": a real-time 3D render of a player seen from the front, the same way the inventory paperdoll is
 * drawn, using the player's live animations, head and look direction, armour and held items. It is not a second world render.
 */
final class Selfie {
	private record Cached(EntityRenderState st, long at, boolean mirror) {
	}

	private static final Map<Integer, Cached> CACHE = new HashMap<>();

	private Selfie() {
	}

	private static EntityRenderState extract(LivingEntity e, boolean mirror) {
		Minecraft mc = Minecraft.getInstance();
		EntityRenderer<? super LivingEntity, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(e);
		EntityRenderState st = renderer.createRenderState(e, 1.0F);
		st.shadowPieces.clear();
		st.outlineColor = 0;
		if (st instanceof LivingEntityRenderState live) {
			float rel = Math.clamp(Mth.wrapDegrees(e.yHeadRot - e.yBodyRot), -75f, 75f);
			live.bodyRot = 180.0F;
			live.yRot = mirror ? -rel : rel;
			live.xRot = live.pose != Pose.FALL_FLYING ? e.getXRot() : 0.0F;
			live.boundingBoxWidth = live.boundingBoxWidth / live.scale;
			live.boundingBoxHeight = live.boundingBoxHeight / live.scale;
			live.scale = 1.0F;
		}
		return st;
	}

	/** Friend who is loaded on your client (so within your render distance) and no further than maxChunks away. */
	static @Nullable AbstractClientPlayer find(String name, int maxChunks) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return null;
		}
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p != mc.player && p.getName().getString().equalsIgnoreCase(name) && mc.player.distanceTo(p) <= maxChunks * 16.0f) {
				return p;
			}
		}
		return null;
	}

	/**
	 * Draws the entity facing you inside the rectangle. dist/height/fov act like camera settings: a closer camera or a narrower
	 * field of view zooms in, a higher camera moves the person down the frame. fps limits how often the pose is refreshed.
	 */
	static void draw(GuiGraphicsExtractor g, LivingEntity e, int x0, int y0, int x1, int y1, boolean mirror, float dist, float height, float fov, int fps) {
		long now = System.currentTimeMillis();
		Cached c = CACHE.get(e.getId());
		if (c == null || c.mirror() != mirror || now - c.at() >= 1000L / Math.max(1, fps)) {
			c = new Cached(extract(e, mirror), now, mirror);
			CACHE.put(e.getId(), c);
			if (CACHE.size() > 16) {
				CACHE.clear();
				CACHE.put(e.getId(), c);
			}
		}
		float h = y1 - y0;
		float size = h / 2.3f * (1.6f / Math.max(0.5f, dist)) * (70f / Math.max(20f, fov));
		Vector3f translation = new Vector3f(0.0F, c.st().boundingBoxHeight / 2.0F + 0.0625F + height, 0.0F);
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		g.entity(c.st(), size, translation, rotation, new Quaternionf(), x0, y0, x1, y1);
	}
}
