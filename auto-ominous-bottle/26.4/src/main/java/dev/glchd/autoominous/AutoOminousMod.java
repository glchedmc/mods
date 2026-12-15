package dev.glchd.autoominous;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.autoominous.mixin.BossHealthOverlayAccessor;
import java.lang.reflect.Method;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Raid farm helper. Watches the raid boss bar. When the raid has finished it plays a sound, waits the chosen delay and
 * drinks an ominous bottle, using only what the vanilla client sends when you drink by hand: a hotbar slot change,
 * a normal inventory SWAP click (container 0, no screen open) and a use-item packet, then it holds "use" until the
 * bottle is finished. It never attacks.
 */
public class AutoOminousMod implements ClientModInitializer {
	public static final String MOD_ID = "auto_ominous_bottle";
	public static final Logger LOGGER = LoggerFactory.getLogger("AutoOminousBottle");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	/** What the raid boss bar says right now. */
	public enum Bar { NONE, DEFEAT, VICTORY, ACTIVE }

	public enum End { VICTORY, DEFEAT, REMOVED }

	private enum State { IDLE, DRINKING }

	private static final int DRINK_TIMEOUT_TICKS = 100;
	private static final int MAX_ATTEMPTS = 3;
	private static final int RETRY_GAP_TICKS = 40;
	/** Ticks with no omen and no raid bar after a drink before we decide the raid never started. */
	private static final int NO_RAID_GRACE_TICKS = 160;

	private static State state = State.IDLE;
	private static Bar lastBar = Bar.NONE;
	private static ClientLevel lastLevel;
	private static boolean prevEnabled;
	private static int clock;

	/** Ticks until we may drink; -1 means nothing is waiting. */
	public static int pendingTicks = -1;
	private static int attempts;
	private static int noRaidTicks;
	private static int noRaidStrikes;
	private static boolean awaitRaid;

	// drinking
	private static InteractionHand hand = InteractionHand.MAIN_HAND;
	private static int selectedBefore = -1;
	private static int selectedForDrink = -1;
	private static int swapSource = -1;
	private static int swapDest = -1;
	private static ItemStack displaced = ItemStack.EMPTY;
	private static int countBefore;
	private static int drinkTicks;
	private static boolean heldUse;

	// public status for the HUD and tests
	public static int raidsFinished;
	public static int drinks;
	public static int bottlesLeft;
	public static boolean outOfBottles;
	/** Set when we stopped on purpose (no raid started, could not drink); cleared by turning the mod off and on. */
	public static String haltedReason = "";
	public static Bar bar = Bar.NONE;
	public static boolean hasOmen;
	public static String lastMessage = "";

