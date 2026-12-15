package dev.glchd.breedtimer.mixin;

import dev.glchd.breedtimer.BreedTracker;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Animal.class)
public class AnimalMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void breedtimer$onEntityEvent(byte id, CallbackInfo ci) {
		if (id == EntityEvent.IN_LOVE_HEARTS) {
			BreedTracker.onLoveHearts((Animal) (Object) this);
		}
	}

	@Inject(method = "mobInteract", at = @At("RETURN"))
	private void breedtimer$onInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		Animal self = (Animal) (Object) this;
		if (!self.level().isClientSide() || !self.isBaby()) {
			return;
		}
		InteractionResult result = cir.getReturnValue();
		if (result != null && result.consumesAction() && self.isFood(player.getItemInHand(hand))) {
			BreedTracker.onBabyFed(self);
		}
	}
}
