package dev.glchd.fullchunkrender.mixin.server;

import dev.glchd.fullchunkrender.Preload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Integrated server only (this mod is client-only, so this class never runs on a real server). */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
	@Shadow
	private float desiredChunksPerTick;

	@Inject(method = "sendNextChunks", at = @At("HEAD"))
	private void fcr$fastSend(ServerPlayer player, CallbackInfo ci) {
		if (Preload.fastSendFor(player)) {
			this.desiredChunksPerTick = PlayerChunkSender.MAX_CHUNKS_PER_TICK;
		}
	}
}
