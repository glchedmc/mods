package dev.glchd.coordhider.mixin;

import dev.glchd.coordhider.CoordHiderMod;
import dev.glchd.coordhider.CoordMask;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryPosition;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugEntryPosition.class)
public class DebugEntryPositionMixin {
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
		BlockPos feetPos = entity.blockPosition();
		Direction direction = entity.getDirection();
		String faceString = switch (direction) {
			case NORTH -> "Towards negative Z";
			case SOUTH -> "Towards positive Z";
			case WEST -> "Towards negative X";
			case EAST -> "Towards positive X";
			default -> "Invalid";
		};
		LongSet chunks = serverOrClientLevel instanceof ServerLevel serverLevel ? serverLevel.getForceLoadedChunks() : LongSets.EMPTY_SET;
		String facing = String.format(Locale.ROOT, "Facing: %s (%s) (%.1f / %.1f)", direction, faceString, Mth.wrapDegrees(entity.getYRot()), Mth.wrapDegrees(entity.getXRot()));
		String dim = (minecraft.level != null ? minecraft.level.dimension().identifier() : "?") + " FC: " + chunks.size();
					displayer.addToGroup(
				net.minecraft.client.gui.components.debug.DebugGroups.POSITION,
				List.of(CoordMask.xyz(entity.getX(), entity.getY(), entity.getZ()), CoordMask.block(feetPos), CoordMask.chunk(feetPos), facing, dim)
			);
		ci.cancel();
	}
}
