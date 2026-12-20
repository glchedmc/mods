package dev.glchd.seedmap.render;

import dev.glchd.seedmap.config.SeedMapConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Finds the entities worth showing on a map, classifies them and draws their icons (shared by minimap and world map). */
public final class MobMarkers {
	private MobMarkers() {
	}

	public enum Category {
		PLAYER("Players", 0xFF55AAFF),
		BOSS("Bosses", 0xFFB060E8),
		HOSTILE("Hostile mobs", 0xFFE04848),
		NEUTRAL("Neutral mobs", 0xFFF0B040),
		PASSIVE("Passive mobs", 0xFF6FD05A),
		ITEM("Items", 0xFFF2D24A);

		public final String label;
		public final int color;

		Category(String label, int color) {
			this.label = label;
			this.color = color;
		}

		public String iconId() {
			return switch (this) {
				case PLAYER -> "mob:player";
				case BOSS -> "mob:boss";
				case HOSTILE -> "mob:hostile";
				case NEUTRAL -> "mob:neutral";
				case PASSIVE -> "mob:passive";
				case ITEM -> "mob:item";
			};
		}
	}

	public record Mob(Entity entity, Category cat, String icon, double x, double z, double dy, float yaw, Component name) {
	}

	public static boolean enabled(Category c) {
		SeedMapConfig cfg = SeedMapConfig.get();
		return switch (c) {
			case PLAYER -> cfg.showPlayers;
			case BOSS -> cfg.showBosses;
			case HOSTILE -> cfg.showHostiles;
			case NEUTRAL -> cfg.showNeutrals;
			case PASSIVE -> cfg.showPassives;
			case ITEM -> cfg.showItems;
		};
	}

	public static void toggle(Category c) {
		SeedMapConfig cfg = SeedMapConfig.get();
		switch (c) {
			case PLAYER -> cfg.showPlayers = !cfg.showPlayers;
			case BOSS -> cfg.showBosses = !cfg.showBosses;
			case HOSTILE -> cfg.showHostiles = !cfg.showHostiles;
			case NEUTRAL -> cfg.showNeutrals = !cfg.showNeutrals;
			case PASSIVE -> cfg.showPassives = !cfg.showPassives;
			case ITEM -> cfg.showItems = !cfg.showItems;
		}
		SeedMapConfig.save();
	}

	public static Category categoryOf(Entity e) {
		if (e instanceof Player) {
			return Category.PLAYER;
		}
		if (e instanceof ItemEntity) {
			return Category.ITEM;
		}
		if (e instanceof EnderDragon || e instanceof WitherBoss) {
			return Category.BOSS;
		}
		if (e instanceof Enemy) {
			return Category.HOSTILE;
		}
		if (e instanceof NeutralMob) {
			return Category.NEUTRAL;
		}
		if (e instanceof LivingEntity) {
			return Category.PASSIVE;
		}
		return null;
	}

	public static String iconOf(Entity e, Category cat) {
		if (cat == Category.PLAYER || cat == Category.ITEM) {
			return cat.iconId();
		}
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
		String id = switch (path) {
			case "zombie", "husk", "drowned", "zombie_villager", "zombified_piglin" -> "mob:zombie";
			case "skeleton", "stray", "bogged", "wither_skeleton" -> "mob:skeleton";
			case "creeper" -> "mob:creeper";
			case "spider", "cave_spider" -> "mob:spider";
			case "enderman" -> "mob:enderman";
			case "pig" -> "mob:pig";
			case "cow", "mooshroom" -> "mob:cow";
			case "sheep" -> "mob:sheep";
			case "chicken" -> "mob:chicken";
			case "villager", "wandering_trader" -> "mob:villager";
			case "wolf" -> "mob:wolf";
			case "horse", "donkey", "mule", "skeleton_horse", "zombie_horse" -> "mob:horse";
			case "slime", "magma_cube" -> "mob:slime";
			case "blaze" -> "mob:blaze";
			case "witch" -> "mob:witch";
			case "bat" -> "mob:bat";
			case "cod", "salmon", "tropical_fish", "pufferfish" -> "mob:fish";
			default -> cat.iconId();
		};
		return Icons.has(id) ? id : cat.iconId();
	}

	/** Entities to show (already filtered by the user's category switches). */
	public static List<Mob> collect(Minecraft mc, ClientLevel level, float pt, double maxDist) {
		List<Mob> out = new ArrayList<>();
		Player self = mc.player;
		for (Entity e : level.entitiesForRendering()) {
			if (e == self || e.isRemoved()) {
				continue;
			}
			Category c = categoryOf(e);
			if (c == null || !enabled(c)) {
				continue;
			}
			if (e instanceof LivingEntity le && le.isInvisible() && c != Category.PLAYER) {
				continue;
			}
			double dx = e.getX(pt) - self.getX(pt), dz = e.getZ(pt) - self.getZ(pt);
			if (maxDist > 0 && dx * dx + dz * dz > maxDist * maxDist) {
				continue;
			}
			float yaw = e instanceof LivingEntity le ? le.getYHeadRot() : e.getYRot();
			out.add(new Mob(e, c, iconOf(e, c), e.getX(pt), e.getZ(pt), e.getY(pt) - self.getY(pt), yaw, e.getName()));
		}
		return out;
	}

	/**
	 * Draws one mob at (sx, sy) in GUI px: its icon (or a coloured dot), a facing tick, and a small arrow when it is well
	 * above / below you. fdx/fdy is the on-screen direction of "forward" for this entity (unit vector).
	 */
	public static void draw(GuiGraphicsExtractor g, Mob m, double sx, double sy, float size, double fdx, double fdy) {
		SeedMapConfig cfg = SeedMapConfig.get();
		float drawn = size;
		if (cfg.mobIcons) {
			drawn = Icons.snappedSize(m.icon, size);
			Icons.draw(g, m.icon, sx, sy, size);
		} else {
			int r = Math.max(2, Math.round(size / 3));
			int ix = (int) Math.round(sx), iy = (int) Math.round(sy);
			g.fill(ix - r - 1, iy - r - 1, ix + r + 2, iy + r + 2, 0xFF101010);
			g.fill(ix - r, iy - r, ix + r + 1, iy + r + 1, m.cat.color);
		}
		if (cfg.mobFacing && m.cat != Category.ITEM) {
			double r = drawn / 2.0 + 2.0;
			int fx = (int) Math.round(sx + fdx * r), fy = (int) Math.round(sy + fdy * r);
			g.fill(fx - 1, fy - 1, fx + 2, fy + 2, 0xFF101010);
			g.fill(fx, fy, fx + 1, fy + 1, 0xFFFFFFFF);
		}
		if (cfg.mobHeightMarkers && Math.abs(m.dy) > 4.5 && m.cat != Category.ITEM) {
			int bx = (int) Math.round(sx + drawn / 2.0), by = (int) Math.round(sy - drawn / 2.0);
			boolean up = m.dy > 0;
			int col = up ? 0xFFFFFFFF : 0xFFFFC040;
			for (int row = 0; row < 3; row++) {
				int half = up ? row : 2 - row;
				int y = up ? by + row - 1 : by + row - 1;
				g.fill(bx - half - 1, y, bx + half + 2, y + 1, 0xFF101010);
			}
			for (int row = 0; row < 3; row++) {
				int half = up ? row : 2 - row;
				g.fill(bx - half, by + row - 1, bx + half + 1, by + row, col);
			}
		}
	}
}
