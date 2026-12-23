package dev.glchd.snowballstats.client;

import dev.glchd.snowballstats.core.SnowConfig;
import dev.glchd.snowballstats.core.SnowballStats;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Watches the client world for the local player's snowballs and feeds the pure-Java {@link SnowballStats}. */
public final class Tracker {
	public static final SnowballStats STATS = new SnowballStats();
	private static final Set<Integer> seen = new HashSet<>();
	private static boolean statsLoaded;
	private static boolean dirty;
	private static int saveTimer;
	private static @Nullable Object lastLevel;

	private Tracker() {
	}

	public static void ensureLoaded() {
		if (!statsLoaded) {
			SnowballFightStatsClient.config().applyStats(STATS);
			statsLoaded = true;
		}
	}

	private static boolean mine(Snowball s, Minecraft mc) {
		Entity owner = s.getOwner();
		return owner != null && mc.player != null && owner == mc.player;
	}

	public static void tick(Minecraft mc) {
		ensureLoaded();
		if (mc.level != lastLevel) {
			lastLevel = mc.level;
			seen.clear();
			STATS.clearFlights();
		}
		if (mc.level == null || mc.player == null) {
			return;
		}
		Set<Integer> present = new HashSet<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof Snowball s && mine(s, mc)) {
				present.add(s.getId());
				if (seen.add(s.getId())) {
					if (STATS.onThrow(s.getId())) {
						dirty = true;
					}
				}
			}
		}
		for (int id : seen) {
			if (!present.contains(id)) {
				Entity e = mc.level.getEntity(id);
				// Still loaded but gone from the list, or removed because its chunk unloaded: outcome unknown.
				boolean unloaded = e != null && (e.getRemovalReason() == null || !e.getRemovalReason().shouldDestroy());
				STATS.onGone(id, unloaded);
			}
		}
		seen.retainAll(present);
		STATS.tick();
		if (++saveTimer >= 100 && dirty) {
			save();
		}
	}

	/** Called by the mixin when a snowball's onHit runs on the client. */
	public static void onSnowballHit(Snowball s, HitResult result) {
		try {
			Minecraft mc = Minecraft.getInstance();
			SnowConfig c = SnowballFightStatsClient.config();
			if (!c.enabled || mc.level == null || !mc.level.isClientSide() || !mine(s, mc)) {
				return;
			}
			ensureLoaded();
			seen.add(s.getId());
			if (result instanceof EntityHitResult eh && eh.getEntity() instanceof LivingEntity target && target != mc.player) {
				if (target instanceof net.minecraft.world.entity.player.Player || c.countMobHits) {
					if (STATS.onHit(s.getId()) == SnowballStats.Result.HIT) {
						dirty = true;
						effects(mc, target, c);
					}
				} else if (STATS.onMiss(s.getId()) == SnowballStats.Result.MISS) {
					dirty = true;
				}
			} else if (result instanceof BlockHitResult || result instanceof EntityHitResult) {
				if (STATS.onMiss(s.getId()) == SnowballStats.Result.MISS) {
					dirty = true;
				}
			}
		} catch (Throwable t) {
			SnowballFightStatsClient.LOGGER.debug("snowball hit hook failed: {}", t.toString());
		}
	}

	private static void effects(Minecraft mc, LivingEntity target, SnowConfig c) {
		if (mc.level == null) {
			return;
		}
		double x = target.getX(), y = target.getY() + target.getBbHeight() * 0.6, z = target.getZ();
		if (c.hitParticles) {
			for (int i = 0; i < 18; i++) {
				double a = Math.random() * Math.PI * 2, sp = 0.08 + Math.random() * 0.18;
				mc.level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, Math.cos(a) * sp, 0.05 + Math.random() * 0.15, Math.sin(a) * sp);
			}
			for (int i = 0; i < 6; i++) {
				mc.level.addParticle(ParticleTypes.GLOW, x + (Math.random() - 0.5) * 0.6, y + (Math.random() - 0.5) * 0.6, z + (Math.random() - 0.5) * 0.6, 0, 0.02, 0);
			}
		}
		if (c.hitSound) {
			float pitch = 1.2f + Math.min(8, STATS.streak) * 0.06f;
			Ver.ui(SoundEvents.AMETHYST_BLOCK_CHIME, pitch, 0.7f);
		}
	}

	public static void reset() {
		ensureLoaded();
		STATS.reset();
		save();
	}

	public static void save() {
		ensureLoaded();
		SnowConfig c = SnowballFightStatsClient.config();
		c.storeStats(STATS);
		SnowballFightStatsClient.saveConfig();
		dirty = false;
		saveTimer = 0;
	}
}
