package dev.glchd.chaostools;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;

/** Consequence: right-click a compass to point at the nearest hostile mob, which wakes every hostile nearby and sends them after you. */
public final class ConsequenceHook {
	private static final double SCAN_RADIUS = 32.0;
	private static final int COOLDOWN_TICKS = 60;

	private ConsequenceHook() {
	}

	public static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			int lvl = Ench.CONSEQUENCE.level(level, stack);
			if (lvl <= 0 || player.getCooldowns().isOnCooldown(stack)) {
				return InteractionResult.PASS;
			}

			List<Mob> hostiles = sl.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SCAN_RADIUS), m -> m instanceof Enemy && m.isAlive());
			Optional<Mob> nearest = hostiles.stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(player)));
			if (nearest.isEmpty()) {
				sp.sendSystemMessage(Component.literal("Consequence: nothing hostile within " + (int) SCAN_RADIUS + " blocks."), true);
				player.getCooldowns().addCooldown(stack, 20);
				return InteractionResult.SUCCESS;
			}

			// a snapshot of where the nearest hostile is right now (needle pointing is vanilla's Lodestone Tracker)
			Mob target = nearest.get();
			stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(sl.dimension(), target.blockPosition())), false));

			// the price: everything hostile nearby wakes up and comes for you
			double wake = 8.0 + 4.0 * lvl;
			int woken = 0;
			for (Mob m : sl.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(wake), x -> x instanceof Enemy && x.isAlive())) {
				m.setTarget(player);
				woken++;
			}
			sp.sendSystemMessage(Component.literal("Consequence: nearest hostile is " + (int) Math.sqrt(target.distanceToSqr(player)) + " blocks away. " + woken + " woke up."), true);
			player.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
			return InteractionResult.SUCCESS;
		});
	}
}
