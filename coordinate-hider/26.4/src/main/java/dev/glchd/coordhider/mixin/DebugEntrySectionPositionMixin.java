package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import dev.glchd.coordhider.CoordMask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryPosition;
import net.minecraft.client.gui.components.debug.DebugEntrySectionPosition;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugEntrySectionPosition.class)
public class DebugEntrySectionPositionMixin {
	@Inject(method = "display", at = @At("HEAD"), cancellable = true)
	private void coordhider$mask(
		DebugScreenDisplayer displayer,
		@Nullable Level serverOrClientLevel,
		@Nullable LevelChunk clientChunk,
		@Nullable LevelChunk serverChunk,
		CallbackInfo ci
	) {
		if (!CoordHiderMod.active()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.getCameraEntity();
		if (entity == null) {
			ci.cancel();
			return;
		}
					displayer.addToGroup(net.minecraft.client.gui.components.debug.DebugGroups.POSITION, CoordMask.sectionRelative(entity.blockPosition()));
		ci.cancel();
	}
}
