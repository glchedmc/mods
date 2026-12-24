package dev.glchd.memorymatch.client;

import dev.glchd.memorymatch.core.MemoryDeck;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Real 3D Minecraft mob models for the memory cards: client-side LivingEntity instances rendered with the vanilla
 * inventory entity renderer. Each model is clipped to its card (scissor always undone in a finally block) so nothing
 * bleeds onto neighbouring cards. Falls back to a letter tile when no world is loaded.
 */
public final class MobModels {
	private static final Map<String, LivingEntity> CACHE = new HashMap<>();
	private static @Nullable Level cacheLevel;
	// ClientLevel does not assign entity ids; renderers that read getId() need a non-zero id.
	private static int nextId = 0x40000000;

	private MobModels() {
	}

	public static EntityType<?> type(String key) {
		return switch (key) {
			case "CREEPER" -> EntityTypes.CREEPER;
			case "ZOMBIE" -> EntityTypes.ZOMBIE;
			case "SKELETON" -> EntityTypes.SKELETON;
			case "SPIDER" -> EntityTypes.SPIDER;
			case "ENDERMAN" -> EntityTypes.ENDERMAN;
			case "BLAZE" -> EntityTypes.BLAZE;
			case "GHAST" -> EntityTypes.GHAST;
			case "PIGLIN" -> EntityTypes.PIGLIN;
			case "SLIME" -> EntityTypes.SLIME;
			case "WITCH" -> EntityTypes.WITCH;
			case "VILLAGER" -> EntityTypes.VILLAGER;
			case "IRON_GOLEM" -> EntityTypes.IRON_GOLEM;
			case "WOLF" -> EntityTypes.WOLF;
			case "CAT" -> EntityTypes.CAT;
			case "FOX" -> EntityTypes.FOX;
			case "AXOLOTL" -> EntityTypes.AXOLOTL;
			case "BEE" -> EntityTypes.BEE;
			case "WARDEN" -> EntityTypes.WARDEN;
			default -> EntityTypes.CREEPER;
		};
	}

	/** Relative model scale so big mobs fit their card. */
	private static float fit(String m) {
		return switch (m) {
			case "GHAST" -> 0.42f;
			case "IRON_GOLEM", "WARDEN" -> 0.72f;
			case "ENDERMAN" -> 0.74f;
			case "SPIDER" -> 0.85f;
			case "BEE", "ALLAY", "AXOLOTL" -> 1.25f;
			case "SLIME" -> 1.1f;
			default -> 1f;
		};
	}

	public static @Nullable LivingEntity get(String key) {
		Minecraft mc = Minecraft.getInstance();
		Level level = mc.level;
		if (level == null) {
			CACHE.clear();
			cacheLevel = null;
			return null;
		}
		if (level != cacheLevel) {
			CACHE.clear();
			cacheLevel = level;
		}
		LivingEntity e = CACHE.get(key);
		if (e == null) {
			try {
				if (type(key).create(level, EntitySpawnReason.COMMAND) instanceof LivingEntity le) {
					le.setId(nextId++);
					e = le;
					CACHE.put(key, le);
				}
			} catch (RuntimeException ex) {
				MemoryMatchClient.LOGGER.warn("Could not create preview mob {}", key, ex);
			}
		}
		return e;
	}

	/**
	 * Draws the mob model inside the card rectangle, clipped to (clip*). squeeze: horizontal flip scale (1 = full).
	 * Returns false when the model could not be drawn (caller draws the fallback tile).
	 */
	public static boolean draw(GuiGraphicsExtractor g, String key, int x0, int y0, int x1, int y1, int baseSize, boolean animate, int index,
			int clipX0, int clipY0, int clipX1, int clipY1) {
		LivingEntity e = get(key);
		if (e == null) {
			return false;
		}
		int size = Math.max(4, Math.round(baseSize * fit(key)));
		float cx = (x0 + x1) / 2f;
		float cy = (y0 + y1) / 2f;
		float mx = cx;
		float my = cy - size * 0.6f;
		if (animate) {
			double t = (System.currentTimeMillis() % 100000L) / 1000.0;
			double phase = t * 0.9 + index * 0.7;
			mx = cx + (float) Math.sin(phase) * size * 1.2f;
			my = cy - size * 0.6f + (float) Math.sin(phase * 0.5) * size * 0.2f;
		}
		boolean clip = clipX1 > clipX0 && clipY1 > clipY0;
		try {
			try {
				if (clip) {
					g.enableScissor(clipX0, clipY0, clipX1, clipY1);
				}
				Ver.entity(g, x0, y0, x1, y1, size, mx, my, e);
			} finally {
				if (clip) {
					// always undo clipping, even if drawing the model threw, so later UI is not cut off
					g.disableScissor();
				}
			}
			return true;
		} catch (RuntimeException ex) {
			CACHE.remove(key);
			return false;
		}
	}

	public static int fallbackColor(String face) {
		int h = Math.floorMod(face.hashCode(), 360);
		return 0xFF000000 | dev.glchd.memorymatch.client.ui.Ui.hsv(h / 360f, 0.45f, 0.75f);
	}

	static {
		if (MemoryDeck.MOBS.length != 18) {
			throw new IllegalStateException("expected 18 mobs");
		}
	}
}
