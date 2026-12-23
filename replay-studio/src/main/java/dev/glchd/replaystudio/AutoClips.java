package dev.glchd.replaystudio;

import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.replay.Playback;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Client-side triggers that save a clip from the rolling buffer a few seconds after: a kill (an entity you hit dies, or a
 * death message naming you as the killer), your death, a goal/challenge advancement toast, and breaking a rare ore you
 * were mining. Each has a toggle; all share one cooldown.
 */
public final class AutoClips {
	private static final Set<String> RARE = Set.of("diamond_ore", "deepslate_diamond_ore", "ancient_debris", "emerald_ore", "deepslate_emerald_ore");
	private static boolean wasDead;
	private static int ticks;
	private static int lastHitId = Integer.MIN_VALUE;
	private static long lastHitAt;
	private static @Nullable BlockPos minePos;
	private static @Nullable Block mineBlock;
	private static long mineAt;
	private static String pending = "";
	private static long pendingAt;
	private static long pendingTrigger;

	private AutoClips() {
	}

	private static boolean on() {
		Config c = Config.get();
		return c.enabled && c.autoClips && c.clipBuffer && !Playback.active();
	}

	/** Queue a save; the clip is cut autoDelay seconds later so the aftermath is in it. */
	public static void trigger(String reason) {
		if (!on() || !pending.isEmpty()) {
			return;
		}
		pending = reason;
		pendingTrigger = System.nanoTime();
		pendingAt = System.currentTimeMillis() + Config.get().autoDelay * 1000L;
	}

	public static void onAttack(Entity e) {
		lastHitId = e.getId();
		lastHitAt = System.currentTimeMillis();
	}

	public static void advancement(boolean big) {
		if (Config.get().autoAdvancement && big) {
			trigger("advancement");
		}
	}

	public static void onGameMessage(Component message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !Config.get().autoKill || !(message.getContents() instanceof TranslatableContents tc)) {
			return;
		}
		Object[] args = tc.getArgs();
		if (tc.getKey().startsWith("death.attack.") && args.length >= 2) {
			String me = mc.player.getName().getString();
			String victim = args[0] instanceof Component c ? c.getString() : String.valueOf(args[0]);
			String killer = args[1] instanceof Component c ? c.getString() : String.valueOf(args[1]);
			if (!victim.equals(me) && killer.contains(me)) {
				trigger("kill");
			}
		}
	}

	public static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			ticks = 0;
			wasDead = false;
			minePos = null;
			return;
		}
		ticks++;
		long now = System.currentTimeMillis();
		Config c = Config.get();
		if (!pending.isEmpty() && now >= pendingAt) {
			String r = pending;
			pending = "";
			// Window ends at the event (+ optional post-roll autoDelay), never at a later "current" moment.
			long end = pendingTrigger + Config.get().autoDelay * 1_000_000_000L;
			Capture.saveClipAt(r, false, Math.min(end, System.nanoTime()));
		}
		if (!on() || ticks < 60) {
			return;
		}
		boolean dead = p.isDeadOrDying() || mc.gui.screen() instanceof DeathScreen;
		if (dead && !wasDead && c.autoDeath) {
			trigger("death");
		}
		wasDead = dead;

		if (c.autoKill && lastHitId != Integer.MIN_VALUE) {
			if (now - lastHitAt > 4000) {
				lastHitId = Integer.MIN_VALUE;
			} else {
				Entity e = mc.level.getEntity(lastHitId);
				if (e instanceof LivingEntity le && le.isDeadOrDying()) {
					lastHitId = Integer.MIN_VALUE;
					trigger("kill");
				}
			}
		}

		if (c.autoOre) {
			HitResult hr = mc.hitResult;
			if (mc.options.keyAttack.isDown() && hr instanceof BlockHitResult bh && hr.getType() == HitResult.Type.BLOCK) {
				Block b = mc.level.getBlockState(bh.getBlockPos()).getBlock();
				if (RARE.contains(BuiltInRegistries.BLOCK.getKey(b).getPath())) {
					minePos = bh.getBlockPos().immutable();
					mineBlock = b;
					mineAt = now;
				}
			}
			if (minePos != null) {
				if (mc.level.getBlockState(minePos).getBlock() != mineBlock) {
					String name = BuiltInRegistries.BLOCK.getKey(mineBlock).getPath().replace("deepslate_", "").replace("_ore", "");
					minePos = null;
					trigger(name);
				} else if (now - mineAt > 1500) {
					minePos = null;
				}
			}
		}
	}
}
