package com.glchd.playeresp;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

/** Helpers for stacking ESP tags of the same mob or item when they sit in the same spot. */
public final class TagStack {
	private TagStack() {
	}

	/** Whether this entity is allowed to share a tag with others of its kind. */
	public static boolean canStack(Entity e, PespConfig c) {
		if (!c.tagStacking || e == null) return false;
		if (e instanceof Player) return c.stackPlayers;
		if (e instanceof ItemEntity) return c.stackItems;
		return e instanceof Mob;
	}

	/** Same-type key: mob type, item type, or "any player". */
	public static Object key(Entity e) {
		if (e instanceof ItemEntity item) return item.getItem().getItem();
		if (e instanceof Player) return Player.class;
		return e.getType();
	}

	public static boolean same(Entity a, Entity b, PespConfig c) {
		return canStack(a, c) && canStack(b, c) && key(a) == key(b);
	}

	public static int find(int[] p, int i) {
		int r = i;
		while (p[r] != r) r = p[r];
		while (p[i] != i) {
			int n = p[i];
			p[i] = r;
			i = n;
		}
		return r;
	}

	public static void union(int[] p, int a, int b) {
		a = find(p, a);
		b = find(p, b);
		if (a != b) p[a] = b;
	}
}
