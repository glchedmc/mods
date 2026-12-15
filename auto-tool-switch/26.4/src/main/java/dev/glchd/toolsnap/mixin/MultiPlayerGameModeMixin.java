package dev.glchd.toolsnap.mixin;

import dev.glchd.toolsnap.ToolSnapMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
	@Inject(method = "startDestroyBlock", at = @At("HEAD"))
	private void toolSnap$beforeStart(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
		ToolSnapMod.onStartDestroy(Minecraft.getInstance(), pos);
	}

	@Inject(method = "stopDestroyBlock", at = @At("HEAD"))
	private void toolSnap$onStop(CallbackInfo ci) {
		ToolSnapMod.onStopDestroy(Minecraft.getInstance());
	}

	@Inject(method = "attack", at = @At("HEAD"))
	private void toolSnap$beforeAttack(Player player, Entity entity, CallbackInfo ci) {
		ToolSnapMod.onAttackEntity(Minecraft.getInstance());
	}
}
