package dev.glchd.fullchunkrender;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Singleplayer / LAN host only. Once a second, asks the integrated server (same game, same computer) to load and
 * generate every chunk in render distance plus a ring around it, with a ticket that expires by itself after 5 seconds
 * and is never written to the world save. On a remote server none of this runs: there is no integrated server.
 */
public final class Preload {
	private Preload() {
	}

	public static volatile int ready, total, radius;
	public static volatile long ticketsAdded;
	public static volatile boolean running;

	public static void reset() {
		ready = total = radius = 0;
		running = false;
	}

	public static boolean active(Minecraft mc) {
		FcrConfig c = FcrConfig.get();
		return c.enabled && c.preload && mc.getSingleplayerServer() != null && mc.player != null && FullChunkRenderMain.PRELOAD != null;
	}

	public static void tick(Minecraft mc) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (!active(mc) || server == null) {
			running = false;
			return;
		}
		ChunkPos center = mc.player.chunkPosition();
		ResourceKey<Level> dim = mc.player.level().dimension();
		int r = Math.min(32, mc.options.getEffectiveRenderDistance() + FcrConfig.get().preloadMargin);
		server.execute(() -> {
			ServerLevel level = server.getLevel(dim);
			if (level == null) {
				return;
			}
			ServerChunkCache cache = level.getChunkSource();
			cache.addTicketWithRadius(FullChunkRenderMain.PRELOAD, center, r);
			ticketsAdded++;
			int rd = 0, tt = 0;
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					tt++;
					if (cache.getChunkNow(center.x() + x, center.z() + z) != null) {
						rd++;
					}
				}
			}
			ready = rd;
			total = tt;
			radius = r;
			running = true;
		});
	}

	/** Server thread: should this player's chunk sender run at the max rate? Only the host in their own world. */
	public static boolean fastSendFor(ServerPlayer player) {
		FcrConfig c = FcrConfig.get();
		if (!c.enabled || !c.preload || !c.fastSend) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		IntegratedServer server = mc.getSingleplayerServer();
		return server != null && player.level().getServer() == server && server.isSingleplayerOwner(player.nameAndId());
	}
}
