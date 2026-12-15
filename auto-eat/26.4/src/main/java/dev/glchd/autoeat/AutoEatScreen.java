package dev.glchd.autoeat;

import dev.glchd.autoeat.ui.ThemedScreen;
import dev.glchd.autoeat.ui.Ui;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

public class AutoEatScreen extends ThemedScreen {
	public AutoEatScreen(@Nullable Screen parent) {
		super("Auto Eat", parent);
	}

	@Override
	protected String subtitle() {
		return "eats for you when your hunger gets low";
	}

	@Override
	protected int preferredWidth() {
		return 470;
	}

	@Override
	protected int preferredHeight() {
		return 400;
	}

	@Override
	protected void build() {
		AutoEatConfig c = AutoEatConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + AutoEatMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var when = section("WHEN TO EAT");
		slider(when, "Eat at or below", 1, 10, 1, () -> c.hungerDrumsticks, v -> c.hungerDrumsticks = (int) v, " / 10 drumsticks",
			"Start eating when your hunger bar is at or below this many drumsticks. Default 6.");
		toggle(when, "Only when it won't waste food", () -> c.onlyWhenItHeals, v -> c.onlyWhenItHeals = v,
			"Skip food that would restore more hunger than you are missing. Turn this off to eat as soon as you are at the threshold.");
		slider(when, "Saturation limit", 0, 20, 1, () -> c.maxSaturation, v -> c.maxSaturation = (int) v, "",
			"Only eat when your saturation is at or below this. 20 means ignore saturation. Low saturation means your hunger bar is about to drop.");
		toggle(when, "Also eat when health is low", () -> c.eatWhenHealthLow, v -> c.eatWhenHealthLow = v,
			"Eat even above the hunger threshold when your health is low and you are not full. Food level 18 or more heals you.");
		slider(when, "Low health at or below", 1, 10, 1, () -> c.lowHealthHearts, v -> c.lowHealthHearts = (int) v, " hearts", null);
		slider(when, "Eat delay", 0, 40, 1, () -> c.eatDelayTicks, v -> c.eatDelayTicks = (int) v, " ticks",
			"How long the conditions must hold before it starts eating. 20 ticks is one second.");

		var pick = section("WHICH FOOD");
		segmented(pick, "Prefer", new String[]{"Best food", "Worst food", "Best fit"}, () -> c.foodMode, v -> c.foodMode = v,
			"Best food eats the most filling food. Worst food uses up your cheap food first. Best fit eats the biggest food that does not waste hunger.");
		toggle(pick, "Prefer hotbar food", () -> c.preferHotbar, v -> c.preferHotbar = v,
			"Eat food that is already in your hotbar before looking in the inventory.");
		toggle(pick, "Use inventory food", () -> c.useInventory, v -> c.useInventory = v,
			"If there is no hotbar food, swap food from the inventory into the slot you are holding with a normal click, eat it, then swap your item back.");
		toggle(pick, "Use offhand food", () -> c.useOffhand, v -> c.useOffhand = v,
			"Eat food held in the offhand without changing your hotbar. Totems and shields are never touched.");

		var gold = section("GOLDEN APPLES");
		toggle(gold, "Eat when health is low", () -> c.goldenAppleEmergency, v -> c.goldenAppleEmergency = v,
			"Golden apples are blocked in the food list. This lets them be eaten as an emergency heal when your health drops low, even if you are not hungry. Skips the combat pause.");
		slider(gold, "Low health at or below", 1, 10, 1, () -> c.goldenAppleHearts, v -> c.goldenAppleHearts = (int) v, " hearts", null);
		toggle(gold, "Include enchanted golden apples", () -> c.enchantedGoldenAppleEmergency, v -> c.enchantedGoldenAppleEmergency = v,
			"Also allow enchanted golden apples for the emergency heal. Plain golden apples are used first.");

		var pause = section("PAUSE WHILE");
		toggle(pause, "Using a bow, trident or shield", () -> c.pauseUsingItem, v -> c.pauseUsingItem = v,
			"Do not start eating while you are drawing a bow or crossbow, charging a trident, blocking with a shield or using any other item.");
		toggle(pause, "Mining", () -> c.pauseMining, v -> c.pauseMining = v, "Wait until you stop breaking a block.");
		toggle(pause, "A screen is open", () -> c.pauseInGui, v -> c.pauseInGui = v,
			"Wait while a menu, chat or container is open. With this off it can still eat from the hotbar or offhand, but never swaps from the inventory.");
		toggle(pause, "Holding right-click", () -> c.pauseRightClick, v -> c.pauseRightClick = v,
			"Wait while you hold the use button, for example while placing blocks.");
		toggle(pause, "Gliding with elytra", () -> c.pauseGliding, v -> c.pauseGliding = v, null);
		toggle(pause, "In combat", () -> c.pauseCombat, v -> c.pauseCombat = v,
			"Wait after you take damage or hit something. Golden apple emergencies ignore this.");
		slider(pause, "Combat timer", 0, 30, 1, () -> c.combatSeconds, v -> c.combatSeconds = (int) v, " s",
			"Seconds since the last damage you took or dealt before it is safe to eat.");
		toggle(pause, "Sprinting", () -> c.pauseSprinting, v -> c.pauseSprinting = v,
			"Eating stops your sprint. Turn this on to wait until you stop sprinting.");
		toggle(pause, "Sneaking", () -> c.pauseSneaking, v -> c.pauseSneaking = v, null);
		toggle(pause, "Disable in Creative", () -> c.disableInCreative, v -> c.disableInCreative = v, null);

		var hud = section("HUD INDICATOR");
		segmented(hud, "Show", new String[]{"Off", "When needed", "Always"}, () -> c.hudMode, v -> c.hudMode = v,
			"When needed shows the card while eating, after a meal, and when it is waiting or out of food. Always also shows your hunger.");
		color(hud, "Color", () -> c.hudColor, v -> c.hudColor = v & 0xFFFFFF, 0x7BD88F, "Accent color of the card.");
		slider(hud, "Size", 50, 300, 5, () -> Math.round(c.hudSize * 100), v -> c.hudSize = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);

		var list = section("FOOD LIST");
		note(list, "Food with side effects (poison, hunger, teleport, buffs) is blocked by default. Click any food to allow or block it.");
		buttons(list, new String[]{"Allow all", "Block all", "Defaults"}, new Runnable[]{
			() -> {
				for (ItemStack s : FoodInfo.allFoods()) {
					FoodInfo.setAllowed(s, true, c);
				}
				save();
			},
			() -> {
				for (ItemStack s : FoodInfo.allFoods()) {
					FoodInfo.setAllowed(s, false, c);
				}
				save();
			},
			() -> {
				c.forceAllow.clear();
				c.forceBlock.clear();
				save();
			}
		}, new String[]{"Allow every food.", "Block every food.", "Back to the default list."});
		for (ItemStack s : FoodInfo.allFoods()) {
			foodRow(list, s, c);
		}

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", AutoEatMod.TOGGLE);
		keyInfo(keys, "Open this menu", AutoEatMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");

		var warn = section("NOTE");
		note(warn, "Only vanilla use-item and inventory click packets are sent, so it works on servers. Strict anti-cheats may still flag auto-eating, so check the server rules first.");
	}

	private void foodRow(Section s, ItemStack stack, AutoEatConfig c) {
		FoodProperties f = FoodInfo.food(stack);
		boolean effects = FoodInfo.hasSideEffects(stack);
		String name = stack.getHoverName().getString();
		String tip = f.nutrition() + " hunger, " + String.format("%.1f", f.saturation()) + " saturation" + (effects ? ". Has side effects, blocked by default." : ".");
		row(s, 19, (g, x, y, w) -> {
			boolean on = FoodInfo.isAllowed(stack, c);
			g.fakeItem(stack, x + 6, y + 1);
			g.text(font, clip(name, w - 46 - 24), x + 26, y + 6, on ? Ui.C_TEXT : 0xFF80809A, false);
			drawSwitch(g, x + w - 8 - 22, y + 4, on);
			Hit h = hit(x + 2, y, w - 4, 19);
			if (h != null) {
				h.left = () -> {
					FoodInfo.setAllowed(stack, !FoodInfo.isAllowed(stack, c), c);
					save();
				};
				h.tip = List.of(tip);
				if (h.contains(mouseX, mouseY)) {
					Ui.rr(g, x + 2, y, w - 4, 19, 3, Ui.C_HOVER);
				}
			}
		});
	}

	@Override
	protected void save() {
		AutoEatConfig.save();
	}

	@Override
	protected String footerLeft() {
		return AutoEatMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + AutoEatMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return AutoEatConfig.get().enabled ? "on" : "off";
	}
}
