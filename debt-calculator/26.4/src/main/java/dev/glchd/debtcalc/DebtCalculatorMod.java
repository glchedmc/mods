package dev.glchd.debtcalc;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.debtcalc.net.DebtPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server side (also runs in singleplayer). Lets server operators ask for another player's inventory and ender chest.
 * It only reads; it never takes, moves or deletes items.
 */
public final class DebtCalculatorMod implements ModInitializer {
	public static final String MOD_ID = "debt_calculator";
	public static final Logger LOGGER = LoggerFactory.getLogger("Debt Calculator");

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(DebtPayloads.Request.TYPE, DebtPayloads.Request.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(DebtPayloads.Response.TYPE, DebtPayloads.Response.CODEC, 8 * 1024 * 1024);

		ServerPlayNetworking.registerGlobalReceiver(DebtPayloads.Request.TYPE, (payload, ctx) -> {
			ServerPlayer sender = ctx.player();
			MinecraftServer server = ctx.server();
			server.execute(() -> handle(server, sender, payload.name().trim()));
		});

		// /debt lookup <player>: chat fallback for admins, lists what the server sees.
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> dispatcher.register(
			Commands.literal("debt").requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)))
				.then(Commands.literal("lookup").then(Commands.argument("player", StringArgumentType.word()).executes(c -> {
					DebtPayloads.Response r = lookup(c.getSource().getServer(), StringArgumentType.getString(c, "player"));
					if (r.kind() == 2) {
						c.getSource().sendFailure(Component.literal(r.name()));
						return 0;
					}
					c.getSource().sendSuccess(() -> Component.literal("Debt Calculator: " + r.name() + (r.offline() ? " (offline, saved data)" : "")
						+ " inventory: " + describe(r.inventory()) + " | ender chest: " + describe(r.ender())), false);
					return 1;
				})))));
	}

	private static String describe(List<ItemStack> stacks) {
		if (stacks.isEmpty()) {
			return "empty";
		}
		StringBuilder sb = new StringBuilder();
		for (ItemStack s : stacks) {
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(s.getCount()).append("x ").append(s.getHoverName().getString());
		}
		return sb.toString();
	}

	private static void handle(MinecraftServer server, ServerPlayer sender, String name) {
		if (!sender.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			// Non-admins get nothing, not even the player list.
			LOGGER.warn("Debt Calculator: ignored a request from non-operator {}", sender.getGameProfile().name());
			return;
		}
		if (!ServerPlayNetworking.canSend(sender, DebtPayloads.Response.TYPE)) {
			return;
		}
		if (name.isEmpty()) {
			List<String> names = new ArrayList<>();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				names.add(p.getGameProfile().name());
			}
			ServerPlayNetworking.send(sender, new DebtPayloads.Response(0, "", false, names, List.of(), List.of()));
			return;
		}
		ServerPlayNetworking.send(sender, lookup(server, name));
	}

	private static List<ItemStack> copy(Container c) {
		List<ItemStack> out = new ArrayList<>();
		for (int i = 0; i < c.getContainerSize(); i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty()) {
				out.add(s.copy());
			}
		}
		return out;
	}

	static DebtPayloads.Response lookup(MinecraftServer server, String name) {
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		if (online != null) {
			Inventory inv = online.getInventory();
			return new DebtPayloads.Response(1, online.getGameProfile().name(), false, List.of(), copy(inv), copy(online.getEnderChestInventory()));
		}
		try {
			Optional<NameAndId> id = server.services().nameToIdCache().get(name);
			if (id.isEmpty()) {
				return DebtPayloads.Response.error("No player named " + name + " was found.");
			}
			Optional<CompoundTag> data = server.getPlayerList().loadPlayerData(id.get());
			if (data.isEmpty()) {
				return DebtPayloads.Response.error(name + " is offline and has no saved player data on this server.");
			}
			ValueInput input = TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), data.get());
			List<ItemStack> inv = new ArrayList<>();
			for (var e : input.listOrEmpty("Inventory", net.minecraft.world.ItemStackWithSlot.CODEC)) {
				if (!e.stack().isEmpty()) {
					inv.add(e.stack().copy());
				}
			}
			List<ItemStack> ender = new ArrayList<>();
			for (var e : input.listOrEmpty("EnderItems", net.minecraft.world.ItemStackWithSlot.CODEC)) {
				if (!e.stack().isEmpty()) {
					ender.add(e.stack().copy());
				}
			}
			return new DebtPayloads.Response(1, id.get().name(), true, List.of(), inv, ender);
		} catch (Exception e) {
			LOGGER.warn("Debt Calculator: could not read saved data for {}", name, e);
			return DebtPayloads.Response.error("Could not read saved data for " + name + ".");
		}
	}
}
