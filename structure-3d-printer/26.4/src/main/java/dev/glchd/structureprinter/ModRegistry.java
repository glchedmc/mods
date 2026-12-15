package dev.glchd.structureprinter;

import dev.glchd.structureprinter.block.PrinterBlock;
import dev.glchd.structureprinter.block.PrinterBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class ModRegistry {
	private ModRegistry() {}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(StructurePrinterMod.MOD_ID, path);
	}

	public static final DataComponentType<CardData> CARD_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("card_data"),
			DataComponentType.<CardData>builder().persistent(CardData.CODEC).networkSynchronized(CardData.STREAM_CODEC).build());

	public static final ResourceKey<Block> PRINTER_KEY = ResourceKey.create(Registries.BLOCK, id("printer"));
	public static final Block PRINTER = Registry.register(BuiltInRegistries.BLOCK, PRINTER_KEY,
			new PrinterBlock(BlockBehaviour.Properties.of()
					.setId(PRINTER_KEY)
					.mapColor(MapColor.METAL)
					.strength(3.5F, 8.0F)
					.requiresCorrectToolForDrops()
					.sound(BlockSoundSets.NETHERITE_BLOCK)
					.lightLevel(s -> s.getValue(PrinterBlock.ACTIVE) ? 9 : 2)));

	public static final ResourceKey<Item> PRINTER_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("printer"));
	public static final Item PRINTER_ITEM = Registry.register(BuiltInRegistries.ITEM, PRINTER_ITEM_KEY,
			new BlockItem(PRINTER, new Item.Properties().setId(PRINTER_ITEM_KEY).useBlockDescriptionPrefix().rarity(Rarity.RARE)));

	public static final ResourceKey<Item> CARD_KEY = ResourceKey.create(Registries.ITEM, id("schematic_card"));
	public static final Item CARD = Registry.register(BuiltInRegistries.ITEM, CARD_KEY,
			new Item(new Item.Properties().setId(CARD_KEY).stacksTo(16).rarity(Rarity.UNCOMMON)));

	public static final BlockEntityType<PrinterBlockEntity> PRINTER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("printer"),
			FabricBlockEntityTypeBuilder.create(PrinterBlockEntity::new, PRINTER).build());

	public static void init() {
		// class-load triggers the static registrations above
	}
}
