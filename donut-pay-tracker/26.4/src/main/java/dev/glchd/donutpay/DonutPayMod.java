package dev.glchd.donutpay;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client-side Donut SMP payment log, baltop board and auction timer. */
public class DonutPayMod implements ClientModInitializer {
	public static final String MOD_ID = "donut_pay";
	public static final Logger LOGGER = LoggerFactory.getLogger("DonutPay");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	public static KeyMapping OPEN_MENU;
	public static KeyMapping TOGGLE_HUD;

	private static boolean hadLevel;

	@Override
	public void onInitializeClient() {
		DonutPayConfig.load();
		PaymentLog.load();
		AuctionState.get().hydrate(DonutPayConfig.get());
		PaymentLog.markSession();

		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.donut_pay.open_menu", InputConstants.KEY_F9, CATEGORY));
		TOGGLE_HUD = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.donut_pay.toggle_hud", InputConstants.KEY_APOSTROPHE, CATEGORY));

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "auction"), DonutPayHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(DonutPayMod::onTick);
		ClientReceiveMessageEvents.GAME.register(DonutPayMod::onGameMessage);
		ClientReceiveMessageEvents.TITLE.register(DonutPayMod::onTitle);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			// /payments and /paytop open the leaderboard; /donutpay is the same command plus /donutpay test
			dispatcher.register(paymentsTree("payments"));
			dispatcher.register(paymentsTree("paytop"));
			dispatcher.register(paymentsTree("donutpay"));
		});
		LOGGER.info("Donut Pay Tracker ready. Open with F9, /payments or /paytop. HUD with '.");
	}

	private static void onTick(Minecraft mc) {
		boolean hasLevel = mc.level != null;
		if (hasLevel && !hadLevel) {
			PaymentLog.markSession();
			AuctionState.get().hydrate(DonutPayConfig.get());
		}
		hadLevel = hasLevel;
		AuctionState.get().tick();

		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				mc.gui.setScreen(new DonutPayScreen(null));
			}
			while (TOGGLE_HUD.consumeClick()) {
				DonutPayConfig cfg = DonutPayConfig.get();
				cfg.hudEnabled = !cfg.hudEnabled;
				DonutPayConfig.save();
				if (mc.player != null) {
					mc.gui.hud.setOverlayMessage(
						Component.literal("Donut Pay HUD: " + (cfg.hudEnabled ? "ON" : "OFF"))
							.withStyle(cfg.hudEnabled ? ChatFormatting.GREEN : ChatFormatting.GRAY),
						false);
				}
			}
		} else {
			while (OPEN_MENU.consumeClick() || TOGGLE_HUD.consumeClick()) {
				// ignore presses made while a screen is open (the screen itself handles F9)
			}
		}
	}

	private static void onGameMessage(Component message, boolean overlay) {
		handleIncoming(message.getString());
	}

	private static void onTitle(Component message) {
		handleIncoming(message.getString());
	}

	private static void handleIncoming(String text) {
		DonutPayConfig cfg = DonutPayConfig.get();
		if (!cfg.enabled || !cfg.trackingEnabled) {
			return;
		}
		PaymentParser.Hit hit = PaymentParser.parse(text, cfg.pattern());
		if (hit == null) {
			return;
		}
		acceptPayment(hit.player(), hit.amount(), false);
	}

	public static boolean injectTest(String player, String amountRaw) {
		long amount = Money.parse(amountRaw);
		if (amount <= 0 || player == null || player.isBlank()) {
			return false;
		}
		acceptPayment(player.trim(), amount, true);
		return true;
	}

	public static void acceptPayment(String player, long amount, boolean test) {
		PaymentLog.Entry entry = PaymentLog.record(player, amount, test);
		if (entry == null) {
			return;
		}
		AuctionState.get().onPayment(entry);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.gui.screen() == null) {
			mc.gui.hud.setOverlayMessage(
				Component.literal((test ? "[test] " : "") + player + "  " + Money.format(amount))
					.withStyle(ChatFormatting.GOLD),
				false);
		}
	}


	private static LiteralArgumentBuilder<FabricClientCommandSource> paymentsTree(String name) {
		return ClientCommands.literal(name)
			.executes(c -> {
				openScreenLater();
				return 1;
			})
			.then(ClientCommands.literal("test")
				.executes(c -> {
					injectTest("Steve", "1.5K");
					c.getSource().sendFeedback(Component.literal("Injected test payment: Steve paid you $ 1.5K"));
					return 1;
				})
				.then(ClientCommands.argument("player", StringArgumentType.word())
					.executes(c -> {
						String player = StringArgumentType.getString(c, "player");
						injectTest(player, "1.5K");
						c.getSource().sendFeedback(Component.literal("Injected test payment: " + player + " paid you $ 1.5K"));
						return 1;
					})
					.then(ClientCommands.argument("amount", StringArgumentType.greedyString())
						.executes(c -> {
							String player = StringArgumentType.getString(c, "player");
							String amount = StringArgumentType.getString(c, "amount");
							if (!injectTest(player, amount)) {
								c.getSource().sendError(Component.literal("Could not parse amount \"" + amount + "\""));
								return 0;
							}
							c.getSource().sendFeedback(Component.literal("Injected test payment: " + player + " paid you $ " + amount));
							return 1;
						}))));
	}

	public static void openScreenLater() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new DonutPayScreen(mc.gui.screen())));
	}

	public static void openSettingsLater() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new DonutPaySettingsScreen(mc.gui.screen())));
	}
}
