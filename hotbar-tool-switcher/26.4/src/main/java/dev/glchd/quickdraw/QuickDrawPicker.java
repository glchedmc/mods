package dev.glchd.quickdraw;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Picks a hotbar slot and changes only the selected slot, the way a player would.
 * Runs at the start of the client tick so the vanilla carried-item packet is sent
 * before this tick's mining or attack.
 */
public final class QuickDrawPicker {
	private static final int SWITCH_BACK_DELAY = 6;
	private static final int HOTBAR = Inventory.getSelectionSize();

	private static int savedSlot = -1;
	private static int lastAutoSlot = -1;
	private static boolean honorManual;
	private static int idleTicks = 0;
	private static boolean wasBusy;

	private QuickDrawPicker() {
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			reset();
			return;
		}
		QuickDrawConfig cfg = QuickDrawConfig.get();
		LocalPlayer player = mc.player;
		if (!cfg.enabled || mc.gui.screen() != null || player.isSpectator() || player.isCreative()) {
			if (wasBusy) {
				maybeSwitchBack(player, cfg, true);
			}
			return;
		}

		int current = player.getInventory().getSelectedSlot();
		if (lastAutoSlot >= 0 && current != lastAutoSlot) {
			honorManual = true;
		}

		boolean attackHeld = mc.options.keyAttack.isDown() && mc.mouseHandler.isMouseGrabbed();
		boolean destroying = mc.gameMode.isDestroying();
		HitResult hit = mc.hitResult;
		boolean busy = false;

