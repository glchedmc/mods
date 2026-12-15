package dev.glchd.obscontrol;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.item.ItemStack;

/** Watches the game for clip-worthy moments (game thread only) and hands them to Clips. */
public final class Events {
	private static int ticks;
	private static boolean wasDead;
	private static float lastHp = -1;
	private static long lowArmedAt;
	private static double peakFall, prevFall, hpAtFall;
	private static long fallEvalAt;
	private static double fallPeakForEval, fallHpBefore;
	private static long lastActionAt;
	private static Map<String, Integer> rareBefore = new HashMap<>();
	private static final Set<UUID> DEAD_PLAYERS = new HashSet<>();
	private static final Set<Integer> DEAD_BOSSES = new HashSet<>();

	private Events() {
	}

	private static void reset() {
		ticks = 0;
		wasDead = false;
		lastHp = -1;
		lowArmedAt = 0;
		peakFall = 0;
		prevFall = 0;
		fallEvalAt = 0;
		rareBefore = new HashMap<>();
		DEAD_PLAYERS.clear();
		DEAD_BOSSES.clear();
	}

	// ---- hooks from mixins / chat (game thread)
	public static void advancement() {
		Clips.event(ClipEvent.ADVANCEMENT);
	}

	public static void totemPop() {
		Clips.event(ClipEvent.TOTEM);
	}

	/** Server death messages: "<victim> was slain by <me>" and friends. */
	public static void onGameMessage(Component message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !(message.getContents() instanceof TranslatableContents tc)) {
			return;
		}
		String key = tc.getKey();
		Object[] args = tc.getArgs();
		if (key.startsWith("death.attack.") && args.length >= 2) {
			String me = mc.player.getName().getString();
			String victim = text(args[0]);
			String killer = text(args[1]);
			if (!victim.equals(me) && !victim.isEmpty() && killer.contains(me)) {
				Clips.event(ClipEvent.PLAYER_KILL);
			}
		}
	}

	private static String text(Object o) {
		return o instanceof Component c ? c.getString() : String.valueOf(o);
	}

	// ---- per tick
	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			reset();
			return;
		}
		ticks++;
		long now = System.currentTimeMillis();
		float hp = p.getHealth();
		boolean settled = ticks > 80;

		if (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()) {
			lastActionAt = now;
		}

		// death
		boolean dead = p.isDeadOrDying() || mc.gui.screen() instanceof DeathScreen;
		if (dead && !wasDead && settled) {
			Clips.event(ClipEvent.DEATH);
		}
		wasDead = dead;
		if (dead) {
			lowArmedAt = 0;
			lastHp = hp;
			return;
		}

		// low health and still alive three seconds later
		float limit = ObsConfig.get().lowHealthHearts * 2f;
		if (settled && lastHp > limit && hp <= limit && hp > 0) {
			lowArmedAt = now;
		}
		if (lowArmedAt > 0 && now - lowArmedAt >= 3000) {
			lowArmedAt = 0;
			Clips.event(ClipEvent.LOW_HEALTH);
		}
		lastHp = hp;

		// near-miss fall: remember the longest fall, judge it shortly after landing
		double fd = p.fallDistance;
		if (fd > 3 && prevFall <= 3) {
			hpAtFall = hp;
			peakFall = fd;
		} else if (fd > peakFall) {
			peakFall = fd;
		}
		if (fd == 0 && prevFall > 0 && peakFall >= 10 && fallEvalAt == 0 && !p.isCreative() && !p.hasEffect(MobEffects.SLOW_FALLING)) {
			fallEvalAt = now + 800;
			fallPeakForEval = peakFall;
			fallHpBefore = hpAtFall;
		}
		if (fd == 0 && fallEvalAt == 0) {
			peakFall = 0;
		}
		prevFall = fd;
		if (fallEvalAt > 0 && now >= fallEvalAt) {
			fallEvalAt = 0;
			peakFall = 0;
			double lost = fallHpBefore - hp;
			boolean barely = fallPeakForEval >= 10 && hp <= 6 && lost > 0;
			boolean clutch = fallPeakForEval >= 20 && lost <= 2;
			if (settled && hp > 0 && (barely || clutch)) {
				Clips.event(ClipEvent.NEAR_MISS);
			}
		}

		// rare item pickups (not while a menu is open, so moving items around never counts)
		if (ticks % 2 == 0) {
			Map<String, Integer> now2 = rareCounts(p);
			if (settled && mc.gui.screen() == null) {
				for (Map.Entry<String, Integer> e : now2.entrySet()) {
					if (e.getValue() > rareBefore.getOrDefault(e.getKey(), 0)) {
						Clips.event(ClipEvent.RARE_ITEM);
						break;
					}
				}
			}
			rareBefore = now2;
		}

		// other players and bosses
		if (ticks % 4 == 0) {
			scanEntities(mc, p, now);
		}
	}

	private static Map<String, Integer> rareCounts(LocalPlayer p) {
		Map<String, Integer> m = new HashMap<>();
		int size = p.getInventory().getContainerSize();
		for (int i = 0; i < size; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.isEmpty()) {
				continue;
			}
			String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
			String cat = null;
			if (path.startsWith("netherite_")) {
				cat = "netherite";
			} else if (path.equals("elytra") || path.equals("totem_of_undying") || path.equals("enchanted_golden_apple")) {
				cat = path;
			}
			if (cat != null) {
				m.merge(cat, s.getCount(), Integer::sum);
			}
		}
		return m;
	}

	private static void scanEntities(Minecraft mc, LocalPlayer p, long now) {
		Set<UUID> alive = new HashSet<>();
		for (AbstractClientPlayer o : mc.level.players()) {
			if (o == p) {
				continue;
			}
			UUID id = o.getUUID();
			if (o.isDeadOrDying()) {
				if (DEAD_PLAYERS.add(id) && o.distanceTo(p) < 12 && now - lastActionAt < 3500) {
					Clips.event(ClipEvent.PLAYER_KILL);
				}
			} else {
				alive.add(id);
			}
		}
		DEAD_PLAYERS.removeIf(alive::contains);
		for (Entity e : mc.level.entitiesForRendering()) {
			if ((e instanceof EnderDragon || e instanceof WitherBoss) && ((LivingEntity) e).isDeadOrDying()) {
				if (DEAD_BOSSES.add(e.getId()) && e.distanceTo(p) < 160) {
					Clips.event(ClipEvent.BOSS_KILL);
				}
			}
		}
	}
}
