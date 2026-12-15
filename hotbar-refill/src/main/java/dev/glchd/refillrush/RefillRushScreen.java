package dev.glchd.refillrush;

import dev.glchd.refillrush.ui.ThemedScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class RefillRushScreen extends ThemedScreen {
	public RefillRushScreen(@Nullable Screen parent) {
		super("Hotbar Refill", parent);
	}

	@Override
	protected String subtitle() {
		return "restocks the same hotbar slot when a stack runs out or a tool is about to break";
	}

	@Override
	protected int preferredHeight() {
		return 380;
	}

	@Override
	protected void build() {
		RefillRushConfig c = RefillRushConfig.get();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch (" + RefillRushMod.TOGGLE.getTranslatedKeyMessage().getString() + ")");

		var kinds = section("WHAT TO REFILL");
		toggle(kinds, "Blocks", () -> c.refillBlocks, v -> c.refillBlocks = v,
			"Refill after placing the last block in a slot.");
		toggle(kinds, "Food", () -> c.refillFood, v -> c.refillFood = v,
			"Refill after eating the last item in a food stack.");
		toggle(kinds, "Throwables", () -> c.refillThrowables, v -> c.refillThrowables = v,
			"Refill ender pearls, snowballs, eggs, wind charges and experience bottles.");
		toggle(kinds, "Tools", () -> c.refillTools, v -> c.refillTools = v,
			"When a pickaxe, axe, shovel, hoe, sword, shears, flint and steel, fishing rod, bow, crossbow, trident or mace breaks, put another of the same type in that slot. On by default.");
		toggle(kinds, "Potions", () -> c.refillPotions, v -> c.refillPotions = v,
			"Refill potions, splash potions and lingering potions.");
		toggle(kinds, "Other items", () -> c.refillOther, v -> c.refillOther = v,
			"Refill anything else that is not in the groups above.");
		note(kinds, "Only the slot that just emptied is filled. The selected hotbar slot is never changed, so this does not fight Auto Tool Switch.");

		var buckets = section("BUCKETS");
		toggle(buckets, "Water buckets", () -> c.refillWaterBuckets, v -> c.refillWaterBuckets = v,
			"When a water bucket is placed and becomes an empty bucket, immediately swap a full water bucket into that same slot. On by default. The empty bucket goes to the inventory slot the full one came from.");
		toggle(buckets, "Lava buckets", () -> c.refillLavaBuckets, v -> c.refillLavaBuckets = v,
			"Same restock after placing lava. Off by default.");
		toggle(buckets, "Powder snow buckets", () -> c.refillPowderSnowBuckets, v -> c.refillPowderSnowBuckets = v,
			"Same restock after placing powder snow. Off by default.");
		toggle(buckets, "Fish and axolotl buckets", () -> c.refillFishBuckets, v -> c.refillFishBuckets = v,
			"Restock cod, salmon, tropical fish, pufferfish, axolotl and tadpole buckets after they are emptied. Off by default.");
		toggle(buckets, "Fill an empty bucket with water", () -> c.refillEmptyBucketWithWater, v -> c.refillEmptyBucketWithWater = v,
			"If a slot already holds an empty bucket, swap in a water bucket even if it did not just come from placing water. Off by default.");
		note(buckets, "Bucket restocks are always instant, with no click delay. Mid-air clutch switching is handled by Auto Tool Switch, not this mod.");

		var match = section("MATCHING");
		segmented(match, "Match", new String[]{"Exact item", "Same category"},
			() -> c.matchMode, v -> c.matchMode = v,
			"Exact item restocks only the same item (oak planks for oak planks). Same category allows any planks, any food, and similar groups. Tools always stay the same type, preferring the same material and enchantments.");
		slider(match, "Refill early", 0, 16, 1, () -> c.refillEarly, v -> c.refillEarly = (int) v, "",
			"When the stack shrinks to this many items or fewer, swap in a fuller stack. 0 means only when the slot is empty.");

		var tools = section("TOOLS");
		toggle(tools, "Swap out before it breaks", () -> c.swapBeforeBreak, v -> c.swapBeforeBreak = v,
			"Move a tool to your inventory and put a replacement in the same slot when little durability remains, so an enchanted tool is not destroyed. On by default.");
		slider(tools, "Swap-out durability", 1, 20, 1, () -> c.swapBeforeDurability, v -> c.swapBeforeDurability = (int) v, "",
			"Swap the tool out when it has this many durability points or fewer left. Default 3.");
		note(tools, "The replacement is the same tool type. Same material and enchantments are preferred, then the sturdiest one left in your inventory.");

		var behave = section("BEHAVIOR");
		toggle(behave, "Refill the offhand", () -> c.refillOffhand, v -> c.refillOffhand = v,
			"Also restock the offhand slot, including totems, food and blocks. On by default.");
		slider(behave, "Click delay", 0, 10, 1, () -> c.clickDelay, v -> c.clickDelay = (int) v, " ticks",
			"Wait this many ticks after a stack runs out before clicking. 0 is immediate. Saving a tool before it breaks is always immediate.");
		toggle(behave, "Ignore while sneaking", () -> c.sneakBypass, v -> c.sneakBypass = v,
			"Do not refill or swap tools while you are sneaking.");
		toggle(behave, "Disable in Creative", () -> c.disableInCreative, v -> c.disableInCreative = v,
			"Do nothing in Creative mode, where stacks do not run out.");

		var hud = section("HUD");
		toggle(hud, "Show notice when it refills", () -> c.showHud, v -> c.showHud = v,
			"A short gold label after a refill or a save-before-break swap.");
		color(hud, "Color", () -> c.hudColor, v -> c.hudColor = v & 0xFFFFFF, 0xF4C14D, "Accent color of the notice.");
		slider(hud, "Size", 50, 300, 5, () -> Math.round(c.hudSize * 100), v -> c.hudSize = (float) (v / 100.0), " %", null);
		slider(hud, "Position X", 0, 800, 2, () -> c.hudX, v -> c.hudX = (int) v, " px", null);
		slider(hud, "Position Y", 0, 450, 2, () -> c.hudY, v -> c.hudY = (int) v, " px", null);
		toggle(hud, "Sound on refill", () -> c.playSound, v -> c.playSound = v,
			"Play a short pickup sound when a slot is refilled or a tool is saved.");

		var keys = section("KEYS");
		keyInfo(keys, "Toggle this mod", RefillRushMod.TOGGLE);
		keyInfo(keys, "Open this menu", RefillRushMod.OPEN_MENU);
		note(keys, "You can also open this menu from Mod Hub (F8) or Mod Menu.");
	}

	@Override
	protected void save() {
		RefillRushConfig.save();
	}

	@Override
	protected String footerLeft() {
		return RefillRushMod.TOGGLE.getTranslatedKeyMessage().getString() + " toggles   ·   " + RefillRushMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " menu   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return RefillRushConfig.get().enabled ? "on" : "off";
	}
}
