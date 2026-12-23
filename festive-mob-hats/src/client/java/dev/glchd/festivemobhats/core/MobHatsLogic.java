package dev.glchd.festivemobhats.core;

import dev.glchd.festivemobhats.core.MobHatsConfig.Category;
import dev.glchd.festivemobhats.core.MobHatsConfig.HatStyle;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-Java logic for Festive Mob Hats (no Minecraft classes, so the self-test can run it directly):
 * mob categories, per-mob head calibration (from the vanilla 26.x model geometry), deterministic Mixed-mode hat
 * selection, range filtering and model-to-world maths.
 */
public final class MobHatsLogic {
	public static final int SANTA = 0;
	public static final int ELF = 1;
	public static final int ANTLERS = 2;

	private MobHatsLogic() {
	}

	public static double clamp(double v, double min, double max, double def) {
		if (Double.isNaN(v) || Double.isInfinite(v)) {
			return def;
		}
		return Math.max(min, Math.min(max, v));
	}

	// ---------------------------------------------------------------------------------------------- categories

	private static final Map<String, Category> CATEGORIES = new HashMap<>();

	private static void put(Category c, String... ids) {
		for (String id : ids) {
			CATEGORIES.put(id, c);
		}
	}

	static {
		put(Category.VILLAGERS, "villager", "wandering_trader");
		put(Category.GOLEMS, "iron_golem", "snow_golem", "copper_golem");
		put(Category.PASSIVE,
			"pig", "cow", "mooshroom", "sheep", "wolf", "cat", "ocelot", "horse", "donkey", "mule", "skeleton_horse",
			"zombie_horse", "fox", "rabbit", "goat", "llama", "trader_llama", "camel", "panda", "polar_bear",
			"chicken", "turtle", "armadillo", "frog", "axolotl", "sniffer", "bee", "parrot", "strider",
			"happy_ghast", "allay");
		put(Category.HOSTILE,
			"zombie", "husk", "drowned", "zombie_villager", "zombified_piglin", "skeleton", "stray", "wither_skeleton",
			"bogged", "parched", "creeper", "piglin", "piglin_brute", "pillager", "vindicator", "evoker", "illusioner",
			"witch", "enderman", "ravager", "hoglin", "zoglin", "vex", "breeze", "creaking", "warden", "spider",
			"cave_spider");
		put(Category.PLAYERS, "player");
	}

	/** Category for a vanilla entity type path (e.g. "villager"). Unknown mobs are NONE (never hatted). */
	public static Category category(String typePath) {
		if (typePath == null) {
			return Category.NONE;
		}
		Category c = CATEGORIES.get(typePath);
		return c == null ? Category.NONE : c;
	}

	/** True when a mob of this type should wear a hat with the given settings (master switch included). */
	public static boolean shouldHat(MobHatsConfig c, String typePath, boolean self) {
		if (!c.enabled || self) {
			return false;
		}
		return c.categoryEnabled(category(typePath));
	}

	// ---------------------------------------------------------------------------------------------- hat choice

