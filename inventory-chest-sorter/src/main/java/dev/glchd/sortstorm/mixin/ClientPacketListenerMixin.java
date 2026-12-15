package dev.glchd.sortstorm.mixin;

import dev.glchd.sortstorm.search.SearchHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Servers that run their menus (auctions, shops, pages) often close or replace the open container themselves every time
 * you flip a page or it refreshes. Vanilla then builds a new screen, which would wipe a search that is being typed.
 * This only notes that the server did it (not the player), so the search can be carried over to the new screen of the same kind.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handleOpenScreen", at = @At("HEAD"))
	private void sortStorm$noteOpenScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>) {
			SearchHooks.markServerEvent();
		}
	}

	@Inject(method = "handleContainerClose", at = @At("HEAD"))
	private void sortStorm$noteContainerClose(ClientboundContainerClosePacket packet, CallbackInfo ci) {
		if (Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>) {
			SearchHooks.markServerEvent();
		}
	}
}
