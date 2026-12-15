package dev.glchd.schematicbuilder.mixin;

import dev.glchd.schematicbuilder.SmartSnap;
import dev.glchd.schematicbuilder.Wand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shift + scroll (vertical or sideways, so a Mac trackpad and a Mac mouse both work) changes the tool mode. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	private double glchdsb$acc;

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void glchdsb$scroll(long handle, double xoffset, double yoffset, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (handle != 0L && handle == mc.getWindow().handle() && SmartSnap.active() && !(Wand.holding() && mc.player.isShiftKeyDown())) {
			if (SmartSnap.scroll(yoffset != 0 ? yoffset : -xoffset)) {
				ci.cancel();
				return;
			}
		}
		if (handle == 0L || handle != mc.getWindow().handle() || mc.player == null || !Wand.holding() || !mc.player.isShiftKeyDown()) {
			glchdsb$acc = 0;
			return;
		}
		double d = yoffset != 0 ? yoffset : -xoffset;
		glchdsb$acc += d;
		if (Math.abs(glchdsb$acc) >= 1.0 || (d != 0 && Math.abs(d) >= 0.5)) {
			Wand.cycleMode(glchdsb$acc > 0 ? -1 : 1);
			glchdsb$acc = 0;
		}
		ci.cancel();
	}
}
