package dev.glchd.mobguesswho.client;

import dev.glchd.mobguesswho.core.Mobs;
import dev.glchd.mobguesswho.core.Mobs.Mob;
import java.util.EnumMap;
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
 * Real 3D Minecraft mob models for the Guess Who cards: client-side LivingEntity instances rendered with the vanilla
 * inventory entity renderer, gently turning on a turntable. Falls back to a letter tile when no world is loaded.
 */
public final class MobModels {
	private static final Map<Mob, LivingEntity> CACHE = new EnumMap<>(Mob.class);
	private static @Nullable Level cacheLevel;
	private static int nextId = 0x40000000;

	private MobModels() {
	}

	public static EntityType<?> type(Mob m) {
		return switch (m) {
			case CREEPER -> EntityTypes.CREEPER;
			case ZOMBIE -> EntityTypes.ZOMBIE;
			case SKELETON -> EntityTypes.SKELETON;
			case SPIDER -> EntityTypes.SPIDER;
			case ENDERMAN -> EntityTypes.ENDERMAN;
			case BLAZE -> EntityTypes.BLAZE;
			case GHAST -> EntityTypes.GHAST;
			case PIGLIN -> EntityTypes.PIGLIN;
			case SLIME -> EntityTypes.SLIME;
			case WITCH -> EntityTypes.WITCH;
			case VILLAGER -> EntityTypes.VILLAGER;
			case IRON_GOLEM -> EntityTypes.IRON_GOLEM;
			case SNOW_GOLEM -> EntityTypes.SNOW_GOLEM;
			case WOLF -> EntityTypes.WOLF;
			case CAT -> EntityTypes.CAT;
			case FOX -> EntityTypes.FOX;
			case AXOLOTL -> EntityTypes.AXOLOTL;
			case BEE -> EntityTypes.BEE;
			case ALLAY -> EntityTypes.ALLAY;
			case WARDEN -> EntityTypes.WARDEN;
			case RAVAGER -> EntityTypes.RAVAGER;
			case COW -> EntityTypes.COW;
			case SHEEP -> EntityTypes.SHEEP;
			case PIG -> EntityTypes.PIG;
		};
	}

	/** Relative model scale so big mobs fit their card. */
	private static float fit(Mob m) {
		return switch (m) {
			case GHAST -> 0.42f;
			case RAVAGER -> 0.62f;
			case IRON_GOLEM, WARDEN -> 0.72f;
			case ENDERMAN -> 0.74f;
			case SPIDER, COW -> 0.85f;
			case BEE, ALLAY, AXOLOTL -> 1.25f;
			case SLIME -> 1.1f;
			default -> 1f;
		};
	}


	public static @Nullable LivingEntity get(Mob m) {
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
		LivingEntity e = CACHE.get(m);
		if (e == null) {
			try {
				if (type(m).create(level, EntitySpawnReason.COMMAND) instanceof LivingEntity le) {
					// ClientLevel does not assign entity ids; renderers that read getId() need a non-zero id.
					le.setId(nextId++);
					e = le;
					CACHE.put(m, le);
				}
			} catch (RuntimeException ex) {
				MobGuessWhoClient.LOGGER.warn("Could not create preview mob {}", m, ex);
			}
		}
		return e;
	}

	/**
	 * Draws the mob model inside the card rectangle. animate: gentle turntable sway.
	 * Returns false when the model could not be drawn (caller draws the fallback tile).
	 */
	public static boolean draw(GuiGraphicsExtractor g, Mob m, int x0, int y0, int x1, int y1, int baseSize, boolean animate, int index) {
		LivingEntity e = get(m);
		if (e == null) {
			return false;
		}
		int size = Math.max(4, Math.round(baseSize * fit(m)));
		float cx = (x0 + x1) / 2f;
		float cy = (y0 + y1) / 2f;
		float mx = cx;
		float my = cy - size * 0.6f;
		if (animate) {
			double t = (System.currentTimeMillis() % 100000L) / 1000.0;
			double phase = t * 0.9 + index * 0.7;
			mx = cx + (float) Math.sin(phase) * size * 1.6f;
			my = cy - size * 0.6f + (float) Math.sin(phase * 0.5) * size * 0.25f;
		}
		try {
			Ver.entity(g, x0, y0, x1, y1, size, mx, my, e);
			return true;
		} catch (RuntimeException ex) {
			return false;
		}
	}

	public static int fallbackColor(Mob m) {
		int h = (m.ordinal() * 0.61803f) % 1f < 0 ? 0 : (int) 0;
		float hue = (m.ordinal() * 0.618034f) % 1f;
		return 0xFF000000 | dev.glchd.mobguesswho.client.ui.Ui.hsv(hue, 0.45f, 0.75f);
	}

	static {
		// touch Mobs so the enum is initialised early
		if (Mobs.COUNT != 24) {
			throw new IllegalStateException("expected 24 mobs");
		}
	}
}
