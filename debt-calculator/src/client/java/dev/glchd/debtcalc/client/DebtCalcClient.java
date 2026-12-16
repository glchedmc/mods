package dev.glchd.debtcalc.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.debtcalc.net.DebtPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DebtCalcClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("Debt Calculator");

	/** null = unknown yet, true = server answered (has the mod), false = no answer (server lacks the mod). */
	public static @Nullable Boolean serverHasMod;
	public static List<String> onlinePlayers = new ArrayList<>();
	private static long helloSentAt;
	private static long readSentAt;
	private static @Nullable String pendingRead;

	public static @Nullable String lastPlayer;
	public static boolean lastOffline;
	public static List<ItemStack> lastInventory = new ArrayList<>();
	public static List<ItemStack> lastEnder = new ArrayList<>();
	public static int contentsVersion;
	public static String status = "";

	@Override
	public void onInitializeClient() {
		DebtData.load();
		ClientPlayNetworking.registerGlobalReceiver(DebtPayloads.Response.TYPE, (payload, ctx) -> ctx.client().execute(() -> onResponse(payload)));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			serverHasMod = null;
			onlinePlayers = new ArrayList<>();
			helloSentAt = 0;
			pendingRead = null;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> serverHasMod = null);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			long now = System.currentTimeMillis();
			if (helloSentAt > 0 && serverHasMod == null && now - helloSentAt > 3000) {
				serverHasMod = false;
			}
			if (pendingRead != null && now - readSentAt > 5000) {
				status = "The server did not answer. Enter the inventory and ender chest by hand.";
				pendingRead = null;
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("debt")
			.executes(c -> open(Minecraft.getInstance(), null))
			.then(ClientCommands.literal("settings").executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				if (!isAdmin(mc)) {
					msg(mc, "Debt Calculator is for server admins only.");
					return 0;
				}
				mc.execute(() -> mc.gui.setScreen(new DebtScreen(null)));
				return 1;
			}))
			.then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
				String p = StringArgumentType.getString(c, "player");
				return open(Minecraft.getInstance(), p);
			}))));
	}

	private static int open(Minecraft mc, @Nullable String player) {
		if (!isAdmin(mc)) {
			msg(mc, "Debt Calculator is for server admins only.");
			return 0;
		}
		mc.execute(() -> {
			DebtScreen s = new DebtScreen(null);
			if (player != null) {
				s.setPlayer(player);
			}
			mc.gui.setScreen(s);
		});
		return 1;
	}

	public static boolean isAdmin(Minecraft mc) {
		return mc.player != null && mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	public static void msg(Minecraft mc, String text) {
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Debt Calculator] " + text));
		}
	}

	/** Ask the server whether it has the mod, and for the online player list. */
	public static void hello() {
		if (!isAdmin(Minecraft.getInstance())) {
			return;
		}
		try {
			if (ClientPlayNetworking.canSend(DebtPayloads.Request.TYPE)) {
				ClientPlayNetworking.send(new DebtPayloads.Request(""));
				helloSentAt = System.currentTimeMillis();
			} else {
				serverHasMod = false;
			}
		} catch (Throwable t) {
			serverHasMod = false;
		}
	}

	public static void requestRead(String player) {
		try {
			ClientPlayNetworking.send(new DebtPayloads.Request(player));
			pendingRead = player;
			readSentAt = System.currentTimeMillis();
			status = "Asking the server for " + player + "...";
		} catch (Throwable t) {
			serverHasMod = false;
			status = "The server does not have Debt Calculator. Enter the inventory and ender chest by hand.";
		}
	}

	private static void onResponse(DebtPayloads.Response r) {
		serverHasMod = true;
		helloSentAt = 0;
		if (r.kind() == 0) {
			onlinePlayers = new ArrayList<>(r.players());
		} else if (r.kind() == 1) {
			pendingRead = null;
			lastPlayer = r.name();
			lastOffline = r.offline();
			lastInventory = new ArrayList<>(r.inventory());
			lastEnder = new ArrayList<>(r.ender());
			contentsVersion++;
			status = "Read " + r.name() + (r.offline() ? " (offline, saved data)" : "") + " from the server: "
				+ r.inventory().size() + " inventory stacks, " + r.ender().size() + " ender chest stacks.";
		} else {
			pendingRead = null;
			status = r.name();
		}
	}

	public static void openFromHub(@Nullable Screen parent) {
		Minecraft mc = Minecraft.getInstance();
		if (!isAdmin(mc)) {
			msg(mc, "Debt Calculator is for server admins only.");
			mc.gui.setScreen(parent);
			return;
		}
		mc.gui.setScreen(new DebtScreen(parent));
	}
}
