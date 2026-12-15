package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import dev.glchd.coordhider.CoordMask;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.4: the targeted block/fluid position is now added as a "fact" (first addFactToGroup call)
 * instead of a plain line, so it is replaced by a masked line while the hider is on.
 */
@Mixin(targets = "net.minecraft.client.gui.components.debug.DebugEntryLookingAt$DebugEntryLookingAtState")
public class DebugEntryLookingAtStateMixin {
	@Unique
	private static final ThreadLocal<BlockPos> coordhider$pos = new ThreadLocal<>();

	@Inject(method = "extractInfo", at = @At("HEAD"))
	private void coordhider$capture(DebugScreenDisplayer displayer, List<String> result, Level level, BlockPos pos, CallbackInfo ci) {
		coordhider$pos.set(pos);
	}

	@Redirect(method = "extractInfo", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;addFactToGroup(Lnet/minecraft/client/gui/components/debug/DebugGroup;Ljava/lang/String;Ljava/util/function/Consumer;)V",
		ordinal = 0))
	private void coordhider$maskFact(DebugScreenDisplayer displayer, DebugGroup group, String label, Consumer<net.minecraft.client.gui.components.debug.DebugFact> fact) {
		BlockPos pos = coordhider$pos.get();
		if (CoordHiderMod.active() && pos != null) {
			displayer.addToGroup(group, label + ": " + CoordMask.block(pos));
		} else {
			displayer.addFactToGroup(group, label, fact);
		}
	}

	@Inject(method = "extractInfo", at = @At("TAIL"))
	private void coordhider$mask(DebugScreenDisplayer displayer, List<String> result, Level level, BlockPos pos, CallbackInfo ci) {
		coordhider$pos.remove();
		if (!CoordHiderMod.active() || result == null || result.isEmpty()) {
			return;
		}
		List<String> masked = CoordMask.redactTargetedLines(new ArrayList<>(result), pos);
		result.clear();
		result.addAll(masked);
	}
}
