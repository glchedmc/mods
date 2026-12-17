package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.Playback;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ghost players borrow the tab-list entry (skin) of the real player they recorded, when that player is online. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	@Inject(method = "getPlayerInfo", at = @At("HEAD"), cancellable = true)
	private void replaystudio$skin(CallbackInfoReturnable<PlayerInfo> cir) {
		if (!Playback.active()) {
			return;
		}
		UUID orig = Playback.originalUuid((AbstractClientPlayer) (Object) this);
		if (orig != null && Minecraft.getInstance().getConnection() != null) {
			PlayerInfo info = Minecraft.getInstance().getConnection().getPlayerInfo(orig);
			if (info != null) {
				cir.setReturnValue(info);
			}
		}
	}
}
