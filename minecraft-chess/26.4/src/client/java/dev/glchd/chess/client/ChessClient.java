package dev.glchd.chess.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.glchd.chess.core.TimeControl;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ChessClient implements ClientModInitializer {
	public static final String MOD_ID = "minecraft_chess";
	public static final Logger LOGGER = LoggerFactory.getLogger("Minecraft Chess");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		ChessConfig.load();
		// Unbound by default so it never clashes with another mod; set one in Options > Controls if wanted.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minecraft_chess.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (ChessConfig.get().enabled && mc.gui.screen() == null) {
					mc.gui.setScreen(new ChessScreen(null));
				}
			}
			ChessNet.tick(mc);
			Online.tick();
			ChessGame g = ChessGame.current;
			if (g != null) {
				g.tick();
			}
			ChessMusic.tick(mc);
		});
		// Title screen "Chess" button: play from the main menu without loading a world or server.
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			ChessConfig cfg = ChessConfig.get();
			if (!cfg.enabled || !cfg.titleButton || !(screen instanceof TitleScreen)) {
				return;
			}
			// Minecraft Wrapped's button sits at (4, 4, 66x20). Start right beside it and move further right past any
			// other widget already in that row, so the button never overlaps Wrapped or vanilla buttons.
			int x = 74, y = 4, bw = 52, bh = 20;
			boolean moved = true;
			while (moved) {
				moved = false;
				for (GuiEventListener l : Screens.getWidgets(screen)) {
					if (l instanceof net.minecraft.client.gui.components.AbstractWidget o
						&& o.getX() < x + bw && o.getX() + o.getWidth() > x && o.getY() < y + bh && o.getY() + o.getHeight() > y) {
						x = o.getX() + o.getWidth() + 4;
						moved = true;
					}
				}
			}
			Screens.getWidgets(screen).add(Button.builder(Component.literal("\u265F Chess"), b -> client.gui.setScreen(new ChessScreen(screen)))
				.bounds(x, y, bw, bh)
				.tooltip(Tooltip.create(Component.literal("Minecraft Chess: play vs AI or Local 2-Player right here, or challenge players on a server")))
				.build());
		});
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || ChessNet.allow(message, false));
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> ChessNet.allowChat(message, sender, params));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("chess")
			.executes(c -> open(0))
			.then(ClientCommands.literal("stats").executes(c -> open(2)))
			.then(ClientCommands.literal("settings").executes(c -> open(3)))
			.then(ClientCommands.literal("challenge").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
				challenge(StringArgumentType.getString(c, "player"), null);
				return 1;
			}).then(ClientCommands.argument("clock", StringArgumentType.word()).executes(c -> {
				challenge(StringArgumentType.getString(c, "player"), StringArgumentType.getString(c, "clock"));
				return 1;
			}))))
			.then(ClientCommands.literal("accept").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
				Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
				if (inv == null) {
					msg("No open challenge from that player.");
					return 0;
				}
				Online.accept(inv);
				msg("Accepted - starting the game with " + inv.player + "...");
				return 1;
			})))
			.then(ClientCommands.literal("decline").then(ClientCommands.argument("player", StringArgumentType.word()).executes(c -> {
				Online.Invite inv = Online.incomingFrom(StringArgumentType.getString(c, "player"));
				if (inv != null) {
					Online.decline(inv);
					msg("Declined " + inv.player + "'s challenge.");
				}
				return 1;
			})))));
		LOGGER.info("Minecraft Chess ready: Chess button on the title screen, /chess, /chess challenge <player>, /chess stats, Mod Hub, Mod Menu.");
	}

	private static void challenge(String player, @Nullable String clock) {
		ChessConfig c = ChessConfig.get();
		if (!c.enabled) {
			msg("Minecraft Chess is turned off (Mod Hub).");
			return;
		}
		if (!ChessNet.online()) {
			msg("Join a multiplayer server to challenge players (vs AI and Local 2-Player work anywhere: /chess).");
			return;
		}
		if (!ChessNet.isOnline(player)) {
			msg(player + " is not online here.");
			return;
		}
		TimeControl tc = c.tc();
		if (clock != null) {
			TimeControl t = parseClock(clock);
			if (t == null) {
				msg("Clock must be one of: none, 1+0, 3+2, 5+0, 10+0");
				return;
			}
			tc = t;
		}
		if (Online.challenge(player, tc, c.color, false)) {
			msg("Challenge sent to " + player + " (" + tc.label + "). They need Minecraft Chess too.");
		}
	}

	static @Nullable TimeControl parseClock(String s) {
		return switch (s.toLowerCase(java.util.Locale.ROOT)) {
			case "none", "untimed", "0" -> TimeControl.UNTIMED;
			case "1+0", "bullet", "1" -> TimeControl.BULLET_1_0;
			case "3+2", "blitz", "3" -> TimeControl.BLITZ_3_2;
			case "5+0", "5" -> TimeControl.BLITZ_5_0;
			case "10+0", "rapid", "10" -> TimeControl.RAPID_10_0;
			default -> null;
		};
	}

	private static int open(int what) {
		Minecraft mc = Minecraft.getInstance();
		if (!ChessConfig.get().enabled) {
			msg("Minecraft Chess is turned off (Mod Hub).");
			return 0;
		}
		mc.execute(() -> {
			if (what == 3) {
				mc.gui.setScreen(new ChessSettingsScreen(null));
			} else {
				ChessScreen s = new ChessScreen(null);
				if (what == 2) {
					s.showStats();
				}
				mc.gui.setScreen(s);
			}
		});
		return 1;
	}

	public static void msg(String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Minecraft Chess] " + text));
		}
	}

	public static Screen settings(@Nullable Screen parent) {
		return new ChessSettingsScreen(parent);
	}
}
