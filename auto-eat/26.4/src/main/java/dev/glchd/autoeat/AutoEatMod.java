package dev.glchd.autoeat;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Eats for you. Uses only what the vanilla client sends when you eat by hand:
 * a normal inventory SWAP click (container 0, no GUI open), a hotbar slot change,
 * and a use-item packet, then holds "use" until the food is finished.
 */
public class AutoEatMod implements ClientModInitializer {
	public static final String MOD_ID = "auto_eat";
	public static final Logger LOGGER = LoggerFactory.getLogger("AutoEat");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	/** Numpad . (decimal) as a USB HID usage id; InputConstants has no named constant for it. */
	public static final int KEY_NUMPAD_DECIMAL = 99;
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;

	private enum State { IDLE, WAIT_USE, EATING, RESTORE }

	private static State state = State.IDLE;
	private static int waitTicks;
	private static int clock;
	private static int cooldown;
	private static int conditionTicks;
	private static int eatingTicks;

	private static InteractionHand eatHand = InteractionHand.MAIN_HAND;
	private static int selectedBefore = -1;
	private static int selectedForEat = -1;
	private static int swapSource = -1;
	private static int swapDest = -1;
	private static ItemStack displaced = ItemStack.EMPTY;
	private static ItemStack eatingStack = ItemStack.EMPTY;
	private static int eatingCountBefore;
	private static boolean heldUse;

	private static float lastHealth = -1;
	private static int lastDamageClock = -100000;
	public static int mealsEaten;

	/** What the HUD should show. */
	public static String hudLine = "";
	public static int hudLineColor = 0xFFFFFFFF;
	public static long hudUntilMs;
	public static String idleReason = "";