	/** SplitMix64 finalizer: stable, well-distributed hash of a UUID. */
	static long mix(UUID id) {
		long z = id.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ Long.rotateLeft(id.getLeastSignificantBits(), 31);
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/**
	 * Hat (SANTA / ELF / ANTLERS) for one entity. In Mixed mode the choice depends only on the entity UUID, so a mob
	 * always wears the same hat and never flickers between frames, reloads or rejoins.
	 */
	public static int hatFor(HatStyle style, UUID id) {
		if (style == null) {
			style = HatStyle.MIXED;
		}
		return switch (style) {
			case SANTA -> SANTA;
			case ELF -> ELF;
			case ANTLERS -> ANTLERS;
			case MIXED -> id == null ? SANTA : (int) Math.floorMod(mix(id), 3L);
		};
	}

	/** Red Rudolph nose: only with antlers, only when enabled, and only on friendly mobs (not hostiles). */
	public static boolean showNose(MobHatsConfig c, int hat, Category cat) {
		return c.redNose && hat == ANTLERS && cat != Category.HOSTILE && cat != Category.NONE;
	}

	// ---------------------------------------------------------------------------------------------- range

	/** True when a mob at squared distance {@code distSq} (blocks^2) is within the configured render distance. */
	public static boolean inRange(double distSq, double renderDistance) {
		double r = clamp(renderDistance, MobHatsConfig.MIN_RANGE, MobHatsConfig.MAX_RANGE, 48.0);
		return distSq <= r * r;
	}

	// ---------------------------------------------------------------------------------------------- head calibration

	/**
	 * Head calibration in vanilla model pixels. Model space: +y is down, the model origin sits 24.016 px above the feet,
	 * and -z is forward. The pivot is the head part's rotation pivot; the top point is the centre of the top of the head
	 * (where the hat sits), given in head-local pixels relative to the pivot (lx right-mirrored as model x, ly up, lz forward).
	 * faceZ is the local forward distance of the front of the face, faceY the local height of the nose.
	 */
	public static final class HeadFit {
		public final double pivotX, pivotY, pivotZ;
		public final double topX, topY, topZ;
		public final double headWidth;
		public final double faceZ, faceY;
		public final double modelScale;
		public final double restPitch;
		public final boolean bodyYaw;

		HeadFit(double px, double py, double pz, double tx, double ty, double tz, double width, double faceZ, double faceY,
				double modelScale, double restPitch, boolean bodyYaw) {
			this.pivotX = px;
			this.pivotY = py;
			this.pivotZ = pz;
			this.topX = tx;
			this.topY = ty;
			this.topZ = tz;
			this.headWidth = width;
			this.faceZ = faceZ;
			this.faceY = faceY;
			this.modelScale = modelScale;
			this.restPitch = restPitch;
			this.bodyYaw = bodyYaw;
		}

		/** Hat size relative to a player head (8 px wide), limited so tiny heads still get a readable hat. */
		public double fitScale() {
			return clamp(headWidth / 8.0, 0.55, 1.6, 1.0);
		}
	}

	// Humanoids: head pivot at the neck (model y=0), head box y -8..0, z -4..4.
	private static final HeadFit HUMANOID = new HeadFit(0, 0, 0, 0, 8, 0, 8, 4.0, 4.0, 1.0, 0, false);
	private static final HeadFit PLAYER = new HeadFit(0, 0, 0, 0, 8, 0, 8, 4.0, 4.0, 0.9375, 0, false);
	private static final HeadFit PLAYER_CROUCH = new HeadFit(0, 4.2, 0, 0, 8, 0, 8, 4.0, 4.0, 0.9375, 0, false);
	// Villagers: head box y -10..0 (10 px tall, with the brimmed hat layer).
	private static final HeadFit VILLAGER = new HeadFit(0, 0, 0, 0, 10, 0, 8, 4.0, 5.0, 1.0, 0, false);
	// Baby villager: pivot (0,16,0), box y -8..0, z -3.5..3.5.
	private static final HeadFit BABY_VILLAGER = new HeadFit(0, 16, 0, 0, 8, 0, 8, 3.5, 4.0, 1.0, 0, false);
	// Iron golem: pivot (0,-7,-2), head box y -12..-2, z -5.5..2.5 -> top 12 up, centre 1.5 forward.
	private static final HeadFit IRON_GOLEM = new HeadFit(0, -7, -2, 0, 12, 1.5, 8.5, 5.5, 6.0, 1.0, 0, false);
	// Pig: pivot (0,12,-6), box y -4..4, z -8..0 -> top 4 up, centre 4 forward.
	private static final HeadFit PIG = new HeadFit(0, 12, -6, 0, 4, 4, 8, 8.0, 0.5, 1.0, 0, true);
	// Baby pig: pivot (0,19,-2), box y -5..1, z -5..1.
	private static final HeadFit BABY_PIG = new HeadFit(0, 19, -2, 0, 5, 2, 7, 5.0, 1.0, 1.0, 0, true);
	// Cow: pivot (0,4,-8), box y -4..4 (horns to -5), z -6..0.
	private static final HeadFit COW = new HeadFit(0, 4, -8, 0, 4.5, 3, 8, 6.0, 0.5, 1.0, 0, true);
	// Baby cow: pivot (0,13.569,-5.1667), box y -4.569..1.431, z -4.833..0.167.
	private static final HeadFit BABY_COW = new HeadFit(0, 13.569, -5.1667, 0, 4.9, 2.33, 6, 4.83, 0.5, 1.0, 0, true);
	// Sheep: pivot (0,6,-8); woolly head layer is inflated by 0.6.
	private static final HeadFit SHEEP = new HeadFit(0, 6, -8, 0, 4.6, 1.0, 7.2, 4.6, 1.0, 1.0, 0, true);
	private static final HeadFit SHEEP_SHORN = new HeadFit(0, 6, -8, 0, 4, 2.0, 6, 6.0, 1.0, 1.0, 0, true);
	private static final HeadFit BABY_SHEEP = new HeadFit(0, 15.5, -2.5, 0, 4.5, 1.0, 5, 3.5, 1.0, 1.0, 0, true);
	// Wolf: pivot (-1,13.5,-7), head box x -2..4 (centre +1), y -3..3, z -2..2.
	private static final HeadFit WOLF = new HeadFit(-1, 13.5, -7, -1, 3, 0, 6, 2.0, 0.0, 1.0, 0, true);
	private static final HeadFit BABY_WOLF = new HeadFit(0, 18.25, -4, 0, 3.25, 0.5, 6, 3.0, 0.0, 1.0, 0, true);
	// Cat: adult model is scaled by 0.8; pivot (0,15,-9), box y -2..2, z -3..2.
	private static final HeadFit CAT = new HeadFit(0, 12, -7.2, 0, 1.6, 0.4, 4, 2.4, -0.4, 1.0, 0, true);
	private static final HeadFit BABY_CAT = new HeadFit(0, 20, -3.125, 0, 3, 0.875, 5, 2.875, 0.0, 1.0, 0, true);
	// Fox: pivot (-1,16.5,-3), box x -3..5 (centre +1), y -2..4, z -5..1.
	private static final HeadFit FOX = new HeadFit(-1, 16.5, -3, -1, 2, 2, 8, 5.0, -1.0, 1.0, 0, true);
	private static final HeadFit BABY_FOX = new HeadFit(0, 18.125, 0.125, 0, 2.125, 2.625, 6, 5.125, -0.9, 1.0, 0, true);
	// Horse: head_parts pivot (0,4,-12) rotated 30 degrees forward; skull top computed through that rotation.
	private static final HeadFit HORSE = new HeadFit(0, 4, -12, 0, 10.28, 4.2, 6, 9.9, 5.0, 1.0, 30, true);
	// Baby horse: head_parts (0,10,-6) rotated ~35 degrees; skull top ~10 px above pivot.
	private static final HeadFit BABY_HORSE = new HeadFit(0, 10, -6, 0, 9.6, 1.5, 6, 8.0, 5.0, 1.0, 35, true);
	// Creeper: pivot (0,6,0), box y -8..0.
	private static final HeadFit CREEPER = new HeadFit(0, 6, 0, 0, 8, 0, 8, 4.0, 3.0, 1.0, 0, false);
	// Enderman: pivot (0,-13,0), box y -8..0.
	private static final HeadFit ENDERMAN = new HeadFit(0, -13, 0, 0, 8, 0, 8, 4.0, 4.0, 1.0, 0, false);
	// Baby zombies: pivot (0,15.25,0), box y -6.25..-0.25.
	private static final HeadFit BABY_ZOMBIE = new HeadFit(0, 15.25, 0, 0, 6.25, 0, 6, 3.0, 3.0, 1.0, 0, false);
	// Baby piglins: pivot (0,15,0), box y -6..0, z -3.5..3.5.
	private static final HeadFit BABY_PIGLIN = new HeadFit(0, 15, 0, 0, 6, 0, 9, 3.5, 3.0, 1.0, 0, false);

	/**
	 * Head calibration for a mob type, or null when the type is not supported.
	 * {@code sheared} only matters for sheep.
	 */
	public static HeadFit headFit(String typePath, boolean baby, boolean crouching, boolean sheared) {
		if (typePath == null) {
			return null;
		}
		switch (typePath) {
			case "player":
				return crouching ? PLAYER_CROUCH : PLAYER;
			case "villager":
			case "wandering_trader":
				return baby && typePath.equals("villager") ? BABY_VILLAGER : VILLAGER;
			case "iron_golem":
				return IRON_GOLEM;
			case "pig":
				return baby ? BABY_PIG : PIG;
			case "cow":
			case "mooshroom":
				return baby ? BABY_COW : COW;
			case "sheep":
				return baby ? BABY_SHEEP : (sheared ? SHEEP_SHORN : SHEEP);
			case "wolf":
				return baby ? BABY_WOLF : WOLF;
			case "cat":
			case "ocelot":
				return baby ? BABY_CAT : CAT;
			case "fox":
				return baby ? BABY_FOX : FOX;
			case "horse":
			case "donkey":
			case "mule":
			case "skeleton_horse":
			case "zombie_horse":
				return baby ? BABY_HORSE : HORSE;
			case "creeper":
				return CREEPER;
			case "enderman":
				return ENDERMAN;
			case "zombie":
			case "husk":
			case "drowned":
			case "zombie_villager":
				return baby ? BABY_ZOMBIE : HUMANOID;
			case "piglin":
			case "zombified_piglin":
				return baby ? BABY_PIGLIN : HUMANOID;
			default:
				return category(typePath) == Category.NONE ? null : HUMANOID;
		}
	}

	// ---------------------------------------------------------------------------------------------- model -> world

	/** Model pixels above the feet for a model-space y (model +y points down; origin 24.016 px up). */
	public static double heightAboveFeetPx(double modelY) {
		return 24.016 - modelY;
	}

	/**
	 * World offset (blocks) of a model-space point (pixels) from the entity position, rotated by body yaw.
	 * Matches LivingEntityRenderer: scale(entityScale), rotateY(180 - bodyYaw), scale(-1,-1,1), translate(0,-1.501,0).
	 * out = {dx, dy, dz}.
	 */
	public static void modelToWorld(double mx, double my, double mz, double bodyYawDeg, double scale, double[] out) {
		double b = Math.toRadians(bodyYawDeg);
		double cos = Math.cos(b), sin = Math.sin(b);
		out[0] = scale * (cos * mx + sin * mz) / 16.0;
		out[1] = scale * heightAboveFeetPx(my) / 16.0;
		out[2] = scale * (sin * mx - cos * mz) / 16.0;
	}
}
