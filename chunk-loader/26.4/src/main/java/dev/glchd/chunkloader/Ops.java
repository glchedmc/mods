package dev.glchd.chunkloader;

import dev.glchd.chunkloader.net.Payloads;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** Everything the menu can do, on the server thread. Used directly in singleplayer/LAN and through packets on a server. */
public final class Ops {
	public static final int REFRESH = 0, ADD_HERE = 1, ADD_AREA = 2, REMOVE = 3, CLEAR = 4;
	/** Most chunks Chunk Loader will keep loaded per dimension. */
	public static final int MAX_PER_DIMENSION = 10_000;
	public static final int MAX_RADIUS = 64;

	private Ops() {
	}

	/** Runs one button and returns the new state for the dimension the player is in. */
	public static Payloads.State apply(ServerPlayer player, int op, int radius, int x, int z, boolean canEdit) {
		ServerLevel level = player.level();
		ChunkStore store = ChunkStore.get(level);
		String note = "";
		if (!canEdit && op != REFRESH) {
			note = "You need to be an operator (permission level 2) to change the list on this server.";
		} else {
			switch (op) {
				case ADD_HERE -> {
					ChunkPos p = player.chunkPosition();
					if (store.chunks().size() >= MAX_PER_DIMENSION && !store.chunks().contains(p.pack())) {
						note = "Limit reached: " + MAX_PER_DIMENSION + " chunks per dimension.";
					} else {
						add(level, store, p);
						note = "Added chunk " + p.x() + ", " + p.z() + ".";
					}
				}
				case ADD_AREA -> {
					int r = Math.max(0, Math.min(MAX_RADIUS, radius));
					ChunkPos c = player.chunkPosition();
					int added = 0;
					boolean full = false;
					for (int dx = -r; dx <= r && !full; dx++) {
						for (int dz = -r; dz <= r; dz++) {
							ChunkPos p = new ChunkPos(c.x() + dx, c.z() + dz);
							if (store.chunks().contains(p.pack())) {
								continue;
							}
							if (store.chunks().size() >= MAX_PER_DIMENSION) {
								full = true;
								break;
							}
							add(level, store, p);
							added++;
						}
					}
					note = full ? "Added " + added + ". Limit reached: " + MAX_PER_DIMENSION + " chunks per dimension." : "Added " + added + " chunks.";
				}
				case REMOVE -> {
					ChunkPos p = new ChunkPos(x, z);
					if (store.remove(p.pack())) {
						level.getChunkSource().updateChunkForced(p, false);
						note = "Removed chunk " + x + ", " + z + ".";
					}
				}
				case CLEAR -> {
					int n = store.chunks().size();
					for (long l : new LongArrayList(store.chunks())) {
						level.getChunkSource().updateChunkForced(ChunkPos.unpack(l), false);
					}
					store.clear();
					note = "Cleared " + n + " chunks.";
				}
				default -> {
				}
			}
		}
		return state(player, level, store, canEdit, note);
	}

	private static void add(ServerLevel level, ChunkStore store, ChunkPos p) {
		store.add(p.pack());
		// Vanilla "forced" ticket (same as /forceload): loads the chunk and keeps it entity-ticking. No blocking chunk load here.
		level.getChunkSource().updateChunkForced(p, true);
	}

	public static Payloads.State state(ServerPlayer player, ServerLevel level, ChunkStore store, boolean canEdit, String note) {
		long[] arr = store.chunks().toLongArray();
		int ticking = 0;
		int forcedAndListed = 0;
		var forced = level.getForceLoadedChunks();
		LongIterator it = store.chunks().iterator();
		while (it.hasNext()) {
			long l = it.nextLong();
			if (forced.contains(l)) {
				forcedAndListed++;
			}
			ChunkPos p = ChunkPos.unpack(l);
			if (level.isPositionEntityTicking(new BlockPos(p.getMinBlockX() + 8, level.getMinY(), p.getMinBlockZ() + 8))) {
				ticking++;
			}
		}
		int other = Math.max(0, forced.size() - forcedAndListed);
		ChunkPos pc = player.chunkPosition();
		return new Payloads.State(level.dimension().identifier().toString(), pc.x(), pc.z(), arr, ticking, other, canEdit, MAX_PER_DIMENSION, note);
	}

	/** Puts every saved chunk back as a vanilla forced chunk (only the ones whose ticket went missing). */
	public static void reassert(ServerLevel level) {
		ChunkStore store = ChunkStore.get(level);
		var forced = level.getForceLoadedChunks();
		for (long l : store.chunks()) {
			if (!forced.contains(l)) {
				level.getChunkSource().updateChunkForced(ChunkPos.unpack(l), true);
			}
		}
	}
}
