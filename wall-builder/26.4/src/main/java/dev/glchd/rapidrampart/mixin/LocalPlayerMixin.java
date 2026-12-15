package dev.glchd.rapidrampart.mixin;

import dev.glchd.rapidrampart.Builder;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Placements ride on the normal once-per-tick movement packet: the aim is set just before it is
 * sent and the block is placed right after, exactly like a player looking at a block and clicking.
 */
@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
	@Inject(method = "sendPosition", at = @At("HEAD"))
	private void rapidRampart$beforeSend(CallbackInfo ci) {
		Builder.beforeSendPosition((LocalPlayer) (Object) this);
	}

	@Inject(method = "sendPosition", at = @At("RETURN"))
	private void rapidRampart$afterSend(CallbackInfo ci) {
		Builder.afterSendPosition((LocalPlayer) (Object) this);
	}
}
