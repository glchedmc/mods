package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import dev.glchd.coordhider.CoordMask;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.components.debug.DebugEntryLookingAt$DebugEntryLookingAtState")
public class DebugEntryLookingAtStateMixin {
	@Inject(method = "extractInfo", at = @At("TAIL"))
	private void coordhider$mask(List<String> result, Level level, BlockPos pos, CallbackInfo ci) {
		if (!CoordHiderMod.active() || result == null || result.isEmpty()) {
			return;
		}
		List<String> masked = CoordMask.redactTargetedLines(new ArrayList<>(result), pos);
		result.clear();
		result.addAll(masked);
	}
}
