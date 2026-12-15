package dev.glchd.rapidrampart.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets silent rotation mark the faked look as "last sent", so the next normal movement packet restores the real look once. */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
	@Accessor("yRotLast")
	void rapidRampart$setYRotLast(float v);

	@Accessor("xRotLast")
	void rapidRampart$setXRotLast(float v);
}