	@Override
	public void onInitializeClient() {
		AutoOminousConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.auto_ominous_bottle.toggle", InputConstants.KEY_MINUS, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.auto_ominous_bottle.open_menu", InputConstants.KEY_PAUSE, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), AutoOminousHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(AutoOminousMod::onTick);
		LOGGER.info("Auto Ominous Bottle ready. Toggle with - ; settings with Pause or Mod Hub (F8).");
	}

	public static boolean busy() {
		return state != State.IDLE;
	}

	// ====================================================================================== tick

	private static void onTick(Minecraft mc) {
		clock++;
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new AutoOminousScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				AutoOminousConfig cfg = AutoOminousConfig.get();
				cfg.enabled = !cfg.enabled;
				AutoOminousConfig.save();
				if (mc.player != null) {
					mc.gui.hud.setOverlayMessage(Component.literal("Auto Ominous Bottle: " + (cfg.enabled ? "ON" : "OFF"))
						.withStyle(cfg.enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
				}
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
			}
		}

		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			resetAll(mc);
			prevEnabled = false;
			return;
		}
		LocalPlayer player = mc.player;
		AutoOminousConfig cfg = AutoOminousConfig.get();

		if (!cfg.enabled) {
			if (prevEnabled) {
				abort(mc);
				prevEnabled = false;
			}
			bar = Bar.NONE;
			return;
		}
		if (mc.level != lastLevel) {
			lastLevel = mc.level;
			lastBar = Bar.NONE;
		}
		if (!prevEnabled) {
			prevEnabled = true;
			onEnabled(mc, player, cfg);
		}
		bar = scanBar(mc);
		hasOmen = player.hasEffect(MobEffects.BAD_OMEN) || player.hasEffect(MobEffects.RAID_OMEN);
		trackRaid(cfg);
		trackNoRaid(cfg);

		if (state == State.DRINKING) {
			tickDrinking(mc, player, cfg);
		} else if (pendingTicks >= 0) {
			tickPending(mc, player, cfg);
		}
		if (clock % 10 == 0) {
			bottlesLeft = countBottles(player);
		}
	}

	private static void onEnabled(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		haltedReason = "";
		outOfBottles = false;
		noRaidStrikes = 0;
		attempts = 0;
		awaitRaid = false;
		pendingTicks = -1;
		bottlesLeft = countBottles(player);
		lastBar = scanBar(mc);
		if (cfg.drinkOnEnable && !player.hasEffect(MobEffects.BAD_OMEN) && !player.hasEffect(MobEffects.RAID_OMEN) && lastBar != Bar.ACTIVE) {
			pendingTicks = 20;
		}
	}

	// ====================================================================================== raid tracking

	private static Bar scanBar(Minecraft mc) {
		Bar best = Bar.NONE;
		for (LerpingBossEvent e : ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).autoominous$events().values()) {
			Bar k = classify(e.getName());
			if (k.ordinal() > best.ordinal()) {
				best = k;
			}
		}
		return best;
	}

	/** Raid bars use translatable names: event.minecraft.raid (running), .raid.victory.full, .raid.defeat.full. */
	public static Bar classify(Component name) {
		if (name != null && name.getContents() instanceof TranslatableContents tc) {
			String key = tc.getKey();
			if (key.equals("event.minecraft.raid")) {
				return Bar.ACTIVE;
			}
			if (key.startsWith("event.minecraft.raid.victory")) {
				return Bar.VICTORY;
			}
			if (key.startsWith("event.minecraft.raid.defeat")) {
				return Bar.DEFEAT;
			}
		}
		return Bar.NONE;
	}

	private static void trackRaid(AutoOminousConfig cfg) {
		Bar now = bar;
		if (now == Bar.ACTIVE) {
			// a raid is running: nothing may drink, nothing is waiting
			if (lastBar != Bar.ACTIVE) {
				pendingTicks = -1;
				attempts = 0;
			}
			awaitRaid = false;
			noRaidTicks = 0;
			noRaidStrikes = 0;
		} else if (now == Bar.VICTORY && lastBar != Bar.VICTORY && lastBar != Bar.DEFEAT) {
			raidFinished(cfg, End.VICTORY);
		} else if (now == Bar.DEFEAT && lastBar != Bar.DEFEAT && lastBar != Bar.VICTORY) {
			raidFinished(cfg, End.DEFEAT);
		} else if (now == Bar.NONE && lastBar == Bar.ACTIVE) {
			raidFinished(cfg, End.REMOVED);
		}
		lastBar = now;
	}

	/** The raid is over: sound first, then the delay, then (later) the drink. */
	public static void raidFinished(AutoOminousConfig cfg, End end) {
		boolean counts = end != End.REMOVED || cfg.anyEnd;
		if (counts) {
			raidsFinished++;
			if (cfg.finishSoundOn) {
				Sounds.playFinish(cfg);
			}
		}
		awaitRaid = false;
		noRaidTicks = 0;
		if (end == End.VICTORY || cfg.anyEnd) {
			if (haltedReason.isEmpty() && !outOfBottles) {
				pendingTicks = cfg.delaySeconds * 20;
				attempts = 0;
			}
		}
		LOGGER.info("Raid finished ({}), drink in {} ticks", end, pendingTicks);
	}

	/** After a drink, if the omen is gone and no raid bar ever showed up, do not keep wasting bottles. */
	private static void trackNoRaid(AutoOminousConfig cfg) {
		if (!awaitRaid || state != State.IDLE) {
			return;
		}
		if (hasOmen || bar != Bar.NONE) {
			noRaidTicks = 0;
			return;
		}
		if (++noRaidTicks < NO_RAID_GRACE_TICKS) {
			return;
		}
		awaitRaid = false;
		noRaidTicks = 0;
		noRaidStrikes++;
		if (noRaidStrikes >= 2) {
			halt("No raid started after drinking twice. Stopped. Are you inside a village?");
		} else {
			notice("No raid started after the last bottle, trying once more.", ChatFormatting.YELLOW);
			pendingTicks = cfg.delaySeconds * 20;
			attempts = 0;
		}
	}

	// ====================================================================================== deciding

	/** Why drinking is not possible right now, or null. */
	private static String blocker(Minecraft mc, LocalPlayer player) {
		if (mc.gui.screen() != null || player.containerMenu != player.inventoryMenu) {
			return "screen open";
		}
		if (!player.isAlive() || player.isDeadOrDying()) {
			return "dead";
		}
		if (mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
			return "spectator";
		}
		if (player.isUsingItem()) {
			return "using an item";
		}
		if (autoEatBusy()) {
			return "Auto Eat is eating";
		}
		return null;
	}

	public static String waitingFor = "";

	private static void tickPending(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		waitingFor = "";
		if (pendingTicks > 0) {
			pendingTicks--;
			return;
		}
		// the delay is over. Hold until it is safe.
		if (bar == Bar.ACTIVE) {
			pendingTicks = -1;
			return;
		}
		if (hasOmen) {
			waitingFor = "omen active";
			return;
		}
		String why = blocker(mc, player);
		if (why != null) {
			waitingFor = why;
			return;
		}
		if (attempts > 0 && clock < retryAt) {
			return;
		}
		begin(mc, player, cfg);
	}

	private static int retryAt;

	private static int countBottles(LocalPlayer player) {
		Inventory inv = player.getInventory();
		int n = 0;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (inv.getItem(i).is(Items.OMINOUS_BOTTLE)) {
				n += inv.getItem(i).getCount();
			}
		}
		if (inv.getItem(Inventory.SLOT_OFFHAND).is(Items.OMINOUS_BOTTLE)) {
			n += inv.getItem(Inventory.SLOT_OFFHAND).getCount();
		}
		return n;
	}

	// ====================================================================================== drinking

	private static void begin(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		Inventory inv = player.getInventory();
		int total = countBottles(player);
		bottlesLeft = total;
		if (total == 0) {
			pendingTicks = -1;
			outOfBottles = true;
			notice("Out of ominous bottles. Stopped.", ChatFormatting.RED);
			if (cfg.warnSoundOn) {
				Sounds.playWarn(cfg);
			}
			return;
		}
		swapSource = swapDest = selectedBefore = selectedForDrink = -1;
		displaced = ItemStack.EMPTY;
		int sel = inv.getSelectedSlot();
		if (inv.getItem(sel).is(Items.OMINOUS_BOTTLE)) {
			hand = InteractionHand.MAIN_HAND;
		} else if (inv.getItem(Inventory.SLOT_OFFHAND).is(Items.OMINOUS_BOTTLE)) {
			hand = InteractionHand.OFF_HAND;
		} else {
			int hot = -1;
			for (int i = 0; i < 9; i++) {
				if (inv.getItem(i).is(Items.OMINOUS_BOTTLE)) {
					hot = i;
					break;
				}
			}
			if (hot >= 0) {
				selectedBefore = sel;
				inv.setSelectedSlot(hot);
				selectedForDrink = hot;
				hand = InteractionHand.MAIN_HAND;
			} else {
				int src = -1;
				for (int i = 9; i < 36; i++) {
					if (inv.getItem(i).is(Items.OMINOUS_BOTTLE)) {
						src = i;
						break;
					}
				}
				if (src < 0 || src < InventoryMenu.INV_SLOT_START || src >= InventoryMenu.INV_SLOT_END) {
					return;
				}
				int dest = cfg.hotbarSlot - 1;
				displaced = inv.getItem(dest).copy();
				swapSource = src;
				swapDest = dest;
				mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, src, dest, ContainerInput.SWAP, player);
				selectedBefore = sel;
				inv.setSelectedSlot(dest);
				selectedForDrink = dest;
				hand = InteractionHand.MAIN_HAND;
			}
		}
		startUse(mc, player, cfg);
	}

	private static void startUse(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		ItemStack inHand = player.getItemInHand(hand);
		if (!inHand.is(Items.OMINOUS_BOTTLE) || player.isUsingItem()) {
			failedAttempt(mc, player, cfg, "could not hold a bottle");
			return;
		}
		countBefore = inHand.getCount();
		mc.gameMode.useItem(player, hand);
		if (!player.isUsingItem()) {
			failedAttempt(mc, player, cfg, "the server or a cooldown refused");
			return;
		}
		mc.options.keyUse.setDown(true);
		heldUse = true;
		drinkTicks = 0;
		state = State.DRINKING;
	}

	private static void tickDrinking(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		if (mc.gui.screen() != null || !player.isAlive()) {
			// someone opened a screen: let go, put things back later
			if (player.isUsingItem()) {
				mc.gameMode.releaseUsingItem(player);
			}
			releaseUse(mc);
			state = State.IDLE;
			restore(mc, player, cfg);
			pendingTicks = 0;
			return;
		}
		drinkTicks++;
		if (player.isUsingItem() && drinkTicks < DRINK_TIMEOUT_TICKS) {
			mc.options.keyUse.setDown(true);
			return;
		}
		boolean timedOut = player.isUsingItem();
		if (timedOut) {
			mc.gameMode.releaseUsingItem(player);
		}
		releaseUse(mc);
		ItemStack now = player.getItemInHand(hand);
		boolean drank = !timedOut && (now.isEmpty() || now.getCount() < countBefore || !now.is(Items.OMINOUS_BOTTLE)
			|| player.hasEffect(MobEffects.BAD_OMEN) || player.hasEffect(MobEffects.RAID_OMEN));
		state = State.IDLE;
		restore(mc, player, cfg);
		if (drank) {
			drinks++;
			attempts = 0;
			pendingTicks = -1;
			awaitRaid = true;
			noRaidTicks = 0;
			bottlesLeft = countBottles(player);
			notice("Drank an ominous bottle. " + bottlesLeft + " left. Waiting for the raid to end.", ChatFormatting.LIGHT_PURPLE);
		} else {
			failedAttempt(mc, player, cfg, "the bottle was not finished");
		}
	}

	private static void failedAttempt(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg, String why) {
		releaseUse(mc);
		state = State.IDLE;
		restore(mc, player, cfg);
		attempts++;
		LOGGER.info("Drink attempt {} failed: {}", attempts, why);
		if (attempts >= MAX_ATTEMPTS) {
			pendingTicks = -1;
			halt("Could not drink an ominous bottle (" + why + "). Stopped.");
		} else {
			pendingTicks = 0;
			retryAt = clock + RETRY_GAP_TICKS;
		}
	}

	/** Swap the displaced item back and reselect the slot you were holding. */
	private static void restore(Minecraft mc, LocalPlayer player, AutoOminousConfig cfg) {
		Inventory inv = player.getInventory();
		boolean mayClick = mc.gui.screen() == null && player.containerMenu == player.inventoryMenu;
		if (cfg.restoreItems && swapSource >= 0 && mayClick) {
			ItemStack atSource = inv.getItem(swapSource);
			if (ItemStack.matches(atSource, displaced)) {
				mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, swapSource, swapDest, ContainerInput.SWAP, player);
			}
		}
		if (cfg.restoreItems && selectedBefore >= 0 && inv.getSelectedSlot() == selectedForDrink) {
			inv.setSelectedSlot(selectedBefore);
		}
		swapSource = swapDest = selectedBefore = selectedForDrink = -1;
		displaced = ItemStack.EMPTY;
	}

	private static void releaseUse(Minecraft mc) {
		if (heldUse) {
			heldUse = false;
			if (!com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT)) {
				mc.options.keyUse.setDown(false);
			}
		}
	}

	private static void abort(Minecraft mc) {
		if (mc.player != null && state != State.IDLE) {
			if (mc.player.isUsingItem() && heldUse) {
				mc.gameMode.releaseUsingItem(mc.player);
			}
			releaseUse(mc);
			state = State.IDLE;
			restore(mc, mc.player, AutoOminousConfig.get());
		}
		resetAll(mc);
	}

	private static void resetAll(Minecraft mc) {
		if (heldUse && mc.options != null) {
			releaseUse(mc);
		}
		state = State.IDLE;
		pendingTicks = -1;
		attempts = 0;
		awaitRaid = false;
		noRaidTicks = 0;
		noRaidStrikes = 0;
		lastBar = Bar.NONE;
		lastLevel = null;
		bar = Bar.NONE;
		swapSource = swapDest = selectedBefore = selectedForDrink = -1;
		displaced = ItemStack.EMPTY;
		waitingFor = "";
	}

	/** Forget everything (tests). */
	public static void resetSession() {
		Minecraft mc = Minecraft.getInstance();
		resetAll(mc);
		raidsFinished = 0;
		drinks = 0;
		outOfBottles = false;
		haltedReason = "";
		lastMessage = "";
		retryAt = 0;
	}

	// ====================================================================================== messages

	private static void halt(String msg) {
		haltedReason = msg;
		pendingTicks = -1;
		awaitRaid = false;
		notice(msg, ChatFormatting.RED);
		AutoOminousConfig cfg = AutoOminousConfig.get();
		if (cfg.warnSoundOn) {
			Sounds.playWarn(cfg);
		}
	}

	private static void notice(String msg, ChatFormatting color) {
		lastMessage = msg;
		LOGGER.info(msg);
		Minecraft mc = Minecraft.getInstance();
		AutoOminousConfig cfg = AutoOminousConfig.get();
		if (mc.player == null || cfg.messageMode == 0) {
			return;
		}
		Component c = Component.literal("Auto Ominous Bottle: " + msg).withStyle(color);
		if (cfg.messageMode == 1) {
			mc.gui.hud.setOverlayMessage(c, false);
		} else {
			mc.gui.hud.getChat().addClientSystemMessage(c);
		}
	}

	/** One-line status for the HUD. */
	public static String status() {
		if (!haltedReason.isEmpty()) {
			return haltedReason.startsWith("No raid") ? "No raid started, stopped" : "Could not drink, stopped";
		}
		if (outOfBottles) {
			return "Out of bottles";
		}
		if (state == State.DRINKING) {
			return "Drinking";
		}
		if (bar == Bar.ACTIVE) {
			return "Raid in progress";
		}
		if (pendingTicks > 0) {
			return "Drinking in " + AutoOminousConfig.formatSeconds((pendingTicks + 19) / 20);
		}
		if (pendingTicks == 0) {
			return waitingFor.isEmpty() ? "Drinking now" : "Waiting: " + waitingFor;
		}
		if (hasOmen) {
			return "Omen active, raid starting";
		}
		return "Waiting for raid end";
	}

	// ====================================================================================== Auto Eat

	private static Method eatBusy;
	private static boolean eatChecked;

	/** Auto Eat (another of the same author's mods) is in the middle of a meal: do not fight it. */
	private static boolean autoEatBusy() {
		if (!eatChecked) {
			eatChecked = true;
			if (FabricLoader.getInstance().isModLoaded("auto_eat")) {
				try {
					eatBusy = Class.forName("dev.glchd.autoeat.AutoEatMod").getMethod("busy");
				} catch (Throwable t) {
					eatBusy = null;
				}
			}
		}
		if (eatBusy == null) {
			return false;
		}
		try {
			return (Boolean) eatBusy.invoke(null);
		} catch (Throwable t) {
			return false;
		}
	}
}
