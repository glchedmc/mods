package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import dev.glchd.coordhider.CoordMask;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Best-effort redaction of coordinate-looking strings drawn by other HUDs. */
@Mixin(GuiGraphicsExtractor.class)
public class GuiGraphicsExtractorMixin {
	@ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private @Nullable String coordhider$redactString(@Nullable String str) {
		return CoordMask.redactHud(str);
	}

	@ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Component coordhider$redactComponent(Component component) {
		if (component == null || !CoordHiderMod.redactOtherHudText()) {
			return component;
		}
		String raw = component.getString();
		String masked = CoordMask.redactHud(raw);
		if (masked == null || masked.equals(raw)) {
			return component;
		}
		return Component.literal(masked).withStyle(component.getStyle());
	}

	@ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private FormattedCharSequence coordhider$redactSeq(FormattedCharSequence seq) {
		// Formatted sequences from F3 already went through the debug mixins. Leave them alone;
		// we cannot cheaply round-trip a sequence without losing formatting.
		return seq;
	}
}
