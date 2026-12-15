package dev.glchd.mannequin;

import dev.glchd.mannequin.net.Packets;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MannequinMaker implements ModInitializer {
	public static final String MOD_ID = "mannequin_maker";
	public static final Logger LOGGER = LoggerFactory.getLogger("Mannequin Maker");

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		Packets.register();
		ServerPlayNetworking.registerGlobalReceiver(Packets.SummonRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinActions.handleSummon(ctx.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(Packets.GiveHeadRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinActions.handleGiveHead(ctx.player(), payload.target())));
		ServerPlayNetworking.registerGlobalReceiver(Packets.ClearRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinActions.handleClear(ctx.player())));
		ServerPlayNetworking.registerGlobalReceiver(Packets.LineRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinActions.handleLine(ctx.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(Packets.GridRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinActions.handleGrid(ctx.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(Packets.DoRequest.TYPE, (payload, ctx) ->
			ctx.server().execute(() -> MannequinMotion.handleDo(ctx.player(), payload)));

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			MannequinCommands.register(dispatcher));

		ServerTickEvents.END_LEVEL_TICK.register(MannequinActions::tickWorld);
		ServerTickEvents.END_SERVER_TICK.register(MannequinActions::tickServer);
		LOGGER.info("Mannequin Maker loaded");
	}

	public static boolean isAllowed(ServerPlayer player) {
		return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
	}
}
