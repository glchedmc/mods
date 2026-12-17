package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.PoseKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies keyframed limb rotations (absolute, per limb) on top of the vanilla animation. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
	@Shadow @Final public ModelPart head;
	@Shadow @Final public ModelPart body;
	@Shadow @Final public ModelPart rightArm;
	@Shadow @Final public ModelPart leftArm;
	@Shadow @Final public ModelPart rightLeg;
	@Shadow @Final public ModelPart leftLeg;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void replaystudio$pose(HumanoidRenderState state, CallbackInfo ci) {
		float[] p = state.getData(PoseKey.KEY);
		if (p == null) {
			return;
		}
		int mask = (int) p[0];
		float w = p[1];
		ModelPart[] parts = {head, body, rightArm, leftArm, rightLeg, leftLeg};
		for (int i = 0; i < 6; i++) {
			if ((mask & (1 << i)) != 0) {
				parts[i].xRot += (p[2 + i * 3] - parts[i].xRot) * w;
				parts[i].yRot += (p[3 + i * 3] - parts[i].yRot) * w;
				parts[i].zRot += (p[4 + i * 3] - parts[i].zRot) * w;
			}
		}
	}
}