	@Override
	public void onInitializeClient() {
		AutoEatConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.auto_eat.toggle", InputConstants.KEY_GRAVE, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.auto_eat.open_menu", KEY_NUMPAD_DECIMAL, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), AutoEatHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(AutoEatMod::onTick);
		LOGGER.info("Auto Eat ready. Toggle with ` (grave); settings with Numpad . or Mod Hub (F8).");
	}

	public static boolean busy() {
		return state != State.IDLE;
	}

	private static void onTick(Minecraft mc) {
		clock++;
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new AutoEatScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				AutoEatConfig cfg = AutoEatConfig.get();
				cfg.enabled = !cfg.enabled;
				AutoEatConfig.save();
				if (!cfg.enabled) {
					abort(mc);
				}
				say(mc, "Auto Eat: " + (cfg.enabled ? "ON" : "OFF"), cfg.enabled);
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick()) {
			}
		}

		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			resetAll();
			return;
		}
		LocalPlayer player = mc.player;
		trackDamage(player);
		AutoEatConfig cfg = AutoEatConfig.get();

		if (!cfg.enabled) {
			if (state != State.IDLE) {
				abort(mc);
			}
			idleReason = "";
			return;
		}

		switch (state) {
			case EATING -> tickEating(mc, player);
			case WAIT_USE -> {
				if (waitTicks > 0) {
					waitTicks--;
				} else {
					startUse(mc, player);
				}
			}
			case RESTORE -> tickRestore(mc, player);
			default -> tickIdle(mc, player, cfg);
		}
	}

	// ====================================================================================== decide

	private record Pick(int slot, ItemStack stack, boolean emergency) {
		boolean offhand() {
			return slot == Inventory.SLOT_OFFHAND;
		}
	}

	private static void trackDamage(LocalPlayer player) {
		float hp = player.getHealth();
		if (lastHealth >= 0 && hp < lastHealth) {
			lastDamageClock = clock;
		}
		lastHealth = hp;
	}

	/** Reason eating is paused right now, or null. Emergency eating skips the combat pause. */
	private static String pauseReason(Minecraft mc, LocalPlayer player, AutoEatConfig cfg, boolean emergency) {
		if (cfg.pauseInGui && mc.gui.screen() != null) {
			return "screen open";
		}
		if (mc.gui.screen() != null && player.containerMenu != player.inventoryMenu) {
			return "container open";
		}
		if (cfg.pauseUsingItem && player.isUsingItem()) {
			return "using item";
		}
		if (cfg.pauseMining && mc.gameMode.isDestroying()) {
			return "mining";
		}
		if (cfg.pauseRightClick && mc.options.keyUse.isDown()) {
			return "right-click held";
		}
		if (cfg.pauseGliding && player.isFallFlying()) {
			return "gliding";
		}
		if (cfg.pauseSprinting && player.isSprinting()) {
			return "sprinting";
		}
		if (cfg.pauseSneaking && player.isShiftKeyDown()) {
			return "sneaking";
		}
		if (cfg.pauseCombat && !emergency && cfg.combatSeconds > 0) {
			int sinceHurt = clock - lastDamageClock;
			int sinceHit = player.tickCount - player.getLastHurtMobTimestamp();
			if (sinceHurt < cfg.combatSeconds * 20 || (player.getLastHurtMobTimestamp() > 0 && sinceHit >= 0 && sinceHit < cfg.combatSeconds * 20)) {
				return "in combat";
			}
		}
		return null;
	}

	private static void tickIdle(Minecraft mc, LocalPlayer player, AutoEatConfig cfg) {
		idleReason = "";
		if (cooldown > 0) {
			cooldown--;
			return;
		}
		if (mc.gameMode.getPlayerMode() == GameType.SPECTATOR || !player.isAlive()) {
			conditionTicks = 0;
			return;
		}
		if (cfg.disableInCreative && (player.getAbilities().instabuild || mc.gameMode.getPlayerMode() == GameType.CREATIVE)) {
			conditionTicks = 0;
			return;
		}
		int foodLevel = player.getFoodData().getFoodLevel();
		float hp = player.getHealth();
		boolean hungry = foodLevel <= cfg.hungerDrumsticks * 2 && foodLevel < 20;
		boolean hurtTrigger = cfg.eatWhenHealthLow && hp <= cfg.lowHealthHearts * 2 && foodLevel < 20;
		boolean gappleTrigger = (cfg.goldenAppleEmergency || cfg.enchantedGoldenAppleEmergency) && hp <= cfg.goldenAppleHearts * 2;
		if (hungry && cfg.maxSaturation < 20 && player.getFoodData().getSaturationLevel() > cfg.maxSaturation && !hurtTrigger) {
			hungry = false;
		}
		if (!hungry && !hurtTrigger && !gappleTrigger) {
			conditionTicks = 0;
			return;
		}
		Pick pick = null;
		boolean normal = hungry || hurtTrigger;
		boolean invAllowed = mc.gui.screen() == null && player.containerMenu == player.inventoryMenu;
		if (normal) {
			pick = choose(player, cfg, foodLevel, hurtTrigger, false, invAllowed);
		}
		if (pick == null && gappleTrigger) {
			pick = choose(player, cfg, foodLevel, true, true, invAllowed);
		}
		if (pick == null) {
			conditionTicks = 0;
			if (normal) {
				idleReason = "no food";
			}
			return;
		}
		String pause = pauseReason(mc, player, cfg, pick.emergency());
		if (pause != null) {
			conditionTicks = 0;
			idleReason = "paused: " + pause;
			return;
		}
		conditionTicks++;
		idleReason = "eating soon";
		if (conditionTicks > cfg.eatDelayTicks) {
			conditionTicks = 0;
			begin(mc, player, pick);
		}
	}

	/** Pick the food slot to eat from, or null. Slot is a player inventory index (0-8 hotbar, 9-35 main, 40 offhand). */
	private static Pick choose(LocalPlayer player, AutoEatConfig cfg, int foodLevel, boolean ignoreWaste, boolean emergency, boolean invAllowed) {
		Inventory inv = player.getInventory();
		List<Pick> offhand = new ArrayList<>();
		List<Pick> hotbar = new ArrayList<>();
		List<Pick> main = new ArrayList<>();
		if (cfg.useOffhand) {
			consider(inv.getItem(Inventory.SLOT_OFFHAND), Inventory.SLOT_OFFHAND, offhand, cfg, player, foodLevel, ignoreWaste, emergency);
		}
		for (int i = 0; i < 9; i++) {
			consider(inv.getItem(i), i, hotbar, cfg, player, foodLevel, ignoreWaste, emergency);
		}
		if (cfg.useInventory && invAllowed) {
			for (int i = 9; i < 36; i++) {
				consider(inv.getItem(i), i, main, cfg, player, foodLevel, ignoreWaste, emergency);
			}
		}
		if (cfg.preferHotbar) {
			for (List<Pick> tier : List.of(offhand, hotbar, main)) {
				Pick p = best(tier, cfg, foodLevel, emergency);
				if (p != null) {
					return p;
				}
			}
			return null;
		}
		List<Pick> everything = new ArrayList<>(offhand);
		everything.addAll(hotbar);
		everything.addAll(main);
		return best(everything, cfg, foodLevel, emergency);
	}

	private static void consider(ItemStack s, int slot, List<Pick> out, AutoEatConfig cfg, LocalPlayer player, int foodLevel, boolean ignoreWaste, boolean emergency) {
		FoodProperties f = FoodInfo.food(s);
		if (f == null) {
			return;
		}
		if (emergency) {
			boolean ok = (cfg.goldenAppleEmergency && FoodInfo.isGoldenApple(s)) || (cfg.enchantedGoldenAppleEmergency && FoodInfo.isEnchantedGoldenApple(s));
			if (!ok) {
				return;
			}
		} else if (!FoodInfo.isAllowed(s, cfg)) {
			return;
		}
		if (!player.canEat(f.canAlwaysEat())) {
			return;
		}
		if (!emergency && !ignoreWaste && cfg.onlyWhenItHeals && foodLevel + f.nutrition() > 20) {
			return;
		}
		out.add(new Pick(slot, s, emergency));
	}

	private static Pick best(List<Pick> list, AutoEatConfig cfg, int foodLevel, boolean emergency) {
		Pick bestPick = null;
		for (Pick p : list) {
			if (bestPick == null || better(p, bestPick, cfg, foodLevel, emergency)) {
				bestPick = p;
			}
		}
		return bestPick;
	}

	private static boolean better(Pick a, Pick b, AutoEatConfig cfg, int foodLevel, boolean emergency) {
		FoodProperties fa = FoodInfo.food(a.stack());
		FoodProperties fb = FoodInfo.food(b.stack());
		if (emergency) {
			// plain golden apples before enchanted ones
			boolean ea = FoodInfo.isEnchantedGoldenApple(a.stack());
			boolean eb = FoodInfo.isEnchantedGoldenApple(b.stack());
			if (ea != eb) {
				return !ea;
			}
			return false;
		}
		int score = switch (cfg.foodMode) {
			case 1 -> Integer.compare(fb.nutrition(), fa.nutrition()) * 1000 + Float.compare(fb.saturation(), fa.saturation());
			case 2 -> {
				boolean fitA = foodLevel + fa.nutrition() <= 20;
				boolean fitB = foodLevel + fb.nutrition() <= 20;
				if (fitA != fitB) {
					yield fitA ? 1 : -1;
				}
				if (fitA) {
					yield Integer.compare(fa.nutrition(), fb.nutrition()) * 1000 + Float.compare(fa.saturation(), fb.saturation());
				}
				yield Integer.compare(fb.nutrition(), fa.nutrition()) * 1000 + Float.compare(fb.saturation(), fa.saturation());
			}
			default -> Integer.compare(fa.nutrition(), fb.nutrition()) * 1000 + Float.compare(fa.saturation(), fb.saturation());
		};
		return score > 0;
	}

	// ====================================================================================== act

	private static void begin(Minecraft mc, LocalPlayer player, Pick pick) {
		Inventory inv = player.getInventory();
		eatingStack = pick.stack().copy();
		eatingCountBefore = pick.stack().getCount();
		swapSource = -1;
		swapDest = -1;
		selectedBefore = -1;
		selectedForEat = -1;
		displaced = ItemStack.EMPTY;
		if (pick.offhand()) {
			eatHand = InteractionHand.OFF_HAND;
			startUse(mc, player);
			return;
		}
		eatHand = InteractionHand.MAIN_HAND;
		int slot = pick.slot();
		if (slot < 9) {
			if (inv.getSelectedSlot() != slot) {
				selectedBefore = inv.getSelectedSlot();
				inv.setSelectedSlot(slot);
				selectedForEat = slot;
				state = State.WAIT_USE;
				waitTicks = 1;
				hudSet("Eating " + eatingStack.getHoverName().getString(), 0xFFFFFFFF);
				return;
			}
			startUse(mc, player);
			return;
		}
		// food is in the main inventory: swap it into the slot you are holding, eat, swap back
		if (player.containerMenu != player.inventoryMenu || mc.gui.screen() != null || slot < InventoryMenu.INV_SLOT_START || slot >= InventoryMenu.INV_SLOT_END) {
			return;
		}
		int dest = inv.getSelectedSlot();
		displaced = inv.getItem(dest).copy();
		swapSource = slot;
		swapDest = dest;
		mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, dest, ContainerInput.SWAP, player);
		state = State.WAIT_USE;
		waitTicks = 1;
		hudSet("Eating " + eatingStack.getHoverName().getString(), 0xFFFFFFFF);
	}

	private static void startUse(Minecraft mc, LocalPlayer player) {
		ItemStack inHand = player.getItemInHand(eatHand);
		FoodProperties f = FoodInfo.food(inHand);
		if (f == null || player.isUsingItem() || !player.canEat(f.canAlwaysEat())) {
			failed(mc, player, "could not start");
			return;
		}
		eatingStack = inHand.copy();
		eatingCountBefore = inHand.getCount();
		mc.gameMode.useItem(player, eatHand);
		if (!player.isUsingItem()) {
			failed(mc, player, "server or cooldown refused");
			return;
		}
		mc.options.keyUse.setDown(true);
		heldUse = true;
		eatingTicks = 0;
		state = State.EATING;
		hudSet("Eating " + eatingStack.getHoverName().getString(), 0xFFFFFFFF);
	}

	private static void tickEating(Minecraft mc, LocalPlayer player) {
		eatingTicks++;
		if (player.isUsingItem() && eatingTicks < 120) {
			mc.options.keyUse.setDown(true);
			return;
		}
		boolean timedOut = player.isUsingItem();
		if (timedOut) {
			mc.gameMode.releaseUsingItem(player);
		}
		releaseUse(mc);
		ItemStack now = player.getItemInHand(eatHand);
		boolean ate = now.isEmpty() || now.getCount() < eatingCountBefore || !now.is(eatingStack.getItem());
		if (ate) {
			mealsEaten++;
			hudSet("Ate " + eatingStack.getHoverName().getString(), 0xFF7BD88F);
			cooldown = 6;
		} else {
			hudSet("Eating interrupted", 0xFFFFB454);
			cooldown = 30;
		}
		state = State.RESTORE;
		tickRestore(mc, player);
	}

	private static void tickRestore(Minecraft mc, LocalPlayer player) {
		boolean mayClick = mc.gui.screen() == null && player.containerMenu == player.inventoryMenu;
		if (swapSource >= 0 && !mayClick) {
			return; // wait until the screen closes, then swap back
		}
		Inventory inv = player.getInventory();
		if (swapSource >= 0) {
			ItemStack atSource = inv.getItem(swapSource);
			if (ItemStack.matches(atSource, displaced)) {
				mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, swapSource, swapDest, ContainerInput.SWAP, player);
			} else {
				LOGGER.info("Inventory changed while eating; leaving the slots as they are.");
			}
		}
		if (selectedBefore >= 0 && inv.getSelectedSlot() == selectedForEat) {
			inv.setSelectedSlot(selectedBefore);
		}
		swapSource = swapDest = selectedBefore = selectedForEat = -1;
		displaced = ItemStack.EMPTY;
		state = State.IDLE;
	}

	private static void failed(Minecraft mc, LocalPlayer player, String why) {
		LOGGER.info("Auto Eat could not eat: {}", why);
		hudSet("Could not eat", 0xFFFF7070);
		cooldown = 40;
		releaseUse(mc);
		state = State.RESTORE;
		tickRestore(mc, player);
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
			state = State.RESTORE;
			tickRestore(mc, mc.player);
		}
		resetAll();
	}

	private static void resetAll() {
		if (heldUse && Minecraft.getInstance().options != null) {
			releaseUse(Minecraft.getInstance());
		}
		state = State.IDLE;
		waitTicks = cooldown = conditionTicks = 0;
		swapSource = swapDest = selectedBefore = selectedForEat = -1;
		displaced = ItemStack.EMPTY;
		lastHealth = -1;
		idleReason = "";
	}

	// ====================================================================================== hud + chat

	private static void hudSet(String line, int color) {
		hudLine = line;
		hudLineColor = color;
		hudUntilMs = System.currentTimeMillis() + 2500;
	}

	public static boolean eating() {
		return state == State.EATING || state == State.WAIT_USE;
	}

	private static void say(Minecraft mc, String msg, boolean on) {
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}
}
