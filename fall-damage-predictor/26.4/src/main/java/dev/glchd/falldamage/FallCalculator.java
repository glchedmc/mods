package dev.glchd.falldamage;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Predicts hearts lost if the player fell from their current position (or to the looked-at block). */
public final class FallCalculator {
	public record Prediction(double fallBlocks, float hearts, boolean lethal, String landing, boolean immune) {
		public static final Prediction NONE = new Prediction(0, 0, false, "none", true);
	}

	private FallCalculator() {
	}

	public static @Nullable Prediction toGround(LocalPlayer player, Level level) {
		Landing landing = findGround(player, level);
		if (landing == null) {
			return null;
		}
		return predict(player, level, landing);
	}

	public static @Nullable Prediction toLook(LocalPlayer player, Level level, HitResult hit) {
		if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		BlockHitResult block = (BlockHitResult) hit;
		BlockPos pos = block.getBlockPos();
		if (!level.isLoaded(pos)) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		double top = topY(level, pos, state, player);
		if (player.getY() <= top + 0.05) {
			return null;
		}
		return predict(player, level, new Landing(pos, state, top));
	}

	private static Prediction predict(LocalPlayer player, Level level, Landing landing) {
		if (isImmune(player)) {
			return new Prediction(0, 0, false, name(landing.state), true);
		}
		if (player.hasEffect(MobEffects.SLOW_FALLING) || player.hasEffect(MobEffects.LEVITATION)) {
			return new Prediction(Math.max(0, player.getY() - landing.topY), 0, false, "slow falling", true);
		}
		double remaining = Math.max(0, player.getY() - landing.topY);
		double fallDistance = player.fallDistance + remaining;
		if (isWaterLike(level, landing.pos, landing.state) || landingDamageZero(player, landing.state)) {
			return new Prediction(fallDistance, 0, false, name(landing.state), false);
		}
		double effectiveFall = fallDistance * (1.0 - landing.state.getBlock().getFallDistanceReduction());
		float modifier = landingDamageModifier(player, landing.state);
		double safe = player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
		double mult = player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
		double power = effectiveFall + 1.0E-6 - safe;
		if (power <= 0) {
			return new Prediction(fallDistance, 0, false, name(landing.state), false);
		}
		float raw = (float) Math.floor(power * modifier * mult);
		if (raw <= 0) {
			return new Prediction(fallDistance, 0, false, name(landing.state), false);
		}
		// Fall bypasses armor points, then Resistance, then Protection / Feather Falling.
		float afterResist = applyResistance(player, raw);
		float ep = enchantmentProtection(player);
		float afterEnchant = ep > 0 ? CombatRules.getDamageAfterMagicAbsorb(afterResist, ep) : afterResist;
		float absorption = player.getAbsorptionAmount();
		float hearts = Math.max(0.0F, afterEnchant - absorption) / 2.0F;
		boolean lethal = afterEnchant >= player.getHealth() + absorption && afterEnchant > 0;
		return new Prediction(fallDistance, hearts, lethal, name(landing.state), false);
	}

	private static boolean isImmune(LocalPlayer player) {
		return player.getAbilities().invulnerable || player.getAbilities().flying || player.isSpectator();
	}

	private static boolean landingDamageZero(LocalPlayer player, BlockState state) {
		if (state.getBlock() instanceof SlimeBlock) {
			return !player.isShiftKeyDown();
		}
		return state.getBlock() instanceof PowderSnowBlock || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.COBWEB);
	}

	/** Hay and honey use a 0.2 damage modifier on the full fall distance; most other blocks use 1.0. */
	private static float landingDamageModifier(LocalPlayer player, BlockState state) {
		if (state.getBlock() instanceof HayBlock || state.getBlock() instanceof HoneyBlock) {
			return 0.2F;
		}
		if (state.getBlock() instanceof SlimeBlock && player.isShiftKeyDown()) {
			return 1.0F;
		}
		return 1.0F;
	}

	private static boolean isWaterLike(Level level, BlockPos pos, BlockState state) {
		if (state.getFluidState().is(FluidTags.WATER) && !state.getFluidState().isEmpty()) {
			return true;
		}
		// A water block sitting on the landing cell, or the space above it (you hit the surface first).
		BlockState above = level.getBlockState(pos.above());
		return above.getFluidState().is(FluidTags.WATER) && !above.getFluidState().isEmpty();
	}

	private static float applyResistance(LocalPlayer player, float damage) {
		if (!player.hasEffect(MobEffects.RESISTANCE)) {
			return damage;
		}
		int absorbValue = (player.getEffect(MobEffects.RESISTANCE).getAmplifier() + 1) * 5;
		return Math.max(damage * (25 - absorbValue) / 25.0F, 0.0F);
	}

	/** Feather Falling is 3 EPF per level; Protection is 1 per level. Capped at 20. */
	private static float enchantmentProtection(LocalPlayer player) {
		float total = 0;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			ItemEnchantments enc = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
			for (Holder<Enchantment> holder : enc.keySet()) {
				int level = enc.getLevel(holder);
				if (level <= 0) {
					continue;
				}
				if (holder.is(Enchantments.FEATHER_FALLING)) {
					total += 3 * level;
				} else if (holder.is(Enchantments.PROTECTION)) {
					total += level;
				}
			}
		}
		return Math.min(20.0F, total);
	}

	private record Landing(BlockPos pos, BlockState state, double topY) {
	}

	private static @Nullable Landing findGround(LocalPlayer player, Level level) {
		int minY = level.getMinY();
		BlockPos.MutableBlockPos cursor = BlockPos.containing(player.getX(), Math.min(player.getY() - 0.001, player.getY()), player.getZ()).mutable();
		// Start just below the player's feet so a solid block they are standing on is found immediately.
		if (player.onGround()) {
			cursor.setY(Mth.floor(player.getY() - 0.2));
		}
		int guard = 0;
		while (cursor.getY() >= minY && guard++ < 512) {
			if (!level.isLoaded(cursor)) {
				return null;
			}
			BlockState state = level.getBlockState(cursor);
			if (isLandingBlock(level, cursor, state, player)) {
				return new Landing(cursor.immutable(), state, topY(level, cursor, state, player));
			}
			cursor.move(0, -1, 0);
		}
		return null;
	}

	private static boolean isLandingBlock(Level level, BlockPos pos, BlockState state, LocalPlayer player) {
		if (state.isAir()) {
			return false;
		}
		if (!state.getFluidState().isEmpty()) {
			return true;
		}
		if (state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW) || state.getBlock() instanceof PowderSnowBlock) {
			return true;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		return !shape.isEmpty();
	}

	private static double topY(Level level, BlockPos pos, BlockState state, LocalPlayer player) {
		if (!state.getFluidState().isEmpty()) {
			return pos.getY() + state.getFluidState().getHeight(level, pos);
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return pos.getY() + 1.0;
		}
		AABB box = shape.bounds();
		return pos.getY() + box.maxY;
	}

	private static String name(BlockState state) {
		return state.getBlock().getName().getString();
	}
}
