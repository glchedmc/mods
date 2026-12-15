package dev.glchd.structureprinter.client;

import dev.glchd.structureprinter.StructurePrinterMod;
import dev.glchd.structureprinter.net.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import dev.glchd.structureprinter.ModRegistry;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.Minecraft;

public class PrinterClient implements ClientModInitializer {
	/** Latest menu data from the server (null = none). */
	public static Payloads.View view;

	/** True when the server we are on has the mod (singleplayer always does). */
	public static boolean serverHasMod() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) {
			return true;
		}
		return mc.hasSingleplayerServer() || ClientPlayNetworking.canSend(Payloads.Action.TYPE);
	}

	private static final net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<PrinterBlockEntity, GantryBlockEntityRenderer.State> GANTRY_PROVIDER = ctx -> new GantryBlockEntityRenderer();

	@Override
	public void onInitializeClient() {
		ClientConfig.load();
		StructurePrinterMod.showInCreative = PrinterClient::serverHasMod;
		ClientPlayNetworking.registerGlobalReceiver(Payloads.View.TYPE, (p, ctx) -> onView(p));
		// 26.4: block entity renderers live in a client registry keyed by the block entity type id
		net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
			net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(ModRegistry.PRINTER_BE),
			GANTRY_PROVIDER);
		ClientTickEvents.END_CLIENT_TICK.register(GantryRenderer::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> view = null));
	}

	private static void onView(Payloads.View v) {
		Minecraft mc = Minecraft.getInstance();
		if (v.open()) {
			view = v;
			if (!(mc.gui.screen() instanceof PrinterScreen ps && ps.pos().equals(v.pos()))) {
				mc.gui.setScreen(new PrinterScreen(v.pos()));
			}
			return;
		}
		if (mc.gui.screen() instanceof PrinterScreen ps && ps.pos().equals(v.pos())) {
			Payloads.View old = view;
			if (!v.filesIncluded() && old != null && old.pos().equals(v.pos())) {
				v = new Payloads.View(v.pos(), false, v.status(), v.message(), v.bad(), v.name(), v.file(), v.sx(), v.sy(), v.sz(), v.total(), v.cursor(),
						v.orderLength(), v.placed(), v.already(), v.obstructed(), v.unprintable(), v.unprintableAhead(), v.layer(), v.rotation(), v.offX(), v.offY(),
						v.offZ(), v.origin(), v.speed(), v.maxSpeed(), v.freeMode(), v.canFree(), v.cardState(), v.cardName(), v.containers(), v.slots(), v.mats(),
						old.filesIncluded(), old.files(), v.folder(), v.spaceClear());
			}
			view = v;
		} else {
			ClientPlayNetworking.send(new Payloads.Close(v.pos()));
		}
	}

	public static void send(Payloads.Action a) {
		if (ClientPlayNetworking.canSend(Payloads.Action.TYPE)) {
			ClientPlayNetworking.send(a);
		}
	}
}
