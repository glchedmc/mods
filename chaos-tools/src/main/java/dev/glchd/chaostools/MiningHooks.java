package dev.glchd.chaostools;

import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Debt, Permit, Gamble, Gravity and Interest: everything that reacts to breaking a block. */
public final class MiningHooks {
	private static final Set<String> WORTHLESS_BLOCKS = Set.of("minecraft:dirt", "minecraft:coarse_dirt", "minecraft:sand", "minecraft:red_sand",
		"minecraft:gravel", "minecraft:mud", "minecraft:podzol", "minecraft:grass_block");
	private static final int HUNGER_DRAIN_INTERVAL_TICKS = 40;
	private static final int PERMIT_BASE_CHANCE = 55;
	private static final int PERMIT_CHANCE_PER_LEVEL = 4;
	private static final int PERMIT_MAX_CHANCE = 95;
	private static final int GAMBLE_BASE_CHANCE = 50;
	private static final int GAMBLE_CHANCE_PER_LEVEL = 5;
	/** Interest pays out after this many blocks. */
	private static final int INTEREST_PERIOD = 20;

	private static int tickCounter;
	/** Result of the Gamble coin flip for the block currently being broken (rolled in BEFORE, used in AFTER). */
	private static boolean gambleHeads = true;
	private static boolean gambleRolled;

	private MiningHooks() {
	}

	private static boolean worthless(BlockState state) {
		return WORTHLESS_BLOCKS.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
	}

	private static void actionBar(ServerPlayer p, String text) {
		p.sendSystemMessage(Component.literal(text), true);
	}

	public static void register() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return true;
			}
			ItemStack stack = player.getMainHandItem();
			gambleRolled = false;

			// Debt: need N banked credits before you may mine ONE valuable block
			int debt = Ench.DEBT.level(level, stack);
			if (debt > 0 && !worthless(state)) {
				int credits = stack.getOrDefault(ModComponents.DEBT, 0);
				if (credits < debt) {
					actionBar(sp, "Need " + (debt - credits) + " more worthless blocks mined first (" + credits + "/" + debt + " banked)");
					return false;
				}
			}

			// Permit: every attempt is a dice roll
			int permit = Ench.PERMIT.level(level, stack);
			if (permit > 0) {
				int chance = Math.min(PERMIT_MAX_CHANCE, PERMIT_BASE_CHANCE + PERMIT_CHANCE_PER_LEVEL * permit);
				boolean approved = level.getRandom().nextInt(100) < chance;
				actionBar(sp, approved ? "Permit approved." : "Permit denied - try again.");
				if (!approved) {
					return false;
				}
			}

			// Gamble: the coin is flipped once the break is certain; the result is applied in AFTER
			int gamble = Ench.GAMBLE.level(level, stack);
			if (gamble > 0) {
				int chance = Math.min(80, GAMBLE_BASE_CHANCE + GAMBLE_CHANCE_PER_LEVEL * gamble);
				gambleHeads = level.getRandom().nextInt(100) < chance;
				gambleRolled = true;
			}
			return true;
		});

		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
				return;
			}
			ItemStack stack = player.getMainHandItem();
			afterBreak(sl, sp, stack, pos, state, blockEntity);
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % HUNGER_DRAIN_INTERVAL_TICKS != 0) {
				return;
			}
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				Level level = p.level();
				if (isDebtUnpaid(level, p.getMainHandItem()) || isDebtUnpaid(level, p.getOffhandItem())) {
					FoodData food = p.getFoodData();
					if (food.getFoodLevel() > 1) {
						food.setFoodLevel(food.getFoodLevel() - 1);
					}
				}
			}
		});
	}

	private static boolean isDebtUnpaid(Level level, ItemStack stack) {
		int lvl = Ench.DEBT.level(level, stack);
		return lvl > 0 && stack.getOrDefault(ModComponents.DEBT, 0) < lvl;
	}

	private static void afterBreak(ServerLevel level, ServerPlayer player, ItemStack stack, BlockPos pos, BlockState state, BlockEntity blockEntity) {
		if (stack.isEmpty()) {
			return;
		}

		// Debt bookkeeping
		int debt = Ench.DEBT.level(level, stack);
		if (debt > 0) {
			int credits = stack.getOrDefault(ModComponents.DEBT, 0);
			if (worthless(state)) {
				credits++;
				stack.set(ModComponents.DEBT, credits);
				actionBar(player, "Banked: " + credits + "/" + debt);
			} else {
				credits -= debt;
				stack.set(ModComponents.DEBT, credits);
				actionBar(player, "Spent " + debt + " credits");
			}
		}

		// Gamble: heads doubles the drops, tails deletes the fresh drops
		if (gambleRolled && Ench.GAMBLE.level(level, stack) > 0 && !player.isCreative()) {
			gambleRolled = false;
			if (gambleHeads) {
				List<ItemStack> drops = Block.getDrops(state, level, pos, blockEntity, player, stack);
				for (ItemStack d : drops) {
					Block.popResource(level, pos, d);
				}
				actionBar(player, "Gamble: heads - drops doubled!");
			} else {
				for (ItemEntity e : freshItems(level, pos)) {
					e.discard();
				}
				actionBar(player, "Gamble: tails - drops lost.");
			}
		}

		// Interest: a deposit per block, payout in experience
		int interest = Ench.INTEREST.level(level, stack);
		if (interest > 0) {
			int deposits = stack.getOrDefault(ModComponents.INTEREST, 0) + 1;
			if (deposits >= INTEREST_PERIOD) {
				int xp = 5 + 5 * interest;
				ExperienceOrb.award(level, Vec3.atCenterOf(pos), xp);
				actionBar(player, "Interest paid: " + xp + " xp");
				deposits = 0;
			}
			stack.set(ModComponents.INTEREST, deposits);
		}

		// Gravity: loot flies to you, blocks above the hole fall
		int gravity = Ench.GRAVITY.level(level, stack);
		if (gravity > 0) {
			for (ItemEntity e : freshItems(level, pos)) {
				e.setPos(player.getX(), player.getY() + 0.5, player.getZ());
				e.setNoPickUpDelay();
			}
			int range = 2 * gravity + 1;
			for (int dy = 1; dy <= range; dy++) {
				BlockPos p = pos.above(dy);
				BlockState s = level.getBlockState(p);
				if (s.isAir() || s.hasBlockEntity() || s.getDestroySpeed(level, p) < 0 || !s.getFluidState().isEmpty()) {
					continue;
				}
				FallingBlockEntity.fall(level, p, s);
			}
		}
	}

	/** Items that spawned this very tick around the broken block (the block's own drops). */
	private static List<ItemEntity> freshItems(ServerLevel level, BlockPos pos) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.5), e -> e.tickCount == 0);
	}
}
