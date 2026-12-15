package dev.glchd.skinchanger.mixin;

import com.mojang.authlib.GameProfile;
import dev.glchd.skinchanger.SkinOverride;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shows the Skin Changer skin on your own player, on your own screen only. Nothing is sent anywhere. */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
	@Shadow
	@Final
	private GameProfile profile;

	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void skinchanger$override(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin s = SkinOverride.modify(profile.id(), cir.getReturnValue());
		if (s != cir.getReturnValue()) {
			cir.setReturnValue(s);
		}
	}
}
