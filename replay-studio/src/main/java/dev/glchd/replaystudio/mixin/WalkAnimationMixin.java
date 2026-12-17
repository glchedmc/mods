package dev.glchd.replaystudio.mixin;

import dev.glchd.replaystudio.replay.WalkAnim;
import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(WalkAnimationState.class)
public abstract class WalkAnimationMixin implements WalkAnim {
	@Shadow
	private float speedOld;
	@Shadow
	private float speed;
	@Shadow
	private float position;

	@Override
	public void replaystudio$set(float pos, float spd) {
		this.position = pos;
		this.speed = spd;
		this.speedOld = spd;
	}
}