		if (attackHeld && hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
			busy = true;
			if (!honorManual) {
				selectTool(player, cfg, mc.level.getBlockState(blockHit.getBlockPos()), BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(blockHit.getBlockPos()).getBlock()));
			}
		} else if (cfg.switchForCombat && attackHeld && hit instanceof EntityHitResult entityHit && isCombatTarget(entityHit.getEntity(), player)) {
			busy = true;
			if (!honorManual) {
				selectWeapon(player, cfg);
			}
		}

		if (busy || destroying) {
			wasBusy = true;
			idleTicks = 0;
		} else if (wasBusy) {
			idleTicks++;
			if (idleTicks >= SWITCH_BACK_DELAY) {
				maybeSwitchBack(player, cfg, false);
			}
		}
	}

	private static void maybeSwitchBack(LocalPlayer player, QuickDrawConfig cfg, boolean immediate) {
		if (cfg.switchBack && savedSlot >= 0 && savedSlot < HOTBAR && player.getInventory().getSelectedSlot() != savedSlot) {
			if (!honorManual || immediate) {
				player.getInventory().setSelectedSlot(savedSlot);
			}
		}
		reset();
	}

	private static void reset() {
		savedSlot = -1;
		lastAutoSlot = -1;
		honorManual = false;
		idleTicks = 0;
		wasBusy = false;
	}

	private static void selectTool(LocalPlayer player, QuickDrawConfig cfg, BlockState state, Identifier blockId) {
		if (matchesBlockList(cfg.blockBlacklist, blockId, state)) {
			return;
		}
		float hardness = state.getDestroySpeed(player.level(), player.blockPosition());
		if (hardness < 0.0F) {
			return;
		}
		int best = bestToolSlot(player, cfg, state, blockId);
		swapTo(player, best);
	}

	private static void selectWeapon(LocalPlayer player, QuickDrawConfig cfg) {
		int best = bestWeaponSlot(player, cfg);
		swapTo(player, best);
	}

	private static void swapTo(LocalPlayer player, int slot) {
		if (slot < 0) {
			return;
		}
		int current = player.getInventory().getSelectedSlot();
		if (slot == current) {
			lastAutoSlot = current;
			return;
		}
		if (savedSlot < 0) {
			savedSlot = current;
		}
		player.getInventory().setSelectedSlot(slot);
		lastAutoSlot = slot;
	}

	private static int bestToolSlot(LocalPlayer player, QuickDrawConfig cfg, BlockState state, Identifier blockId) {
		Preference pref = preferenceFor(cfg, state, blockId);
		int bestSlot = -1;
		double bestSpeed = -1;
		boolean bestHasPref = false;
		boolean foundPreferred = false;
		double[] speeds = new double[HOTBAR];
		boolean[] preferred = new boolean[HOTBAR];
		boolean[] usable = new boolean[HOTBAR];

		for (int i = 0; i < HOTBAR; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!isUsableTool(stack, cfg)) {
				speeds[i] = -1;
				continue;
			}
			usable[i] = true;
			double speed = miningSpeed(stack, state);
			speeds[i] = speed;
			boolean hasPref = pref != Preference.NONE && hasEnchant(player, stack, pref == Preference.FORTUNE ? Enchantments.FORTUNE : Enchantments.SILK_TOUCH);
			preferred[i] = hasPref;
			if (hasPref) {
				foundPreferred = true;
			}
		}

		for (int i = 0; i < HOTBAR; i++) {
			if (!usable[i]) {
				continue;
			}
			double speed = speeds[i];
			boolean hasPref = preferred[i];
			// Skip the "wrong" loot enchant when a preferred one exists and this tool is not preferred.
			if (foundPreferred && !hasPref && pref != Preference.NONE) {
				continue;
			}
			boolean better;
			if (bestSlot < 0) {
				better = true;
			} else if (hasPref != bestHasPref) {
				better = hasPref;
			} else if (Math.abs(speed - bestSpeed) > 0.001) {
				better = speed > bestSpeed;
			} else {
				// tie: stay on the current slot if possible, else lower slot
				int current = player.getInventory().getSelectedSlot();
				better = i == current;
			}
			if (better) {
				bestSlot = i;
				bestSpeed = speed;
				bestHasPref = hasPref;
			}
		}

		// If we filtered out everything because of preference, fall back to raw speed.
		if (bestSlot < 0) {
			for (int i = 0; i < HOTBAR; i++) {
				if (usable[i] && speeds[i] > bestSpeed) {
					bestSpeed = speeds[i];
					bestSlot = i;
				}
			}
		}

		int current = player.getInventory().getSelectedSlot();
		if (bestSlot < 0 || bestSlot == current) {
			return -1;
		}
		return bestSlot;
	}

	private static int bestWeaponSlot(LocalPlayer player, QuickDrawConfig cfg) {
		int current = player.getInventory().getSelectedSlot();
		int bestSlot = -1;
		double bestDps = -1;
		for (int i = 0; i < HOTBAR; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!isUsableTool(stack, cfg)) {
				continue;
			}
			if (!stack.is(ItemTags.SWORDS) && !stack.is(ItemTags.AXES)) {
				continue;
			}
			double dps = weaponDps(stack);
			if (dps > bestDps + 0.001 || (Math.abs(dps - bestDps) <= 0.001 && i == current)) {
				bestDps = dps;
				bestSlot = i;
			}
		}
		if (bestSlot == current || bestSlot < 0) {
			return -1;
		}
		// Don't swap from a better or equal current weapon that isn't a sword/axe (e.g. a mace) if DPS isn't better.
		ItemStack held = player.getInventory().getItem(current);
		if (!held.isEmpty() && !held.is(ItemTags.SWORDS) && !held.is(ItemTags.AXES)) {
			if (weaponDps(held) + 0.001 >= bestDps) {
				return -1;
			}
		}
		return bestSlot;
	}

	private static boolean isUsableTool(ItemStack stack, QuickDrawConfig cfg) {
		if (stack.isEmpty()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (matchesItemList(cfg.toolBlacklist, id, stack)) {
			return false;
		}
		if (cfg.minDurabilityPercent > 0 && stack.isDamageableItem()) {
			int max = stack.getMaxDamage();
			if (max > 0) {
				int left = max - stack.getDamageValue();
				float pct = left * 100.0f / max;
				if (pct < cfg.minDurabilityPercent) {
					return false;
				}
			}
		}
		return true;
	}

	private static double miningSpeed(ItemStack stack, BlockState state) {
		float speed = stack.getDestroySpeed(state);
		if (speed > 1.0F) {
			speed += (float) attributeValue(stack, Attributes.MINING_EFFICIENCY, 0.0);
		}
		boolean correct = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
		int modifier = correct ? 30 : 100;
		return speed / (double) modifier;
	}

	private static double weaponDps(ItemStack stack) {
		double damage = attributeValue(stack, Attributes.ATTACK_DAMAGE, 2.0);
		double speed = attributeValue(stack, Attributes.ATTACK_SPEED, Attributes.DEFAULT_ATTACK_SPEED);
		if (speed < 0.05) {
			speed = 0.05;
		}
		return damage * speed;
	}

	private static double attributeValue(ItemStack stack, Holder<Attribute> attribute, double base) {
		double[] acc = {0, 0, 1};
		stack.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attr, mod) -> {
			if (!sameAttribute(attr, attribute)) {
				return;
			}
			switch (mod.operation()) {
				case ADD_VALUE -> acc[0] += mod.amount();
				case ADD_MULTIPLIED_BASE -> acc[1] += mod.amount();
				case ADD_MULTIPLIED_TOTAL -> acc[2] *= (1.0 + mod.amount());
			}
		});
		double v = base + acc[0];
		v += (base + acc[0]) * acc[1];
		v *= acc[2];
		return v;
	}

	private static boolean sameAttribute(Holder<Attribute> left, Holder<Attribute> right) {
		return right.unwrapKey().map(left::is).orElse(left.value() == right.value());
	}

	private static boolean hasEnchant(LocalPlayer player, ItemStack stack, net.minecraft.resources.ResourceKey<Enchantment> key) {
		if (key == null || stack.isEmpty()) {
			return false;
		}
		var lookup = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(key);
		if (lookup.isEmpty()) {
			return false;
		}
		return EnchantmentHelper.getItemEnchantmentLevel(lookup.get(), stack) > 0;
	}

	private enum Preference {
		NONE,
		FORTUNE,
		SILK
	}

	private static Preference preferenceFor(QuickDrawConfig cfg, BlockState state, Identifier blockId) {
		boolean silk = cfg.preferSilkOnFragile && (isBuiltInSilk(state, blockId) || matchesBlockList(cfg.extraSilkBlocks, blockId, state));
		boolean fortune = cfg.preferFortuneOnOres && (state.is(BlockTags.ORES) || matchesBlockList(cfg.extraFortuneBlocks, blockId, state));
		if (silk && fortune) {
			// Ores win as fortune; explicitly listed silk blocks win as silk.
			return isBuiltInSilk(state, blockId) || matchesBlockList(cfg.extraSilkBlocks, blockId, state) && !state.is(BlockTags.ORES)
				? Preference.SILK
				: Preference.FORTUNE;
		}
		if (silk) {
			return Preference.SILK;
		}
		if (fortune) {
			return Preference.FORTUNE;
		}
		return Preference.NONE;
	}

	private static boolean isBuiltInSilk(BlockState state, Identifier id) {
		if (state.is(BlockTags.IMPERMEABLE) || state.is(BlockTags.ICE) || state.is(BlockTags.LEAVES) || state.is(BlockTags.BEEHIVES)
			|| state.is(BlockTags.GRASS_BLOCKS) || state.is(BlockTags.SNOW)) {
			return true;
		}
		Block block = state.getBlock();
		if (block == Blocks.ENDER_CHEST || block == Blocks.BOOKSHELF || block == Blocks.GLOWSTONE || block == Blocks.SEA_LANTERN
			|| block == Blocks.GLASS_PANE || block == Blocks.TINTED_GLASS || block == Blocks.BEE_NEST
			|| block == Blocks.CAMPFIRE || block == Blocks.SOUL_CAMPFIRE || block == Blocks.CLAY
			|| block == Blocks.MELON || block == Blocks.SNOW_BLOCK || block == Blocks.PODZOL
			|| block == Blocks.MYCELIUM || block == Blocks.DIRT_PATH
			|| block == Blocks.CRIMSON_NYLIUM || block == Blocks.WARPED_NYLIUM) {
			return true;
		}
		String path = id.getPath();
		return path.contains("glass") || path.startsWith("infested_") || (path.contains("coral") && !path.contains("dead"));
	}

	private static boolean isCombatTarget(Entity entity, LocalPlayer player) {
		if (entity == null || entity == player || !entity.isAlive()) {
			return false;
		}
		if (!(entity instanceof LivingEntity)) {
			return false;
		}
		if (entity instanceof ArmorStand) {
			return false;
		}
		return true;
	}


	private static boolean matchesBlockList(String list, Identifier id, BlockState state) {
		return matchesTokens(list, id, token -> {
			TagKey<Block> tag = TagKey.create(Registries.BLOCK, token);
			return state.is(tag);
		});
	}

	private static boolean matchesItemList(String list, Identifier id, ItemStack stack) {
		return matchesTokens(list, id, token -> {
			TagKey<Item> tag = TagKey.create(Registries.ITEM, token);
			return stack.is(tag);
		});
	}

	private static boolean matchesTokens(String list, Identifier id, java.util.function.Predicate<Identifier> tagMatch) {
		if (list == null || list.isBlank() || id == null) {
			return false;
		}
		for (String raw : list.split("[,;\\s]+")) {
			String token = raw.trim().toLowerCase(Locale.ROOT);
			if (token.isEmpty()) {
				continue;
			}
			boolean tag = token.startsWith("#");
			if (tag) {
				token = token.substring(1);
			}
			Identifier parsed = Identifier.tryParse(token);
			if (parsed == null) {
				continue;
			}
			if (tag) {
				try {
					if (tagMatch.test(parsed)) {
						return true;
					}
				} catch (RuntimeException ignored) {
				}
			} else if (parsed.equals(id)) {
				return true;
			}
		}
		return false;
	}
}
