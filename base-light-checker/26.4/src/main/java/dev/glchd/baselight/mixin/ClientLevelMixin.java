package dev.glchd.baselight.mixin;

import dev.glchd.baselight.BaseLightScanner;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ClientLevel.class})
public class ClientLevelMixin {
   @Inject(
      method = {"setBlocksDirty"},
      at = {@At("TAIL")}
   )
   private void baseLight$onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
      BaseLightScanner.onBlockChanged(pos);
   }
}
