package dev.glchd.chunkloader;

import dev.glchd.chunkloader.net.Payloads;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Server side (runs in singleplayer, on a LAN host and on a dedicated server). */
public class ChunkLoaderMod implements ModInitializer {
	public static final String MOD_ID = "chunk_loader";
	public static final Logger LOGGER = LoggerFactory.getLogger("ChunkLoader");

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Payloads.register();
		ServerPlayNetworking.registerGlobalReceiver(Payloads.Action.TYPE, (payload, ctx) -> {
			var player = ctx.player();
			boolean canEdit = player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
			var st = Ops.apply(player, payload.op(), payload.radius(), payload.x(), payload.z(), canEdit);
			ServerPlayNetworking.send(player, st);
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			int total = 0;
			for (ServerLevel level : server.getAllLevels()) {
				Ops.reassert(level);
				total += ChunkStore.get(level).chunks().size();
			}
			if (total > 0) {
				LOGGER.info("Chunk Loader: keeping {} chunks loaded.", total);
			}
		});
	}
}
