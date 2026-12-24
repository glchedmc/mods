package dev.glchd.items3d.mixin;

import java.util.function.Supplier;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface LayerRenderStateAccessor {
	@Accessor("quads")
	ItemQuads items3d$quads();

	@Accessor("quads")
	void items3d$setQuads(ItemQuads quads);

	@Accessor("extents")
	void items3d$setExtents(Supplier<Vector3fc[]> extents);

	@Accessor("localTransform")
	Matrix4f items3d$localTransform();

	@Accessor("specialRenderer")
	void items3d$setSpecialRenderer(SpecialModelRenderer<Object> renderer);
}
