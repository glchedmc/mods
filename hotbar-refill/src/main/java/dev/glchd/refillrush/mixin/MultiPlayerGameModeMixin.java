package dev.glchd.refillrush.mixin;

import dev.glchd.refillrush.RefillRushMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swap a nearly-broken tool out of the used hand before the action is sent,
 * so the server damages the replacement instead of destroying an enchanted tool.
 * Only the same slot is changed; the selected hotbar slot is left alone.
 */
@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
	@Inject(method = "startDestroyBlock", at = @At("HEAD"))
	private void refillRush$protectMine(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
		RefillRushMod.protectHand(Minecraft.getInstance(), InteractionHand.MAIN_HAND);
	}

	@Inject(method = "attack", at = @At("HEAD"))
	private void refillRush$protectAttack(Player player, Entity entity, CallbackInfo ci) {
		RefillRushMod.protectHand(Minecraft.getInstance(), InteractionHand.MAIN_HAND);
	}

	@Inject(method = "useItem", at = @At("HEAD"))
	private void refillRush$protectUse(Player player, InteractionHand hand, CallbackInfoReturnable<?> cir) {
		RefillRushMod.protectHand(Minecraft.getInstance(), hand);
	}

	@Inject(method = "useItem", at = @At("RETURN"))
	private void refillRush$afterUse(Player player, InteractionHand hand, CallbackInfoReturnable<?> cir) {
		RefillRushMod.onItemUsed(Minecraft.getInstance(), hand);
	}

	@Inject(method = "useItemOn", at = @At("HEAD"))
	private void refillRush$protectUseOn(net.minecraft.client.player.LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<?> cir) {
		RefillRushMod.protectHand(Minecraft.getInstance(), hand);
	}

	@Inject(method = "useItemOn", at = @At("RETURN"))
	private void refillRush$afterUseOn(net.minecraft.client.player.LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<?> cir) {
		RefillRushMod.onItemUsed(Minecraft.getInstance(), hand);
	}

	@Inject(method = "releaseUsingItem", at = @At("HEAD"))
	private void refillRush$protectRelease(Player player, CallbackInfo ci) {
		RefillRushMod.protectHand(Minecraft.getInstance(), player.getUsedItemHand());
	}
}
