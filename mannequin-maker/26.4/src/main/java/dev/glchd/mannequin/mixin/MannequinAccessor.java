package dev.glchd.mannequin.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mannequin.class)
public interface MannequinAccessor {
	@Invoker("setImmovable")
	void mannequinmaker$setImmovable(boolean immovable);

	@Invoker("setHideDescription")
	void mannequinmaker$setHideDescription(boolean hide);

	@Invoker("setDescription")
	void mannequinmaker$setDescription(Component description);
}
