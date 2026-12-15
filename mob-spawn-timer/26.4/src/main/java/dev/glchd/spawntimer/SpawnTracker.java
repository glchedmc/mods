package dev.glchd.spawntimer;

import dev.glchd.spawntimer.mixin.BaseSpawnerAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/** Scans loaded spawners and optionally estimates the cycle from mobs that appear nearby. */
public final class SpawnTracker {
	public record Reading(
		BlockPos pos,
		String mobName,
		@Nullable EntityType<?> type,
		int delayTicks,
		int minDelay,
		int maxDelay,
		int range,
		boolean estimated,
		boolean inRange
	) {
	}

	private static final class Watch {
		Set<Integer> seenIds = new HashSet<>();
		long lastSpawnGameTime = -1;
		int lastDelay = -1;
		int estimatedCycle = 500;
		int samples;
	}

	private static final Map<BlockPos, Watch> WATCHES = new HashMap<>();
	private static final List<Reading> LAST = new ArrayList<>();
	private static @Nullable Level lastLevel;

	private SpawnTracker() {
	}

	public static List<Reading> current() {
		return LAST;
	}

	public static void tick(Minecraft mc) {
		LAST.clear();
		if (mc.level == null || mc.player == null || !SpawnTimerConfig.get().enabled) {
			WATCHES.clear();
			lastLevel = null;
			return;
		}
		if (lastLevel != mc.level) {
			WATCHES.clear();
			lastLevel = mc.level;
		}
		Level level = mc.level;
		int radius = SpawnTimerConfig.get().radius;
		int cx = SectionPos.blockToSectionCoord(Mth.floor(mc.player.getX()));
		int cz = SectionPos.blockToSectionCoord(Mth.floor(mc.player.getZ()));
		int chunkR = Math.max(1, (radius + 15) / 16);
		Set<BlockPos> still = new HashSet<>();
		for (int x = cx - chunkR; x <= cx + chunkR; x++) {
			for (int z = cz - chunkR; z <= cz + chunkR; z++) {
				if (!level.hasChunk(x, z)) {
					continue;
				}
				LevelChunk chunk = level.getChunk(x, z);
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof SpawnerBlockEntity spawner)) {
						continue;
					}
					BlockPos pos = be.getBlockPos();
					if (mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > (double) radius * radius) {
						continue;
					}
					still.add(pos.immutable());
					LAST.add(read(mc, level, spawner));
				}
			}
		}
		WATCHES.keySet().removeIf(p -> !still.contains(p));
	}

	private static Reading read(Minecraft mc, Level level, SpawnerBlockEntity block) {
		BaseSpawner spawner = block.getSpawner();
		BaseSpawnerAccessor acc = (BaseSpawnerAccessor) (Object) spawner;
		int delay = acc.spawntimer$getSpawnDelay();
		int min = acc.spawntimer$getMinSpawnDelay();
		int max = acc.spawntimer$getMaxSpawnDelay();
		int range = acc.spawntimer$getRequiredPlayerRange();
		Entity display = spawner.getOrCreateDisplayEntity(level, block.getBlockPos());
		EntityType<?> type = display != null ? display.getType() : null;
		String name = type != null ? type.getDescription().getString() : "Unknown mob";
		double px = block.getBlockPos().getX() + 0.5;
		double py = block.getBlockPos().getY() + 0.5;
		double pz = block.getBlockPos().getZ() + 0.5;
		boolean inRange = mc.player.distanceToSqr(px, py, pz) <= (double) range * range;

		Watch watch = WATCHES.computeIfAbsent(block.getBlockPos().immutable(), p -> new Watch());
		observe(mc, level, block.getBlockPos(), type, watch, range);

		boolean estimated;
		int shown;
		if (delay > 0 && inRange) {
			shown = delay;
			// After a spawn the client is reset to minDelay, while the server picks min..max at random.
			estimated = delay == min && min != max;
			watch.lastDelay = delay;
		} else if (watch.lastSpawnGameTime >= 0) {
			long elapsed = mc.level.getGameTime() - watch.lastSpawnGameTime;
			int cycle = Math.max(min, watch.estimatedCycle);
			shown = (int) Math.max(0, cycle - elapsed);
			estimated = true;
		} else {
			shown = delay > 0 ? delay : min;
			estimated = delay <= 0;
		}
		return new Reading(block.getBlockPos().immutable(), name, type, shown, min, max, range, estimated, inRange);
	}

	private static void observe(Minecraft mc, Level level, BlockPos pos, @Nullable EntityType<?> type, Watch watch, int range) {
		Set<Integer> now = new HashSet<>();
		double r = range + 4;
		double r2 = r * r;
		if (!(level instanceof ClientLevel clientLevel)) {
			return;
		}
		for (Entity e : clientLevel.entitiesForRendering()) {
			if (type != null && e.getType() != type) {
				continue;
			}
			if (e.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > r2) {
				continue;
			}
			now.add(e.getId());
			if (!watch.seenIds.isEmpty() && !watch.seenIds.contains(e.getId())) {
				long t = level.getGameTime();
				if (watch.lastSpawnGameTime >= 0) {
					int cycle = (int) Math.max(1, t - watch.lastSpawnGameTime);
					if (watch.samples == 0) {
						watch.estimatedCycle = cycle;
					} else {
						watch.estimatedCycle = (watch.estimatedCycle * watch.samples + cycle) / (watch.samples + 1);
					}
					watch.samples++;
				}
				watch.lastSpawnGameTime = t;
			}
		}
		if (!now.isEmpty()) {
			watch.seenIds = now;
		}
	}
}
