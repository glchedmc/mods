package dev.glchd.mobtowerdefense.client;

import dev.glchd.mobtowerdefense.core.EnemyKind;
import dev.glchd.mobtowerdefense.core.TowerKind;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * Real 3D Minecraft mob models inside the GUI: one client-only entity instance per mob kind is created in the current
 * client level (never added to the world) and drawn with the same vanilla inventory renderer that draws the player in
 * the inventory. When there is no level (e.g. no world loaded) the caller draws a clean fallback instead.
 */
public final class MobModels {
	private static final Map<String, LivingEntity> CACHE = new HashMap<>();
	private static ClientLevel cachedLevel;
	// ClientLevel does not assign entity ids; renderers that read getId() need an id.
	private static int nextId = 0x40000000;

	private MobModels() {
	}

	public static String keyFor(TowerKind t) {
		return "T" + t.name();
	}

	public static String keyFor(EnemyKind e) {
		return "E" + e.name();
	}

	private static EntityType<? extends LivingEntity> typeFor(String key) {
		return switch (key) {
			case "TSNOW_GOLEM" -> EntityTypes.SNOW_GOLEM;
			case "TSKELETON_ARCHER", "ESKELETON" -> EntityTypes.SKELETON;
			case "TIRON_GOLEM" -> EntityTypes.IRON_GOLEM;
			case "TBLAZE" -> EntityTypes.BLAZE;
			case "TEVOKER" -> EntityTypes.EVOKER;
			case "EZOMBIE" -> EntityTypes.ZOMBIE;
			case "EHUSK" -> EntityTypes.HUSK;
			case "ESPIDER" -> EntityTypes.SPIDER;
			case "ECREEPER" -> EntityTypes.CREEPER;
			case "EPILLAGER" -> EntityTypes.PILLAGER;
			case "EWITCH" -> EntityTypes.WITCH;
			case "ERAVAGER" -> EntityTypes.RAVAGER;
			case "EWARDEN" -> EntityTypes.WARDEN;
			default -> EntityTypes.ZOMBIE;
		};
	}

	/** Visual height of the model in blocks, used to fit it into its tile. */
	public static float modelHeight(String key) {
		return switch (key) {
			case "TIRON_GOLEM" -> 2.7f;
			case "ERAVAGER" -> 2.2f;
			case "EWARDEN" -> 2.9f;
			case "ESPIDER" -> 0.9f;
			case "TBLAZE" -> 1.8f;
			default -> 1.95f;
		};
	}

	public static boolean available() {
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.level != null;
	}

	private static LivingEntity get(String key) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc == null ? null : mc.level;
		if (level == null) {
			return null;
		}
		if (level != cachedLevel) {
			CACHE.clear();
			cachedLevel = level;
		}
		LivingEntity e = CACHE.get(key);
		if (e == null) {
			try {
				e = typeFor(key).create(level, EntitySpawnReason.COMMAND);
			} catch (RuntimeException ex) {
				MobTowerDefenseClient.LOGGER.warn("Could not create display mob {}", key, ex);
				return null;
			}
			if (e == null) {
				return null;
			}
			e.setId(nextId++);
			CACHE.put(key, e);
		}
		return e;
	}

	/**
	 * Draws the mob centred at (cx, feetY) with the given pixel scale (pixels per block).
	 * @return false if no model could be drawn (caller should draw the fallback).
	 */
	public static boolean draw(GuiGraphicsExtractor g, String key, float cx, float feetY, float scale, float animTicks, boolean hurt, int clipX0, int clipY0, int clipX1, int clipY1) {
		LivingEntity e = get(key);
		if (e == null) {
			return false;
		}
		try {
			e.tickCount = (int) animTicks;
			e.hurtTime = hurt ? 6 : 0;
			float h = modelHeight(key) * scale;
			float halfW = Math.max(h * 0.55f, scale * 1.1f);
			int x0 = Math.round(cx - halfW), x1 = Math.round(cx + halfW);
			int y0 = Math.round(feetY - h - scale * 0.2f), y1 = Math.round(feetY + scale * 0.15f);
			// keep the mouse "look" point at the centre so the mob faces forward
			boolean clip = clipX1 > clipX0 && clipY1 > clipY0;
			try {
				if (clip) {
					g.enableScissor(clipX0, clipY0, clipX1, clipY1);
				}
				Ver.entity(g, e, x0, y0, x1, y1, scale, (x0 + x1) / 2f, (y0 + y1) / 2f);
			} finally {
				if (clip) {
					// always undo clipping, even if drawing the model threw, so later UI (e.g. the side panel) is not cut off
					g.disableScissor();
				}
			}
			return true;
		} catch (RuntimeException ex) {
			MobTowerDefenseClient.LOGGER.warn("Could not draw mob {}", key, ex);
			CACHE.remove(key);
			return false;
		}
	}
}
