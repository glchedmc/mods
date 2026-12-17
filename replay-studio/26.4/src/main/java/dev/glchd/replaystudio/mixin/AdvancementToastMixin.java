package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.AutoClips;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A goal or challenge advancement toast = a big advancement just happened. */
@Mixin(AdvancementToast.class)
public abstract class AdvancementToastMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void replaystudio$toast(AdvancementHolder advancement, CallbackInfo ci) {
		boolean big = advancement.value().display().map(d -> d.type() == AdvancementType.GOAL || d.type() == AdvancementType.CHALLENGE).orElse(false);
		AutoClips.advancement(big);
	}
}
