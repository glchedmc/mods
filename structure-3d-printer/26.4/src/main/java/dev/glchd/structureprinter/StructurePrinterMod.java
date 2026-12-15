package dev.glchd.structureprinter;

import dev.glchd.structureprinter.net.Payloads;
import dev.glchd.structureprinter.net.PrinterNet;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.ItemComponentTooltipProviderRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.CreativeModeTabs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StructurePrinterMod implements ModInitializer {
	public static final String MOD_ID = "structure_printer";
	public static final Logger LOGGER = LoggerFactory.getLogger("Structure 3D Printer");

	/**
	 * Whether the creative tab should list the printer items. On a server this is always true; the client replaces it so
	 * the items are hidden while connected to a server that does not have the mod (taking them would get you kicked).
	 */
	public static BooleanSupplier showInCreative = () -> true;

	@Override
	public void onInitialize() {
		PrinterConfig.load();
		ModRegistry.init();
		Payloads.register();
		PrinterNet.register();
		ItemComponentTooltipProviderRegistry.addAfter(DataComponents.LORE, ModRegistry.CARD_DATA);

		ServerTickEvents.END_SERVER_TICK.register(PrinterNet::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PrinterNet.onDisconnect(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PrinterNet.clear();
			SchematicStore.clear();
		});

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> {
			if (showInCreative.getAsBoolean()) {
				out.accept(ModRegistry.PRINTER_ITEM);
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> {
			if (showInCreative.getAsBoolean()) {
				out.accept(ModRegistry.CARD);
			}
		});
		LOGGER.info("Structure 3D Printer loaded");
	}
}
