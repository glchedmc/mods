package dev.glchd.combatclock.mixin;

import dev.glchd.combatclock.ClockMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudMixin {
	@Inject(method = {"extractCrosshair", "extractItemHotbar"}, at = @At("HEAD"))
	private void combatClock$beginHide(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
		ClockMod.hidingVanillaIndicator = ClockMod.shouldHideVanillaIndicator();
	}

	@Inject(method = {"extractCrosshair", "extractItemHotbar"}, at = @At("RETURN"))
	private void combatClock$endHide(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
		ClockMod.hidingVanillaIndicator = false;
	}
}
