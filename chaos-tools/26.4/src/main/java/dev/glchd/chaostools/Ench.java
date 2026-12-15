package dev.glchd.chaostools;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

/** The eleven enchantments. The real definitions are JSON files in data/chaostools/enchantment; this holds the keys and looks levels up. */
public enum Ench {
	DEBT("debt", "Debt", "Mining tools. A curse: you must bank worthless blocks (dirt, sand, gravel) before you may mine one valuable block. Draining hunger while you are in the hole."),
	PERMIT("permit", "Permit", "Mining tools. Every block you break is a dice roll: approved or denied. Higher level = better odds."),
	DIET("diet", "Diet", "Melee weapons. Every hit shrinks the target. Kills drop only a single item."),
	CONSEQUENCE("consequence", "Consequence", "Compass. Right-click points at the nearest hostile mob, but wakes every hostile nearby and sends them after you."),
	GRAVITY("gravity", "Gravity", "Pickaxes. Mined blocks drop straight into your hands and the blocks above the hole fall down."),
	ECHO("echo", "Echo", "Melee weapons. Every hit repeats a moment later as an echo hit."),
	TARIFF("tariff", "Tariff", "Chestplates. Melee attackers pay: they take damage back and their weapon wears out faster."),
	INTEREST("interest", "Interest", "Mining tools. Every block mined is a deposit; the tool pays out experience as interest."),
	REBOUND("rebound", "Rebound", "Boots. You take no fall damage; you bounce back up instead. Sneak to land normally."),
	COLLATERAL("collateral", "Collateral", "Bows and crossbows. An arrow that kills a hostile mob also blasts the hostile mobs around it."),
	GAMBLE("gamble", "Gamble", "Mining tools. Every block is a coin flip: drops doubled, or drops lost. Higher level = better odds.");

	public final String id;
	public final String displayName;
	public final String description;
	public final ResourceKey<Enchantment> key;

	Ench(String id, String displayName, String description) {
		this.id = id;
		this.displayName = displayName;
		this.description = description;
		this.key = ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(ChaosToolsMod.MOD_ID, id));
	}

	public boolean enabled() {
		return ChaosConfig.isOn(id);
	}

	/** Level of this enchantment on the stack, or 0 if it has none or it is switched off in the config. */
	public int level(Level level, ItemStack stack) {
		if (stack.isEmpty() || !enabled()) {
			return 0;
		}
		Optional<Holder.Reference<Enchantment>> holder = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key);
		if (holder.isEmpty()) {
			return 0;
		}
		return EnchantmentHelper.getItemEnchantmentLevel(holder.get(), stack);
	}
}
