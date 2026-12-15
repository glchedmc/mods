package dev.glchd.schematicbuilder.mixin;

import dev.glchd.schematicbuilder.SchematicBuilderMod;
import dev.glchd.schematicbuilder.SmartSnap;
import dev.glchd.schematicbuilder.Wand;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the schematic tool is held, attack and use are handled here and never reach the server (no breaking, no using). */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void glchdsb$attack(CallbackInfoReturnable<Boolean> cir) {
		if (SmartSnap.consumeClick()) {
			cir.setReturnValue(false);
			return;
		}
		if (Wand.holding()) {
			Wand.leftClick();
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void glchdsb$continueAttack(boolean down, CallbackInfo ci) {
		if (Wand.holding()) {
			ci.cancel();
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void glchdsb$use(CallbackInfo ci) {
		if (SmartSnap.consumeClick()) {
			ci.cancel();
			return;
		}
		if (Wand.holding()) {
			if (SchematicBuilderMod.consumeUseLatch()) {
				Wand.rightClick();
			}
			ci.cancel();
		}
	}
}
