package com.glchd.playeresp;

import com.glchd.playeresp.PlayerEspClient.Target;
import com.glchd.playeresp.ui.Ui;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Floating labels above players, mobs and dropped items, drawn on the HUD layer so they always show through walls.
 *
 * <p>Each frame the world point above the entity's render-interpolated position is projected through the exact camera
 * the world was drawn with ({@link EspView}), so labels follow the entity as smoothly as the boxes do. Labels are a
 * dark rounded card with a coloured top edge (the menu's style), shrink a little with distance, nearest ones win
 * overlaps, and slots are pooled so nothing is allocated per entity besides the label strings.
 *
 * <p>When tag stacking is on, entities of the same type that sit close together (or whose labels would overlap on
 * screen) share one tag, like "Zombie x12".
 */
public final class EspLabels {
	/** One label slot, reused frame to frame. */
	private static final class Label {
		Entity entity;
		Target target;
		double dist;
		int accent;
		int textColor;
		String title = "";
		String distText = "";
		String hpText = "";
		boolean health;
		float hpFrac;
		float x, y;
		float scale;
		int w, h, titleW, distW, barW;
		float left, top, sw, sh;
		boolean placed;
		/** World position used for clustering and the label anchor (interpolated). */
		double wx, wy, wz;
		/** How many entities this tag represents (1 = a single entity). */
		int stackCount = 1;
		/** For item clusters: total items across every stack. */
		int itemTotal;
		/** Agreed display name for a stacked tag, or null to take it from the entity. */
		String stackName;
	}

	private static Label[] pool = new Label[64];
	private static int count;

	/** Last frame's drawn titles, for the client game test (and nothing in the game itself). */
	public static final List<String> debugTitles = new ArrayList<>();
	public static int debugLabelCount;

	private EspLabels() {
	}

	private static Label slot() {
		if (count == pool.length) {
			pool = Arrays.copyOf(pool, pool.length * 2);
		}
		Label l = pool[count];
		if (l == null) {
			l = pool[count] = new Label();
		}
		l.stackCount = 1;
		l.itemTotal = 0;
		l.stackName = null;
		l.health = false;
		count++;
		return l;
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		PespConfig c = PespConfig.get();
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer self = mc.player;
		ClientLevel level = mc.level;
		if (!c.enabled || self == null || level == null) return;
		if (!c.playerLabels && !c.mobLabels && !c.itemLabels) return;
		if (!EspView.begin(mc)) return;
		int gw = g.guiWidth();
		int gh = g.guiHeight();
		double toGuiX = gw / EspView.width;
		double toGuiY = gh / EspView.height;
		double r2 = c.radius * c.radius;
		Entity cameraEntity = mc.getCameraEntity();
		count = 0;

		for (Entity e : level.entitiesForRendering()) {
			if (e == self || e == cameraEntity || !e.isAlive()) continue;
			boolean inRange = self.distanceToSqr(e) <= r2;
			Target t;
			if (e instanceof Player) {
				if (!c.players || !c.playerLabels || (!inRange && c.rangeLimitsEntities)) continue;
				t = Target.PLAYERS;
			} else if (e instanceof Mob) {
				if (!c.mobLabels || (!inRange && c.rangeLimitsEntities)) continue;
				t = PlayerEspClient.trackedMob(e, c);
				if (t == null) continue;
			} else if (e instanceof ItemEntity item) {
				if (!c.items || !c.itemLabels || !inRange || !PlayerEspClient.matchesItemFilter(item.getItem())) continue;
				t = Target.ITEMS;
			} else {
				continue;
			}
			float pt = EspView.partialTick(mc, delta, e);
			double x = Mth.lerp(pt, e.xOld, e.getX());
			double y = Mth.lerp(pt, e.yOld, e.getY());
			double z = Mth.lerp(pt, e.zOld, e.getZ());
			double dx = x - EspView.camX, dy = y + e.getBbHeight() * 0.5 - EspView.camY, dz = z - EspView.camZ;
			double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double above = t == Target.ITEMS ? 0.45 : 0.3;
			if (!EspView.project(x, y + e.getBbHeight() + above, z)) continue;
			double px = EspView.sx * toGuiX;
			double py = EspView.sy * toGuiY;
			if (px < -120 || px > gw + 120 || py < -60 || py > gh + 60) continue;
			Label l = slot();
			l.entity = e;
			l.target = t;
			l.dist = dist;
			l.x = (float) px;
			l.y = (float) py;
			l.wx = x;
			l.wy = y;
			l.wz = z;
			if (e instanceof ItemEntity item) {
				l.itemTotal = item.getItem().getCount();
			}
		}

		if (c.tagStacking) {
			mergeClusters(c, mc, toGuiX, toGuiY);
		}

		// nearest first (insertion sort: small n, no allocation)
		for (int i = 1; i < count; i++) {
			Label k = pool[i];
			int j = i - 1;
			while (j >= 0 && pool[j].dist > k.dist) {
				pool[j + 1] = pool[j];
				j--;
			}
			pool[j + 1] = k;
		}

		int n = Math.min(count, c.maxLabels);
		Font font = mc.font;
		debugTitles.clear();
		for (int i = 0; i < n; i++) {
			Label l = pool[i];
			fill(l, c, font);
			debugTitles.add(l.title);
			// readable up close, a bit smaller far away (never below 60 %)
			l.scale = c.labelScale * (float) Math.clamp(1.0 - (l.dist - 6.0) / 90.0, 0.6, 1.0);
			l.sw = l.w * l.scale;
			l.sh = l.h * l.scale;
			l.left = l.x - l.sw / 2f;
			l.top = l.y - l.sh - 2f;
			// stack upward instead of piling on top of a nearer label
			for (int tries = 0; tries < 12; tries++) {
				Label hit = null;
				for (int j = 0; j < i; j++) {
					Label r = pool[j];
					if (r.placed && l.left < r.left + r.sw + 1 && l.left + l.sw + 1 > r.left && l.top < r.top + r.sh + 1 && l.top + l.sh + 1 > r.top) {
						hit = r;
						break;
					}
				}
				if (hit == null) break;
				l.top = hit.top - l.sh - 2f;
			}
			l.placed = true;
		}
		debugLabelCount = n;
		for (int i = n - 1; i >= 0; i--) { // far first, near on top
			draw(g, font, pool[i]);
		}
		for (int i = 0; i < count; i++) {
			Label l = pool[i];
			l.entity = null; // do not keep entities alive between frames
			l.placed = false;
			l.stackName = null;
		}
	}

	/**
	 * Merge same-type labels that are within the cluster distance, or whose on-screen cards would overlap,
	 * into one tag with a count.
	 */
	private static void mergeClusters(PespConfig c, Minecraft mc, double toGuiX, double toGuiY) {
		if (count < 2) return;
		int[] parent = new int[count];
		for (int i = 0; i < count; i++) parent[i] = i;
		double dMax2 = (double) c.clusterDistance * (double) c.clusterDistance;
		// Rough on-screen card size, used only to decide whether two tags would pile up.
		final float approxW = 90f, approxH = 22f;
		for (int i = 0; i < count; i++) {
			Label a = pool[i];
			if (!TagStack.canStack(a.entity, c)) continue;
			for (int j = i + 1; j < count; j++) {
				Label b = pool[j];
				if (!TagStack.same(a.entity, b.entity, c)) continue;
				double dx = a.wx - b.wx, dy = a.wy - b.wy, dz = a.wz - b.wz;
				boolean close = dx * dx + dy * dy + dz * dz <= dMax2;
				boolean overlap = false;
				if (c.clusterByOverlap) {
					float al = a.x - approxW / 2f, at = a.y - approxH - 2f;
					float bl = b.x - approxW / 2f, bt = b.y - approxH - 2f;
					overlap = al < bl + approxW + 1 && al + approxW + 1 > bl && at < bt + approxH + 1 && at + approxH + 1 > bt;
				}
				if (close || overlap) TagStack.union(parent, i, j);
			}
		}

		int[] size = new int[count];
		int[] rootOf = new int[count];
		for (int i = 0; i < count; i++) {
			rootOf[i] = TagStack.find(parent, i);
			size[rootOf[i]]++;
		}

		boolean[] drop = new boolean[count];
		for (int i = 0; i < count; i++) {
			if (rootOf[i] != i) continue;
			if (size[i] < c.minStackCount) continue;
			// Keep the member nearest the camera as the slot; fold the others into it.
			int keep = -1;
			double best = Double.POSITIVE_INFINITY;
			for (int j = 0; j < count; j++) {
				if (rootOf[j] != i) continue;
				if (pool[j].dist < best) {
					best = pool[j].dist;
					keep = j;
				}
			}
			if (keep < 0) continue;
			foldInto(pool[keep], i, rootOf, size[i], c, mc, toGuiX, toGuiY);
			for (int j = 0; j < count; j++) {
				if (rootOf[j] == i && j != keep) drop[j] = true;
			}
		}

		int w = 0;
		for (int i = 0; i < count; i++) {
			if (drop[i]) continue;
			Label l = pool[i];
			pool[i] = pool[w];
			pool[w] = l;
			w++;
		}
		count = w;
	}

	private static void foldInto(Label keep, int root, int[] rootOf, int n, PespConfig c, Minecraft mc, double toGuiX, double toGuiY) {
		double sx = 0, sy = 0, sz = 0;
		double top = Double.NEGATIVE_INFINITY;
		double hp = 0, max = 0;
		int itemTotal = 0;
		String agreed = null;
		boolean namesAgree = true;
		String typeName = null;
		for (int j = 0; j < count; j++) {
			if (rootOf[j] != root) continue;
			Label m = pool[j];
			Entity e = m.entity;
			sx += m.wx;
			sy += m.wy;
			sz += m.wz;
			double topY = m.wy + e.getBbHeight();
			if (topY > top) top = topY;
			if (e instanceof LivingEntity le) {
				hp += le.getHealth() + le.getAbsorptionAmount();
				max += Math.max(1f, le.getMaxHealth());
			}
			if (e instanceof ItemEntity item) {
				itemTotal += item.getItem().getCount();
				String name = item.getItem().getHoverName().getString();
				if (agreed == null) agreed = name;
				else if (!agreed.equals(name)) namesAgree = false;
				if (typeName == null) typeName = new ItemStack(item.getItem().getItem()).getHoverName().getString();
			} else {
				String name = e.getName().getString();
				if (agreed == null) agreed = name;
				else if (!agreed.equals(name)) namesAgree = false;
				if (typeName == null) typeName = e.getType().getDescription().getString();
			}
		}
		keep.stackCount = n;
		keep.itemTotal = itemTotal;
		keep.stackName = namesAgree && agreed != null ? agreed : (typeName != null ? typeName : agreed);
		keep.wx = sx / n;
		keep.wy = sy / n;
		keep.wz = sz / n;
		if (max > 0) {
			keep.health = true;
			keep.hpFrac = Math.clamp((float) ((hp / n) / Math.max(1.0, max / n)), 0f, 1f);
			keep.hpText = (int) Math.ceil(hp / n) + "/" + (int) Math.ceil(max / n);
		}
		double above = keep.target == Target.ITEMS ? 0.45 : 0.3;
		double anchorY = top + above;
		double dx = keep.wx - EspView.camX, dy = keep.wy + 0.5 - EspView.camY, dz = keep.wz - EspView.camZ;
		keep.dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (EspView.project(keep.wx, anchorY, keep.wz)) {
			keep.x = (float) (EspView.sx * toGuiX);
			keep.y = (float) (EspView.sy * toGuiY);
		}
	}

	private static void fill(Label l, PespConfig c, Font font) {
		Entity e = l.entity;
		l.distText = (int) Math.round(l.dist) + "m";
		if (l.target == Target.ITEMS) {
			ItemStack stack = ((ItemEntity) e).getItem();
			String name = l.stackName != null ? l.stackName : stack.getHoverName().getString();
			int total = l.stackCount >= 2 ? l.itemTotal : stack.getCount();
			if (l.stackCount >= 2) {
				l.title = name + " x" + total + " (" + l.stackCount + " stacks)";
			} else {
				l.title = total > 1 ? name + " x" + total : name;
			}
			l.accent = PlayerEspClient.itemColor(stack);
			l.textColor = l.accent;
			l.health = false;
		} else {
			String name = l.stackName != null ? l.stackName : e.getName().getString();
			if (l.stackCount >= 2) {
				l.title = c.stackFullName ? name + " x" + l.stackCount : "x" + l.stackCount;
			} else {
				// players: their name; mobs: the name tag if it has one, otherwise the mob type ("Zombie")
				l.title = name;
			}
			l.accent = 0xFF000000 | c.color(l.target);
			l.textColor = 0xFFFFFFFF;
			if (l.stackCount < 2) {
				LivingEntity le = (LivingEntity) e;
				float hp = le.getHealth() + le.getAbsorptionAmount();
				float max = Math.max(1f, le.getMaxHealth());
				l.health = true;
				l.hpFrac = Math.clamp(le.getHealth() / max, 0f, 1f);
				l.hpText = (int) Math.ceil(hp) + "/" + (int) Math.ceil(max);
			}
			// stacked tags already have average health filled in by mergeClusters
		}
		l.titleW = font.width(l.title);
		l.distW = font.width(l.distText);
		int row1 = l.titleW + 5 + l.distW;
		int row2 = 0;
		if (l.health) {
			l.barW = Math.max(34, Math.min(70, row1 - 4 - font.width(l.hpText)));
			row2 = l.barW + 4 + font.width(l.hpText);
		}
		l.w = Math.max(row1, row2) + 10;
		l.h = 5 + 10 + (l.health ? 8 : 0);
	}

	private static void draw(GuiGraphicsExtractor g, Font font, Label l) {
		float fade = (float) Math.clamp(1.15 - l.dist / 160.0, 0.65, 1.0);
		g.pose().pushMatrix();
		g.pose().translate(l.left, l.top);
		g.pose().scale(l.scale, l.scale);
		int w = l.w, h = l.h;
		Ui.rr(g, 0, 0, w, h, 3, Ui.alpha(0xD8101016, fade));
		Ui.rr(g, 3, 0, w - 6, 1, 0, Ui.alpha(l.accent, fade));
		int row1 = l.titleW + 5 + l.distW;
		int tx = (w - row1) / 2;
		g.text(font, l.title, tx, 3, Ui.alpha(l.textColor, fade), true);
		g.text(font, l.distText, tx + l.titleW + 5, 3, Ui.alpha(0xFFA9A9BC, fade), false);
		if (l.health) {
			int row2 = l.barW + 4 + font.width(l.hpText);
			int bx = (w - row2) / 2;
			int by = 14;
			int hc = Ui.mix(0xFFFF5555, 0xFF55E07A, l.hpFrac);
			Ui.rr(g, bx, by + 1, l.barW, 4, 1, Ui.alpha(0xFF2B2B38, fade));
			if (l.hpFrac > 0) {
				Ui.rr(g, bx, by + 1, Math.max(2, (int) (l.barW * l.hpFrac)), 4, 1, Ui.alpha(hc, fade));
			}
			g.text(font, l.hpText, bx + l.barW + 4, by - 1, Ui.alpha(0xFFD0D0DC, fade), false);
		}
		g.pose().popMatrix();
	}
}
