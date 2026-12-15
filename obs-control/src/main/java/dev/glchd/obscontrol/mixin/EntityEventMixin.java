package dev.glchd.obscontrol.mixin;

import dev.glchd.obscontrol.Events;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Entity event 35 on the local player = a Totem of Undying just popped. */
@Mixin(ClientPacketListener.class)
public class EntityEventMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void obs$entityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		// this method runs once on the network thread and again on the game thread: only count the game thread
		if (mc.isSameThread() && mc.level != null && mc.player != null && packet.getEventId() == 35 && packet.getEntity(mc.level) == mc.player) {
			Events.totemPop();
		}
	}
}
