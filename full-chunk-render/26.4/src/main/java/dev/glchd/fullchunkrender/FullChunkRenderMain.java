package dev.glchd.fullchunkrender;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.TicketType;

/** Registers the chunk ticket used for singleplayer pre-loading. It times out on its own and is never saved. */
public final class FullChunkRenderMain implements ModInitializer {
	public static TicketType PRELOAD;

	@Override
	public void onInitialize() {
		PRELOAD = Registry.register(BuiltInRegistries.TICKET_TYPE, Identifier.fromNamespaceAndPath(FullChunkRender.MOD_ID, "preload"),
			new TicketType(100L, TicketType.FLAG_LOADING));
	}
}
